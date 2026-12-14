"""路由共用的依赖取值：从 app.state 取出启动时组装好的组件。"""
from __future__ import annotations

from fastapi import Request

from .agents.runtime import AgentRuntime
from .api import AppError
from .km.service import KnowledgeService
from .km.store import KmStore


def get_km(request: Request) -> KnowledgeService:
    km: KnowledgeService | None = getattr(request.app.state, "km", None)
    if km is None:
        raise AppError(503, "知识库尚未配置（需设置大模型、embedding 模型、Milvus 与数据库），请联系管理员")
    return km


def get_km_store(request: Request) -> KmStore | None:
    return getattr(request.app.state, "km_store", None)


def get_runtime(request: Request) -> AgentRuntime:
    return request.app.state.runtime


def get_deps(request: Request):
    return request.app.state.deps
