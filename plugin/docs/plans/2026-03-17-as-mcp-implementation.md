# AS MCP Plugin Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 构建 Android Studio IntelliJ 插件 + Python FastMCP Server，让 Claude Code 能直接调用 AS Fernflower 反编译依赖库的类源码。

**Architecture:** AS Plugin 内嵌 Java HttpServer（端口 8652），通过 IntelliJ PSI API 查询依赖库类；Python FastMCP Server 包装 HTTP 调用暴露 MCP 工具给 Claude Code。

**Tech Stack:** Kotlin, IntelliJ Platform Gradle Plugin 1.17.4, Java HttpServer (JDK built-in), Python 3.10+, FastMCP, httpx

---

## 项目目录

```
~/code/as-mcp-plugin/          ← 本任务的 IntelliJ 插件项目
~/code/as-mcp-server/          ← Python MCP Server 项目（Task 10 新建）
```

---

### Task 1: 搭建 Gradle 项目骨架

**Files:**
- Create: `~/code/as-mcp-plugin/settings.gradle.kts`
- Create: `~/code/as-mcp-plugin/build.gradle.kts`
- Create: `~/code/as-mcp-plugin/gradle/wrapper/gradle-wrapper.properties`

**Step 1: 创建 settings.gradle.kts**

```kotlin
// ~/code/as-mcp-plugin/settings.gradle.kts
rootProject.name = "as-mcp-plugin"
```

**Step 2: 创建 build.gradle.kts**

```kotlin
// ~/code/as-mcp-plugin/build.gradle.kts
plugins {
    id("org.jetbrains.intellij") version "1.17.4"
    kotlin("jvm") version "1.9.25"
}

group = "com.tencent.asmcp"
version = "1.0.0"

repositories {
    mavenCentral()
}

intellij {
    version.set("2024.2")
    type.set("IC")  // IntelliJ IDEA Community，兼容 Android Studio
    plugins.set(listOf("com.intellij.java"))  // 提供 JavaPsiFacade、PsiShortNamesCache 等 API
}

kotlin {
    jvmToolchain(17)
}

tasks {
    patchPluginXml {
        sinceBuild.set("242")
        untilBuild.set("243.*")
    }
}
```

**Step 3: 创建 gradle-wrapper.properties**

```properties
# ~/code/as-mcp-plugin/gradle/wrapper/gradle-wrapper.properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
```

**Step 4: 生成 Gradle Wrapper**

```bash
cd ~/code/as-mcp-plugin
gradle wrapper --gradle-version 8.9
```

预期：生成 `gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar`

**Step 5: 验证 Gradle 配置可解析**

```bash
cd ~/code/as-mcp-plugin
./gradlew tasks --dry-run 2>&1 | head -20
```

预期：输出任务列表，无 BUILD FAILED

---

### Task 2: 创建 plugin.xml

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/resources/META-INF/plugin.xml`

**Step 1: 创建目录并写入 plugin.xml**

```xml
<!-- ~/code/as-mcp-plugin/src/main/resources/META-INF/plugin.xml -->
<idea-plugin>
    <id>com.tencent.asmcp</id>
    <name>AS MCP Server</name>
    <version>1.0.0</version>
    <vendor>tencent</vendor>
    <description>Exposes Android Studio Fernflower decompiler via HTTP for MCP integration with Claude Code.</description>

    <idea-version since-build="242" until-build="243.*"/>

    <depends>com.intellij.modules.platform</depends>
    <depends>com.intellij.java</depends>

    <extensions defaultExtensionNs="com.intellij">
        <!-- projectService 在项目打开时自动实例化，关闭时自动 dispose，用于管理 HTTP server 生命周期 -->
        <projectService serviceImplementation="com.tencent.asmcp.AsHttpServerService"/>
    </extensions>
</idea-plugin>
```

**Step 2: 验证目录结构**

```bash
find ~/code/as-mcp-plugin/src -type f
```

预期输出：
```
.../src/main/resources/META-INF/plugin.xml
```

---

### Task 3: 实现 HttpUtils（共用工具方法）

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/HttpUtils.kt`

**Step 1: 创建目录**

```bash
mkdir -p ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers
```

**Step 2: 创建 HttpUtils.kt**

