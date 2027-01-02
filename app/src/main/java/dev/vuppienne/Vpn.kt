package dev.vuppienne

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libtailscale.Libtailscale
import org.json.JSONObject

/**
 * Tailscale and Surfshark (or Proton VPN) share one Android VPN, run by the Go engine:
 * Tailscale gets the tailnet, Surfshark or Proton everything else.
 */
object Vpn {
    data class State(
        val tailscale: String = "NoState", // ipn backend state: NeedsLogin, Stopped, Starting, Running…
        val ip: String? = null,
        val device: String? = null,
        val authUrl: String? = null,
        val surfshark: Boolean = false,
        val service: Boolean = false,
    ) {
        val tailscaleOn get() = tailscale == "Running" || tailscale == "Starting"
        val loggedIn get() = tailscale !in setOf("NoState", "NeedsLogin", "NeedsMachineAuth")
        val anyOn get() = tailscaleOn || surfshark
    }

    val state = MutableStateFlow(State())
    private lateinit var app: App
    private var ready: CompletableDeferred<Unit>? = null

    // Surfshark and Proton VPN both stay saved; the internet tunnel uses the chosen one
    val surfsharkConf: File get() = File(app.filesDir, "surfshark.conf")
    val protonConf: File get() = File(app.filesDir, "proton.conf")
    val conf: File get() = if (proton) protonConf else surfsharkConf
    private val prefs by lazy { app.getSharedPreferences("vuppienne", Context.MODE_PRIVATE) }

    val proton: Boolean get() = prefs.getBoolean("proton", false)
    val name: String get() = if (proton) "Proton VPN" else "Surfshark"

    /** Country of the chosen server, e.g. "🇮🇹 Italia". */
    fun country(): String? {
        val text = runCatching { conf.readText() }.getOrNull()
        return if (proton) Surfshark.protonCountry(text) else Surfshark.country(Surfshark.hostOf(text))
    }

    /** Anything not from Surfshark (whose servers are *.surfshark.com) counts as Proton VPN. */
    fun isProton(text: String) = Surfshark.hostOf(text)?.endsWith("surfshark.com", ignoreCase = true) != true

    /** Switches the internet tunnel to the other saved config. */
    suspend fun useProton(on: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean("proton", on).apply()
        if (state.value.surfshark) surfshark(true)
    }
    var wantSurfshark: Boolean
        get() = prefs.getBoolean("surfshark", false) && conf.exists()
        private set(v) { prefs.edit().putBoolean("surfshark", v).apply() }

    /** "Fastest server" mode: null = a fixed server, "" = fastest anywhere, "IT,FR" = fastest outside Italy and France. */
    var fastest: String?
        get() = prefs.getString("fastest", null)
        private set(v) { prefs.edit().putString("fastest", v).apply() }

    /** In fastest mode, picks the fastest server again before Surfshark turns on. */
    private fun repickFastest() {
        val exclude = fastest?.takeIf { !proton } ?: return
        val key = Surfshark.keyOf(runCatching { conf.readText() }.getOrNull()) ?: return
        runCatching { conf.writeText(Surfshark.conf(key, Surfshark.fastest(exclude.ifEmpty { null }))) }
    }

    /** Turn Tailscale off and on again when the phone moves between Wi-Fi and mobile data. */
    var restartOnSwitch: Boolean
        get() = prefs.getBoolean("restartOnSwitch", false)
        set(v) { prefs.edit().putBoolean("restartOnSwitch", v).apply() }

    /** What the choice of the apps is about. */
    enum class AppsFor { BOTH, TAILSCALE, INTERNET }

    /** The apps chosen in "App e VPN": they stay out of what [appsFor] says, or with [onlyApps] they alone use it. None chosen = every app uses it. */
    val apps: Set<String> get() = prefs.getStringSet("apps", null).orEmpty()
    val onlyApps: Boolean get() = prefs.getBoolean("onlyApps", false)
    val appsFor: AppsFor get() = AppsFor.entries.find { it.name == prefs.getString("appsFor", null) } ?: AppsFor.BOTH

    /** Whether Surfshark or Proton VPN, when on, carries this app's traffic. */
    fun covers(pkg: String?) = appsFor == AppsFor.TAILSCALE || apps.isEmpty() || (pkg in apps) == onlyApps

