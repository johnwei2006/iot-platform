"""设备控制工具：先校验设备属于本次目标机构，再下发控制指令。

平台的控制接口不校验被控设备归属，因此这里的归属校验是必须的机构兜底。
该工具标记为需要用户确认：运行时只会发出确认请求，用户确认后才真正执行。
"""
from __future__ import annotations

from .registry import Deps, ToolError, tool

ACTIONS = ("ON", "OFF", "OPEN", "CLOSE", "STOP", "LEVEL")


@tool(
    "control_device",
    "对当前机构的某个控制设备（风机/水泵/阀门等）下发控制指令。action 取值：ON（开）、OFF（关）、"
    "OPEN（打开）、CLOSE（关闭）、STOP（停止）、LEVEL（调节开度，需同时给出 value 0~100）。"
    "执行前系统会要求用户确认。",
    {
        "type": "object",
        "properties": {
            "device_code": {"type": "string", "description": "控制设备编码（deviceCode）"},
            "action": {"type": "string", "enum": list(ACTIONS)},
            "value": {"type": "integer", "description": "仅 action=LEVEL 时使用，开度 0~100"},
        },
        "required": ["device_code", "action"],
    },
    requires_confirmation=True,
)
async def control_device(scope, deps: Deps, *, device_code: str, action: str,
                         value: int | None = None) -> dict:
    device_code = str(device_code or "").strip()
    action = str(action or "").upper().strip()
    if not device_code:
        raise ToolError("缺少设备编码")
    if action not in ACTIONS:
        raise ToolError(f"不支持的控制动作：{action}，只能是 {' / '.join(ACTIONS)}")
    if action == "LEVEL":
        if value is None:
            raise ToolError("调节开度（LEVEL）需要提供 value（0~100）")
        value = int(value)
        if not 0 <= value <= 100:
            raise ToolError("开度 value 取值范围为 0~100")
    else:
        value = int(value) if value is not None else None

    devices = await deps.platform.list_control_devices(scope.token)
    device = next((d for d in devices
                   if d.get("deviceCode") == device_code and scope.owns(d.get("orgCode"))), None)
    if device is None:
        raise ToolError(f"控制被拒绝：设备 {device_code} 不存在，或不属于当前机构")

    result = await deps.platform.send_control(scope.token, device_code, action, value)
    logs = [
        {
            "id": log.get("id"),
            "result": log.get("result"),
            "detail": log.get("detail"),
        }
        for log in (result.get("logs") or [])
        if isinstance(log, dict)
    ]
    return {
        "device": device_code,
        "device_name": device.get("deviceName"),
        "action": action,
        "value": value,
        # result 是控制日志的聚合结果（如 PENDING / SUCCESS / FAILED）
        "result": result.get("result"),
        "logs": logs,
    }
