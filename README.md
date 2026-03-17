# AS-MCP

让 Claude Code 通过 MCP 直接调用 Android Studio 的 Fernflower 反编译能力，查询当前项目依赖库（AAR/JAR）的源码。

## 架构

```
Claude Code
    │  stdio (MCP)
    ▼
Python FastMCP Server (server/)
    │  HTTP localhost:8652
    ▼
AS IntelliJ Plugin (plugin/)
    │  IntelliJ PSI API
    ▼
项目依赖库（sources JAR 优先 / Fernflower 反编译兜底）
```

## 安装步骤

### 1. 安装 Android Studio 插件

**方式 A：自行构建**

```bash
cd plugin
./gradlew buildPlugin -x buildSearchableOptions
# 产物：plugin/build/distributions/as-mcp-plugin-1.0.0.zip
```

**方式 B：下载 Release**

从 [Releases](../../releases) 页面下载最新的 `as-mcp-plugin-*.zip`。

然后在 Android Studio 中安装：**Settings → Plugins → ⚙️ → Install Plugin from Disk**，选择上述 zip 文件，重启 Android Studio。

重启后打开任意项目，插件会自动在 `localhost:8652` 启动 HTTP 服务。

### 2. 配置 Python MCP Server

要求：Python 3.10+

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
```

### 3. 配置 Claude Code

在 `~/.claude/settings.json` 的 `mcpServers` 中添加：

```json
{
  "mcpServers": {
    "android-studio": {
      "command": "/path/to/as-mcp/server/.venv/bin/python",
      "args": ["/path/to/as-mcp/server/server.py"]
    }
  }
}
```

将 `/path/to/as-mcp` 替换为本仓库的实际路径。

### 4. 安装 Claude Code Skill（可选但推荐）

将 skill 复制到 Claude Code 的 skills 目录，让 Claude 知道何时以及如何使用这套工具：

```bash
cp -r skill/read-aar-source ~/.claude/skills/
```

## 验证安装

打开 Android Studio 并加载一个 Android 项目后，测试插件是否正常运行：

```bash
curl http://localhost:8652/health
```

应返回 `OK`。

## MCP 工具说明

安装完成后，Claude Code 可使用以下三个工具：

| 工具 | 说明 |
|------|------|
| `get_class_source(class_name)` | 获取依赖库类的源码（有 sources JAR 则返回原始源码，否则返回反编译结果） |
| `search_classes(keyword)` | 按类名关键词搜索依赖库中的类（最多返回 50 个） |
| `get_methods_of_class(class_name)` | 列出依赖库类的所有方法签名 |

## 注意事项

- 端口 8652 同时只能有一个进程占用。`./gradlew runIde` 沙箱 IDE 运行时，真实 Android Studio 无法绑定该端口，反之亦然。
- 插件只查询**依赖库**中的类（AAR/JAR），不涉及业务源码。
- 每次只支持一个 Android Studio 项目（单项目模式）。

## 项目结构

```
as-mcp/
  plugin/          # IntelliJ Platform 插件（Kotlin/Gradle）
  server/          # Python FastMCP Server
    server.py
    requirements.txt
  skill/           # Claude Code Skill
    read-aar-source/
      SKILL.md
```
