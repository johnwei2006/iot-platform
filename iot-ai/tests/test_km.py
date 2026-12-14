import io

import pytest
from sqlalchemy import create_engine
from sqlalchemy.pool import StaticPool

from app.api import AppError
from app.km.chunker import split_text
from app.km.loader import extract_text
from app.km.service import KnowledgeService
from app.km.store import KmStore
from app.km.vectors import InMemoryVectorStore
from tests.conftest import make_scope

DIM = 4


class FakeEmbedder:
    """确定性的假 embedding：按关键词给出固定向量，查询与内容命中同一关键词时相似度高。"""

    def __init__(self, fail: bool = False) -> None:
        self.calls: list[list[str]] = []
        self.fail = fail

    async def __call__(self, texts: list[str]) -> list[list[float]]:
        self.calls.append(texts)
        if self.fail:
            raise AppError(502, "embedding 服务不可用")
        vectors = []
        for text in texts:
            vector = [0.0] * DIM
            for index, keyword in enumerate(["番茄", "灌溉", "施肥"]):
                vector[index] = 3.0 if keyword in text else 0.0
            vector[3] = 1.0
            vectors.append(vector)
        return vectors


def _service(embedder=None) -> tuple[KnowledgeService, KmStore]:
    engine = create_engine("sqlite://", poolclass=StaticPool, connect_args={"check_same_thread": False})
    store = KmStore(engine)
    store.ensure_tables()
    return KnowledgeService(store, InMemoryVectorStore(DIM), embedder or FakeEmbedder(), 200, 20), store


# ---------- 分块 ----------

def test_split_text_groups_paragraphs_and_hard_splits_long_ones():
    text = "\n\n".join([f"段落{i}" + "字" * 150 for i in range(6)])
    chunks = split_text(text, max_chars=300, overlap=30)
    assert chunks and all(len(c) <= 300 for c in chunks)
    assert sum(len(c) for c in chunks) >= len(text) - 10  # 内容基本无丢失
    assert split_text("", 300) == [] and split_text("   \n ", 300) == []


def test_split_text_keeps_overlap_on_long_paragraph():
    paragraph = "甲" * 1000
    chunks = split_text(paragraph, max_chars=300, overlap=60)
    assert len(chunks) == 4
    assert chunks[1][:60] == chunks[0][-60:]


# ---------- 文本提取 ----------

def test_extract_text_supports_txt_md_xlsx_and_rejects_others():
    assert extract_text("a.txt", "你好".encode("utf-8-sig")) == "你好"
    assert extract_text("a.md", b"# title") == "# title"
    from openpyxl import Workbook

    buffer = io.BytesIO()
    workbook = Workbook()
    workbook.active.append(["名称", "温度"])
    workbook.active.append(["大棚", 25])
    workbook.save(buffer)
    xlsx_text = extract_text("a.xlsx", buffer.getvalue())
    assert "名称\t温度" in xlsx_text and "大棚\t25" in xlsx_text
    with pytest.raises(ValueError):
        extract_text("a.exe", b"MZ")


# ---------- 向量库隔离 ----------

def test_vector_store_isolates_orgs():
    store = InMemoryVectorStore(2)
    store.upsert("100000", "d1", [("d1_0", "a", [1.0, 0.0])])
    store.upsert("200000", "d2", [("d2_0", "b", [1.0, 0.0])])
    assert [h["doc_id"] for h in store.search("100000", [1.0, 0.0], 5)] == ["d1"]
    assert store.search("300000", [1.0, 0.0], 5) == []
    store.delete_document("d1")
    assert store.search("100000", [1.0, 0.0], 5) == []


# ---------- 知识库流水线 ----------

async def test_upload_search_rebuild_and_delete():
    service, store = _service()
    scope = make_scope()
    # 两个段落各约 150 字，超过单块上限 200 字的一半，应被切成两个块
    text = "番茄适宜温度为 20~25℃。" + "番" * 130 + "\n\n灌溉周期为 3 天。" + "灌" * 130
    doc = await service.upload(scope, "番茄种植手册.txt", text.encode(), None)
    assert doc["status"] == "READY" and doc["chunkCount"] == 2 and doc["title"] == "番茄种植手册"

    hits = await service.search(scope, "番茄温度", 5)
    assert hits and hits[0]["doc_id"] == doc["id"] and hits[0]["doc_title"] == "番茄种植手册"
    assert "番茄适宜温度" in hits[0]["content"]

    rebuilt = await service.rebuild(scope, doc["id"])
    assert rebuilt["status"] == "READY" and rebuilt["chunkCount"] == 2

    await service.delete(scope, doc["id"])
    assert await service.list(scope) == []
    assert await service.search(scope, "番茄", 5) == []


async def test_documents_are_isolated_between_orgs():
    service, _ = _service()
    await service.upload(make_scope(), "a.txt", "番茄内容".encode(), None)
    other = make_scope("200000")
    assert await service.list(other) == []
    assert await service.search(other, "番茄", 5) == []
    with pytest.raises(AppError) as exc:
        await service.delete(other, (await service.list(make_scope()))[0]["id"])
    assert exc.value.status == 404


async def test_upload_marks_failed_when_embedding_fails():
    service, _ = _service(FakeEmbedder(fail=True))
    scope = make_scope()
    with pytest.raises(AppError) as exc:
        await service.upload(scope, "a.txt", "番茄内容".encode(), None)
    assert exc.value.status == 502
    doc = (await service.list(scope))[0]
    assert doc["status"] == "FAILED" and doc["errorMsg"]


async def test_upload_rejects_unreadable_or_empty_files():
    service, _ = _service()
    with pytest.raises(AppError) as exc:
        await service.upload(make_scope(), "a.txt", b"   ", None)
    assert exc.value.status == 400
    with pytest.raises(AppError):
        await service.upload(make_scope(), "a.pdf", b"not a pdf", None)
    assert await service.list(make_scope()) == []
