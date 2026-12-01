"""`novelty mcp`: a stdio MCP server for Claude Code, Codex or any MCP client.

A thin bridge to a running explorer (`novelty serve`), which owns the corpus, the models and the GPU.
Each tool call is POSTed to <url>/api/tool/<name>. Server tools work headless; interface tools drive
the explorer page called --page (a Field box's page is `field-<box uid>`), else the page most recently
used in a browser.
"""

import asyncio
import json
import os
import urllib.error
import urllib.parse
import urllib.request

import anyio
import mcp.types as T
from mcp.server.lowlevel import Server
from mcp.server.stdio import stdio_server

URL = os.environ.get("NOVELTY_URL", "http://127.0.0.1:8077")
PAGE = os.environ.get("NOVELTY_PAGE", "")


def _http(method, path, body=None, timeout=900):
    req = urllib.request.Request(URL.rstrip("/") + path, method=method,
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"content-type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read())


async def _get_tools():
    try:
        return await asyncio.to_thread(_http, "GET", "/api/tools", None, 20)
    except Exception:
        # explorer not up yet: describe the tools anyway, calls will say what's wrong
        from .chat import MCP_INSTRUCTIONS, tool_specs
        return {"instructions": MCP_INSTRUCTIONS,
                "tools": [{"name": n, "description": d, "inputSchema": s} for n, d, s, _ in tool_specs()]}


def _block(c):
    if c.get("type") == "image":
        return T.ImageContent(type="image", data=c["data"], mimeType=c["mimeType"])
    return T.TextContent(type="text", text=c.get("text", ""))


async def on_list_tools(ctx, params):
    spec = await _get_tools()
    return T.ListToolsResult(tools=[T.Tool(name=t["name"], description=t["description"], inputSchema=t["inputSchema"])
                                    for t in spec["tools"]])


async def on_call_tool(ctx, params):
    try:
        path = f"/api/tool/{params.name}" + (f"?page={urllib.parse.quote(PAGE)}" if PAGE else "")
        r = await asyncio.to_thread(_http, "POST", path, params.arguments or {})
    except urllib.error.URLError as e:
        return T.CallToolResult(content=[T.TextContent(type="text", text=f"error: the novelty explorer is not reachable at "
                                                       f"{URL} ({e.reason}); start it with `novelty serve`")], isError=True)
    return T.CallToolResult(content=[_block(c) for c in r.get("content", [])], isError=bool(r.get("is_error")))


def run(url=None, page=None):
    global URL, PAGE
    URL = url or URL
    PAGE = page or PAGE

    async def main():
        spec = await _get_tools()
        server = Server("novelty", instructions=spec.get("instructions"), on_list_tools=on_list_tools, on_call_tool=on_call_tool)
        async with stdio_server() as (rd, wr):
            await server.run(rd, wr, server.create_initialization_options())

    anyio.run(main)
