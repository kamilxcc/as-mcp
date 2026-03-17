# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Two-component system that lets Claude Code query Android Studio's Fernflower decompiler:

1. **`~/code/as-mcp-plugin/`** — IntelliJ Platform plugin (Kotlin/Gradle) that embeds a Java `HttpServer` on port 8652 inside Android Studio, exposing PSI-based decompile/search/methods endpoints.
2. **`~/code/as-mcp-server/`** — Python FastMCP server that wraps those HTTP calls as MCP tools consumed by Claude Code via stdio transport.

## Build Commands (Plugin)

```bash
# Compile
./gradlew compileKotlin

# Build distributable zip (skip searchable options to avoid launching a second IDE instance)
./gradlew buildPlugin -x buildSearchableOptions
# Output: build/distributions/as-mcp-plugin-1.0.0.zip

# Run sandbox IDE for development/testing (downloads ~600MB IntelliJ 2024.2 on first run)
./gradlew runIde
```

> **Important:** The Gradle wrapper is pinned to Gradle 8.9 (`gradle/wrapper/gradle-wrapper.properties`). System Gradle (Homebrew default 9.4) is incompatible with `org.jetbrains.intellij` 1.17.4 — always use `./gradlew`.

## Python MCP Server

```bash
cd ~/code/as-mcp-server
# Install dependencies (requires Python 3.10+; use the venv)
.venv/bin/pip install -r requirements.txt

# Run manually for testing
.venv/bin/python3.12 server.py
```

The venv uses `/Users/kamilxiao/code/as-mcp-server/.venv/bin/python3.12` (Homebrew Python 3.12). This path is hardcoded in `~/.claude/settings.json` under `mcpServers.android-studio`.

## Architecture

### Plugin Side (`as-mcp-plugin`)

```
AsHttpServerStartupActivity   ← postStartupActivity (StartupActivity.DumbAware)
    └─ forces eager init of ↓
AsHttpServerService           ← projectService (Disposable)
    ├─ HttpServer on :8652
    ├─ /decompile  → DecompileHandler
    ├─ /search     → SearchHandler
    ├─ /methods    → MethodsHandler
    └─ /health     → inline lambda
```

**Key design decisions:**
- `projectService` is lazy-loaded by default; `AsHttpServerStartupActivity` calls `project.getService(AsHttpServerService::class.java)` on project open to force instantiation.
- All PSI access is wrapped in `runReadAction { }`.
- `DecompileHandler` uses `JavaPsiFacade.findClass(..., ProjectScope.getLibrariesScope(project))` — IntelliJ transparently uses sources JARs if attached, otherwise Fernflower decompiles.
- `HttpUtils.kt` provides `parseQuery()`, `sendText()`, `sendJson()` extension functions on `HttpExchange`.

### MCP Server Side (`as-mcp-server`)

Three FastMCP tools → HTTP GET to `localhost:8652`:
- `get_class_source(class_name)` → `/decompile?class=`
- `search_classes(keyword)` → `/search?q=`
- `get_methods_of_class(class_name)` → `/methods?class=`

## Installing to Android Studio

After `buildPlugin`, install the zip via **Settings → Plugins → Install Plugin from Disk** in Android Studio. On project open, `AsHttpServerStartupActivity` will bind port 8652 automatically.

## Port Conflict Warning

Only one process can own port 8652. If `./gradlew runIde` sandbox is running, the real Android Studio plugin cannot bind. Kill the sandbox IDE process before testing with real AS, or vice versa.
