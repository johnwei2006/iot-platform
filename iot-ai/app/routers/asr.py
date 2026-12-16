"""语音识别接口：浏览器录音上传 → 百炼 qwen3-asr（OpenAI 兼容 input_audio）→ 文本。

音频经 base64 Data URI 放进 chat.completions 的多模态消息；模型上限 5 分钟 / 10 MB，
录音场景远小于该上限，仍做 10MB 服务端校验兜底。
"""
from __future__ import annotations

import base64
import logging

from fastapi import APIRouter, Depends, File, Request, UploadFile

from ..api import AppError, ok
from ..security import Scope, require_scope

log = logging.getLogger(__name__)
router = APIRouter(prefix="/asr", tags=["asr"])

MAX_AUDIO_MB = 10

ALLOWED_MIME = {"audio/webm", "audio/ogg", "audio/mpeg", "audio/mp4", "audio/wav", "audio/x-wav"}


def _mime_of(file: UploadFile) -> str:
    """浏览器录音多为 audio/webm；未知的类型按 webm 兜底（服务端会重采样）。"""
    mime = (file.content_type or "").split(";")[0].strip().lower()
    if mime in ALLOWED_MIME:
        return mime
    return "audio/webm"


@router.post("/transcribe")
async def transcribe(
    request: Request,
    file: UploadFile = File(...),
    scope: Scope = Depends(require_scope),
):
    asr = getattr(request.app.state, "asr", None)
    if asr is None:
        raise AppError(503, "语音识别未配置（未设置 AI_LLM_BASE_URL 或 AI_ASR_*），请联系管理员")
    client, model = asr

    data = await file.read()
    if not data:
        raise AppError(400, "录音内容为空")
    if len(data) > MAX_AUDIO_MB * 1024 * 1024:
        raise AppError(413, "录音超过 10MB 上限，请缩短时长")

    data_uri = f"data:{_mime_of(file)};base64,{base64.b64encode(data).decode('ascii')}"
    messages = [{"role": "user", "content": [{"type": "input_audio", "input_audio": {"data": data_uri}}]}]

    text = await _complete(client, model, messages, with_asr_options=True)
    if text is None:
        # 非百炼兼容服务可能拒绝 asr_options 扩展参数；去掉后重试一次
        text = await _complete(client, model, messages, with_asr_options=False)
    if text is None:
        raise AppError(502, "语音识别失败，请稍后重试")
    return ok({"text": text.strip()})


async def _complete(client, model: str, messages: list[dict], with_asr_options: bool) -> str | None:
    try:
        extra = {"asr_options": {"language": "zh", "enable_itn": True}} if with_asr_options else None
        completion = await client.chat.completions.create(
            model=model, messages=messages, **({"extra_body": extra} if extra else {})
        )
        choices = getattr(completion, "choices", None) or []
        content = getattr(choices[0].message, "content", None) if choices else None
        return (content or "").strip() or None
    except Exception:
        if with_asr_options:
            log.warning("asr call with asr_options failed; retrying without it", exc_info=True)
            return None
        log.exception("asr transcribe failed")
        return None
