import pytest

from app.agents.runtime import AgentRuntime
from app.agents.tools import Deps, build_registry
from app.api import AppError
from app.clients import AdminClient, PlatformClient
from app.llm.provider import ChatModel, LlmReply, TextDelta, ToolCallRequest
from app.security import Scope
from tests.conftest import FakePlatform, api_ok, make_scope

CONTROL = "/api/control/commands/devices"


class FakeModel(ChatModel):
    """按脚本依次给出每轮回复；每轮回复是 TextDelta / LlmReply 的列表。"""

    def __init__(self, *replies: list) -> None:
        self.replies = list(replies)
        self.calls: list[tuple[list, list | None]] = []

    async def stream_chat(self, messages, tools):
        self.calls.append((messages, tools))
        for piece in self.replies.pop(0):
            yield piece

    async def embed(self, texts):
        raise AssertionError("embed should not be called by runtime")


def _control_call(call_id: str = "c1") -> ToolCallRequest:
    return ToolCallRequest(id=call_id, name="control_device",
                           arguments={"device_code": "FAN-1", "action": "ON"})


def _clients(fake: FakePlatform) -> Deps:
    return Deps(PlatformClient(fake.http, "http://p"), AdminClient(fake.http, "http://p"))


def _runtime(model, routes: dict | None = None, km_search=None) -> tuple[AgentRuntime, FakePlatform]:
    fake = FakePlatform(routes)
    deps = _clients(fake)
    return AgentRuntime(model, build_registry(deps.platform, deps.admin), km_search), fake


async def _run(runtime: AgentRuntime, fake: FakePlatform, text: str = "打开风机", confirm=None,
               scope: Scope | None = None):
    return [e async for e in runtime.run(scope or make_scope(), _clients(fake), [], text, confirm)]


def _types(events: list[dict]) -> list[str]:
    return [e["type"] for e in events]


async def test_tool_call_then_answer():
    model = FakeModel(
        [LlmReply("", [ToolCallRequest("c1", "get_sensor_realtime", {"sensor_code": "S-TEMP-1"})])],
        [TextDelta("当前温度 "), TextDelta("23.5 ℃"), LlmReply("当前温度 23.5 ℃")],
    )
    runtime, fake = _runtime(model, {("GET", "/api/sensors"): api_ok([{"id": "s1", "sensorCode": "S-TEMP-1",
                                                                        "orgCode": "100000"}])})
    events = await _run(runtime, fake, "大棚温度是多少")
    assert _types(events) == ["status", "tool_call", "tool_result", "delta", "delta", "done"]
    assert events[2]["ok"] is True
    # 第二轮送给模型的消息里包含工具结果
    second = model.calls[1][0]
    assert second[-1]["role"] == "tool" and "found" in second[-1]["content"]
    assert second[-2]["tool_calls"][0]["function"]["name"] == "get_sensor_realtime"


async def test_control_waits_for_confirmation():
    routes = {("GET", "/api/control-devices"): api_ok([{"deviceCode": "FAN-1", "orgCode": "100000"}]),
              ("POST", CONTROL): api_ok({"result": "PENDING", "logs": []})}
    # 确认后模型还要再被调用一轮（带工具）来汇报结果，故多准备一条回复
    model = FakeModel([LlmReply("", [_control_call()])], [TextDelta("即将打开风机，请确认"), LlmReply("即将打开风机，请确认", [])],
                      [TextDelta("已下发打开指令"), LlmReply("已下发打开指令", [])])
    runtime, fake = _runtime(model, routes)
    events = await _run(runtime, fake)

    assert "control_request" in _types(events)
    assert "tool_call" not in _types(events)
    assert fake.bodies(CONTROL) == []  # 未确认：不下发
    request = next(e for e in events if e["type"] == "control_request")
    assert request["arguments"] == {"device_code": "FAN-1", "action": "ON"}
    # 确认轮不带工具，模型只能作说明
    assert model.calls[1][1] is None

    # 用户确认后，携带 pending_id 再次请求，才真正下发
    confirm = {"pending_id": request["pending_id"], "allow": True}
    events = await _run(runtime, fake, confirm=confirm)
    assert _types(events) == ["tool_call", "tool_result", "status", "delta", "done"]
    assert events[1]["ok"] is True
    assert fake.bodies(CONTROL) == [{"deviceCodes": ["FAN-1"], "action": "ON"}]


