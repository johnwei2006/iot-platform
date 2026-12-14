import pytest

from app.agents.tools import Deps, ToolError, build_registry
from app.clients import AdminClient, PlatformClient
from tests.conftest import FakePlatform, api_ok, make_scope

G1 = {"deviceId": "GW-1", "orgCode": "100000", "status": "ONLINE"}
G2 = {"deviceId": "GW-2", "orgCode": "200000", "status": "ONLINE"}
SENSOR = {"id": "s1", "sensorCode": "S-TEMP-1", "sensorName": "大棚温度", "unit": "℃", "orgCode": "100000"}


def _deps(routes: dict) -> tuple[Deps, FakePlatform]:
    fake = FakePlatform(routes)
    platform = PlatformClient(fake.http, "http://platform")
    admin = AdminClient(fake.http, "http://platform")
    return Deps(platform, admin), fake


async def test_realtime_only_uses_gateways_of_target_org():
    realtime = [
        {"deviceId": "GW-2", "updatedAt": 1700000000000,
         "sensors": [{"sensorCode": "S-TEMP-1", "sensorValue": 99}]},
        {"deviceId": "GW-1", "updatedAt": 1700000000000,
         "sensors": [{"sensorCode": "S-TEMP-1", "sensorValue": 23.5, "unit": "℃"}]},
    ]
    deps, _ = _deps({
        ("GET", "/api/sensors"): api_ok([SENSOR]),
        ("GET", "/api/gateway"): api_ok([G1, G2]),
        ("GET", "/api/devices/realtime"): api_ok(realtime),
    })
    tools = build_registry(deps.platform, deps.admin)
    result = await tools.execute("get_sensor_realtime", make_scope(), deps, {"sensor_code": "S-TEMP-1"})
    assert result["found"] is True
    assert result["value"] == 23.5 and result["gateway"] == "GW-1"


async def test_realtime_ignores_report_from_foreign_gateway():
    realtime = [{"deviceId": "GW-2", "updatedAt": 1700000000000,
                 "sensors": [{"sensorCode": "S-TEMP-1", "sensorValue": 99}]}]
    deps, _ = _deps({
        ("GET", "/api/sensors"): api_ok([SENSOR]),
        ("GET", "/api/gateway"): api_ok([G1, G2]),
        ("GET", "/api/devices/realtime"): api_ok(realtime),
    })
    tools = build_registry(deps.platform, deps.admin)
    result = await tools.execute("get_sensor_realtime", make_scope(), deps, {"sensor_code": "S-TEMP-1"})
    assert result["found"] is False


async def test_sensor_lookup_rejects_foreign_org():
    deps, _ = _deps({("GET", "/api/sensors"): api_ok([{**SENSOR, "orgCode": "200000"}])})
    tools = build_registry(deps.platform, deps.admin)
    with pytest.raises(ToolError):
        await tools.execute("get_sensor_history", make_scope(), deps, {"sensor_code": "S-TEMP-1"})


async def test_control_rejects_device_of_foreign_org():
    deps, fake = _deps({("GET", "/api/control-devices"): api_ok(
        [{"deviceCode": "FAN-1", "deviceName": "风机", "orgCode": "200000"}])})
    tools = build_registry(deps.platform, deps.admin)
    with pytest.raises(ToolError) as exc:
        await tools.execute("control_device", make_scope(), deps, {"device_code": "FAN-1", "action": "ON"})
    assert "不属于当前机构" in str(exc.value)
    assert fake.bodies("/api/control/commands/devices") == []


async def test_control_sends_command_for_own_device():
    deps, fake = _deps({
        ("GET", "/api/control-devices"): api_ok(
            [{"deviceCode": "FAN-1", "deviceName": "风机", "orgCode": "100000"}]),
        ("POST", "/api/control/commands/devices"): api_ok(
            {"result": "PENDING", "logs": [{"id": 1, "result": "PENDING"}]}),
    })
    tools = build_registry(deps.platform, deps.admin)
    spec = tools.get("control_device")
    assert spec.requires_confirmation is True
    result = await tools.execute("control_device", make_scope(), deps,
                                 {"device_code": "FAN-1", "action": "level", "value": 60})
    assert result["action"] == "LEVEL" and result["result"] == "PENDING"
    assert fake.bodies("/api/control/commands/devices") == [
        {"deviceCodes": ["FAN-1"], "action": "LEVEL", "value": "60"}]


async def test_control_validates_action_and_value():
    deps, fake = _deps({("GET", "/api/control-devices"): api_ok(
        [{"deviceCode": "FAN-1", "orgCode": "100000"}])})
    tools = build_registry(deps.platform, deps.admin)
    with pytest.raises(ToolError):
        await tools.execute("control_device", make_scope(), deps, {"device_code": "FAN-1", "action": "RESET"})
    with pytest.raises(ToolError):
        await tools.execute("control_device", make_scope(), deps,
                            {"device_code": "FAN-1", "action": "LEVEL", "value": 120})
    assert fake.bodies("/api/control/commands/devices") == []


async def test_list_sensors_filters_by_target_org():
    deps, _ = _deps({("GET", "/api/sensors"): api_ok([SENSOR, {**SENSOR, "sensorCode": "S-2",
                                                                 "orgCode": "200000"}])})
    tools = build_registry(deps.platform, deps.admin)
    result = await tools.execute("list_sensors", make_scope(), deps, {})
    assert result["total"] == 1 and result["items"][0]["sensorCode"] == "S-TEMP-1"


async def test_super_admin_scope_includes_child_orgs():
    # 下级机构编码规则为在上级编码后追加两位：100000 的下级是 10000001
    deps, _ = _deps({("GET", "/api/sensors"): api_ok([SENSOR, {**SENSOR, "sensorCode": "S-3",
                                                                 "orgCode": "10000001"}])})
    tools = build_registry(deps.platform, deps.admin)
    result = await tools.execute("list_sensors", make_scope("100000", super_admin=True), deps, {})
    assert result["total"] == 2
