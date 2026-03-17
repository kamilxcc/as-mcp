#!/usr/bin/env python3
"""
AS MCP Server
将 Android Studio HTTP 接口包装为 MCP 工具，供 Claude Code 调用。
"""

import httpx
from fastmcp import FastMCP

mcp = FastMCP("Android Studio Decompiler")

AS_BASE_URL = "http://localhost:8652"


@mcp.tool()
def get_class_source(class_name: str) -> str:
    """获取依赖库类的源码（有 sources JAR 则返回原始源码，否则返回 Fernflower 反编译结果）。

    Args:
        class_name: 全限定类名，如 com.tencent.biz.richframework.ioc.RFWIocInterfaceCenter
    Returns:
        Java/Kotlin 源码字符串
    """
    try:
        r = httpx.get(f"{AS_BASE_URL}/decompile", params={"class": class_name}, timeout=15)
        if r.status_code == 404:
            return f"[NOT FOUND] Class not found in project libraries: {class_name}"
        r.raise_for_status()
        return r.text
    except httpx.ConnectError:
        return "[ERROR] Cannot connect to Android Studio. Make sure AS is running with the AS-MCP plugin installed."


@mcp.tool()
def search_classes(keyword: str) -> list[str]:
    """按类名关键词搜索依赖库中的类（大小写不敏感，最多返回 50 个）。

    Args:
        keyword: 类名关键词，如 "RFWAppUtil" 或 "IocInterface"
    Returns:
        匹配的全限定类名列表
    """
    try:
        r = httpx.get(f"{AS_BASE_URL}/search", params={"q": keyword}, timeout=10)
        r.raise_for_status()
        return r.json()
    except httpx.ConnectError:
        return ["[ERROR] Cannot connect to Android Studio."]


@mcp.tool()
def get_methods_of_class(class_name: str) -> list[str]:
    """列出依赖库类的所有方法签名。

    Args:
        class_name: 全限定类名，如 com.tencent.biz.richframework.ioc.RFWIocInterfaceCenter
    Returns:
        方法签名列表，格式："ReturnType methodName(ParamType paramName)"
    """
    try:
        r = httpx.get(f"{AS_BASE_URL}/methods", params={"class": class_name}, timeout=10)
        r.raise_for_status()
        return r.json()
    except httpx.ConnectError:
        return ["[ERROR] Cannot connect to Android Studio."]


if __name__ == "__main__":
    mcp.run()
