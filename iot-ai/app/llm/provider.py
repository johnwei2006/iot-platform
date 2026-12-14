"""大模型接入：OpenAI 兼容协议（通义千问 / DeepSeek / 其它兼容服务均可）。

ChatModel 是运行时依赖的抽象；OpenAICompatProvider 是基于 openai SDK 的实现，
单元测试使用假实现，不需要真实网络。
"""
from __future__ import annotations

import json
from collections.abc import AsyncIterator
from dataclasses import dataclass, field

from openai import AsyncOpenAI


@dataclass(frozen=True)
class TextDelta:
    text: str


@dataclass(frozen=True)
class ToolCallRequest:
    id: str
    name: str
    arguments: dict


@dataclass(frozen=True)
class LlmReply:
    """一轮模型输出的汇总：在流结束后产出一次。"""

    text: str
    tool_calls: list[ToolCallRequest] = field(default_factory=list)


class ChatModel:
    """运行时需要的模型能力。"""

    async def stream_chat(self, messages: list[dict], tools: list[dict] | None) -> AsyncIterator[TextDelta | LlmReply]:
        raise NotImplementedError
        yield  # pragma: no cover

    async def embed(self, texts: list[str]) -> list[list[float]]:
        raise NotImplementedError


class OpenAICompatProvider(ChatModel):
    def __init__(self, api_key: str, base_url: str, model: str, embedding_model: str,
                 embedding_batch: int = 16) -> None:
        self._client = AsyncOpenAI(api_key=api_key, base_url=base_url)
        self._model = model
        self._embedding_model = embedding_model
        self._embedding_batch = embedding_batch

    async def stream_chat(self, messages: list[dict], tools: list[dict] | None) -> AsyncIterator[TextDelta | LlmReply]:
        stream = await self._client.chat.completions.create(
            model=self._model, messages=messages, tools=tools, stream=True,
        )
        text_parts: list[str] = []
        # 工具调用按 index 分片到达，这里逐片拼接
        slots: dict[int, dict] = {}
        async for chunk in stream:
            choices = getattr(chunk, "choices", None) or []
            if not choices:
                continue
            delta = choices[0].delta
            content = getattr(delta, "content", None)
            if content:
                text_parts.append(content)
                yield TextDelta(content)
            for piece in getattr(delta, "tool_calls", None) or []:
                slot = slots.setdefault(piece.index, {"id": "", "name": "", "arguments": ""})
                if piece.id:
                    slot["id"] = piece.id
                function = getattr(piece, "function", None)
                if function is None:
                    continue
                slot["name"] += function.name or ""
                slot["arguments"] += function.arguments or ""

        tool_calls = []
        for index in sorted(slots):
            slot = slots[index]
            tool_calls.append(ToolCallRequest(
                id=slot["id"] or f"call_{index}",
                name=slot["name"],
                arguments=_parse_arguments(slot["arguments"]),
            ))
        yield LlmReply(text="".join(text_parts), tool_calls=tool_calls)

    async def embed(self, texts: list[str]) -> list[list[float]]:
        vectors: list[list[float]] = []
        for start in range(0, len(texts), self._embedding_batch):
            batch = texts[start:start + self._embedding_batch]
            response = await self._client.embeddings.create(model=self._embedding_model, input=batch)
            vectors.extend(item.embedding for item in response.data)
        return vectors


def _parse_arguments(raw: str) -> dict:
    if not raw:
        return {}
    try:
        parsed = json.loads(raw)
    except ValueError:
        return {"_raw": raw}
    return parsed if isinstance(parsed, dict) else {"_raw": raw}
