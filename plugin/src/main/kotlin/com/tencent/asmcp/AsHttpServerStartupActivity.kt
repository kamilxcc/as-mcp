// ~/code/as-mcp-plugin/src/main/kotlin/com/tencent/asmcp/AsHttpServerStartupActivity.kt
package com.tencent.asmcp

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity

/**
 * 项目打开后主动触发 AsHttpServerService 实例化（因为 projectService 默认懒加载）。
 */
class AsHttpServerStartupActivity : StartupActivity.DumbAware {
    override fun runActivity(project: Project) {
        System.err.println("[AS-MCP-STDERR] StartupActivity ENTER for project: ${project.name}")
        try {
            project.getService(AsHttpServerService::class.java)
            System.err.println("[AS-MCP-STDERR] StartupActivity: service initialized OK")
            thisLogger().info("[AS-MCP] HTTP server startup activity completed for: ${project.name}")
        } catch (e: Exception) {
            System.err.println("[AS-MCP-STDERR] StartupActivity FAILED: ${e}")
            thisLogger().error("[AS-MCP] Failed to start HTTP server", e)
        }
    }
}
