"""文档文本提取：pdf / docx / xlsx / txt / md。"""
from __future__ import annotations

import io

SUPPORTED_EXTENSIONS = (".pdf", ".docx", ".xlsx", ".txt", ".md")


def supported(file_name: str) -> bool:
    return extension_of(file_name) in SUPPORTED_EXTENSIONS


def extension_of(file_name: str) -> str:
    name = (file_name or "").lower()
    return name[name.rfind("."):] if "." in name else ""


def extract_text(file_name: str, data: bytes) -> str:
    """按扩展名提取纯文本；不支持的类型抛 ValueError。"""
    ext = extension_of(file_name)
    if ext not in SUPPORTED_EXTENSIONS:
        raise ValueError(f"不支持的文件类型：{ext or '未知'}，仅支持 " + " / ".join(SUPPORTED_EXTENSIONS))
    if ext == ".pdf":
        return _pdf(data)
    if ext == ".docx":
        return _docx(data)
    if ext == ".xlsx":
        return _xlsx(data)
    return data.decode("utf-8-sig", errors="replace")


def _pdf(data: bytes) -> str:
    from pypdf import PdfReader

    reader = PdfReader(io.BytesIO(data))
    return "\n\n".join((page.extract_text() or "") for page in reader.pages)


def _docx(data: bytes) -> str:
    import docx

    document = docx.Document(io.BytesIO(data))
    return "\n".join(p.text for p in document.paragraphs if p.text)


def _xlsx(data: bytes) -> str:
    from openpyxl import load_workbook

    workbook = load_workbook(io.BytesIO(data), read_only=True, data_only=True)
    lines: list[str] = []
    for sheet in workbook.worksheets:
        lines.append(f"# {sheet.title}")
        for row in sheet.iter_rows(values_only=True):
            cells = [str(c) for c in row if c is not None]
            if cells:
                lines.append("\t".join(cells))
    return "\n".join(lines)
