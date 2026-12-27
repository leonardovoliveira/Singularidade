package br.com.singularidade

import java.net.URL

/** O token só pode trafegar sem criptografia (http) em redes privadas. */
object Security {
    fun allowed(address: String): Boolean {
        val url = runCatching { URL(address) }.getOrNull() ?: return false
        if (url.userInfo != null) return false
        val host = url.host.lowercase().removePrefix("[").removeSuffix("]")
        if (host.isEmpty()) return false
        return url.protocol == "https" || (url.protocol == "http" && isPrivate(host))
    }

    private fun isPrivate(host: String): Boolean {
        if (':' in host) return host == "::1" || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80:")
        val parts = host.split(".")
        val ip = parts.mapNotNull { it.toIntOrNull() }
        if (ip.size == 4 && parts.size == 4 && ip.all { it in 0..255 }) {
            val (a, b) = ip
            return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
                (a == 100 && b in 64..127) // Tailscale
        }
        // nome sem ponto (e que não é um número) ou de rede local
        if (parts.size == 1) return host.any { it.isLetter() } && !host.startsWith("0x")
        return listOf(".local", ".lan", ".home.arpa", ".internal", ".ts.net").any { host.endsWith(it) }
    }
}