    suspend fun setApps(only: Boolean, appsFor: AppsFor, apps: Set<String>) = withContext(Dispatchers.IO) {
        val on = state.value.surfshark
        // said off until the new choice is in force, so D Vision never goes out in the clear
        state.update { it.copy(surfshark = false) }
        prefs.edit().putBoolean("onlyApps", only).putString("appsFor", appsFor.name).putStringSet("apps", apps).apply()
        try {
            // Android takes the apps only when the VPN is built: build it again
            if (on) surfshark(true) else if (state.value.service) Libtailscale.setSurfshark("")
        } finally {
            app.contentResolver.notifyChange(StatusProvider.URI, null)
        }
    }

    fun init(app: App) {
        this.app = app
        CoroutineScope(Dispatchers.Default).launch {
            state.map { it.surfshark }.distinctUntilChanged().collect { app.contentResolver.notifyChange(StatusProvider.URI, null) }
        }
        // NotifyInitialState | NotifyNoNetMap: state changes and login URLs, no network map
        app.engine.watchNotifications((1L shl 1) or (1L shl 13)) { bytes ->
            val notify = JSONObject(String(bytes))
            notify.text("BrowseToURL")?.let { url -> state.update { it.copy(authUrl = url) } }
            if (notify.has("State") || notify.has("LoginFinished")) refresh()
        }
    }

    private fun api(method: String, path: String, body: String? = null): String {
        val input = body?.let { text ->
            object : libtailscale.InputStream {
                var sent = false
                override fun read(): ByteArray? = if (sent) null else text.toByteArray().also { sent = true }
                override fun close() {}
            }
        }
        val response = app.engine.callLocalAPI(15_000, method, "/localapi/v0/$path", input)
        val text = String(response.bodyBytes() ?: ByteArray(0))
        if (response.statusCode() !in 200..299) throw Exception(text.ifBlank { "Tailscale: errore ${response.statusCode()}" })
        return text
    }

    fun refresh() {
        val status = runCatching { JSONObject(api("GET", "status")) }.getOrNull() ?: return
        val self = status.optJSONObject("Self")
        val backend = status.optString("BackendState")
        state.update {
            it.copy(
                tailscale = backend,
                ip = self?.optJSONArray("TailscaleIPs")?.optString(0)?.takeIf { ip -> ip.isNotEmpty() },
                device = self?.text("DNSName")?.substringBefore('.')?.takeIf { d -> d.isNotEmpty() },
                authUrl = if (backend == "NeedsLogin") it.authUrl ?: status.text("AuthURL") else null,
            )
        }
    }

    // optString turns a JSON null into the text "null"
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

    private fun wantRunning(on: Boolean) =
        api("PATCH", "prefs", """{"WantRunning":$on,"WantRunningSet":true}""")

    /** Starts the VPN service (permission must already be granted) and waits for the engine to take it. */
    private suspend fun ensureService(context: Context) {
        if (state.value.service) return
        val wait = CompletableDeferred<Unit>().also { ready = it }
        ContextCompat.startForegroundService(context, Intent(context, VuppienneService::class.java))
        withTimeoutOrNull(20_000) { wait.await() } ?: throw Exception("La VPN non è partita")
    }

    fun onServiceReady() {
        state.update { it.copy(service = true) }
        ready?.complete(Unit)
        // after a restart by Android, bring Surfshark back as it was
        if (wantSurfshark && !state.value.surfshark) runCatching { surfshark(true) }
    }

    fun onServiceGone() = state.update { it.copy(service = false, surfshark = false) }

    private fun surfshark(on: Boolean) {
        // going off is said first: who relies on the VPN (D Vision) must stop before traffic goes out in the clear
        if (!on) state.update { it.copy(surfshark = false) }
        Libtailscale.setSurfshark(if (on) conf.readText() else "")
        if (on) state.update { it.copy(surfshark = true) }
    }

    /** Turns each VPN on, off, or leaves it (null). */
    suspend fun switch(context: Context, tailscale: Boolean?, surfshark: Boolean?, stopWhenIdle: Boolean = true) = withContext(Dispatchers.IO) {
        if (tailscale == true || surfshark == true) ensureService(context)
        try {
            if (surfshark != null && state.value.service) {
                if (surfshark && !state.value.surfshark) repickFastest()
                wantSurfshark = surfshark
                surfshark(surfshark)
            }
            if (tailscale != null) wantRunning(tailscale)
        } finally {
            refresh()
            val s = state.value
            if (stopWhenIdle && !s.surfshark && !s.tailscaleOn && tailscale != true) stopService(context)
        }
    }

