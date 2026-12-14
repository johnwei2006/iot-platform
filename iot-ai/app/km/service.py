"""知识库服务：解析 → 分块 → 向量化 → 写入 Milvus 与 MySQL；以及按机构检索。

MySQL 与 Milvus 的 SDK 都是同步的，这里统一用 run_in_threadpool 包装，避免阻塞事件循环。
文档状态：PENDING（已登记）→ READY（已建索引）/ FAILED（失败，errorMsg 说明原因）。
"""
from __future__ import annotations

import logging
from collections.abc import Awaitable, Callable

from starlette.concurrency import run_in_threadpool

from ..api import AppError
from ..security import Scope
from .chunker import split_text
from .loader import extract_text
from .store import KmStore
from .vectors import VectorStore

log = logging.getLogger(__name__)

Embedder = Callable[[list[str]], Awaitable[list[list[float]]]]


class KnowledgeService:
    def __init__(self, store: KmStore, vectors: VectorStore, embedder: Embedder,
                 max_chars: int = 800, overlap: int = 120) -> None:
        self._store = store
        self._vectors = vectors
        self._embedder = embedder
        self._max_chars = max_chars
        self._overlap = overlap

    # ---------- 对外 ----------

    async def list(self, scope: Scope) -> list[dict]:
        return await run_in_threadpool(self._store.list_documents, scope.org_code)

    async def upload(self, scope: Scope, file_name: str, data: bytes, title: str | None) -> dict:
        try:
            text = await run_in_threadpool(extract_text, file_name, data)
        except ValueError as exc:
            raise AppError(400, str(exc)) from exc
        except Exception as exc:
            log.warning("extract text failed: %s", file_name)
            raise AppError(400, "无法解析该文件，请确认文件未损坏后重试") from exc
        text = text.strip()
        if not text:
            raise AppError(400, "文件中没有可提取的文本内容")

        name = file_name.rsplit("/", 1)[-1].rsplit("\\", 1)[-1]
        doc = await run_in_threadpool(
            self._store.create_document, scope.org_code, (title or "").strip() or _stem(name),
            name[:255], len(data), None, text, scope.subject,
        )
        try:
            chunk_count = await self._index(scope.org_code, doc["id"], text)
        except AppError as exc:
            await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                    status="FAILED", error_msg=exc.message[:512])
            raise
        except Exception as exc:
            log.exception("index document failed: %s", doc["id"])
            await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                    status="FAILED", error_msg="建立索引失败，请稍后重建"[:512])
            raise AppError(502, "建立索引失败，请稍后重建") from exc
        await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                status="READY", chunk_count=chunk_count, error_msg=None)
        return await run_in_threadpool(self._store.get_document, scope.org_code, doc["id"]) or doc

    async def delete(self, scope: Scope, doc_id: str) -> None:
        doc = await self._get(scope, doc_id)
        await run_in_threadpool(self._vectors.delete_document, doc["id"])
        await run_in_threadpool(self._store.delete_document, scope.org_code, doc["id"])

    async def rebuild(self, scope: Scope, doc_id: str) -> dict:
        doc = await self._get(scope, doc_id)
        text = (doc.get("contentText") or "").strip()
        if not text:
            raise AppError(409, "该文档没有可用的文本内容，无法重建索引，请删除后重新上传")
        await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                status="PENDING", error_msg=None)
        try:
            chunk_count = await self._index(scope.org_code, doc["id"], text)
        except Exception as exc:
            message = exc.message if isinstance(exc, AppError) else "建立索引失败，请稍后重试"
            await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                    status="FAILED", error_msg=message[:512])
            raise AppError(502, message) from exc
        await run_in_threadpool(self._store.update_document, scope.org_code, doc["id"],
                                status="READY", chunk_count=chunk_count, error_msg=None)
        return await run_in_threadpool(self._store.get_document, scope.org_code, doc["id"]) or doc

    async def search(self, scope: Scope, query: str, top_k: int) -> list[dict]:
        query = (query or "").strip()
        if not query:
            return []
        vector = (await self._embedder([query]))[0]
        hits = await run_in_threadpool(self._vectors.search, scope.org_code, vector, max(1, int(top_k)))
        titles = await run_in_threadpool(self._store.document_titles, scope.org_code,
                                         [h["doc_id"] for h in hits])
        # 标题为空说明文档已被删除或不属于本机构，直接丢弃
        return [{**h, "doc_title": titles[h["doc_id"]]} for h in hits if titles.get(h["doc_id"])]

    # ---------- 内部 ----------

    async def _index(self, org_code: str, doc_id: str, text: str) -> int:
        chunks = split_text(text, self._max_chars, self._overlap)
        vectors = await self._embedder(chunks) if chunks else []
        if len(vectors) != len(chunks):
            raise AppError(502, "向量化返回数量与分块数量不一致，请检查 embedding 服务")
        # Milvus 主键全局唯一：文档 ID + 分块序号
        await run_in_threadpool(self._vectors.upsert, org_code, doc_id,
                                [(f"{doc_id}_{i}", chunk, vector)
                                 for i, (chunk, vector) in enumerate(zip(chunks, vectors))])
        await run_in_threadpool(self._store.replace_chunks, org_code, doc_id, chunks)
        return len(chunks)

    async def _get(self, scope: Scope, doc_id: str) -> dict:
        doc = await run_in_threadpool(self._store.get_document, scope.org_code, doc_id)
        if doc is None:
            raise AppError(404, "文档不存在，或不属于当前机构")
        return doc


def _stem(file_name: str) -> str:
    return file_name.rsplit(".", 1)[0] if "." in file_name else file_name
