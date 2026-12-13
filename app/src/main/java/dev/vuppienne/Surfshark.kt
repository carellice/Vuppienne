package dev.vuppienne

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import org.json.JSONArray

/** Surfshark's server list and the WireGuard config built from a private key, for manual setup. */
object Surfshark {
    data class Server(val country: String, val code: String, val location: String, val host: String, val publicKey: String) {
        val label get() = "${flag(code)} $country · $location"
    }

    @Volatile var servers: List<Server> = emptyList()
        private set

    /** Public list of Surfshark's WireGuard servers (blocking; call off the main thread). */
    fun load(): List<Server> {
        if (servers.isNotEmpty()) return servers
        val conn = URL("https://api.surfshark.com/v4/server/clusters/generic").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        val json = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        servers = (0 until json.length()).map { json.getJSONObject(it) }
            .filter { it.optString("pubKey").isNotEmpty() && it.optString("connectionName").isNotEmpty() }
            .map { Server(it.optString("country"), it.optString("countryCode"), it.optString("location"), it.getString("connectionName"), it.getString("pubKey")) }
            .sortedWith(compareBy({ it.country }, { it.location }))
        return servers
    }

    // Surfshark's manual WireGuard setup: same address and DNS for every account
    fun conf(privateKey: String, server: Server) = """
        [Interface]
        PrivateKey = ${privateKey.trim()}
        Address = 10.14.0.2/16
        DNS = 162.252.172.57, 149.154.159.92

        [Peer]
        PublicKey = ${server.publicKey}
        AllowedIPs = 0.0.0.0/0
        Endpoint = ${server.host}:51820
    """.trimIndent() + "\n"

    fun keyOf(conf: String?): String? = conf?.let { Regex("""(?im)^\s*PrivateKey\s*=\s*(\S+)""").find(it)?.groupValues?.get(1) }
    fun hostOf(conf: String?): String? = conf?.let { Regex("""(?im)^\s*Endpoint\s*=\s*([^:\s]+)""").find(it)?.groupValues?.get(1) }

    /** "🇮🇹 Italia" from a server host like it-mil.prod.surfshark.com (Surfshark writes the UK as uk). */
    fun country(host: String?): String? {
        val code = host?.substringBefore('-')?.uppercase()?.takeIf { it.length == 2 }?.let { if (it == "UK") "GB" else it } ?: return null
        val name = Locale("", code).getDisplayCountry(Locale.ITALIAN).takeIf { it.isNotBlank() && it != code } ?: return null
        return "${flag(code)} $name"
    }

    private fun flag(code: String) = if (code.length == 2) code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "🌐"
}
