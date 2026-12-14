import httpx
import pytest

from app.api import AppError
from app.security import OrgContext, resolve_org, require_ctx, TokenVerifier
from tests.conftest import AUTH_OK, api_ok

BASE = "http://auth"


def _verifier(handler, ttl: int = 30) -> TokenVerifier:
    return TokenVerifier(httpx.AsyncClient(transport=httpx.MockTransport(handler)), BASE, ttl)


# ---------- resolve_org ----------

def test_non_super_admin_is_pinned_to_own_org():
    ctx = OrgContext(subject="u", roles=("ORG_ADMIN",), org_code="100000", super_admin=False, token="t")
    assert resolve_org(ctx, None) == "100000"
    assert resolve_org(ctx, "200000") == "100000"  # 传入他人机构编码被忽略


def test_super_admin_must_specify_org():
    ctx = OrgContext(subject="root", roles=("SUPER_ADMIN",), org_code="", super_admin=True, token="t")
    with pytest.raises(AppError) as exc:
        resolve_org(ctx, None)
    assert exc.value.status == 400
    with pytest.raises(AppError):
        resolve_org(ctx, "abc")
    assert resolve_org(ctx, "10010203") == "10010203"


def test_user_without_org_is_rejected():
    ctx = OrgContext(subject="u", roles=("USER",), org_code="", super_admin=False, token="t")
    with pytest.raises(AppError) as exc:
        resolve_org(ctx, None)
    assert exc.value.status == 403


# ---------- TokenVerifier ----------

async def test_verifier_parses_token_and_caches():
    calls = []

    def handler(request: httpx.Request) -> httpx.Response:
        calls.append(request)
        assert request.headers["Authorization"] == "Bearer abc"
        return httpx.Response(200, json=api_ok(AUTH_OK))

    verifier = _verifier(handler)
    first = await verifier.verify("abc")
    second = await verifier.verify("abc")
    assert first == second
    assert first.subject == "u1" and first.org_code == "100000" and not first.super_admin
    assert len(calls) == 1


async def test_verifier_rejects_invalid_token():
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"code": 401, "message": "expired"})

    with pytest.raises(AppError) as exc:
        await _verifier(handler).verify("bad")
    assert exc.value.status == 401


async def test_verifier_maps_service_outage():
    def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("down")

    with pytest.raises(AppError) as exc:
        await _verifier(handler).verify("abc")
    assert exc.value.status == 502


async def test_require_ctx_without_header():
    class _Request:
        pass

    with pytest.raises(AppError) as exc:
        await require_ctx(_Request(), None)
    assert exc.value.status == 401
