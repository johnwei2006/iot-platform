"""元数据存储（MySQL）：知识库文档 / 分块，以及对话会话 / 消息。

表结构由 sql/migrations/2026-12-15-iot-ai.sql 创建；这里启动时幂等补建，便于本地开发。
所有查询都带 org_code 条件，机构之间互不可见。
"""
from __future__ import annotations

import datetime as dt
import uuid
from typing import Any

from sqlalchemy import Column, DateTime, Integer, MetaData, SmallInteger, String, Table, Text, create_engine, select
from sqlalchemy import types as sqltypes
from sqlalchemy.dialects.mysql import LONGTEXT
from sqlalchemy.engine import Engine


class LongText(sqltypes.Text):
    """MySQL 用 LONGTEXT（存整篇文档全文）；单测用的 SQLite 等其它方言回退为普通 TEXT。"""

    def load_dialect_impl(self, dialect):
        return dialect.type_descriptor(LONGTEXT() if dialect.name == "mysql" else sqltypes.Text())


metadata = MetaData()

km_document = Table(
    "ai_km_document", metadata,
    Column("id", String(36), primary_key=True),
    Column("org_code", String(32), nullable=False),
    Column("title", String(255), nullable=False),
    Column("file_name", String(255)),
    Column("file_size", Integer),
    Column("mime_type", String(128)),
    Column("content_text", LongText()),
    Column("status", String(16), nullable=False, default="PENDING"),
    Column("chunk_count", Integer, default=0),
    Column("error_msg", String(512)),
    Column("create_by", String(64)),
    Column("create_time", DateTime),
    Column("update_time", DateTime),
    Column("is_deleted", SmallInteger, default=0),
)

km_chunk = Table(
    "ai_km_chunk", metadata,
    Column("id", String(36), primary_key=True),
    Column("org_code", String(32), nullable=False),
    Column("document_id", String(36), nullable=False),
    Column("seq", Integer),
    Column("content", LongText()),
    Column("char_count", Integer),
    Column("create_time", DateTime),
)

chat_session = Table(
    "ai_chat_session", metadata,
    Column("id", String(36), primary_key=True),
    Column("org_code", String(32), nullable=False),
    Column("subject", String(64), nullable=False),
    Column("title", String(255)),
    Column("create_time", DateTime),
    Column("update_time", DateTime),
    Column("is_deleted", SmallInteger, default=0),
)

chat_message = Table(
    "ai_chat_message", metadata,
    Column("id", String(36), primary_key=True),
    Column("org_code", String(32), nullable=False),
    Column("session_id", String(36), nullable=False),
    Column("role", String(16), nullable=False),
    Column("content", LongText()),
    Column("tool_name", String(64)),
    Column("create_time", DateTime),
)

DOC_PUBLIC = ("id", "orgCode", "title", "fileName", "fileSize", "mimeType", "status", "chunkCount",
              "errorMsg", "createBy", "createTime", "updateTime")


def _now() -> dt.datetime:
    return dt.datetime.now().replace(microsecond=0)


def _doc_row(row: Any) -> dict:
    return {
        "id": row.id, "orgCode": row.org_code, "title": row.title, "fileName": row.file_name,
        "fileSize": row.file_size, "mimeType": row.mime_type, "status": row.status,
        "chunkCount": row.chunk_count, "errorMsg": row.error_msg, "createBy": row.create_by,
        "createTime": row.create_time.isoformat(timespec="seconds") if row.create_time else None,
        "updateTime": row.update_time.isoformat(timespec="seconds") if row.update_time else None,
    }


