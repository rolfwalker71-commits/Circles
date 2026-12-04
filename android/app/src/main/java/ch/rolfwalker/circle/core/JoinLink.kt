package ch.rolfwalker.circle.core

import java.net.URI
import java.net.URLDecoder

/** Content of an invitation: circle://join?server=<url>&code=<code> */
data class JoinLink(val server: String, val code: String) {
    val host: String get() = URI(server).host

    companion object {
        fun parse(text: String, allowHttp: Boolean): JoinLink? = runCatching {
            val uri = URI(text.trim())
            require(uri.scheme == "circle" && uri.host == "join")
            val query = uri.rawQuery.split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            val server = query.getValue("server").trimEnd('/')
            val code = query.getValue("code")
            val target = URI(server)
            require(target.scheme == "https" || (allowHttp && target.scheme == "http"))
            // No user info: "https://circles.example.ch@evil.example" must not look trustworthy.
            require(!target.host.isNullOrEmpty() && target.rawUserInfo == null)
            require(code.isNotEmpty() && code.length <= 100)
            JoinLink(server, code)
        }.getOrNull()
    }
}
