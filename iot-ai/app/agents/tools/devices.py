"""设备状态工具：网关 / 节点 / 传感器 / 控制设备的在线情况与关键状态。"""
from __future__ import annotations

from typing import Any

from .registry import Deps, ToolError, tool
from .sensors import _iso, _pick

# kind → (列表接口已在 PlatformClient 中封装, 字段映射, 在线判定)
_KINDS: dict[str, dict[str, Any]] = {
    "gateway": {
        "fields": ("id", "deviceId", "name", "status", "lastSeen", "gatewayType", "areaId", "orgCode"),
        "online": lambda r: str(r.get("status") or "").upper() == "ONLINE",
    },
    "node": {
        "fields": ("id", "nodeCode", "nodeName", "gatewayCode", "online", "lastReportTime",
                   "batteryVoltage", "rssi", "snr", "areaId", "orgCode"),
        "online": lambda r: r.get("online") == 1,
    },
    "sensor": {
        "fields": ("id", "sensorCode", "sensorName", "nodeCode", "status", "lastReportTime",
                   "unit", "areaId", "orgCode"),
        "online": None,  # 传感器没有独立的在线标记
    },
    "control_device": {
        "fields": ("id", "deviceCode", "deviceName", "nodeCode", "channel", "online", "status",
                   "auto", "areaId", "orgCode"),
        "online": lambda r: r.get("online") == 1,
    },
}

_CONTROL_STATUS_TEXT = {"0": "关", "1": "开", "2": "正转", "3": "反转", "4": "暂停"}


@tool(
    "list_device_status",
    "查询当前机构某类设备的状态清单与在线统计。kind 取值：gateway（网关）、node（节点）、"
    "sensor（传感器）、control_device（控制设备，如风机/水泵/阀门）。",
    {
        "type": "object",
        "properties": {
            "kind": {"type": "string", "enum": ["gateway", "node", "sensor", "control_device"]},
            "area_id": {"type": "string", "description": "区域 ID，可选"},
            "keyword": {"type": "string", "description": "按名称或编码模糊匹配，可选"},
            "limit": {"type": "integer", "description": "最多返回条数，默认 50"},
        },
        "required": ["kind"],
    },
)
async def list_device_status(scope, deps: Deps, *, kind: str, area_id: str | None = None,
                             keyword: str | None = None, limit: int = 50) -> dict:
    kind = str(kind or "").strip()
    if kind not in _KINDS:
        raise ToolError("kind 只能是 gateway / node / sensor / control_device")

    token = scope.token
    if kind == "gateway":
        rows = await deps.platform.list_gateways(token)
    elif kind == "node":
        rows = await deps.platform.list_nodes(token, area_id)
    elif kind == "sensor":
        rows = await deps.platform.list_sensors(token, area_id)
    else:
        rows = await deps.platform.list_control_devices(token)

    rows = [r for r in rows if scope.owns(r.get("orgCode"))]
    if keyword:
        key = str(keyword).strip().lower()
        rows = [r for r in rows if key in str(r.get("name") or r.get("nodeName") or r.get("sensorName")
                                             or r.get("deviceName") or "").lower()
                or key in str(r.get("deviceId") or r.get("nodeCode") or r.get("sensorCode")
                              or r.get("deviceCode") or "").lower()]

    meta = _KINDS[kind]
    limit = max(1, min(int(limit or 50), 500))
    items = []
    online = 0
    for row in rows:
        item = _pick(row, meta["fields"])
        is_online = meta["online"](row) if meta["online"] else None
        if is_online is not None:
            item["isOnline"] = is_online
            online += int(is_online)
        if kind == "control_device" and item.get("status") is not None:
            item["statusText"] = _control_status_text(item.get("status"))
        for field in ("lastSeen", "lastReportTime"):
            if field in item:
                item[field] = _iso(item[field])
        items.append(item)

    summary: dict[str, Any] = {"total": len(rows)}
    if meta["online"]:
        summary.update(online=online, offline=len(rows) - online)
    return {"kind": kind, "summary": summary, "items": items[:limit]}


def _control_status_text(status: Any) -> str:
    text = str(status)
    if text in _CONTROL_STATUS_TEXT:
        return _CONTROL_STATUS_TEXT[text]
    if text.isdigit():
        return f"开度 {text}%"
    return text
