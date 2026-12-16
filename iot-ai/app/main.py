"""FastAPI 入口：启动时组装各组件并挂到 app.state，路由与依赖从这里取用。

    uv run uvicorn app.main:app --host 127.0.0.1 --port 9010
"""
from __future__ import annotations

import logging
from contextlib import asynccontextmanager

import httpx
from fastapi import FastAPI, Request
from openai import AsyncOpenAI
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from sqlalchemy.exc import SQLAlchemyError
from starlette.concurrency import run_in_threadpool

from .agents.runtime import AgentRuntime
from .agents.tools import Deps, build_registry
from .api import AppError, fail
from .clients import AdminClient, PlatformClient
from .config import get_settings
from .km.service import KnowledgeService
from .km.store import KmStore
from .km.vectors import build_vector_store
from .llm.provider import OpenAICompatProvider
from .routers import asr, chat, health, knowledge
from .security import TokenVerifier

log = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    app.state.settings = settings
    async with httpx.AsyncClient(timeout=settings.http_timeout_seconds) as http:
        app.state.http = http
        app.state.verifier = TokenVerifier(http, settings.auth_base_url, settings.auth_cache_seconds)
        platform = PlatformClient(http, settings.platform_base_url)
        admin = AdminClient(http, settings.admin_base_url)
        app.state.deps = Deps(platform, admin)
        app.state.registry = build_registry(platform, admin)

        llm = None
        if settings.llm_ready:
            # 部分兼容服务不校验密钥；未配置时用占位值，真正的鉴权失败由模型服务返回
            llm = OpenAICompatProvider(settings.llm_api_key or "not-set", settings.llm_base_url,
                                       settings.llm_model, settings.embedding_model or "")
        app.state.llm = llm

        # 语音识别：未显式配置时继承 LLM 的 base_url / key，模型缺省 qwen3-asr-flash
        app.state.asr = None
        if settings.asr_ready:
            asr_base = settings.asr_base_url or settings.llm_base_url
            asr_key = settings.asr_api_key or settings.llm_api_key
            asr_model = settings.asr_model or "qwen3-asr-flash"
            app.state.asr = (
                AsyncOpenAI(api_key=asr_key or "not-set", base_url=asr_base),
                asr_model,
            )

        app.state.km_store = KmStore.connect(settings.mysql_url) if settings.mysql_url else None
        if app.state.km_store is not None:
            try:
                await run_in_threadpool(app.state.km_store.ensure_tables)
            except SQLAlchemyError:
                # 数据库暂时不可用不应拖垮对话功能；知识库接口会在调用时再报错
                log.exception("knowledge tables not ready; will retry on demand")

        app.state.vectors = None
        if settings.milvus_uri:
            app.state.vectors = build_vector_store(settings.milvus_uri, settings.milvus_token,
                                                   settings.milvus_collection, settings.milvus_dim)
        app.state.km = None
        if app.state.km_store is not None and app.state.vectors is not None and llm is not None \
                and settings.embedding_model:
            app.state.km = KnowledgeService(app.state.km_store, app.state.vectors, llm.embed,
                                            settings.km_chunk_chars, settings.km_chunk_overlap)

        km_search = app.state.km.search if app.state.km is not None else None
        app.state.runtime = AgentRuntime(llm, app.state.registry, km_search, settings.km_top_k,
                                         settings.agent_max_steps, settings.control_pending_seconds)
        log.info("iot-ai ready: llm=%s km=%s asr=%s", llm is not None, app.state.km is not None,
                 app.state.asr is not None)
        yield


app = FastAPI(title="iot-ai", version="0.1.0", lifespan=lifespan, docs_url=None, redoc_url=None)
app.include_router(health.router)
app.include_router(knowledge.router)
app.include_router(chat.router)
app.include_router(asr.router)


@app.exception_handler(AppError)
async def _app_error(request: Request, exc: AppError):
    return JSONResponse(fail(exc.status, exc.message), status_code=exc.status)


@app.exception_handler(RequestValidationError)
async def _validation_error(request: Request, exc: RequestValidationError):
    return JSONResponse(fail(400, "请求参数不正确"), status_code=400)


@app.exception_handler(SQLAlchemyError)
async def _db_error(request: Request, exc: SQLAlchemyError):
    log.exception("database error")
    return JSONResponse(fail(502, "数据库暂不可用，请稍后重试"), status_code=502)
