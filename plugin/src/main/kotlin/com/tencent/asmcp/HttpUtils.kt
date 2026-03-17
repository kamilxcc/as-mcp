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