```kotlin
// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/HttpUtils.kt
package com.tencent.asmcp

import com.sun.net.httpserver.HttpExchange
import java.net.URLDecoder

/**
 * 解析 HTTP query string，如 "class=com.foo.Bar&other=val"
 * 返回 Map<String, String>
 */
fun parseQuery(query: String?): Map<String, String> {
    if (query.isNullOrBlank()) return emptyMap()
    return query.split("&").mapNotNull { part ->
        val idx = part.indexOf('=')
        if (idx < 0) null
        else part.substring(0, idx) to URLDecoder.decode(part.substring(idx + 1), "UTF-8")
    }.toMap()
}

/**
 * 向 HttpExchange 写回文本响应
 */
fun HttpExchange.sendText(statusCode: Int, body: String) {
    val bytes = body.toByteArray(Charsets.UTF_8)
    responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
    sendResponseHeaders(statusCode, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}

/**
 * 向 HttpExchange 写回 JSON 响应
 */
fun HttpExchange.sendJson(statusCode: Int, body: String) {
    val bytes = body.toByteArray(Charsets.UTF_8)
    responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    sendResponseHeaders(statusCode, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}
```

---

### Task 4: 实现 DecompileHandler

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/DecompileHandler.kt`

**Step 1: 创建 DecompileHandler.kt**

```kotlin
// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/DecompileHandler.kt
package com.tencent.asmcp.handlers

import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.project.Project
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.search.ProjectScope
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.tencent.asmcp.parseQuery
import com.tencent.asmcp.sendJson
import com.tencent.asmcp.sendText

/**
 * GET /decompile?class=com.foo.Bar
 *
 * 通过 IntelliJ PSI 查找类并返回其源码文本。
 * IntelliJ 会自动优先使用 sources JAR（若已配置），否则走 Fernflower 反编译。
 * 查找范围限定为 libraries scope，不包含业务源码。
 */
class DecompileHandler(private val project: Project) : HttpHandler {

    override fun handle(exchange: HttpExchange) {
        val params = parseQuery(exchange.requestURI.query)
        val className = params["class"]
        if (className.isNullOrBlank()) {
            exchange.sendJson(400, """{"error":"missing 'class' query param"}""")
            return
        }

        val source: String? = runReadAction {
            JavaPsiFacade.getInstance(project)
                .findClass(className, ProjectScope.getLibrariesScope(project))
                ?.containingFile
                ?.text
        }

        if (source == null) {
            exchange.sendJson(404, """{"error":"class not found: $className"}""")
            return
        }

        exchange.sendText(200, source)
    }
}
```

---

### Task 5: 实现 SearchHandler

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/SearchHandler.kt`

**Step 1: 创建 SearchHandler.kt**

```kotlin
// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/SearchHandler.kt
package com.tencent.asmcp.handlers

import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.project.Project
import com.intellij.psi.search.ProjectScope
import com.intellij.psi.search.PsiShortNamesCache
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.tencent.asmcp.parseQuery
import com.tencent.asmcp.sendJson

/**
 * GET /search?q=RFWAppUtil
 *
 * 在依赖库 scope 内按 short class name 关键词搜索，返回匹配的全限定类名列表（最多 50 个）。
 * 使用 IntelliJ 已建好的 PsiShortNamesCache 索引，速度快。
 */
class SearchHandler(private val project: Project) : HttpHandler {

    override fun handle(exchange: HttpExchange) {
        val params = parseQuery(exchange.requestURI.query)
        val keyword = params["q"]
        if (keyword.isNullOrBlank()) {
            exchange.sendJson(400, """{"error":"missing 'q' query param"}""")
            return
        }

        val results: List<String> = runReadAction {
            val scope = ProjectScope.getLibrariesScope(project)
            val cache = PsiShortNamesCache.getInstance(project)
            cache.allClassNames                                     // 所有 short name（已索引，快速）
                .filter { it.contains(keyword, ignoreCase = true) } // 按关键词过滤
                .take(50)                                           // 限制防止爆炸
                .flatMap { shortName ->
                    cache.getClassesByName(shortName, scope)
                        .mapNotNull { it.qualifiedName }
                }
        }

        val json = results.joinToString(",", "[", "]") { "\"${it.replace("\"", "\\\"")}\"" }
        exchange.sendJson(200, json)
    }
}
```

