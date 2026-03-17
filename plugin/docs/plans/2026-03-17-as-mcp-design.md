# Android Studio MCP Plugin — Design Doc

**Date:** 2026-03-17
**Status:** Approved

---

## Goal

让 Claude Code 能通过 MCP 直接调用 Android Studio 的 Fernflower 反编译能力，查询当前项目依赖库（AAR/JAR）的源码，替代手动找 sources jar / jadx 的流程。

---

## Architecture

```
Claude Code
    │  stdio (MCP)
    ▼
Python FastMCP Server (as-mcp-server)
    │  HTTP localhost:8652
    ▼
AS IntelliJ Plugin (embedded HTTP Server)
    │  IntelliJ PSI API
    ▼
Project dependency libraries (sources JAR preferred / Fernflower fallback)
```

---

## Components

### 1. as-mcp-plugin (Kotlin, IntelliJ Platform)

**Lifecycle:**
`ProjectActivity` — starts Javalin HTTP server on port 8652 when project opens, stops on project close.

**HTTP Endpoints:**

| Endpoint | Query Param | Returns |
|----------|-------------|---------|
| `GET /decompile` | `class=<FQN>` | Source code string |
| `GET /search` | `q=<keyword>` | JSON array of matching FQNs |
| `GET /methods` | `class=<FQN>` | JSON array of method signatures |

**Key PSI APIs:**
```kotlin
// Class lookup (library scope only)
val psiClass = JavaPsiFacade.getInstance(project)
    .findClass(className, ProjectScope.getLibrariesScope(project))

// Source text — IntelliJ auto-uses sources JAR when available, Fernflower otherwise
val source = psiClass?.containingFile?.text

// Search classes by name
AllClassesSearch.search(pattern, project, ProjectScope.getLibrariesScope(project))

// List methods
psiClass?.methods?.map { it.hierarchicalMethodSignature.toString() }
```

**Dependencies (build.gradle.kts):**
- `intellij { version = "2024.2" }`
- `implementation("io.javalin:javalin:6.x")`

### 2. as-mcp-server (Python, FastMCP)

**3 MCP tools:**
```python
get_class_source(class_name: str)     # GET /decompile?class=...
search_classes(keyword: str)          # GET /search?q=...
get_methods_of_class(class_name: str) # GET /methods?class=...
```

**Structure:**
```
as-mcp-server/
  server.py        # FastMCP entry point + tool registration
  requirements.txt # fastmcp, httpx
```

**Claude Code MCP config (~/.claude/claude.json):**
```json
{
  "mcpServers": {
    "android-studio": {
      "command": "python",
      "args": ["/Users/kamilxiao/code/as-mcp-server/server.py"]
    }
  }
}
```

---

## Project Structure

```
~/code/
  as-mcp-plugin/          ← IntelliJ Platform Gradle project
    src/main/kotlin/com/tencent/asmcp/
      AsHttpServerActivity.kt
      handlers/
        DecompileHandler.kt
        SearchHandler.kt
        MethodsHandler.kt
    src/main/resources/META-INF/plugin.xml
    build.gradle.kts
    settings.gradle.kts

  as-mcp-server/           ← Python project
    server.py
    requirements.txt
```

---

## Port Allocation

| Tool | Port |
|------|------|
| jadx-ai-mcp | 8650 |
| as-mcp-plugin | 8652 |

---

## Out of Scope

- Business source code (only library dependencies)
- Kotlin decompilation differences (handled transparently by PSI)
- Multi-project support (single AS project at a time)
