package dev.vuppienne

import android.content.Context
import android.content.Intent
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libtailscale.Libtailscale
import org.json.JSONObject

/**
 * Tailscale and Surfshark share one Android VPN, run by the Go engine:
 * Tailscale gets the tailnet, Surfshark everything else.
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

    val conf: File get() = File(app.filesDir, "surfshark.conf")
    private val prefs by lazy { app.getSharedPreferences("vuppienne", Context.MODE_PRIVATE) }
    var wantSurfshark: Boolean
        get() = prefs.getBoolean("surfshark", false) && conf.exists()
        private set(v) { prefs.edit().putBoolean("surfshark", v).apply() }

    fun init(app: App) {
        this.app = app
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
        context.startForegroundService(Intent(context, VuppienneService::class.java))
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
        Libtailscale.setSurfshark(if (on) conf.readText() else "")
        state.update { it.copy(surfshark = on) }
    }

    /** Turns each VPN on, off, or leaves it (null). */
    suspend fun switch(context: Context, tailscale: Boolean?, surfshark: Boolean?, stopWhenIdle: Boolean = true) = withContext(Dispatchers.IO) {
        if (tailscale == true || surfshark == true) ensureService(context)
        try {
            if (surfshark != null && state.value.service) {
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

    /** Saves a Surfshark WireGuard config after checking it. */
    suspend fun saveConf(text: String) = withContext(Dispatchers.IO) {
        Libtailscale.checkSurfshark(text)
        conf.writeText(text)
        if (state.value.surfshark) surfshark(true) // reload with the new server
    }

    fun stopService(context: Context) {
        if (state.value.service) context.startService(Intent(context, VuppienneService::class.java).setAction(VuppienneService.ACTION_STOP))
    }

    fun statusText(s: State): Pair<String, String> = when {
        s.tailscaleOn && s.surfshark -> "Tutto acceso" to "Tailnet e traffico protetto insieme"
        s.tailscaleOn -> "Tailscale attivo" to (s.ip?.let { "Connesso alla tailnet · $it" } ?: "Connessione alla tailnet…")
        s.surfshark -> "Surfshark attivo" to "Il tuo traffico è protetto"
        else -> "Disconnesso" to "Tocca il pulsante per accendere"
    }
}
