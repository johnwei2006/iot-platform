"""智能体运行时：知识库检索 → 工具调用循环 → 流式输出。

每轮对话产出一系列事件（dict，含 type 字段），由路由层转成 SSE：
  status          阶段提示（如正在检索知识库）
  km_sources      命中的知识库来源
  delta           模型输出的文本增量
  tool_call       开始执行某个工具
  tool_result     工具执行结果摘要
  control_request 需要用户确认的控制请求（此时尚未下发）
  done            本轮结束
  error           出错

设备控制这类 requires_confirmation 的工具在本轮不会执行，只登记为待确认请求；
用户确认后，下一轮请求携带 confirm 信息，才会真正执行。
"""
from __future__ import annotations

import json
import logging
import time
import uuid
from collections.abc import AsyncIterator, Awaitable, Callable
from dataclasses import dataclass, field
from typing import Any

from ..api import AppError
from ..security import Scope
from ..llm.provider import ChatModel, LlmReply, TextDelta
from .tools.registry import Deps, ToolError, ToolRegistry

log = logging.getLogger(__name__)

KmSearch = Callable[[Scope, str, int], Awaitable[list[dict]]]

SYSTEM_PROMPT = """你是「物联网管理平台」的 AI 助手，正在为机构编码为 {org} 的机构服务。
你可以调用工具查询该机构的传感器实时数据与历史趋势、设备状态，控制该机构的设备，查询机构、用户角色与区域信息，并参考企业知识库回答问题。

请遵守：
1. 数据只能来自工具返回结果或知识库内容，不要编造数值；查不到就如实说明原因。
2. 回答使用中文，简洁清晰；数值请带上单位，时间请说明范围。
3. 控制设备属于有风险的操作：系统会先请用户确认，未经确认不会执行。发出控制请求后，请明确告诉用户你准备对哪台设备做什么，并等待其确认。
4. 如果用户的问题与平台数据无关且知识库中没有相关内容，请直接说明你无法回答。"""

KM_PROMPT = """以下是企业知识库中与本问题相关的内容，仅供回答时参考，并注意内容可能不完整：
{context}"""


def _event(kind: str, **data: Any) -> dict:
    return {"type": kind, **data}


@dataclass
class _Pending:
    expires_at: float
    org_code: str
    subject: str
    call: dict
    user_text: str


@dataclass
class _Reply:
    """一次模型流式输出的汇总结果。"""

    text: str = ""
    tool_calls: list = field(default_factory=list)


@dataclass
class _ConfirmContext:
    messages: list[dict]
    call: dict


def _tool_call_payload(call: dict) -> dict:
    return {"id": call["id"], "type": "function",
            "function": {"name": call["name"], "arguments": json.dumps(call["arguments"], ensure_ascii=False)}}


def _history_messages(history: list[dict]) -> list[dict]:
    return [{"role": m.get("role"), "content": m.get("content") or ""} for m in history]


def _system_messages(scope: Scope, history: list[dict], user_text: str) -> list[dict]:
    messages: list[dict] = [{"role": "system", "content": SYSTEM_PROMPT.format(org=scope.org_code)}]
    messages.extend(_history_messages(history))
    messages.append({"role": "user", "content": user_text})
    return messages


