"""令牌校验与机构上下文。

iot-ai 不保存任何账号密码：浏览器带来的用户令牌先交给 auth-service 校验
（POST /api/auth/verify），之后调用平台接口时原样透传。机构范围完全继承该用户：
- 非超管：强制使用本人机构，忽略调用方传入的机构编码；
- 超管：令牌里没有机构，必须显式指定目标机构（orgCode）。
"""
from __future__ import annotations

import hashlib
import re
import time
from dataclasses import dataclass
from typing import Any

import httpx
from fastapi import Header, Query, Request

from .api import AppError, unwrap

SUPER_ADMIN = "SUPER_ADMIN"
# 机构编码规则 6-2-2：一级 6 位，每级 2 位，最多 3 级（与 admin-service OrgCode 一致）
ORG_CODE_RE = re.compile(r"^\d{6}(\d{2}){0,2}$")
_CACHE_LIMIT = 4096


@dataclass(frozen=True)
class OrgContext:
    subject: str
    roles: tuple[str, ...]
    org_code: str
    super_admin: bool
    token: str


@dataclass(frozen=True)
class Scope:
    """一次请求的机构作用域：ctx 是调用者，org_code 是本次生效的目标机构。"""

    ctx: OrgContext
    org_code: str

    @property
    def token(self) -> str:
        return self.ctx.token

    @property
    def subject(self) -> str:
        return self.ctx.subject

    def owns(self, org_code: str | None) -> bool:
        """某条数据（按其 org_code）是否属于本次目标机构及其下级机构。"""
        return bool(org_code) and org_code.startswith(self.org_code)


def resolve_org(ctx: OrgContext, requested: str | None) -> str:
    """确定本次请求生效的机构编码。"""
    if ctx.super_admin:
        code = (requested or "").strip()
        if not code:
            raise AppError(400, "超级管理员未绑定机构，请通过 orgCode 指定要访问的机构")
        if not ORG_CODE_RE.match(code):
            raise AppError(400, "机构编码格式不正确")
        return code
    if not ctx.org_code:
        raise AppError(403, "当前账号未绑定机构，无法使用 AI 助手")
    return ctx.org_code


class TokenVerifier:
    """调用 auth-service 校验令牌，并做短时缓存，避免每个请求都远程校验一次。"""

    def __init__(self, http: httpx.AsyncClient, auth_base_url: str, ttl_seconds: int = 30) -> None:
        self._http = http
        self._base = auth_base_url.rstrip("/")
        self._ttl = max(1, ttl_seconds)
        self._cache: dict[str, tuple[float, OrgContext]] = {}

    async def verify(self, token: str) -> OrgContext:
        key = hashlib.sha256(token.encode("utf-8")).hexdigest()
        hit = self._cache.get(key)
        now = time.monotonic()
        if hit and hit[0] > now:
            return hit[1]
        ctx = await self._remote(token)
        if len(self._cache) >= _CACHE_LIMIT:
            self._cache.clear()
        self._cache[key] = (now + self._ttl, ctx)
        return ctx

    async def _remote(self, token: str) -> OrgContext:
        try:
            resp = await self._http.post(
                f"{self._base}/api/auth/verify",
                headers={"Authorization": f"Bearer {token}"},
                json={},
            )
        except httpx.HTTPError as exc:
            raise AppError(502, "认证服务暂不可用，请稍后重试") from exc

        if resp.status_code in (401, 403):
            raise AppError(401, "登录状态无效或已过期，请重新登录")
        if resp.status_code >= 400:
            raise AppError(502, "认证服务返回异常")
        try:
            body: Any = resp.json()
        except ValueError as exc:
            raise AppError(502, "认证服务返回格式异常") from exc

        code = body.get("code") if isinstance(body, dict) else None
        if code in (401, 403):
            raise AppError(401, "登录状态无效或已过期，请重新登录")
        try:
            data = unwrap(body)
        except AppError as exc:
            raise AppError(401, "登录状态无效或已过期，请重新登录") from exc

        if not isinstance(data, dict) or not data.get("subject"):
            raise AppError(401, "登录状态无效或已过期，请重新登录")
        roles = tuple(str(r) for r in (data.get("roles") or []))
        org_code = str(data.get("org") or data.get("orgCode") or "").strip()
        return OrgContext(
            subject=str(data["subject"]),
            roles=roles,
            org_code=org_code,
            super_admin=SUPER_ADMIN in roles,
            token=token,
        )


def get_verifier(request: Request) -> TokenVerifier:
    return request.app.state.verifier


async def require_ctx(
    request: Request,
    authorization: str | None = Header(default=None),
) -> OrgContext:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise AppError(401, "缺少登录凭证，请重新登录")
    token = authorization[7:].strip()
    if not token:
        raise AppError(401, "缺少登录凭证，请重新登录")
    return await get_verifier(request).verify(token)


async def require_scope(
    request: Request,
    org_code: str | None = Query(default=None, alias="orgCode"),
    authorization: str | None = Header(default=None),
) -> Scope:
    """机构作用域依赖：机构编码取自查询参数 orgCode（仅超管需要传）。"""
    ctx = await require_ctx(request, authorization)
    return Scope(ctx=ctx, org_code=resolve_org(ctx, org_code))
