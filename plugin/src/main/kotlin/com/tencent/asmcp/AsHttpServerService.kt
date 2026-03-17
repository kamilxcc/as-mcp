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
