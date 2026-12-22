package com.seekit.siz

import java.net.URI

internal data class ModelEndpoint(val url: String, val model: String, val key: String, val local: Boolean) {
    val deepSeek get() = !local && URI(url).host.equals("api.deepseek.com", true)
    val configured get() = model.isNotBlank() && (!deepSeek || key.isNotBlank())

    companion object {
        fun localUrl(input: String): String {
            val uri = URI(input.trim())
            require(uri.scheme in setOf("http", "https") && uri.rawUserInfo == null &&
                uri.rawQuery == null && uri.rawFragment == null && (uri.port == -1 || uri.port in 1..65535))
            val host = uri.host ?: error("Missing host")
            val ip = host.split('.').mapNotNull { it.toIntOrNull() }
            require(host == "localhost" || host == "[::1]" || (ip.size == 4 && ip.joinToString(".") == host &&
                ip.all { it in 0..255 } && (ip[0] == 127 || ip[0] == 10 || (ip[0] == 172 && ip[1] in 16..31) ||
                (ip[0] == 192 && ip[1] == 168))))
            val base = input.trim().trimEnd('/')
            return when (uri.rawPath.trimEnd('/')) {
                "" -> "$base/v1/chat/completions"
                "/v1" -> "$base/chat/completions"
                "/v1/chat/completions" -> base
                else -> error("Expected an OpenAI-compatible endpoint")
            }
        }

        fun cloudUrl(input: String): String {
            val uri = URI(input.trim())
            require(uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null) { "Cloud endpoints require HTTPS" }
            return input.trim()
        }
    }
}