---

### Task 6: 实现 MethodsHandler

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/MethodsHandler.kt`

**Step 1: 创建 MethodsHandler.kt**

```kotlin
// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/handlers/MethodsHandler.kt
package com.tencent.asmcp.handlers

import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.project.Project
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.search.ProjectScope
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.tencent.asmcp.parseQuery
import com.tencent.asmcp.sendJson

/**
 * GET /methods?class=com.foo.Bar
 *
 * 返回该类所有方法签名，格式：
 * ["ReturnType methodName(ParamType paramName, ...)", ...]
 */
class MethodsHandler(private val project: Project) : HttpHandler {

    override fun handle(exchange: HttpExchange) {
        val params = parseQuery(exchange.requestURI.query)
        val className = params["class"]
        if (className.isNullOrBlank()) {
            exchange.sendJson(400, """{"error":"missing 'class' query param"}""")
            return
        }

        val methods: List<String> = runReadAction {
            JavaPsiFacade.getInstance(project)
                .findClass(className, ProjectScope.getLibrariesScope(project))
                ?.methods
                ?.map { method ->
                    val returnType = method.returnType?.presentableText ?: "void"
                    val params = method.parameterList.parameters.joinToString(", ") { p ->
                        "${p.type.presentableText} ${p.name}"
                    }
                    "$returnType ${method.name}($params)"
                }
                ?: emptyList()
        }

        val json = methods.joinToString(",", "[", "]") { "\"${it.replace("\"", "\\\"")}\"" }
        exchange.sendJson(200, json)
    }
}
```

---

### Task 7: 实现 AsHttpServerService（HTTP 服务器生命周期管理）

**Files:**
- Create: `~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/AsHttpServerService.kt`

**Step 1: 创建 AsHttpServerService.kt**

```kotlin
// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/AsHttpServerService.kt
package com.tencent.asmcp

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.sun.net.httpserver.HttpServer
import com.tencent.asmcp.handlers.DecompileHandler
import com.tencent.asmcp.handlers.MethodsHandler
import com.tencent.asmcp.handlers.SearchHandler
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/**
 * ProjectService：项目打开时自动实例化，关闭时自动 dispose。
 * 管理内嵌 HTTP 服务器的完整生命周期。
 */
class AsHttpServerService(project: Project) : Disposable {

    companion object {
        const val PORT = 8652
    }

    private val log = thisLogger()
    private val server: HttpServer = HttpServer.create(InetSocketAddress(PORT), 0).also { s ->
        s.createContext("/decompile", DecompileHandler(project))
        s.createContext("/search", SearchHandler(project))
        s.createContext("/methods", MethodsHandler(project))
        s.createContext("/health") { exchange ->
            exchange.sendJson(200, """{"status":"ok","port":$PORT}""")
        }
        s.executor = Executors.newFixedThreadPool(4)
        s.start()
        log.info("[AS-MCP] HTTP server started on port $PORT")
    }

