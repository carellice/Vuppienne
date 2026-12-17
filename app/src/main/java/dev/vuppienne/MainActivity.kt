package dev.vuppienne

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Palette: a deep night sky lit by the colour of each VPN
private val Void = Color(0xFF05070F)
private val Panel = Color(0xFF0E1324)
private val Glass = Color.White.copy(alpha = 0.05f)
private val Line = Color.White.copy(alpha = 0.09f)
private val Dim = Color.White.copy(alpha = 0.62f)
private val Faint = Color.White.copy(alpha = 0.40f)
private val Indigo = Color(0xFF5B6CFF)
private val Violet = Color(0xFFA46BFF)
private val Aqua = Color(0xFF1FE5C9)
private val Sky = Color(0xFF1C9BFF)
private val Slate = Color(0xFF3B4459)
private val SlateDeep = Color(0xFF232A3B)

class MainActivity : ComponentActivity() {
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var importing by mutableStateOf(false)
    private var showLogin by mutableStateOf(false)
    private var showMore by mutableStateOf(false)
    private var hasConf by mutableStateOf(false)
    /** Country of the saved server, e.g. "🇮🇹 Italia". */
    private var country by mutableStateOf<String?>(null)
    /** The internet VPN in use: "Surfshark" or "Proton VPN". */
    private var vpnName by mutableStateOf("Surfshark")
    private var update by mutableStateOf<Updater.Release?>(null)
    /** The TV page to send this phone's setup to, from the TV's QR code. */
    private var sendTo by mutableStateOf<String?>(null)
    private val isTv by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }

    private var consent: CompletableDeferred<Boolean>? = null
    private val askVpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        consent?.complete(it.resultCode == RESULT_OK)
    }
    private val pickConf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u -> contentResolver.openInputStream(u)?.use { save(String(it.readBytes())) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // always dark: light icons on the night background
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        loadConf()
        if (Build.VERSION.SDK_INT >= 33 && !isTv) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(background = Void, surface = Void, primary = Aqua)) { Screen() } }
        openLink(intent)
        lifecycleScope.launch { update = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Updater.check(version) } }.getOrNull() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    private val version get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    /** vuppienne://send?to=http://<tv>:<port>/<token>: only a TV page on the home network. */
    private fun openLink(intent: Intent?) {
        val data = intent?.data?.takeIf { it.scheme == "vuppienne" && it.host == "send" } ?: return
        val to = data.getQueryParameter("to")?.let(Uri::parse)
        val host = to?.host?.takeIf { to.scheme == "http" && Regex("""\d+\.\d+\.\d+\.\d+""").matches(it) }
        sendTo = if (host != null && java.net.InetAddress.getByName(host).isSiteLocalAddress) data.getQueryParameter("to") else null
        if (sendTo == null) message = "Codice non valido: deve venire da Vuppienne sulla TV, nella stessa rete"
    }

    /** Reads the saved internet VPN again, after a change. */
    private fun loadConf() {
        hasConf = Vpn.conf.exists()
        country = Vpn.country()
        vpnName = Vpn.name
    }

    /** Sends this phone's Surfshark or Proton setup to the TV's page (the same form the manual setup uses). */
    private fun sendToTv(url: String) = work {
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val body = "conf=" + java.net.URLEncoder.encode(Vpn.conf.readText(), "UTF-8")
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray()) }
            conn.inputStream.bufferedReader().use { it.readText() }.contains("Inviato")
        }
        sendTo = null
        message = if (ok) "Configurazione inviata alla TV" else "La TV non ha accettato la configurazione"
    }

    private fun installUpdate(release: Updater.Release) = work {
        message = "Scarico la versione ${release.version}…"
        val apk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Updater.download(this@MainActivity, release) }
        message = if (Updater.install(this, apk)) null else "Consenti a Vuppienne di installare app, poi premi di nuovo Aggiorna"
    }

    private fun checkUpdate() = work {
        message = "Cerco aggiornamenti…"
        update = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Updater.check(version) }
        message = if (update == null) "Hai già l'ultima versione ($version)" else "Disponibile la versione ${update?.version}"
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Vpn.refresh() }
            // Tailscale remembers it was on: bring the VPN back if the app was closed meanwhile
            val s = Vpn.state.value
            if (!s.service && (s.tailscaleOn || Vpn.wantSurfshark) && VpnService.prepare(this@MainActivity) == null) {
                work { Vpn.switch(this@MainActivity, null, Vpn.wantSurfshark.takeIf { it }) }
            }
        }
    }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try { block() } catch (e: Exception) { message = e.message ?: "Qualcosa non ha funzionato" }
            busy = false
        }
    }

    private suspend fun permitted(): Boolean {
        val ask = VpnService.prepare(this) ?: return true
        consent = CompletableDeferred<Boolean>().also { askVpn.launch(ask) }
        return consent?.await() == true
    }

    private fun power() = work {
        val s = Vpn.state.value
        if (s.anyOn) {
            Vpn.switch(this, tailscale = false, surfshark = false)
            return@work
        }
        val tailscale = s.loggedIn
        val surfshark = hasConf
        if (!tailscale && !surfshark) {
            message = "Accedi a Tailscale o configura Surfshark o Proton VPN"
            return@work
        }
        if (!permitted()) return@work
        Vpn.switch(this, tailscale = tailscale.takeIf { it }, surfshark = surfshark.takeIf { it })
    }

    private fun toggleTailscale() = work {
        val s = Vpn.state.value
        when {
            !s.loggedIn -> login()
            s.tailscaleOn -> Vpn.switch(this, tailscale = false, surfshark = null)
            permitted() -> Vpn.switch(this, tailscale = true, surfshark = null)
        }
    }

    private fun toggleSurfshark() = work {
        val s = Vpn.state.value
        when {
            !hasConf -> importing = true
            s.surfshark -> Vpn.switch(this, tailscale = null, surfshark = false)
            permitted() -> Vpn.switch(this, tailscale = null, surfshark = true)
        }
    }

    private suspend fun login() {
        if (!permitted()) return
        showLogin = true
        Vpn.login(this)
    }

    private fun save(text: String, fastest: String? = null) = work {
        Vpn.saveConf(text, fastest)
        loadConf()
        importing = false
        message = "Configurazione $vpnName salvata"
    }

    /** This app's own log (the VPN engine writes there), to send when something does not work. */
    private fun shareLog() = work {
        message = "Preparo la diagnostica…"
        val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Vpn.selfTest() }
        val log = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            // only the engine's lines: the end of the log is what matters
            Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "1500", "-s", "gojni"))
                .inputStream.bufferedReader().use { it.readText() }
        }
        val s = Vpn.state.value
        val head = "Vuppienne ${packageManager.getPackageInfo(packageName, 0).versionName} · Android ${Build.VERSION.RELEASE}\n" +
            "Tailscale: ${s.tailscale} · $vpnName: ${s.surfshark}\n\n$report\n"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, head + log.takeLast(200_000)), "Diagnostica Vuppienne"))
    }

    // ───────────────────────────── Screen ─────────────────────────────

    @Composable
    private fun Screen() {
        val s by Vpn.state.collectAsState()
        val top by animateColorAsState(
            when { s.tailscaleOn -> Indigo; s.surfshark -> Aqua; else -> Slate }, tween(700), label = "top",
        )
        val bottom by animateColorAsState(
            when { s.tailscaleOn && s.surfshark -> Aqua; s.tailscaleOn -> Violet; s.surfshark -> Sky; else -> SlateDeep }, tween(700), label = "bottom",
        )
        val on by animateFloatAsState(if (s.anyOn) 1f else 0f, tween(900), label = "on")
        LaunchedEffect(message) { if (message != null) { delay(4000); message = null } }
        LaunchedEffect(s.tailscale) { if (s.loggedIn && showLogin) { showLogin = false; message = "Accesso a Tailscale riuscito" } }
        // the sheet keeps its address while it slides away
        val sendShown = remember { mutableStateOf<String?>(null) }
        if (sendTo != null) sendShown.value = sendTo
        val sheetOpen = showLogin || importing || sendTo != null || showMore

        Surface(Modifier.fillMaxSize(), color = Void) {
            Box(Modifier.fillMaxSize()) {
                Aurora(top, bottom, on)
                // on TV the remote must not wander behind an open sheet
                if (!(isTv && sheetOpen)) BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val wide = maxWidth > 720.dp
                    if (wide) {
                        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp)) {
                            TopBar(s)
                            Row(
                                Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(48.dp),
                            ) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Hero(s, top, bottom, on, size = 210.dp)
                                }
                                Column(Modifier.weight(1.1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Tiles(s)
                                    Routes(s)
                                    UpdateBanner()
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            TopBar(s)
                            Spacer(Modifier.height(20.dp))
                            Hero(s, top, bottom, on, size = 200.dp)
                            Spacer(Modifier.height(28.dp))
                            Tiles(s)
                            Spacer(Modifier.height(12.dp))
                            Routes(s)
                            Spacer(Modifier.height(12.dp))
                            UpdateBanner()
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                Sheet(showLogin, "Accedi a Tailscale", Icons.Rounded.Hub, Indigo, Violet, onClose = { showLogin = false }) { LoginContent(s) }
                Sheet(importing, "VPN per internet", Icons.Rounded.Shield, Aqua, Sky, onClose = { importing = false }) { ImportContent() }
                Sheet(sendTo != null, "Copia sulla TV", Icons.Rounded.Tv, Aqua, Sky, onClose = { sendTo = null }) { sendShown.value?.let { SendContent(it) } }
                Sheet(showMore, "Vuppienne", Icons.Rounded.PowerSettingsNew, top, bottom, onClose = { showMore = false }) { MoreContent() }
                Toast(Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    /** Two slow coloured lights drifting behind everything; they wake up when a VPN is on. */
    @Composable
    private fun Aurora(top: Color, bottom: Color, on: Float) {
        val t by rememberInfiniteTransition(label = "aurora")
            .animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "t")
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strength = 0.22f + 0.30f * on
            val a = Offset(w * (0.25f + 0.12f * cos(t)), h * (0.18f + 0.06f * sin(t * 2)))
            val b = Offset(w * (0.80f + 0.10f * sin(t)), h * (0.42f + 0.08f * cos(t)))
            drawCircle(Brush.radialGradient(listOf(top.copy(alpha = strength), Color.Transparent), a, w * 0.85f), w * 0.85f, a)
            drawCircle(Brush.radialGradient(listOf(bottom.copy(alpha = strength * 0.8f), Color.Transparent), b, w * 0.75f), w * 0.75f, b)
            // fade to the night at the bottom, where the tiles sit
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Void.copy(alpha = 0.85f)), startY = h * 0.45f, endY = h))
        }
    }

    @Composable
    private fun TopBar(s: Vpn.State) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(listOf(Indigo, Aqua))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(16.dp), tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text("Vuppienne", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = (-0.3).sp)
            Spacer(Modifier.weight(1f))
            StatusPill(s.anyOn)
            Spacer(Modifier.width(10.dp))
            Focusable(CircleShape, Glass, Line, onClick = { showMore = true }) {
                Icon(Icons.Rounded.MoreHoriz, "Altro", Modifier.padding(9.dp).size(22.dp), tint = Color.White)
            }
        }
    }

    @Composable
    private fun StatusPill(on: Boolean) {
        val dot by animateColorAsState(if (on) Aqua else Color(0xFFFF6B7A), label = "dot")
        val pulse by rememberInfiniteTransition(label = "pill")
            .animateFloat(0.35f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
        Row(
            Modifier.clip(CircleShape).background(Glass).border(1.dp, Line, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).graphicsLayer { alpha = if (on) pulse else 1f }.clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
            AnimatedContent(if (on) "PROTETTO" else "SPENTO", label = "pill") {
                Text(it, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }

    @Composable
    private fun Hero(s: Vpn.State, top: Color, bottom: Color, on: Float, size: Dp) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
        Orb(s.anyOn, on, busy, top, bottom, size, Modifier.focusRequester(focus), ::power)
        Spacer(Modifier.height(18.dp))
        AnimatedContent(
            targetState = Vpn.statusText(s),
            transitionSpec = {
                (fadeIn(tween(350, 120)) + slideInVertically(spring(dampingRatio = 0.8f)) { it / 2 }) togetherWith
                    (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
            },
            label = "status",
        ) { (title, detail) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = (-0.6).sp)
                Spacer(Modifier.height(4.dp))
                Text(detail, fontSize = 15.sp, color = Dim, textAlign = TextAlign.Center)
            }
        }
    }

    /**
     * The power button: a glass disc inside a ring of 72 ticks. When on, a comet of light sweeps the ring;
     * while working it spins fast, in any state.
     */
    @Composable
    private fun Orb(isOn: Boolean, on: Float, busy: Boolean, top: Color, bottom: Color, size: Dp, modifier: Modifier, onClick: () -> Unit) {
        val infinite = rememberInfiniteTransition(label = "orb")
        val slow by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "slow")
        val fast by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "fast")
        val breathe by infinite.animateFloat(0.85f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
        val working by animateFloatAsState(if (busy) 1f else 0f, tween(400), label = "busy")
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val focused by source.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (pressed) 0.92f else if (focused) 1.05f else 1f, spring(dampingRatio = 0.42f, stiffness = 380f), label = "press")
        val spin = if (busy) fast else slow
        val lit = maxOf(on, working)

        Box(
            modifier.size(size * 1.3f).scale(scale)
                .clickable(interactionSource = source, indication = null, enabled = !busy, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = this.size.minDimension / 2
                // halo
                drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.55f * on * breathe), bottom.copy(alpha = 0.18f * on), Color.Transparent), c, r), r, c)
                // tick ring with a sweeping comet
                val outer = r * 0.86f
                val inner = r * 0.78f
                for (i in 0 until 72) {
                    val angle = i * 5f
                    val behind = ((spin - angle) % 360f + 360f) % 360f / 360f
                    val glow = (1f - behind).pow(2.2f)
                    val color = lerp(top, bottom, behind)
                    val alpha = 0.10f + lit * 0.85f * glow
                    val rad = Math.toRadians(angle.toDouble() - 90)
                    val dx = cos(rad).toFloat()
                    val dy = sin(rad).toFloat()
                    val long = if (i % 6 == 0) 1f else 0.55f
                    drawLine(
                        if (lit > 0f) lerp(Color.White, color, lit).copy(alpha = alpha) else Color.White.copy(alpha = alpha),
                        Offset(c.x + dx * inner * (1f + (1f - long) * 0.05f), c.y + dy * inner * (1f + (1f - long) * 0.05f)),
                        Offset(c.x + dx * outer, c.y + dy * outer),
                        strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
                // glass disc
                val disc = r * 0.66f
                drawCircle(Brush.linearGradient(listOf(lerp(Color(0xFF1C2236), top, on), lerp(Color(0xFF0B0F1C), bottom, on)), Offset(c.x - disc, c.y - disc), Offset(c.x + disc, c.y + disc)), disc, c)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(c.x - disc * 0.35f, c.y - disc * 0.45f), disc * 0.9f), disc, c)
                drawCircle(Color.White.copy(alpha = 0.10f + 0.15f * on), disc, c, style = Stroke(1.dp.toPx()))
                if (focused) drawCircle(Color.White, disc + 6.dp.toPx(), c, style = Stroke(3.dp.toPx()))
            }
            Icon(
                Icons.Rounded.PowerSettingsNew, contentDescription = if (isOn) "Spegni" else "Accendi",
                Modifier.size(size * 0.3f).graphicsLayer { alpha = 1f - 0.5f * working },
                tint = lerp(Color.White.copy(alpha = 0.75f), Color.White, on),
            )
        }
    }

    @Composable
    private fun Tiles(s: Vpn.State) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(
                name = "Tailscale", lane = "Tailnet", icon = Icons.Rounded.Hub, a = Indigo, b = Violet,
                on = s.tailscaleOn,
                detail = when {
                    !s.loggedIn -> "Non collegato"
                    s.tailscaleOn -> listOfNotNull(s.device, s.ip).joinToString(" · ").ifEmpty { "Connessione…" }
                    else -> "Spento" + (s.device?.let { " · $it" } ?: "")
                },
                onClick = ::toggleTailscale,
                action = if (s.loggedIn) "Esci" else "Accedi",
                onAction = { if (s.loggedIn) work { Vpn.logout() } else toggleTailscale() },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            Tile(
                name = vpnName, lane = "Internet", icon = Icons.Rounded.Shield, a = Aqua, b = Sky,
                on = s.surfshark,
                detail = if (!hasConf) "Non configurato" else if (s.surfshark) country ?: "Traffico protetto" else "Spento" + (country?.let { " · $it" } ?: ""),
                onClick = ::toggleSurfshark,
                action = if (hasConf) "Cambia server" else "Configura",
                onAction = { importing = true },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }

    @Composable
    private fun Tile(
        name: String, lane: String, icon: ImageVector, a: Color, b: Color, on: Boolean, detail: String,
        onClick: () -> Unit, action: String, onAction: () -> Unit, modifier: Modifier,
    ) {
        val level by animateFloatAsState(if (on) 1f else 0f, tween(500), label = "tile")
        val border = lerp(Line, a.copy(alpha = 0.55f), level)
        Focusable(RoundedCornerShape(26.dp), Color.Transparent, border, modifier, onClick) {
            Column(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(lerp(Glass, a.copy(alpha = 0.20f), level), Color.White.copy(alpha = 0.025f))))
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(lerp(Color.White.copy(alpha = 0.08f), a, level), lerp(Color.White.copy(alpha = 0.04f), b, level)))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, Modifier.size(22.dp), tint = lerp(a, Color.White, level)) }
                    Spacer(Modifier.weight(1f))
                    Toggle(on, a, b)
                }
                Spacer(Modifier.height(16.dp))
                Text(lane.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, color = lerp(Faint, a, level))
                Text(name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
                Spacer(Modifier.height(2.dp))
                Text(detail, color = Dim, fontSize = 13.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
                Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
                Focusable(CircleShape, Color.White.copy(alpha = 0.07f), Color.Transparent, onClick = onAction) {
                    Text(action, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(14.dp))
                FlowBar(level, a, b)
            }
        }
    }

    /** Light running along the bottom of a tile: traffic flowing through that VPN. */
    @Composable
    private fun FlowBar(level: Float, a: Color, b: Color) {
        val x by rememberInfiniteTransition(label = "flow")
            .animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "x")
        Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawRect(Color.White.copy(alpha = 0.05f))
            if (level > 0f) {
                drawRect(Brush.horizontalGradient(listOf(a.copy(alpha = 0.35f * level), b.copy(alpha = 0.35f * level))))
                val w = size.width
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.9f * level), Color.Transparent), startX = (x - 0.25f) * w, endX = (x + 0.25f) * w))
            }
        }
    }

    @Composable
    private fun UpdateBanner() {
        AnimatedVisibility(update != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val u = update ?: return@AnimatedVisibility
            Focusable(RoundedCornerShape(20.dp), Color.Transparent, Aqua.copy(alpha = 0.5f), Modifier.fillMaxWidth(), onClick = { installUpdate(u) }) {
                Row(
                    Modifier.background(Brush.horizontalGradient(listOf(Aqua.copy(alpha = 0.18f), Indigo.copy(alpha = 0.18f)))).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Downloading, null, tint = Aqua)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Nuova versione ${u.version}", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Tocca per aggiornare", color = Dim, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    @Composable
    private fun Toast(modifier: Modifier) {
        val shown = remember { mutableStateOf("") }
        message?.let { shown.value = it }
        AnimatedVisibility(
            visible = message != null,
            modifier = modifier.safeDrawingPadding().padding(20.dp),
            enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.7f)) { it } + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            Row(
                Modifier.shadow(24.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(RoundedCornerShape(22.dp)).background(Color(0xFF161C30)).border(1.dp, Line, RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Aqua, Indigo))))
                Spacer(Modifier.width(12.dp))
                Text(shown.value, color = Color.White, fontSize = 14.sp)
            }
        }
    }

    // ───────────────────────────── Building blocks ─────────────────────────────

    /** A focusable surface: grows and gets a white ring under the TV remote's focus. */
    @Composable
    private fun Focusable(
        shape: Shape, fill: Color, border: Color, modifier: Modifier = Modifier,
        onClick: () -> Unit, content: @Composable () -> Unit,
    ) {
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val pressed by source.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.96f else if (focused) 1.03f else 1f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "focus")
        Box(
            modifier.scale(scale).clip(shape).background(fill)
                .border(BorderStroke(if (focused) 2.dp else 1.dp, if (focused) Color.White else border), shape)
                .clickable(interactionSource = source, indication = null, onClick = onClick),
        ) { content() }
    }

    @Composable
    private fun Toggle(on: Boolean, a: Color, b: Color) {
        val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "knob")
        Box(
            Modifier.size(46.dp, 26.dp).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(lerp(Color.White.copy(alpha = 0.14f), a, x), lerp(Color.White.copy(alpha = 0.14f), b, x))))
                .padding(3.dp),
        ) {
            Box(Modifier.graphicsLayer { translationX = x * 20.dp.toPx() }.size(20.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White))
        }
    }

    @Composable
    private fun Button(label: String, primary: Boolean = true, icon: ImageVector? = null, focus: FocusRequester? = null, onClick: () -> Unit) {
        Focusable(
            RoundedCornerShape(18.dp), if (primary) Color.Transparent else Glass, if (primary) Color.Transparent else Line,
            Modifier.fillMaxWidth().let { m -> focus?.let { m.focusRequester(it) } ?: m }, onClick,
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .then(if (primary) Modifier.background(Brush.horizontalGradient(listOf(Indigo, Aqua.copy(alpha = 0.9f)))) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                icon?.let { Icon(it, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(8.dp)) }
                Text(label, color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }

    /** A row in a sheet: icon, title and a line of detail. */
    @Composable
    private fun ActionRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
        Focusable(RoundedCornerShape(18.dp), Glass, Line, Modifier.fillMaxWidth(), onClick) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    Text(detail, color = Dim, fontSize = 12.sp)
                }
            }
        }
    }

    @Composable
    private fun Hint(text: String) {
        Text(text, color = Dim, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }

    /**
     * A panel over the screen: a bottom sheet on the phone, a centred card on wide screens and TV.
     * Closes with Back or a tap on the dimmed background.
     */
    @Composable
    private fun Sheet(
        visible: Boolean, title: String, icon: ImageVector, a: Color, b: Color, onClose: () -> Unit,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        BackHandler(enabled = visible, onBack = onClose)
        AnimatedVisibility(visible, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            BoxWithConstraints(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f))
                    // TV: swallow clicks behind without taking the remote's focus
                    .pointerInput(Unit) { detectTapGestures { if (!isTv) onClose() } },
            ) {
                val wide = maxWidth > 720.dp || isTv
                val panel = if (wide) RoundedCornerShape(32.dp) else RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
                Column(
                    Modifier.align(if (wide) Alignment.Center else Alignment.BottomCenter)
                        .then(if (wide) Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = 560.dp) else Modifier.statusBarsPadding().padding(top = 40.dp).fillMaxWidth())
                        .animateEnterExit(
                            enter = if (wide) scaleIn(spring(dampingRatio = 0.75f, stiffness = 400f), initialScale = 0.88f) + fadeIn()
                            else slideInVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) { it },
                            exit = if (wide) scaleOut(targetScale = 0.92f) + fadeOut() else slideOutVertically(tween(220)) { it },
                        )
                        .pointerInput(Unit) { detectTapGestures { } }
                        .clip(panel)
                        .background(Brush.verticalGradient(listOf(lerp(Panel, a, 0.12f), Panel, Panel)))
                        .border(1.dp, Brush.verticalGradient(listOf(a.copy(alpha = 0.5f), Line, Color.Transparent)), panel)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .then(if (wide) Modifier else Modifier.navigationBarsPadding())
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!wide) Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Brush.linearGradient(listOf(a, b))),
                            contentAlignment = Alignment.Center,
                        ) { Icon(icon, null, Modifier.size(22.dp), tint = Color.White) }
                        Spacer(Modifier.width(12.dp))
                        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Focusable(CircleShape, Glass, Line, onClick = onClose) {
                            Icon(Icons.Rounded.Close, "Chiudi", Modifier.padding(8.dp).size(20.dp), tint = Color.White)
                        }
                    }
                    content()
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    @Composable
    private fun Qr(text: String) {
        val bitmap = remember(text) { qr(text) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.shadow(30.dp, RoundedCornerShape(24.dp), ambientColor = Aqua, spotColor = Aqua)
                    .clip(RoundedCornerShape(24.dp)).background(Color.White).padding(10.dp),
            ) { Image(bitmap.asImageBitmap(), null, Modifier.size(200.dp)) }
        }
    }

    @Composable
    private fun Field(value: String, onChange: (String) -> Unit, label: String, mono: Boolean = false) {
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (mono) androidx.compose.ui.text.font.FontFamily.Monospace else null),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedContainerColor = Color.White.copy(alpha = 0.04f), unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                focusedBorderColor = Aqua, unfocusedBorderColor = Line,
                focusedLabelColor = Aqua, unfocusedLabelColor = Faint, cursorColor = Aqua,
            ),
        )
    }

    // ───────────────────────────── Sheets ─────────────────────────────

    @Composable
    private fun ColumnScope.LoginContent(s: Vpn.State) {
        val url = s.authUrl
        if (url == null) {
            Hint("Preparo il link di accesso…")
        } else {
            Hint(if (isTv) "Inquadra il codice con il telefono e accedi." else "Apri il link e accedi, oppure inquadra il codice da un altro dispositivo.")
            Qr(url)
            Text(url, color = Faint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (browser.resolveActivity(packageManager) != null) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
                Button("Apri nel browser", icon = Icons.Rounded.Language, focus = focus) { startActivity(browser) }
            }
        }
    }

    @Composable
    private fun ColumnScope.ImportContent() {
        val receiver = remember { runCatching { ConfReceiver { text, fastest -> runOnUiThread { save(text, fastest) } } }.getOrNull() }
        DisposableEffect(Unit) { onDispose { receiver?.close() } }
        val saved = remember { runCatching { Vpn.surfsharkConf.readText() }.getOrNull() }
        var key by remember { mutableStateOf(Surfshark.keyOf(saved) ?: "") }
        var fastest by remember { mutableStateOf(Vpn.fastest != null) }
        var host by remember { mutableStateOf(Surfshark.hostOf(saved)) }
        var exclude by remember { mutableStateOf(Vpn.fastest.orEmpty()) }
        var query by remember { mutableStateOf("") }
        var servers by remember { mutableStateOf(Surfshark.servers) }
        var loadError by remember { mutableStateOf(false) }
        var fromPhone by remember { mutableStateOf(isTv) }
        var protonTab by remember { mutableStateOf(Vpn.proton) }
        LaunchedEffect(Unit) {
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Surfshark.load() } }
                .onSuccess { servers = it }.onFailure { loadError = true }
        }
        Segmented(
            !protonTab, "Surfshark" to Icons.Rounded.Shield, "Proton VPN" to Icons.Rounded.Lock,
            onFirst = { protonTab = false }, onSecond = { protonTab = true },
        )
        if (protonTab) {
            Hint(
                "Proton VPN non ha un elenco pubblico dei server: sul sito account.protonvpn.com apri Download → Configurazioni WireGuard, " +
                    "scegli il server e scarica il file .conf, poi sceglilo qui sotto. Per cambiare paese importa un altro file.",
            )
            if (Vpn.protonConf.exists() && !Vpn.proton) {
                val saved = Surfshark.protonCountry(runCatching { Vpn.protonConf.readText() }.getOrNull())
                Button("Usa Proton VPN" + (saved?.let { " · $it" } ?: ""), icon = Icons.Rounded.Lock) {
                    work { Vpn.useProton(true); loadConf(); importing = false; message = "Ora usi Proton VPN" }
                }
            }
        } else {
            Hint("Sul sito Surfshark apri VPN → Configurazione manuale → WireGuard e genera una coppia di chiavi. Incolla qui la chiave privata.")
            Field(key, { key = it.trim() }, "Chiave privata", mono = true)

            Step("Server")
            Segmented(
                fastest, "Il più veloce" to Icons.Rounded.Bolt, "Server fisso" to Icons.Rounded.Place,
                onFirst = { fastest = true; query = "" }, onSecond = { fastest = false; query = "" },
            )
            if (servers.isEmpty()) {
                Hint(if (loadError) "Elenco dei server non disponibile: controlla la connessione, oppure usa il file .conf." else "Carico i server…")
            } else {
                AnimatedContent(fastest, label = "mode") { f ->
                    Text(
                        if (f) "A ogni accensione Vuppienne sceglie il server che risponde prima. Tocca i paesi da escludere."
                        else "Scegli un server fisso. La chiave resta anche se cambi paese.",
                        color = Dim, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                }
                Field(query, { query = it }, if (fastest) "Cerca i paesi da escludere" else "Cerca paese o città")
                // With the fastest server the list is of countries, to exclude some
                val rows = if (fastest) Surfshark.countries(servers) else servers.map { it.host to it.label }
                val shown = rows.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) }
                Column(
                    Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.25f)).border(1.dp, Line, RoundedCornerShape(20.dp))
                        .verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    shown.forEach { (id, label) ->
                        val selected = if (fastest) id.uppercase() in Surfshark.codes(exclude) else id == host
                        val tint = if (fastest) Color(0xFFFF6B7A) else Aqua
                        Focusable(
                            RoundedCornerShape(14.dp), if (selected) tint.copy(alpha = 0.16f) else Color.Transparent, Color.Transparent, Modifier.fillMaxWidth(),
                            onClick = {
                                if (fastest) exclude = Surfshark.codes(exclude).let { if (selected) it - id.uppercase() else it + id.uppercase() }.joinToString(",")
                                else host = id
                            },
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                                    if (fastest) Text("ESCLUSO", color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                                    else Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = tint)
                                }
                            }
                        }
                    }
                }
                val server = servers.firstOrNull { it.host == host }
                val excluded = Surfshark.codes(exclude).mapNotNull { c -> servers.firstOrNull { it.code.uppercase() == c }?.country }.joinToString(", ").ifEmpty { null }
                Button(
                    when {
                        fastest -> "Usa il più veloce" + (excluded?.let { ", tranne $it" } ?: "")
                        server == null -> "Scegli un server"
                        else -> "Usa ${server.country} · ${server.location}"
                    },
                    icon = if (fastest) Icons.Rounded.Bolt else Icons.Rounded.Place,
                ) {
                    when {
                        key.isBlank() -> message = "Incolla la chiave privata di Surfshark"
                        fastest -> work {
                            message = "Cerco il server più veloce…"
                            // Measured outside the tunnel: Surfshark goes off for a moment, then comes back on the new server
                            val wasOn = Vpn.state.value.surfshark
                            if (wasOn) Vpn.switch(this@MainActivity, null, false, stopWhenIdle = false)
                            val best = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Surfshark.fastest(exclude.ifEmpty { null }) }
                            Vpn.saveConf(Surfshark.conf(key, best), exclude)
                            if (wasOn) Vpn.switch(this@MainActivity, null, true)
                            loadConf()
                            importing = false
                            message = "Il più veloce ora: ${best.country} · ${best.location}"
                        }
                        server == null -> message = "Scegli un server"
                        else -> save(Surfshark.conf(key, server))
                    }
                }
            }
        }

        Step("Altri modi")
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        if (picker.resolveActivity(packageManager) != null) {
            ActionRow(Icons.Rounded.Description, "Scegli il file .conf", "Scaricato dal sito Surfshark o Proton VPN") { pickConf.launch(arrayOf("*/*")) }
        }
        receiver?.url?.let { url ->
            ActionRow(Icons.Rounded.QrCode2, "Dal telefono", if (fromPhone) "Inquadra il codice, sulla stessa rete Wi-Fi" else "Mostra il codice da inquadrare") { fromPhone = !fromPhone }
            AnimatedVisibility(fromPhone, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Hint("Copia la configurazione di Vuppienne del telefono, oppure inserisci la chiave o invia il file da lì.")
                    Qr(url)
                    Text(url, color = Faint, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    @Composable
    private fun Step(text: String) {
        Text(text.uppercase(), Modifier.padding(top = 6.dp), color = Faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
    }

    /** Two choices, like "Il più veloce" | "Server fisso", with a sliding highlight. */
    @Composable
    private fun Segmented(first: Boolean, a: Pair<String, ImageVector>, b: Pair<String, ImageVector>, onFirst: () -> Unit, onSecond: () -> Unit) {
        val x by animateFloatAsState(if (first) 0f else 1f, spring(dampingRatio = 0.7f, stiffness = 450f), label = "seg")
        BoxWithConstraints(Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).border(1.dp, Line, CircleShape).padding(4.dp)) {
            val half = maxWidth / 2
            Box(Modifier.graphicsLayer { translationX = x * half.toPx() }.width(half).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(Aqua, Sky))))
            Row(Modifier.fillMaxSize()) {
                listOf(Triple(a.first, a.second, onFirst), Triple(b.first, b.second, onSecond)).forEachIndexed { i, (label, icon, click) ->
                    val active = (i == 0) == first
                    Focusable(CircleShape, Color.Transparent, Color.Transparent, Modifier.weight(1f).fillMaxHeight(), onClick = click) {
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, Modifier.size(16.dp), tint = if (active) Void else Dim)
                            Spacer(Modifier.width(6.dp))
                            Text(label, color = if (active) Void else Dim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ColumnScope.SendContent(url: String) {
        if (!hasConf) {
            Hint("Su questo telefono né Surfshark né Proton VPN sono ancora configurati.")
        } else {
            Hint(
                "La TV (${Uri.parse(url).host}) prende la configurazione $vpnName di questo telefono. " +
                    "Tailscale invece si attiva sulla TV con il suo accesso.",
            )
            Button("Invia alla TV", icon = Icons.Rounded.Tv) { sendToTv(url) }
        }
    }

    /** Where the traffic goes right now: one lit lane per destination. */
    @Composable
    private fun Routes(s: Vpn.State) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Glass).border(1.dp, Line, RoundedCornerShape(24.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("PERCORSO DEL TRAFFICO", color = Faint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
            Lane("Tailnet", if (s.tailscaleOn) "Tailscale" else "Spenta", s.tailscaleOn, Indigo, Violet)
            Lane("Internet", if (s.surfshark) vpnName else "Diretto", s.surfshark, Aqua, Sky)
            Lane("Rete di casa", "Diretta", true, Slate, Color(0xFF7A849C))
        }
    }

    @Composable
    private fun ColumnScope.MoreContent() {
        Hint(
            "Tailscale e $vpnName girano insieme dentro un'unica VPN: la tailnet passa da Tailscale, " +
                "tutto il resto da $vpnName. La rete di casa resta raggiungibile.",
        )
        update?.let { u -> Button("Aggiorna alla versione ${u.version}", icon = Icons.Rounded.Downloading) { installUpdate(u) } }
        ActionRow(Icons.Rounded.Refresh, "Cerca aggiornamenti", "Versione installata: $version", ::checkUpdate)
        ActionRow(Icons.Rounded.Summarize, "Condividi diagnostica", "Stato e log del motore VPN", ::shareLog)
    }

    @Composable
    private fun Lane(from: String, to: String, on: Boolean, a: Color, b: Color) {
        val level by animateFloatAsState(if (on) 1f else 0f, tween(500), label = "lane")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(from, Modifier.width(100.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Box(Modifier.weight(1f).clip(CircleShape)) { FlowBar(level, a, b) }
            AnimatedContent(to, Modifier.width(86.dp), label = "to") {
                Text(it, color = lerp(Faint, lerp(a, Color.White, 0.3f), level), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

private fun qr(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) 0xFF05070F.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}
