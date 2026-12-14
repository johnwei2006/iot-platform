"""健康检查（无需登录）：只汇报各组件是否就绪，不暴露任何配置细节。"""
from __future__ import annotations

from fastapi import APIRouter, Request
from starlette.concurrency import run_in_threadpool

from ..api import ok

router = APIRouter(tags=["health"])


@router.get("/health")
async def health(request: Request) -> dict:
    state = request.app.state
    vectors = getattr(state, "vectors", None)
    milvus = await run_in_threadpool(vectors.ping) if vectors is not None else None
    return ok({
        "status": "UP",
        "llm": bool(getattr(state, "llm", None)),
        "km": bool(getattr(state, "km", None)),
        "db": bool(getattr(state, "km_store", None)),
        "milvus": milvus,
    })
