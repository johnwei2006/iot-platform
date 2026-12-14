"""机构基础信息工具：机构信息、用户与角色、区域。其它信息的查询按同样方式新增工具即可。"""
from __future__ import annotations

from typing import Any

from .registry import Deps, ToolError, tool

_ORG_FIELDS = ("id", "code", "name", "parentCode", "leader", "phone", "longitude", "latitude", "sort", "status")


def _walk(nodes: list[dict], visit) -> None:
    for node in nodes:
        visit(node)
        _walk(node.get("children") or [], visit)


@tool(
    "get_org_info",
    "查询当前机构的基础信息（名称、编码、负责人、联系方式、位置）以及下级机构列表。",
    {"type": "object", "properties": {}},
)
async def get_org_info(scope, deps: Deps) -> dict:
    tree = await deps.admin.org_tree(scope.token)
    found: dict | None = None
    children: list[dict] = []

    def visit(node: dict) -> None:
        nonlocal found
        code = node.get("code") or ""
        if code == scope.org_code:
            found = node
            children.extend(node.get("children") or [])
        elif code.startswith(scope.org_code) and len(code) > len(scope.org_code):
            # 树可能被接口按层级裁剪，兜底收集所有以本机构编码为前缀的下级
            if not any(c.get("code") == code for c in children):
                children.append(node)

    _walk(tree, visit)
    if found is None:
        raise ToolError(f"未找到机构 {scope.org_code}")
    return {
        "org": {k: found.get(k) for k in _ORG_FIELDS if k in found},
        "children": [{"code": c.get("code"), "name": c.get("name")} for c in children],
    }


@tool(
    "list_users_roles",
    "查询当前机构的用户清单（用户名、角色、状态）与角色清单（名称、编码）。不包含任何密码信息。",
    {
        "type": "object",
        "properties": {
            "limit": {"type": "integer", "description": "最多返回的用户数，默认 200"},
        },
    },
)
async def list_users_roles(scope, deps: Deps, *, limit: int = 200) -> dict:
    users = await deps.admin.list_users(scope.token)
    roles = await deps.admin.list_roles(scope.token)
    limit = max(1, min(int(limit or 200), 1000))

    org_users = [u for u in users if scope.owns(u.get("orgCode"))]
    org_roles = [r for r in roles if scope.owns(r.get("orgCode"))]
    return {
        "users": [{
            "username": u.get("username"),
            "roles": u.get("roles"),
            "status": u.get("status"),
            "orgCode": u.get("orgCode"),
        } for u in org_users[:limit]],
        "user_total": len(org_users),
        "roles": [{
            "code": r.get("code"),
            "name": r.get("name"),
            "orgCode": r.get("orgCode"),
            "status": r.get("status"),
        } for r in org_roles],
    }


@tool(
    "list_areas",
    "查询当前机构的区域（地块/种植区）清单：名称、绘制面积、标签面积。",
    {"type": "object", "properties": {}},
)
async def list_areas(scope, deps: Deps) -> dict:
    areas = await deps.platform.list_areas(scope.token)
    rows = [a for a in areas if scope.owns(a.get("orgCode"))]
    items: list[dict[str, Any]] = [{
        "id": a.get("id"),
        "name": a.get("areaName"),
        "drawAreaMu": a.get("drawAreaMu"),
        "labelAreaMu": a.get("labelAreaMu"),
    } for a in rows]
    return {"total": len(items), "items": items}
