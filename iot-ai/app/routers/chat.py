"""对话接口：会话管理 + SSE 流式问答（/chat/stream）。

SSE 每条消息形如 `data: {"type": "...", ...}`，type 取值见 agents/runtime.py 的说明；
路由层在最前面追加一条 session 事件（带 session_id / title），结束时把助手回复落库。
"""
from __future__ import annotations

import json
import logging

from fastapi import APIRouter, Depends, Request
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field
from starlette.concurrency import run_in_threadpool

from ..agents.runtime import AgentRuntime
from ..api import AppError, ok
from ..dependencies import get_deps, get_km_store, get_runtime
from ..km.store import KmStore
from ..security import Scope, require_scope

log = logging.getLogger(__name__)
router = APIRouter(prefix="/chat", tags=["chat"])

SSE_HEADERS = {"Cache-Control": "no-cache", "X-Accel-Buffering": "no", "Connection": "keep-alive"}


class ConfirmBody(BaseModel):
    pending_id: str = Field(min_length=1, max_length=64)
    allow: bool = True


class StreamRequest(BaseModel):
    content: str = Field(min_length=1, max_length=4000)
    session_id: str | None = Field(default=None, max_length=64)
    confirm: ConfirmBody | None = None


class CreateSessionRequest(BaseModel):
    title: str | None = Field(default=None, max_length=255)


def _sse(event: dict) -> str:
    return f"data: {json.dumps(event, ensure_ascii=False)}\n\n"


def _history_rows(messages: list[dict]) -> list[dict]:
    """喂给模型的历史只保留 user / assistant 的纯文本消息。"""
    return [{"role": m["role"], "content": m.get("content") or ""} for m in messages
            if m.get("role") in ("user", "assistant") and m.get("content")]


@router.get("/sessions")
async def list_sessions(request: Request, scope: Scope = Depends(require_scope)):
    store = get_km_store(request)
    if store is None:
        return ok([])
    return ok(await run_in_threadpool(store.list_sessions, scope.org_code, scope.subject))


@router.post("/sessions")
async def create_session(request: Request, body: CreateSessionRequest, scope: Scope = Depends(require_scope)):
    store = get_km_store(request)
    if store is None:
        raise AppError(503, "会话记录尚未配置（数据库未连接），请联系管理员")
    return ok({"id": await run_in_threadpool(store.create_session, scope.org_code, scope.subject, body.title)})


@router.get("/sessions/{session_id}/messages")
async def list_messages(request: Request, session_id: str, scope: Scope = Depends(require_scope)):
    store = get_km_store(request)
    if store is None:
        return ok([])
    session = await _own_session(store, scope, session_id)
    return ok({"session": {"id": session["id"], "title": session["title"]},
               "messages": await run_in_threadpool(store.list_messages, scope.org_code, session_id, 100)})


@router.delete("/sessions/{session_id}")
async def delete_session(request: Request, session_id: str, scope: Scope = Depends(require_scope)):
    store = get_km_store(request)
    if store is None:
        return ok()
    await _own_session(store, scope, session_id)
    await run_in_threadpool(store.delete_session, scope.org_code, session_id)
    return ok()


@router.post("/stream")
async def stream(request: Request, body: StreamRequest, scope: Scope = Depends(require_scope)):
    runtime: AgentRuntime = get_runtime(request)
    deps = get_deps(request)
    store: KmStore | None = get_km_store(request)

    session = await _resolve_session(store, scope, body)
    history: list[dict] = []
    if store is not None and session["id"]:
        history = _history_rows(await run_in_threadpool(store.list_messages, scope.org_code, session["id"], 20))
    if store is not None and session["id"] and body.confirm is None:
        await run_in_threadpool(store.add_message, scope.org_code, session["id"], "user", body.content)

    async def generate():
        yield _sse({"type": "session", "session_id": session["id"], "title": session["title"]})
        parts: list[str] = []
        try:
            async for event in runtime.run(scope, deps, history, body.content,
                                           body.confirm.model_dump() if body.confirm else None):
                if event["type"] == "delta":
                    parts.append(event.get("text") or "")
                yield _sse(event)
                if event["type"] in ("done", "error"):
                    break
        except AppError as exc:
            yield _sse({"type": "error", "message": exc.message})
        except Exception:  # 已经开始输出，只能以事件形式报告
            log.exception("chat stream failed")
            yield _sse({"type": "error", "message": "服务内部错误，请稍后重试"})
        finally:
            if store is not None and session["id"] and any(p.strip() for p in parts):
                try:
                    await run_in_threadpool(store.add_message, scope.org_code, session["id"], "assistant",
                                            "".join(parts))
                except Exception:
                    log.exception("save assistant message failed")

    return StreamingResponse(generate(), media_type="text/event-stream", headers=SSE_HEADERS)


async def _own_session(store: KmStore, scope: Scope, session_id: str) -> dict:
    """会话必须属于本次目标机构，且属于当前登录用户本人。"""
    session = await run_in_threadpool(store.get_session, scope.org_code, session_id)
    if session is None or session["subject"] != scope.subject:
        raise AppError(404, "会话不存在，或不属于当前用户")
    return session


async def _resolve_session(store: KmStore | None, scope: Scope, body: StreamRequest) -> dict:
    if body.session_id:
        if store is None:
            raise AppError(503, "会话记录尚未配置（数据库未连接），请联系管理员")
        session = await _own_session(store, scope, body.session_id)
        return {"id": session["id"], "title": session["title"]}
    # 未指定会话：有数据库就新建一条，没有数据库则本次对话不落库
    if store is None:
        return {"id": None, "title": None}
    title = body.content.strip().replace("\n", " ")[:30]
    return {"id": await run_in_threadpool(store.create_session, scope.org_code, scope.subject, title), "title": title}
