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