class KmStore:
    def __init__(self, engine: Engine) -> None:
        self.engine = engine

    @classmethod
    def connect(cls, url: str) -> "KmStore":
        return cls(create_engine(url, pool_pre_ping=True, pool_recycle=1800, future=True))

    def ensure_tables(self) -> None:
        metadata.create_all(self.engine)

    # ---------- 知识库文档 ----------

    def create_document(self, org_code: str, title: str, file_name: str | None, file_size: int | None,
                        mime_type: str | None, content_text: str, create_by: str | None) -> dict:
        doc_id = uuid.uuid4().hex
        now = _now()
        with self.engine.begin() as conn:
            conn.execute(km_document.insert().values(
                id=doc_id, org_code=org_code, title=title, file_name=file_name, file_size=file_size,
                mime_type=mime_type, content_text=content_text, status="PENDING", chunk_count=0,
                create_by=create_by, create_time=now, update_time=now, is_deleted=0,
            ))
        return self.get_document(org_code, doc_id) or {}

    def get_document(self, org_code: str, doc_id: str) -> dict | None:
        stmt = select(km_document).where(km_document.c.id == doc_id, km_document.c.org_code == org_code,
                                         km_document.c.is_deleted == 0)
        with self.engine.connect() as conn:
            row = conn.execute(stmt).first()
        return None if row is None else {**_doc_row(row), "contentText": row.content_text}

    def list_documents(self, org_code: str) -> list[dict]:
        stmt = (select(km_document).where(km_document.c.org_code == org_code, km_document.c.is_deleted == 0)
                .order_by(km_document.c.create_time.desc()))
        with self.engine.connect() as conn:
            rows = conn.execute(stmt).all()
        return [_doc_row(row) for row in rows]

    def document_titles(self, org_code: str, doc_ids: list[str]) -> dict[str, str]:
        """按 ID 批量取文档标题（仅限本机构且未删除的文档）。"""
        ids = sorted({d for d in doc_ids if d})
        if not ids:
            return {}
        stmt = select(km_document.c.id, km_document.c.title).where(
            km_document.c.id.in_(ids), km_document.c.org_code == org_code, km_document.c.is_deleted == 0)
        with self.engine.connect() as conn:
            rows = conn.execute(stmt).all()
        return {row.id: row.title for row in rows}

    def update_document(self, org_code: str, doc_id: str, **fields: Any) -> None:
        fields.setdefault("update_time", _now())
        with self.engine.begin() as conn:
            conn.execute(km_document.update().where(km_document.c.id == doc_id,
                                                    km_document.c.org_code == org_code).values(**fields))

    def delete_document(self, org_code: str, doc_id: str) -> None:
        with self.engine.begin() as conn:
            conn.execute(km_document.update().where(km_document.c.id == doc_id, km_document.c.org_code == org_code)
                         .values(is_deleted=1, update_time=_now()))
            conn.execute(km_chunk.delete().where(km_chunk.c.document_id == doc_id, km_chunk.c.org_code == org_code))

    def replace_chunks(self, org_code: str, doc_id: str, contents: list[str]) -> list[str]:
        now = _now()
        chunk_ids = [uuid.uuid4().hex for _ in contents]
        with self.engine.begin() as conn:
            conn.execute(km_chunk.delete().where(km_chunk.c.document_id == doc_id, km_chunk.c.org_code == org_code))
            if contents:
                conn.execute(km_chunk.insert(), [
                    {"id": chunk_id, "org_code": org_code, "document_id": doc_id, "seq": seq,
                     "content": content, "char_count": len(content), "create_time": now}
                    for seq, (chunk_id, content) in enumerate(zip(chunk_ids, contents))
                ])
        return chunk_ids

    # ---------- 对话会话 ----------

    def list_sessions(self, org_code: str, subject: str) -> list[dict]:
        stmt = (select(chat_session).where(chat_session.c.org_code == org_code, chat_session.c.subject == subject,
                                           chat_session.c.is_deleted == 0)
                .order_by(chat_session.c.update_time.desc()))
        with self.engine.connect() as conn:
            rows = conn.execute(stmt).all()
        return [{
            "id": row.id, "title": row.title,
            "createTime": row.create_time.isoformat(timespec="seconds") if row.create_time else None,
            "updateTime": row.update_time.isoformat(timespec="seconds") if row.update_time else None,
        } for row in rows]

    def create_session(self, org_code: str, subject: str, title: str | None) -> str:
        session_id = uuid.uuid4().hex
        now = _now()
        with self.engine.begin() as conn:
            conn.execute(chat_session.insert().values(
                id=session_id, org_code=org_code, subject=subject,
                title=(title or "新对话")[:255], create_time=now, update_time=now, is_deleted=0))
        return session_id

    def get_session(self, org_code: str, session_id: str) -> dict | None:
        stmt = select(chat_session).where(chat_session.c.id == session_id, chat_session.c.org_code == org_code,
                                          chat_session.c.is_deleted == 0)
        with self.engine.connect() as conn:
            row = conn.execute(stmt).first()
        return None if row is None else {"id": row.id, "title": row.title, "subject": row.subject}

    def delete_session(self, org_code: str, session_id: str) -> None:
        with self.engine.begin() as conn:
            conn.execute(chat_session.update().where(chat_session.c.id == session_id,
                                                     chat_session.c.org_code == org_code)
                         .values(is_deleted=1, update_time=_now()))

    def list_messages(self, org_code: str, session_id: str, limit: int = 50) -> list[dict]:
        """返回最近的 limit 条消息，按时间正序。"""
        stmt = (select(chat_message).where(chat_message.c.session_id == session_id,
                                           chat_message.c.org_code == org_code)
                .order_by(chat_message.c.create_time.desc(), chat_message.c.id.desc()).limit(limit))
        with self.engine.connect() as conn:
            rows = conn.execute(stmt).all()
        rows = list(reversed(rows))
        return [{"id": row.id, "role": row.role, "content": row.content,
                 "createTime": row.create_time.isoformat(timespec="seconds") if row.create_time else None}
                for row in rows]

    def add_message(self, org_code: str, session_id: str, role: str, content: str,
                    tool_name: str | None = None) -> None:
        with self.engine.begin() as conn:
            conn.execute(chat_message.insert().values(
                id=uuid.uuid4().hex, org_code=org_code, session_id=session_id, role=role,
                content=content, tool_name=tool_name, create_time=dt.datetime.now()))
            conn.execute(chat_session.update().where(chat_session.c.id == session_id,
                                                     chat_session.c.org_code == org_code)
                         .values(update_time=_now()))