    override fun dispose() {
        server.stop(1)
        log.info("[AS-MCP] HTTP server stopped")
    }
}
```

---

### Task 8: 沙盒 IDE 内验证插件能启动

**Step 1: 启动沙盒 IDE（下载 IntelliJ IDEA Community 2024.2 + 安装插件）**

```bash
cd ~/code/as-mcp-plugin
./gradlew runIde
```

预期：启动 IntelliJ IDEA 沙盒，控制台出现 `[AS-MCP] HTTP server started on port 8652`

> 首次运行需下载 IntelliJ 2024.2（约 600MB），耐心等待。

**Step 2: 验证 /health 端点**

打开沙盒 IDE 后，新开终端：

```bash
curl http://localhost:8652/health
```

预期输出：`{"status":"ok","port":8652}`

**Step 3: 验证 /search 端点**

```bash
curl "http://localhost:8652/search?q=ArrayList"
```

预期：返回包含 `java.util.ArrayList` 等的 JSON 数组

**Step 4: 验证 /decompile 端点**

```bash
curl "http://localhost:8652/decompile?class=java.util.ArrayList" | head -20
```

预期：返回 ArrayList 的源码或反编译代码

**Step 5: 关闭沙盒 IDE（Ctrl+C 终止 runIde 进程）**

---

### Task 9: 构建插件包并安装到 Android Studio

**Step 1: 构建插件 .zip 包**

```bash
cd ~/code/as-mcp-plugin
./gradlew buildPlugin
```

预期：`build/distributions/as-mcp-plugin-1.0.0.zip` 生成

**Step 2: 在 Android Studio 中安装插件**

1. 打开 Android Studio → Settings → Plugins
2. 点击齿轮图标 → "Install Plugin from Disk..."
3. 选择 `~/code/as-mcp-plugin/build/distributions/as-mcp-plugin-1.0.0.zip`
4. 点击 OK → 重启 AS

**Step 3: 打开 AndroidQQ 项目后验证**

```bash
curl http://localhost:8652/health
```

预期：`{"status":"ok","port":8652}`

**Step 4: 测试查询真实依赖类**

```bash
curl "http://localhost:8652/search?q=RFWIocInterfaceCenter"
curl "http://localhost:8652/decompile?class=com.tencent.biz.richframework.ioc.RFWIocInterfaceCenter" | head -30
```

预期：
- search 返回 `["com.tencent.biz.richframework.ioc.RFWIocInterfaceCenter"]`
- decompile 返回该类的源码（因为有 sources JAR，应与 Part 1 读到的一致）

---

### Task 10: 搭建 Python MCP Server

**Files:**
- Create: `~/code/as-mcp-server/server.py`
- Create: `~/code/as-mcp-server/requirements.txt`

**Step 1: 创建项目目录**

```bash
mkdir -p ~/code/as-mcp-server
```

**Step 2: 创建 requirements.txt**

```
fastmcp>=0.1.0
httpx>=0.27.0
```

**Step 3: 安装依赖**

```bash
cd ~/code/as-mcp-server
pip3 install -r requirements.txt
```

预期：成功安装 fastmcp 和 httpx

**Step 4: 创建 server.py**

```python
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
```

**Step 5: 验证 server.py 可运行**

确保 AS 开着且插件已安装，然后：

```bash
# 测试 stdio 模式能否启动（Ctrl+C 退出）
python3 ~/code/as-mcp-server/server.py
```

预期：没有报错启动（等待 MCP stdio 输入）

---

### Task 11: 配置 Claude Code MCP

**Files:**
- Create/Modify: `~/.claude/claude.json`

**Step 1: 检查现有配置**

```bash
cat ~/.claude/claude.json 2>/dev/null || echo "file not found"
```

**Step 2: 写入 MCP server 配置**

若文件不存在，创建：

```json
{
  "mcpServers": {
    "android-studio": {
      "command": "python3",
      "args": ["/Users/kamilxiao/code/as-mcp-server/server.py"]
    }
  }
}
```

若文件已存在且有其他配置，在 `mcpServers` 字段中添加 `android-studio` 条目。

**Step 3: 验证配置格式**

```bash
python3 -c "import json; json.load(open('$HOME/.claude/claude.json')); print('JSON valid')"
```

预期：`JSON valid`

**Step 4: 重启 Claude Code**

退出并重新打开 Claude Code session，确认 MCP server 已加载。

---

### Task 12: 端到端验证

**Step 1: 确认 AS 已打开 AndroidQQ 项目，插件已安装**

```bash
curl http://localhost:8652/health
```

预期：`{"status":"ok","port":8652}`

**Step 2: 在 Claude Code 中直接调用（新 session）**

在新的 Claude Code session 中输入：

```
帮我分析下 com.tencent.biz.richframework.util.RFWAppUtil 的实现
```

预期：Claude 通过 `get_class_source` MCP tool 直接拿到源码并分析，不再需要手动找 sources JAR。

**Step 3: 验证 sources JAR 优先**

观察 `get_class_source` 返回的内容：
- 若有原始注释、原始变量名 → sources JAR 生效 ✓
- 若只有反编译变量名（`var0`、`param1`）→ Fernflower 生效（sources JAR 不存在）

---

## 完成标准

- [ ] `curl http://localhost:8652/health` 返回 200
- [ ] `search_classes("RFWIocInterfaceCenter")` 返回正确 FQN
- [ ] `get_class_source("com.tencent.biz.richframework.ioc.RFWIocInterfaceCenter")` 返回与 sources JAR 一致的源码
- [ ] Claude Code 新 session 中无需手动操作即可查询任意依赖类
