"""文本分块：优先按段落切，超长段落再按字符硬切，相邻块保留重叠以保持语义连续。"""
from __future__ import annotations

import re

_PARAGRAPH = re.compile(r"\n\s*\n")


def split_text(text: str, max_chars: int = 800, overlap: int = 120) -> list[str]:
    text = (text or "").replace("\r\n", "\n").strip()
    if not text:
        return []
    max_chars = max(100, int(max_chars))
    overlap = max(0, min(int(overlap), max_chars // 2))

    chunks: list[str] = []
    buffer = ""
    for paragraph in _PARAGRAPH.split(text):
        paragraph = paragraph.strip()
        if not paragraph:
            continue
        if len(paragraph) > max_chars:
            chunks.extend(_flush(buffer))
            buffer = ""
            chunks.extend(_hard_split(paragraph, max_chars, overlap))
            continue
        if len(buffer) + len(paragraph) + 1 > max_chars:
            chunks.extend(_flush(buffer))
            buffer = _tail(buffer, overlap) + paragraph if overlap else paragraph
        else:
            buffer = f"{buffer}\n{paragraph}" if buffer else paragraph
    chunks.extend(_flush(buffer))
    return chunks


def _flush(buffer: str) -> list[str]:
    return [buffer.strip()] if buffer.strip() else []


def _tail(text: str, overlap: int) -> str:
    return text[-overlap:].lstrip() + "\n" if overlap and text else ""


def _hard_split(paragraph: str, max_chars: int, overlap: int) -> list[str]:
    pieces: list[str] = []
    step = max_chars - overlap
    start = 0
    while start < len(paragraph):
        pieces.append(paragraph[start:start + max_chars].strip())
        if start + max_chars >= len(paragraph):
            break
        start += step
    return [p for p in pieces if p]