async def test_control_rejected_by_user():
    routes = {("GET", "/api/control-devices"): api_ok([{"deviceCode": "FAN-1", "orgCode": "100000"}]),
              ("POST", CONTROL): api_ok({"result": "PENDING"})}
    model = FakeModel([LlmReply("", [_control_call()])], [LlmReply("请确认", [])],
                      [LlmReply("好的，已取消", [])])
    runtime, fake = _runtime(model, routes)
    events = await _run(runtime, fake)
    pending_id = next(e for e in events if e["type"] == "control_request")["pending_id"]

    events = await _run(runtime, fake, confirm={"pending_id": pending_id, "allow": False})
    assert "tool_call" not in _types(events)
    assert {"type": "status", "stage": "control_rejected"} in events
    assert fake.bodies(CONTROL) == []


async def test_pending_confirmation_is_bound_to_user_and_single_use():
    routes = {("GET", "/api/control-devices"): api_ok([{"deviceCode": "FAN-1", "orgCode": "100000"}]),
              ("POST", CONTROL): api_ok({"result": "PENDING"})}
    model = FakeModel([LlmReply("", [_control_call()])], [LlmReply("请确认", [])],
                      [LlmReply("ok", [])], [LlmReply("ok", [])])
    runtime, fake = _runtime(model, routes)
    events = await _run(runtime, fake, scope=make_scope(subject="alice"))
    pending_id = next(e for e in events if e["type"] == "control_request")["pending_id"]

    # 其他用户不能替别人确认
    events = await _run(runtime, fake, confirm={"pending_id": pending_id, "allow": True},
                        scope=make_scope(subject="bob"))
    assert _types(events) == ["error"] and fake.bodies(CONTROL) == []
    # pending 仍在，本人确认有效
    events = await _run(runtime, fake, confirm={"pending_id": pending_id, "allow": True},
                        scope=make_scope(subject="alice"))
    assert events[0]["type"] == "tool_call" and len(fake.bodies(CONTROL)) == 1
    # 只能使用一次
    events = await _run(runtime, fake, confirm={"pending_id": pending_id, "allow": True},
                        scope=make_scope(subject="alice"))
    assert _types(events) == ["error"] and len(fake.bodies(CONTROL)) == 1


async def test_km_hits_are_attached_as_system_context():
    hits = [{"doc_id": "d1", "doc_title": "种植手册", "content": "番茄适宜温度 20-25℃", "score": 0.9}]
    model = FakeModel([TextDelta("20-25℃"), LlmReply("20-25℃", [])])

    async def km_search(scope, query, top_k):
        assert query == "番茄适宜温度" and top_k == 5
        return hits

    runtime, fake = _runtime(model, km_search=km_search)
    events = await _run(runtime, fake, "番茄适宜温度")
    assert _types(events) == ["status", "km_sources", "status", "delta", "done"]
    assert events[1]["sources"][0]["title"] == "种植手册"
    assert "番茄适宜温度" in model.calls[0][0][1]["content"]
    assert model.calls[0][0][0]["role"] == "system"


async def test_km_failure_does_not_break_chat():
    async def km_search(scope, query, top_k):
        raise AppError(503, "向量库未配置")

    model = FakeModel([TextDelta("你好"), LlmReply("你好", [])])
    runtime, fake = _runtime(model, km_search=km_search)
    events = await _run(runtime, fake)
    assert _types(events)[-1] == "done"
    assert events[1] == {"type": "status", "stage": "km_failed", "message": "向量库未配置"}


async def test_unknown_tool_is_reported_to_model():
    model = FakeModel([LlmReply("", [ToolCallRequest("c9", "no_such_tool", {})])],
                      [TextDelta("抱歉"), LlmReply("抱歉", [])])
    runtime, fake = _runtime(model)
    events = await _run(runtime, fake)
    assert "tool_result" not in _types(events)
    assert "未知工具" in model.calls[1][0][-1]["content"]


async def test_llm_outage_raises_app_error():
    class Broken(ChatModel):
        async def stream_chat(self, messages, tools):
            raise ConnectionError("down")
            yield  # pragma: no cover

    runtime, fake = _runtime(Broken())
    with pytest.raises(AppError) as exc:
        await _run(runtime, fake)
    assert exc.value.status == 502


async def test_unconfigured_llm_emits_error_event():
    runtime, fake = _runtime(None)  # type: ignore[arg-type]
    events = await _run(runtime, fake)
    assert _types(events) == ["error"]
