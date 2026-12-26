package dev.vuppienne

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import org.json.JSONArray

/** Surfshark's server list and the WireGuard config built from a private key, for manual setup. */
object Surfshark {
    data class Server(val country: String, val code: String, val location: String, val host: String, val publicKey: String, val load: Int = 0) {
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
            .map { Server(it.optString("country"), it.optString("countryCode"), it.optString("location"), it.getString("connectionName"), it.getString("pubKey"), it.optInt("load")) }
            .sortedWith(compareBy({ it.country }, { it.location }))
        return servers
    }

    /** One entry per country, for the "exclude countries" choice. */
    fun countries(list: List<Server> = servers) = list.distinctBy { it.code }.map { it.code to "${flag(it.code)} ${it.country}" }

    /**
     * The fastest server, like Surfshark's own "Fastest server": the shortest TCP connect time to each server
     * (WireGuard's UDP can't be timed without a handshake), skipping busy ones (load 85+) and the excluded countries.
     * Blocking: call off the main thread, with Surfshark off, or the times go through the tunnel.
     * [exclude]: country codes separated by commas, like "IT,FR".
     */
    fun fastest(exclude: String?): Server {
        val skip = codes(exclude)
        val pool = load().filter { it.code.uppercase() !in skip }
        val candidates = pool.filter { it.load < 85 }.ifEmpty { pool }
        val executor = java.util.concurrent.Executors.newFixedThreadPool(32)
        try {
            val times = executor.invokeAll(candidates.map { s -> java.util.concurrent.Callable { s to connectMs(s.host) } })
                .mapNotNull { runCatching { it.get() }.getOrNull() }
            return times.filter { it.second != null }.minWithOrNull(compareBy({ it.second }, { it.first.load }))?.first
                ?: throw Exception("Nessun server Surfshark raggiungibile")
        } finally { executor.shutdownNow() }
    }

    /** "IT,fr" -> {IT, FR}. */
    fun codes(list: String?) = list.orEmpty().split(',').map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()

    // Port 1443 is Surfshark's OpenVPN TCP: it answers on every server. DNS is resolved first, so only the connect counts.
    private fun connectMs(host: String): Long? = runCatching {
        val address = java.net.InetAddress.getByName(host)
        java.net.Socket().use { socket ->
            val start = System.nanoTime()
            socket.connect(java.net.InetSocketAddress(address, 1443), 2_000)
            (System.nanoTime() - start) / 1_000_000
        }
    }.getOrNull()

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

    /** "🇮🇹 Italia" from a server host like it-mil.prod.surfshark.com. */
    fun country(host: String?): String? = countryOf(host?.substringBefore('-'))

    /**
     * "🇮🇹 Italia" from a Proton VPN config: its peer comment names the server, like "# IT#12" (Secure Core: "# CH-IT#1").
     * A free server ("# NL-FREE#160") is slow even with a paid plan, so the text says it.
     */
    fun protonCountry(conf: String?): String? {
        val (code, free) = Regex("""(?m)^\s*#\s*(?:[A-Za-z]{2}-)?([A-Za-z]{2})(-FREE)?#\d+""").find(conf.orEmpty())?.destructured ?: return null
        return countryOf(code)?.let { if (free.isEmpty()) it else "$it · server gratuito" }
    }

    // Surfshark and Proton write the UK as uk
    private fun countryOf(raw: String?): String? {
        val code = raw?.uppercase()?.takeIf { it.length == 2 }?.let { if (it == "UK") "GB" else it } ?: return null
        val name = Locale("", code).getDisplayCountry(Locale.ITALIAN).takeIf { it.isNotBlank() && it != code } ?: return null
        return "${flag(code)} $name"
    }

    private fun flag(code: String) = if (code.length == 2) code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "🌐"
}
