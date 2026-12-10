package com.qqmusictv.media

import java.net.URI

/**
 * Validates LAN web-server Origin headers so arbitrary external web pages cannot
 * issue cross-origin state-mutating POSTs (CSRF) or read live diagnostic streams.
 */
internal object WebServerSecurity {

    fun extractHost(rawUrlOrHost: String?): String? {
        val raw = rawUrlOrHost?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            if (raw.contains("://")) URI(raw).host
            else URI("http://$raw").host
        }.getOrNull()?.lowercase()?.trim('[', ']')
    }

    fun isAllowedLanOrigin(
        origin: String?,
        hostHeader: String?,
        serverLanIp: String?,
    ): Boolean {
        val originVal = origin?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val originHost = extractHost(originVal) ?: return false
        if (originHost == "localhost" || originHost == "127.0.0.1" || originHost == "::1") {
            return true
        }
        val reqHost = extractHost(hostHeader)
        if (reqHost != null && originHost == reqHost) return true
        val lanHost = serverLanIp?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (lanHost != null && originHost == lanHost) return true
        return false
    }

    fun corsHeaderFor(
        origin: String?,
        hostHeader: String?,
        serverLanIp: String?,
    ): String {
        val originVal = origin?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        return if (isAllowedLanOrigin(originVal, hostHeader, serverLanIp)) {
            "Access-Control-Allow-Origin: $originVal\r\nVary: Origin\r\n"
        } else {
            ""
        }
    }
}
