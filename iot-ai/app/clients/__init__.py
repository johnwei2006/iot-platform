"""调用平台其它服务的 HTTP 客户端：始终透传用户的 Bearer 令牌。"""
from __future__ import annotations

from typing import Any

import httpx

from ..api import AppError, unwrap


class ApiClient:
    def __init__(self, http: httpx.AsyncClient, base_url: str) -> None:
        self._http = http
        self._base = base_url.rstrip("/")

    async def get(self, token: str, path: str, params: dict | None = None) -> Any:
        return await self._send("GET", token, path, params=params)

    async def post(self, token: str, path: str, json: dict | None = None) -> Any:
        return await self._send("POST", token, path, json=json)

    async def _send(self, method: str, token: str, path: str, *, params: dict | None = None,
                    json: dict | None = None) -> Any:
        try:
            resp = await self._http.request(
                method, f"{self._base}{path}", params=params, json=json,
                headers={"Authorization": f"Bearer {token}"},
            )
        except httpx.HTTPError as exc:
            raise AppError(502, "平台服务暂不可用，请稍后重试") from exc

        try:
            body: Any = resp.json()
        except ValueError as exc:
            raise AppError(502, "平台服务返回格式异常") from exc

        if resp.status_code in (401, 403) or (isinstance(body, dict) and body.get("code") in (401, 403)):
            raise AppError(403, "当前账号没有权限执行该操作")
        try:
            return unwrap(body)
        except AppError as exc:
            if exc.status == 404:
                raise
            raise AppError(502, f"平台接口调用失败：{exc.message}") from exc


class PlatformClient(ApiClient):
    """platform_java：传感器、设备、区域、控制。"""

    async def list_sensors(self, token: str, area_id: str | None = None) -> list[dict]:
        params = {"areaId": area_id} if area_id else None
        return await self.get(token, "/api/sensors", params) or []

    async def list_gateways(self, token: str) -> list[dict]:
        return await self.get(token, "/api/gateway") or []

    async def list_nodes(self, token: str, area_id: str | None = None) -> list[dict]:
        params = {"areaId": area_id} if area_id else None
        return await self.get(token, "/api/nodes", params) or []

    async def realtime_statuses(self, token: str) -> list[dict]:
        return await self.get(token, "/api/devices/realtime") or []

    async def sensor_history(self, token: str, sensor_id: str, from_ms: int, to_ms: int) -> list[dict]:
        return await self.get(token, f"/api/sensors/{sensor_id}/history",
                              params={"from": from_ms, "to": to_ms}) or []

    async def list_control_devices(self, token: str) -> list[dict]:
        return await self.get(token, "/api/control-devices") or []

    async def send_control(self, token: str, device_code: str, action: str, value: int | None) -> dict:
        body: dict[str, Any] = {"deviceCodes": [device_code], "action": action}
        if value is not None:
            body["value"] = str(value)
        return await self.post(token, "/api/control/commands/devices", body) or {}

    async def list_areas(self, token: str) -> list[dict]:
        return await self.get(token, "/api/areas") or []


class AdminClient(ApiClient):
    """admin-service：机构、用户、角色。"""

    async def org_tree(self, token: str) -> list[dict]:
        return await self.get(token, "/api/admin/orgs/tree") or []

    async def list_users(self, token: str) -> list[dict]:
        return await self.get(token, "/api/admin/users") or []

    async def list_roles(self, token: str) -> list[dict]:
        return await self.get(token, "/api/admin/roles") or []
