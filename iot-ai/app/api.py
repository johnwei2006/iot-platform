"""统一错误与响应包装：与平台其它服务一致，返回 {code, message, data, timestamp}。"""
from __future__ import annotations

import time

_OK_CODES = (0, 200)


class AppError(Exception):
    """带 HTTP 状态码的业务错误，由全局处理器转成统一响应体。"""

    def __init__(self, status: int, message: str) -> None:
        super().__init__(message)
        self.status = status
        self.message = message


def ok(data: object = None) -> dict:
    return {"code": 200, "message": "success", "data": data, "timestamp": _now()}


def fail(status: int, message: str) -> dict:
    return {"code": status, "message": message, "data": None, "timestamp": _now()}


def unwrap(body: object) -> object:
    """解开平台服务的响应包装并返回 data；业务码非成功时抛 AppError。"""
    if not isinstance(body, dict) or "code" not in body:
        return body
    code = body.get("code")
    if code in _OK_CODES:
        return body.get("data")
    message = str(body.get("message") or "请求失败")
    status = code if isinstance(code, int) and 400 <= code < 600 else 502
    raise AppError(status, message)


def _now() -> int:
    return int(time.time() * 1000)
