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
