"""智能体工具注册表：新增一类可查询信息 = 新增一个工具文件并在 build_registry 注册。

工具处理器统一签名：async def handler(scope, deps, **kwargs) -> dict。
需要用户确认才能执行的工具（如设备控制）标记 requires_confirmation=True，
运行时不会直接执行，而是先向调用方发出确认请求。
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Awaitable, Callable

from ...clients import AdminClient, PlatformClient
from ...security import Scope


class ToolError(Exception):
    """工具执行中的业务性失败，会作为工具结果返回给模型，不中断对话。"""


@dataclass(frozen=True)
class Deps:
    platform: PlatformClient
    admin: AdminClient


Handler = Callable[..., Awaitable[dict]]


@dataclass(frozen=True)
class ToolSpec:
    name: str
    description: str
    parameters: dict
    handler: Handler
    requires_confirmation: bool = False

    def to_openai(self) -> dict:
        return {
            "type": "function",
            "function": {
                "name": self.name,
                "description": self.description,
                "parameters": self.parameters,
            },
        }


def tool(name: str, description: str, parameters: dict,
         requires_confirmation: bool = False) -> Callable[[Handler], Handler]:
    def deco(handler: Handler) -> Handler:
        handler.__iot_tool__ = ToolSpec(name, description, parameters, handler, requires_confirmation)
        return handler

    return deco


def spec_of(handler: Handler) -> ToolSpec:
    spec = getattr(handler, "__iot_tool__", None)
    if spec is None:
        raise TypeError(f"{handler!r} 未使用 @tool 装饰")
    return spec


class ToolRegistry:
    def __init__(self) -> None:
        self._tools: dict[str, ToolSpec] = {}

    def register(self, spec: ToolSpec) -> None:
        if spec.name in self._tools:
            raise ValueError(f"工具重复注册：{spec.name}")
        self._tools[spec.name] = spec

    def get(self, name: str) -> ToolSpec | None:
        return self._tools.get(name)

    def specs(self) -> list[ToolSpec]:
        return list(self._tools.values())

    def openai_tools(self) -> list[dict]:
        return [spec.to_openai() for spec in self._tools.values()]

    async def execute(self, name: str, scope: Scope, deps: Deps, arguments: dict[str, Any]) -> dict:
        spec = self.get(name)
        if spec is None:
            raise ToolError(f"未知工具：{name}")
        return await spec.handler(scope, deps, **(arguments or {}))


def build_registry(platform: PlatformClient, admin: AdminClient) -> ToolRegistry:
    """登记全部工具。新增工具时在这里追加一行。"""
    from . import control, devices, org, sensors

    registry = ToolRegistry()
    for handler in (
        sensors.list_sensors, sensors.get_sensor_realtime, sensors.get_sensor_history,
        devices.list_device_status,
        control.control_device,
        org.get_org_info, org.list_users_roles, org.list_areas,
    ):
        registry.register(spec_of(handler))
    return registry