    /** Off and on again, as by hand. The service stays up: from the background Android would not let it start again. */
    suspend fun restartTailscale() = withContext(Dispatchers.IO) {
        try {
            wantRunning(false)
            // unless the user turned everything off meanwhile
            if (state.value.service) wantRunning(true)
        } finally {
            refresh()
        }
    }

    suspend fun login(context: Context) = withContext(Dispatchers.IO) {
        ensureService(context)
        wantRunning(true)
        api("POST", "login-interactive")
        Unit
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        api("POST", "logout")
        refresh()
        if (!state.value.anyOn) stopService(app)
    }

    /** Saves a Surfshark or Proton VPN WireGuard config after checking it, and makes it the one in use. */
    /** [other] is the configuration of the VPN not in use, copied together with this one from another device. */
    suspend fun saveConf(text: String, fastest: String? = null, other: String? = null) = withContext(Dispatchers.IO) {
        Libtailscale.checkSurfshark(text)
        if (other != null) {
            Libtailscale.checkSurfshark(other)
            (if (isProton(other)) protonConf else surfsharkConf).writeText(other)
        }
        val proton = isProton(text)
        (if (proton) protonConf else surfsharkConf).writeText(text)
        prefs.edit().putBoolean("proton", proton).apply()
        if (!proton || other != null) this@Vpn.fastest = fastest // the fastest choice is Surfshark's, kept while Proton is in use
        if (state.value.surfshark) surfshark(true) // reload with the new server
    }

    fun stopService(context: Context) {
        if (state.value.service) context.startService(Intent(context, VuppienneService::class.java).setAction(VuppienneService.ACTION_STOP))
    }

    /** Quick checks through the VPN, as any app would see it, for the diagnostics report. */
    fun selfTest(): String {
        val out = StringBuilder("== Test ==\n")
        fun ping(ip: String) {
            val r = runCatching {
                val p = ProcessBuilder(if (':' in ip) "ping6" else "ping", "-c", "2", "-W", "2", ip).redirectErrorStream(true).start()
                p.inputStream.bufferedReader().use { it.readText() }.lines().firstOrNull { "received" in it } ?: "nessuna risposta"
            }.getOrElse { "errore ${it.message}" }
            out.append("ping $ip: $r\n")
        }
        val status = runCatching { JSONObject(api("GET", "status")) }.getOrNull()
        val self = status?.optJSONObject("Self")
        out.append("io: ${self?.optJSONArray("TailscaleIPs")} ${self?.text("DNSName")}\n")
        ping("100.100.100.100")
        val peers = status?.optJSONObject("Peer")
        val online = peers?.keys()?.asSequence()?.mapNotNull { peers.optJSONObject(it) }
            ?.filter { it.optBoolean("Online") }?.take(3)?.toList().orEmpty()
        out.append("dispositivi online: ${online.size} di ${peers?.length() ?: 0}\n")
        for (peer in online) {
            val ip = peer.optJSONArray("TailscaleIPs")?.optString(0) ?: continue
            out.append("- ${peer.text("HostName")} $ip ${peer.text("Relay") ?: ""} ${peer.text("CurAddr") ?: ""}\n")
            ping(ip)
            peer.text("DNSName")?.trimEnd('.')?.let { name ->
                val r = runCatching { java.net.InetAddress.getAllByName(name).joinToString { it.hostAddress ?: "" } }.getOrElse { "errore ${it.message}" }
                out.append("dns $name: $r\n")
            }
        }
        val exit = runCatching {
            val c = java.net.URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 5000
            c.inputStream.bufferedReader().use { it.readText() }.lines().filter { it.startsWith("ip=") || it.startsWith("loc=") }.joinToString(" ")
        }.getOrElse { "errore ${it.message}" }
        out.append("internet: $exit\n")
        return out.toString()
    }

    fun statusText(s: State): Pair<String, String> {
        val country = if (s.surfshark) country() else null
        return when {
            s.tailscaleOn && s.surfshark -> "Tutto acceso" to ("Tailnet e traffico protetto insieme" + (country?.let { " · $it" } ?: ""))
            s.tailscaleOn -> "Tailscale attivo" to (s.ip?.let { "Connesso alla tailnet · $it" } ?: "Connessione alla tailnet…")
            s.surfshark -> "$name attivo" to (country?.let { "Connesso da $it" } ?: "Il tuo traffico è protetto")
            else -> "Disconnesso" to "Tocca il pulsante per accendere"
        }
    }
}
