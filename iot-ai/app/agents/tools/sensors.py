"""传感器工具：列表、实时值、历史趋势。

平台接口按令牌里的机构过滤；这里再按本次目标机构做一次前缀过滤，
这样超级管理员指定 orgCode 时也能只看到该机构的数据。
"""
from __future__ import annotations

import datetime as dt
import math
from typing import Any

from .registry import Deps, ToolError, tool

_SENSOR_FIELDS = ("id", "sensorCode", "sensorName", "nodeCode", "sensorClass", "sensorClassType",
                  "unit", "warnMin", "warnMax", "status", "lastReportTime", "areaId", "channel", "orgCode")


def _pick(row: dict, keys: tuple[str, ...]) -> dict:
    return {k: row.get(k) for k in keys if k in row}


async def _find_sensor(scope, deps: Deps, sensor_code: str) -> dict:
    rows = await deps.platform.list_sensors(scope.token)
    for row in rows:
        if row.get("sensorCode") == sensor_code and scope.owns(row.get("orgCode")):
            return row
    raise ToolError(f"未找到传感器 {sensor_code}：不存在，或不属于当前机构")


@tool(
    "list_sensors",
    "查询当前机构的传感器列表（名称、编码、类型、单位、所在节点与区域）。可按区域或关键词筛选。",
    {
        "type": "object",
        "properties": {
            "area_id": {"type": "string", "description": "区域 ID，可选"},
            "keyword": {"type": "string", "description": "按名称或编码模糊匹配，可选"},
            "limit": {"type": "integer", "description": "最多返回条数，默认 100"},
        },
    },
)
async def list_sensors(scope, deps: Deps, *, area_id: str | None = None, keyword: str | None = None,
                       limit: int = 100) -> dict:
    rows = await deps.platform.list_sensors(scope.token, area_id)
    items = [r for r in rows if scope.owns(r.get("orgCode"))]
    if keyword:
        key = str(keyword).strip().lower()
        items = [r for r in items if key in str(r.get("sensorName") or "").lower()
                 or key in str(r.get("sensorCode") or "").lower()]
    limit = max(1, min(int(limit or 100), 500))
    return {"total": len(items), "items": [_pick(r, _SENSOR_FIELDS) for r in items[:limit]]}


@tool(
    "get_sensor_realtime",
    "查询某个传感器最近一次上报的实时数值。需要传感器编码（sensorCode）。",
    {
        "type": "object",
        "properties": {"sensor_code": {"type": "string", "description": "传感器编码"}},
        "required": ["sensor_code"],
    },
)
async def get_sensor_realtime(scope, deps: Deps, *, sensor_code: str) -> dict:
    sensor = await _find_sensor(scope, deps, str(sensor_code).strip())

    # /api/devices/realtime 本身不按机构过滤：先取本机构网关编码集合，只认这些网关的上报
    gateways = await deps.platform.list_gateways(scope.token)
    gateway_codes = {g.get("deviceId") for g in gateways if scope.owns(g.get("orgCode"))}
    try:
        statuses = await deps.platform.realtime_statuses(scope.token)
    except Exception as exc:  # 平台在没有任何在线设备时返回业务码 404
        if getattr(exc, "status", None) == 404:
            statuses = []
        else:
            raise

    for status in statuses:
        if status.get("deviceId") not in gateway_codes:
            continue
        for snap in status.get("sensors") or []:
            if snap.get("sensorCode") != sensor.get("sensorCode"):
                continue
            return {
                "found": True,
                "sensor": _pick(sensor, _SENSOR_FIELDS),
                "value": snap.get("sensorValue"),
                "unit": snap.get("unit") or sensor.get("unit"),
                "gateway": status.get("deviceId"),
                "node_id": status.get("nodeId"),
                "reported_at": _iso(status.get("updatedAt") or status.get("lastSeen")),
            }
    return {
        "found": False,
        "sensor": _pick(sensor, _SENSOR_FIELDS),
        "note": "该传感器当前没有实时上报数据（所属网关可能离线，或最近未上报）",
        "last_report_time": sensor.get("lastReportTime"),
    }


@tool(
    "get_sensor_history",
    "查询某个传感器在一段时间内的历史数据（来自时序库），返回抽样后的序列与统计值（最大/最小/平均）。",
    {
        "type": "object",
        "properties": {
            "sensor_code": {"type": "string", "description": "传感器编码"},
            "hours": {"type": "integer", "description": "查询最近多少小时，1~720，默认 24"},
            "limit": {"type": "integer", "description": "返回的数据点数上限，默认 200"},
        },
        "required": ["sensor_code"],
    },
)
async def get_sensor_history(scope, deps: Deps, *, sensor_code: str, hours: int = 24, limit: int = 200) -> dict:
    hours = int(hours or 24)
    if not 1 <= hours <= 720:
        raise ToolError("hours 取值范围为 1~720")
    sensor = await _find_sensor(scope, deps, str(sensor_code).strip())

    to_ms = int(dt.datetime.now().timestamp() * 1000)
    from_ms = to_ms - hours * 3600 * 1000
    rows = await deps.platform.sensor_history(scope.token, sensor["id"], from_ms, to_ms)

    series: list[tuple[str, float]] = []
    values: list[float] = []
    for row in rows:
        value = row.get("senval")
        if not isinstance(value, (int, float)) or math.isnan(value):
            continue
        values.append(float(value))
        series.append((_iso(row.get("ts")), float(value)))

    points = _downsample(series, max(2, min(int(limit or 200), 2000)))
    return {
        "sensor": _pick(sensor, _SENSOR_FIELDS),
        "from": _iso(from_ms),
        "to": _iso(to_ms),
        "count": len(values),
        "points": [{"time": t, "value": v} for t, v in points],
        "stats": {
            "min": min(values) if values else None,
            "max": max(values) if values else None,
            "avg": round(sum(values) / len(values), 4) if values else None,
            "first": values[0] if values else None,
            "last": values[-1] if values else None,
        },
        "unit": sensor.get("unit"),
    }


def _downsample(series: list[tuple[str, float]], limit: int) -> list[tuple[str, float]]:
    if len(series) <= limit:
        return series
    step = len(series) / limit
    return [series[int(i * step)] for i in range(limit)]


def _iso(value: Any) -> Any:
    """平台的毫秒时间戳转 ISO 字符串；其它类型原样返回。"""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return value
    if value > 1e11:
        return dt.datetime.fromtimestamp(value / 1000).strftime("%Y-%m-%d %H:%M:%S")
    if value > 1e8:
        return dt.datetime.fromtimestamp(value).strftime("%Y-%m-%d %H:%M:%S")
    return value
