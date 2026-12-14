"""知识库管理接口：/km/documents（列表 / 上传 / 删除 / 重建索引）与 /km/search（检索）。"""
from __future__ import annotations

from fastapi import APIRouter, Depends, File, Form, Request, UploadFile
from pydantic import BaseModel, Field

from ..api import AppError, ok
from ..config import get_settings
from ..dependencies import get_km
from ..km import loader
from ..security import Scope, require_scope

router = APIRouter(prefix="/km", tags=["knowledge"])


class SearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=2000)
    top_k: int = Field(default=5, ge=1, le=20)


@router.get("/documents")
async def list_documents(request: Request, scope: Scope = Depends(require_scope)):
    return ok(await get_km(request).list(scope))


@router.post("/documents")
async def upload_document(
    request: Request,
    scope: Scope = Depends(require_scope),
    file: UploadFile = File(...),
    title: str | None = Form(default=None),
):
    settings = get_settings()
    file_name = file.filename or ""
    if not loader.supported(file_name):
        raise AppError(400, f"不支持的文件类型，仅支持 {' / '.join(loader.SUPPORTED_EXTENSIONS)}")
    limit = settings.upload_max_mb * 1024 * 1024
    data = await file.read(limit + 1)
    if len(data) > limit:
        raise AppError(413, f"文件超过大小限制（{settings.upload_max_mb}MB）")
    if not data:
        raise AppError(400, "文件为空")
    return ok(await get_km(request).upload(scope, file_name, data, title))


@router.delete("/documents/{doc_id}")
async def delete_document(request: Request, doc_id: str, scope: Scope = Depends(require_scope)):
    await get_km(request).delete(scope, doc_id)
    return ok()


@router.post("/documents/{doc_id}/rebuild")
async def rebuild_document(request: Request, doc_id: str, scope: Scope = Depends(require_scope)):
    return ok(await get_km(request).rebuild(scope, doc_id))


@router.post("/search")
async def search_documents(request: Request, body: SearchRequest, scope: Scope = Depends(require_scope)):
    return ok(await get_km(request).search(scope, body.query, body.top_k))
