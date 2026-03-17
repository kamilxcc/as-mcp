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
