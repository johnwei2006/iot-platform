"""向量存储：Milvus。

每个分块是一条向量，带 org_code / doc_id / content 三个标量字段；检索时用
org_code 做过滤，保证机构之间互不可见。VectorStore 是抽象接口，memory 实现仅供
本地开发与单元测试使用（AI_MILVUS_URI=memory）。
"""
from __future__ import annotations

from typing import Any, Protocol

from ..api import AppError


class VectorStore(Protocol):
    def upsert(self, org_code: str, doc_id: str, items: list[tuple[str, str, list[float]]]) -> None: ...
    def search(self, org_code: str, vector: list[float], top_k: int) -> list[dict]: ...
    def delete_document(self, doc_id: str) -> None: ...
    def ping(self) -> bool: ...


def build_vector_store(uri: str | None, token: str | None, collection: str, dim: int) -> VectorStore:
    if not uri:
        raise AppError(503, "向量库未配置（AI_MILVUS_URI），知识库功能不可用")
    if uri.strip().lower() == "memory":
        return InMemoryVectorStore(dim)
    return MilvusVectorStore(uri, token, collection, dim)


class MilvusVectorStore:
    def __init__(self, uri: str, token: str | None, collection: str, dim: int) -> None:
        self._uri = uri
        self._token = token
        self._collection = collection
        self._dim = int(dim)
        self._client: Any = None

    # ---------- 对外 ----------

    def upsert(self, org_code: str, doc_id: str, items: list[tuple[str, str, list[float]]]) -> None:
        if not items:
            return
        rows = []
        for chunk_id, content, vector in items:
            _check_dim(vector, self._dim)
            rows.append({"id": chunk_id, "vector": vector, "org_code": org_code,
                         "doc_id": doc_id, "content": content})
        self._milvus().upsert(collection_name=self._collection, data=rows)

    def search(self, org_code: str, vector: list[float], top_k: int) -> list[dict]:
        _check_dim(vector, self._dim)
        results = self._milvus().search(
            collection_name=self._collection, data=[vector], limit=top_k,
            filter=f'org_code == "{org_code}"',
            output_fields=["doc_id", "content", "org_code"],
        )
        hits: list[dict] = []
        for hit in (results[0] if results else []):
            entity = hit.get("entity") or {}
            hits.append({
                "chunk_id": hit.get("id"),
                "doc_id": entity.get("doc_id"),
                "content": entity.get("content"),
                "score": hit.get("distance"),
            })
        return hits

    def delete_document(self, doc_id: str) -> None:
        self._milvus().delete(collection_name=self._collection, filter=f'doc_id == "{doc_id}"')

    def ping(self) -> bool:
        try:
            self._milvus()
            return True
        except Exception:  # 探活失败只汇报状态，不抛出
            return False

    # ---------- 内部 ----------

    def _milvus(self) -> Any:
        if self._client is None:
            self._client = self._connect()
        return self._client

    def _connect(self) -> Any:
        try:
            from pymilvus import DataType, MilvusClient
        except ImportError as exc:  # pragma: no cover
            raise AppError(503, "未安装 pymilvus，知识库功能不可用") from exc
        try:
            client = MilvusClient(uri=self._uri, token=self._token or None)
            if not client.has_collection(self._collection):
                schema = client.create_schema(auto_id=False, enable_dynamic_field=False)
                schema.add_field("id", DataType.VARCHAR, is_primary=True, max_length=64)
                schema.add_field("vector", DataType.FLOAT_VECTOR, dim=self._dim)
                schema.add_field("org_code", DataType.VARCHAR, max_length=32)
                schema.add_field("doc_id", DataType.VARCHAR, max_length=36)
                schema.add_field("content", DataType.VARCHAR, max_length=65535)
                index = client.prepare_index_params()
                index.add_index(field_name="vector", index_type="AUTOINDEX", metric_type="COSINE")
                client.create_collection(self._collection, schema=schema, index_params=index)
            return client
        except AppError:
            raise
        except Exception as exc:
            raise AppError(503, "向量库 Milvus 连接失败，请检查服务状态与 AI_MILVUS_URI 配置") from exc


class InMemoryVectorStore:
    """本地开发 / 单测用的内存实现：与 Milvus 版行为一致（余弦相似度 + 机构过滤）。"""

    def __init__(self, dim: int) -> None:
        self._dim = int(dim)
        self._rows: dict[str, dict] = {}

    def upsert(self, org_code: str, doc_id: str, items: list[tuple[str, str, list[float]]]) -> None:
        for chunk_id, content, vector in items:
            _check_dim(vector, self._dim)
            self._rows[chunk_id] = {"org_code": org_code, "doc_id": doc_id, "content": content, "vector": vector}

    def search(self, org_code: str, vector: list[float], top_k: int) -> list[dict]:
        scored = [(_cosine(vector, row["vector"]), chunk_id, row) for chunk_id, row in self._rows.items()
                  if row["org_code"] == org_code]
        scored.sort(key=lambda item: item[0], reverse=True)
        return [{"chunk_id": chunk_id, "doc_id": row["doc_id"], "content": row["content"], "score": round(score, 6)}
                for score, chunk_id, row in scored[:top_k]]

    def delete_document(self, doc_id: str) -> None:
        for chunk_id in [c for c, r in self._rows.items() if r["doc_id"] == doc_id]:
            self._rows.pop(chunk_id, None)

    def ping(self) -> bool:
        return True


def _check_dim(vector: list[float], dim: int) -> None:
    if len(vector) != dim:
        raise AppError(500, f"向量维度 {len(vector)} 与 Milvus 集合维度 {dim} 不一致，请核对 AI_MILVUS_DIM 与 embedding 模型")


def _cosine(a: list[float], b: list[float]) -> float:
    dot = sum(x * y for x, y in zip(a, b))
    na = sum(x * x for x in a) ** 0.5
    nb = sum(x * x for x in b) ** 0.5
    return dot / (na * nb) if na and nb else 0.0
