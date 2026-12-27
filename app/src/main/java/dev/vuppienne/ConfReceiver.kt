package dev.vuppienne

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * A one-page web server on the home network, for TVs without a file picker:
 * the phone opens the shown address and sends the Surfshark or Proton VPN .conf.
 * Runs only while the import dialog is open; the random path is the password.
 */
class ConfReceiver(private val onConf: (Setup) -> Unit) {
    /** A config to use; [fastest] as in Vpn.fastest; [other] is the one kept aside (Proton with Surfshark in use, or the reverse). */
    class Setup(val conf: String, val fastest: String? = null, val other: String? = null)

    /**
     * The posted form: a whole .conf (from "Copia dal telefono" also the fastest mode and the other saved VPN),
     * or a private key and a server from the list (or the fastest).
     */
    private fun setupFrom(form: Map<String, String>): Setup? {
        form["conf"]?.takeIf { it.isNotBlank() }?.let { return Setup(it, form["fastest"], form["other"]) }
        val key = form["key"]?.takeIf { it.isNotBlank() } ?: return null
        if (form["server"] == FASTEST) {
            val exclude = form["exclude"].orEmpty()
            return runCatching { Setup(Surfshark.conf(key, Surfshark.fastest(exclude.ifEmpty { null })), exclude) }.getOrNull()
        }
        val server = Surfshark.servers.firstOrNull { it.host == form["server"] } ?: return null
        return Setup(Surfshark.conf(key, server))
    }

    private val server = ServerSocket(0)
    private val token = ByteArray(9).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    val url: String? = lanAddress()?.let { "http://$it:${server.localPort}/$token" }

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { socket.use { handle(it) } }
            }
        }
    }

    private fun handle(socket: java.net.Socket) {
        socket.soTimeout = 15_000
        val input = socket.getInputStream().buffered()
        val request = generateSequence { readLine(input) }.takeWhile { it.isNotEmpty() }.toList()
        val (method, path) = request.firstOrNull()?.split(" ")?.let { it.getOrNull(0) to it.getOrNull(1) } ?: return
        val length = request.firstNotNullOfOrNull { line ->
            line.takeIf { it.startsWith("content-length:", ignoreCase = true) }?.substringAfter(':')?.trim()?.toIntOrNull()
        } ?: 0
        val reply = when {
            path != "/$token" -> "404 Not Found" to "Non trovato"
            method == "POST" && length in 1..65_536 -> {
                val body = ByteArray(length).also { var read = 0; while (read < length) read += input.read(it, read, length - read).also { n -> if (n < 0) return } }
                // a repeated field (the excluded countries) comes back joined by commas
                val form = String(body).split("&").groupBy(
                    { URLDecoder.decode(it.substringBefore("="), "UTF-8") }, { URLDecoder.decode(it.substringAfter("=", ""), "UTF-8") },
                ).mapValues { it.value.joinToString(",") }
                val setup = setupFrom(form)
                if (setup == null) "200 OK" to PAGE.replace("{{body}}", "<p>Manca qualcosa: incolla la chiave e scegli il server, oppure il file .conf.</p>" + form(url.orEmpty()))
                else {
                    onConf(setup)
                    "200 OK" to PAGE.replace("{{body}}", "<p>Inviato. Controlla lo schermo di D Net.</p>")
                }
            }
            else -> "200 OK" to PAGE.replace("{{body}}", form(url.orEmpty()))
        }
        val bytes = reply.second.toByteArray()
        socket.getOutputStream().apply {
            write("HTTP/1.1 ${reply.first}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun readLine(input: java.io.InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }

    fun close() = server.close()

    companion object {
        fun lanAddress(): String? = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress

        private fun html(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

        private fun form(url: String): String {
            // Chrome opens D Net on the phone, which asks before sending its setup back to this page
            val copy = "intent://send?to=${java.net.URLEncoder.encode(url, "UTF-8")}#Intent;scheme=vuppienne;package=dev.vuppienne;end"
            val phone = """<h2>Usa i dati di questo telefono</h2>
<p>Se su questo telefono hai già configurato D Net, la TV prende la stessa configurazione Surfshark o Proton VPN.</p>
<a class="b" href="${html(copy)}">Copia dal telefono</a>
<h2>Oppure inseriscili a mano</h2>"""
            val options = Surfshark.servers.joinToString("") { "<option value=\"${html(it.host)}\">${html(it.label)}</option>" }
            val countries = Surfshark.countries().joinToString("") { (code, name) -> "<option value=\"${html(code)}\">${html(name)}</option>" }
            val manual = if (options.isEmpty()) "" else """<h2>Surfshark con la chiave privata</h2>
<p>Su Surfshark: VPN → Configurazione manuale → WireGuard → genera una coppia di chiavi. Incolla la chiave privata e scegli il server.</p>
<form method="post"><input name="key" placeholder="Chiave privata" autocomplete="off"><select name="server"><option value="$FASTEST">⚡ Il più veloce</option>$options</select>
<p>Col più veloce puoi escludere dei paesi (tieni premuto per sceglierne più di uno):</p><select name="exclude" multiple size="6">$countries</select><button>Invia</button></form>
<h2>Oppure il file .conf</h2>"""
            return phone + manual + """<p>Scegli il file <b>.conf</b> WireGuard di Surfshark o di Proton VPN (account.protonvpn.com → Download → Configurazioni WireGuard) oppure incollalo qui sotto.</p>
<input type="file" accept=".conf,text/plain" onchange="this.files[0].text().then(t=>document.getElementById('c').value=t)">
<form method="post"><textarea id="c" name="conf" rows="10" placeholder="[Interface]..."></textarea><button>Invia</button></form>"""
        }

        const val FASTEST = "fastest"

        private const val PAGE = """<!doctype html><html lang="it"><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>D Net</title>
<style>:root{color-scheme:dark}body{font:14px/20px Inter,system-ui,sans-serif;background:radial-gradient(90% 420px at 15% 0,#ffb80033,transparent) no-repeat #050505;color:#fffaf0;max-width:560px;margin:auto;padding:26px 20px}
h1,h2{font-family:"Bricolage Grotesque",Inter,system-ui,sans-serif}h1{font-size:30px;line-height:34px;letter-spacing:-.02em;margin:0}h2{font-size:22px;line-height:26px;margin:30px 0 8px}p{color:#b8aa8d}p b{color:#fffaf0}
input,select,textarea{width:100%;box-sizing:border-box;margin:8px 0;padding:14px;background:#050505;color:#fffaf0;border:1px solid #ffd84d57;border-radius:16px;font:16px Inter,system-ui,sans-serif}
textarea{font-family:ui-monospace,Consolas,monospace}input:focus,select:focus,textarea:focus{outline:0;border-color:#ffd84d}
button,a.b{display:block;text-align:center;text-decoration:none;box-sizing:border-box;width:100%;margin-top:8px;padding:15px 18px;border:0;border-radius:18px;background:linear-gradient(135deg,#ffd84d,#ffb800);color:#161006;font:600 15px Inter,system-ui,sans-serif;transition:transform .3s cubic-bezier(.34,1.56,.64,1)}
button:active,a.b:active{transform:scale(.95)}button:focus-visible,a.b:focus-visible{outline:2px solid #fffaf0;outline-offset:3px}@media(prefers-reduced-motion:reduce){*{transition:none!important}}</style>
</head><body><h1>D Net</h1>{{body}}</body></html>"""
    }
}
