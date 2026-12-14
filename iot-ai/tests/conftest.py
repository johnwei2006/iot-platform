"""测试辅助：构造机构作用域，以及用 httpx.MockTransport 伪造平台接口。"""
from __future__ import annotations

import json

import httpx

from app.security import OrgContext, Scope

AUTH_OK = {"subject": "u1", "roles": ["ORG_ADMIN"], "org": "100000", "tokenVersion": 1}


def make_ctx(org: str | None = "100000", super_admin: bool = False, subject: str = "u1",
             token: str = "tok") -> OrgContext:
    roles = ("SUPER_ADMIN",) if super_admin else ("ORG_ADMIN",)
    return OrgContext(subject=subject, roles=roles, org_code=org or "", super_admin=super_admin, token=token)


def make_scope(org: str | None = "100000", super_admin: bool = False, subject: str = "u1") -> Scope:
    ctx = make_ctx(org, super_admin, subject)
    return Scope(ctx=ctx, org_code=org or "100000")


def api_ok(data=None) -> dict:
    return {"code": 200, "message": "success", "data": data}


class FakePlatform:
    """按 (method, path) 返回预设响应的平台服务替身，并记录全部请求。"""

    def __init__(self, routes: dict | None = None) -> None:
        self.routes = routes or {}
        self.requests: list[httpx.Request] = []

        def handler(request: httpx.Request) -> httpx.Response:
            self.requests.append(request)
            key = (request.method, request.url.path)
            if key not in self.routes:
                return httpx.Response(200, json=api_ok([]))
            body = self.routes[key]
            if isinstance(body, httpx.Response):
                return body
            return httpx.Response(200, json=body if "code" in body else api_ok(body))

        self.http = httpx.AsyncClient(transport=httpx.MockTransport(handler), base_url="http://platform")

    def bodies(self, path: str) -> list[dict]:
        return [json.loads(r.content or b"{}") for r in self.requests if r.url.path == path]