class AgentRuntime:
    def __init__(self, llm: ChatModel | None, tools: ToolRegistry, km_search: KmSearch | None = None,
                 top_k: int = 5, max_steps: int = 6, pending_ttl_seconds: int = 600) -> None:
        self._llm = llm
        self._tools = tools
        self._km_search = km_search
        self._top_k = top_k
        self._max_steps = max(1, max_steps)
        self._pending_ttl = pending_ttl_seconds
        self._pending: dict[str, _Pending] = {}

    @property
    def configured(self) -> bool:
        return self._llm is not None

    async def run(self, scope: Scope, deps: Deps, history: list[dict], user_text: str,
                  confirm: dict | None = None) -> AsyncIterator[dict]:
        """执行一轮对话。history 为本会话此前的用户/助手消息（仅 role 与 content）。"""
        if self._llm is None:
            yield _event("error", message="大模型尚未配置，请联系管理员设置 AI_LLM_BASE_URL、AI_LLM_MODEL 与 AI_LLM_API_KEY")
            return

        self._purge_expired()
        if confirm:
            context = self._take_confirm(scope, history, confirm)
            if context is None:
                yield _event("error", message="该控制请求已失效或不允许确认，请重新发起")
                return
            async for event in self._execute_confirm(scope, deps, context, confirm):
                yield event
            messages = context.messages
        else:
            messages = _system_messages(scope, history, user_text)
            async for event in self._attach_knowledge(scope, user_text, messages):
                yield event

        yield _event("status", stage="thinking")
        for _ in range(self._max_steps):
            reply = _Reply()
            async for event in self._stream_model(messages, with_tools=True, out=reply):
                yield event
            if not reply.tool_calls:
                break

            calls = [{"id": c.id, "name": c.name, "arguments": c.arguments} for c in reply.tool_calls]
            messages.append({"role": "assistant", "content": reply.text,
                             "tool_calls": [_tool_call_payload(c) for c in calls]})

            awaiting_confirm = False
            for call in calls:
                spec = self._tools.get(call["name"])
                if spec is None:
                    result = {"ok": False, "error": f"未知工具：{call['name']}"}
                elif spec.requires_confirmation:
                    pending_id = uuid.uuid4().hex
                    self._pending[pending_id] = _Pending(
                        expires_at=time.monotonic() + self._pending_ttl,
                        org_code=scope.org_code, subject=scope.subject, call=call, user_text=user_text,
                    )
                    yield _event("control_request", pending_id=pending_id, tool=call["name"],
                                 arguments=call["arguments"])
                    result = {"ok": None, "status": "pending_confirmation",
                              "message": "已向用户发出控制确认请求，在用户确认之前不会执行。"}
                    awaiting_confirm = True
                else:
                    yield _event("tool_call", id=call["id"], name=call["name"], arguments=call["arguments"])
                    result = await self._safe_execute(call["name"], scope, deps, call["arguments"])
                    yield _event("tool_result", id=call["id"], name=call["name"], ok=result.get("ok"))
                messages.append({"role": "tool", "tool_call_id": call["id"],
                                 "content": json.dumps(result, ensure_ascii=False)})

            if awaiting_confirm:
                # 已发出确认请求：让模型在不能再调用工具的前提下向用户说明，并结束本轮
                async for event in self._stream_model(messages, with_tools=False, out=_Reply()):
                    yield event
                break

        yield _event("done")

    # ---------- 内部 ----------

    async def _stream_model(self, messages: list[dict], with_tools: bool, out: _Reply) -> AsyncIterator[dict]:
        try:
            tools = self._tools.openai_tools() if with_tools else None
            async for piece in self._llm.stream_chat(messages, tools):  # type: ignore[union-attr]
                if isinstance(piece, TextDelta):
                    out.text += piece.text
                    yield _event("delta", text=piece.text)
                elif isinstance(piece, LlmReply):
                    out.tool_calls = piece.tool_calls
        except Exception as exc:  # 模型服务异常转成统一错误，不中断整个服务
            log.exception("llm stream failed")
            raise AppError(502, "大模型服务调用失败，请稍后重试") from exc

    async def _safe_execute(self, name: str, scope: Scope, deps: Deps, arguments: dict) -> dict:
        try:
            return {"ok": True, "data": await self._tools.execute(name, scope, deps, arguments)}
        except ToolError as exc:
            return {"ok": False, "error": str(exc)}
        except AppError as exc:
            return {"ok": False, "error": exc.message}

    async def _attach_knowledge(self, scope: Scope, user_text: str, messages: list[dict]) -> AsyncIterator[dict]:
        if self._km_search is None:
            return
        yield _event("status", stage="km_search")
        try:
            hits = await self._km_search(scope, user_text, self._top_k)
        except AppError as exc:
            yield _event("status", stage="km_failed", message=exc.message)
            return
        if not hits:
            return
        context = "\n\n".join(
            f"[{i + 1}]（来源：{hit.get('doc_title')}）{hit.get('content')}" for i, hit in enumerate(hits))
        messages.insert(1, {"role": "system", "content": KM_PROMPT.format(context=context)})
        yield _event("km_sources", sources=[{"doc_id": h.get("doc_id"), "title": h.get("doc_title"),
                                             "score": h.get("score")} for h in hits])

    def _take_confirm(self, scope: Scope, history: list[dict], confirm: dict) -> _ConfirmContext | None:
        """取出并校验待确认请求；有效则返回"原始提问 + 模型的控制请求"消息序列。"""
        key = str(confirm.get("pending_id") or "")
        pending = self._pending.get(key)
        if pending is None:
            return None
        if pending.expires_at < time.monotonic():
            self._pending.pop(key, None)
            return None
        # 先校验归属再移除：他人或其它机构的请求不能借确认把它作废
        if pending.org_code != scope.org_code or pending.subject != scope.subject:
            return None
        self._pending.pop(key, None)
        messages = _system_messages(scope, history, pending.user_text)
        messages.append({"role": "assistant", "content": "", "tool_calls": [_tool_call_payload(pending.call)]})
        return _ConfirmContext(messages=messages, call=pending.call)

    async def _execute_confirm(self, scope: Scope, deps: Deps, context: _ConfirmContext,
                               confirm: dict) -> AsyncIterator[dict]:
        """按用户答复执行或拒绝控制请求，并把结果作为工具消息补进对话。"""
        call = context.call
        if confirm.get("allow"):
            yield _event("tool_call", id=call["id"], name=call["name"], arguments=call["arguments"])
            result = await self._safe_execute(call["name"], scope, deps, call["arguments"])
            yield _event("tool_result", id=call["id"], name=call["name"], ok=result.get("ok"))
        else:
            result = {"ok": False, "status": "rejected", "message": "用户拒绝了本次操作，未执行。"}
            yield _event("status", stage="control_rejected")
        context.messages.append({"role": "tool", "tool_call_id": call["id"],
                                 "content": json.dumps(result, ensure_ascii=False)})

    def _purge_expired(self) -> None:
        now = time.monotonic()
        for key in [k for k, p in self._pending.items() if p.expires_at < now]:
            self._pending.pop(key, None)
