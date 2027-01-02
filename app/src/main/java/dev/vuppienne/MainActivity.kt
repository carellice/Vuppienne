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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var importing by mutableStateOf(false)
    private var showLogin by mutableStateOf(false)
    private var showMore by mutableStateOf(false)
    private var showApps by mutableStateOf(false)
    private var hasConf by mutableStateOf(false)
    /** Country of the saved server, e.g. "🇮🇹 Italia". */
    private var country by mutableStateOf<String?>(null)
    /** The internet VPN in use: "Surfshark" or "Proton VPN". */
    private var vpnName by mutableStateOf("Surfshark")
    /** What goes around the VPN by the user's choice, for the traffic card; null when every app uses it. */
    private var directApps by mutableStateOf<Pair<String, String>?>(null)
    private var update by mutableStateOf<Updater.Release?>(null)
    /** The TV's or PC's page to send this phone's setup to, from its QR code. */
    private var sendTo by mutableStateOf<String?>(null)
    /** [sendTo] is D Net on a Windows PC, not on a TV. */
    private var sendToPc by mutableStateOf(false)
    private val isTv by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || packageManager.hasSystemFeature("amazon.hardware.fire_tv")
    }

    private var consent: CompletableDeferred<Boolean>? = null
    private val askVpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        consent?.complete(it.resultCode == RESULT_OK)
    }
    private val pickConf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u -> contentResolver.openInputStream(u)?.use { save(String(it.readBytes())) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // always dark: light icons on the near-black background
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        loadConf()
        if (Build.VERSION.SDK_INT >= 33 && !isTv) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { DueffeTheme { Screen() } }
        openLink(intent)
        lifecycleScope.launch { update = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Updater.check(version) } }.getOrNull() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    private val version get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    /** vuppienne://send?to=http://<tv>:<port>/<token> (&pc=1 from Windows): only a page on the home network. */
    private fun openLink(intent: Intent?) {
        val data = intent?.data?.takeIf { it.scheme == "vuppienne" && it.host == "send" } ?: return
        val to = data.getQueryParameter("to")?.let(Uri::parse)
        val host = to?.host?.takeIf { to.scheme == "http" && Regex("""\d+\.\d+\.\d+\.\d+""").matches(it) }
        sendTo = if (host != null && java.net.InetAddress.getByName(host).isSiteLocalAddress) data.getQueryParameter("to") else null
        sendToPc = data.getQueryParameter("pc") != null
        if (sendTo == null) message = "Codice non valido: deve venire da D Net sulla TV o sul PC, nella stessa rete"
    }

    /** Reads the saved choices again, after a change. */
    private fun loadConf() {
        hasConf = Vpn.conf.exists()
        country = Vpn.country()
        vpnName = Vpn.name
        directApps = if (Vpn.apps.isEmpty()) null else
            (if (Vpn.onlyApps) "Altre app" else "App escluse") to
                (if (Vpn.appsFor == Vpn.AppsFor.BOTH) "Dirette" else "Senza ${vpnOf(Vpn.appsFor)}")
    }

    /** Sends this phone's setup to the TV's or PC's page (the same form the manual setup uses): the VPN in use, and the other one if saved. */
    private fun sendSetup(url: String) = work {
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val other = (if (Vpn.proton) Vpn.surfsharkConf else Vpn.protonConf).takeIf { it.exists() }?.readText()
            val body = listOf("conf" to Vpn.conf.readText(), "fastest" to Vpn.fastest, "other" to other)
                .filter { it.second != null }.joinToString("&") { (k, v) -> "$k=" + java.net.URLEncoder.encode(v, "UTF-8") }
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
        message = if (ok) "Configurazione inviata " + (if (sendToPc) "al PC" else "alla TV") else "La configurazione non è stata accettata"
    }

    private fun installUpdate(release: Updater.Release) = work {
        message = "Scarico la versione ${release.version}…"
        val apk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Updater.download(this@MainActivity, release) }
        message = if (Updater.install(this, apk)) null else "Consenti a D Net di installare app, poi premi di nuovo Aggiorna"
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
            // (just opened, the engine needs a moment to say so)
            val s = withTimeoutOrNull(10_000) { Vpn.state.first { it.tailscale != "NoState" } } ?: Vpn.state.value
            if (!s.service && (s.tailscaleOn || Vpn.wantSurfshark) && VpnService.prepare(this@MainActivity) == null) {
                work { Vpn.switch(this@MainActivity, s.tailscaleOn.takeIf { it }, Vpn.wantSurfshark.takeIf { it }) }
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

    private fun save(text: String, fastest: String? = null, other: String? = null) {
        lifecycleScope.launch {
            // sent from the phone while the VPN is still turning on: it waits, instead of being lost
            snapshotFlow { busy }.first { !it }
            work {
                Vpn.saveConf(text, fastest, other)
                loadConf()
                importing = false
                message = "Configurazione $vpnName salvata"
            }
        }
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
        val head = "D Net ${packageManager.getPackageInfo(packageName, 0).versionName} · Android ${Build.VERSION.RELEASE}\n" +
            "Tailscale: ${s.tailscale} · $vpnName: ${s.surfshark}\n\n$report\n"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, head + log.takeLast(200_000)), "Diagnostica D Net"))
    }

    // ───────────────────────────── Screen ─────────────────────────────

    @Composable
    private fun Screen() {
        val s by Vpn.state.collectAsState()
        val on = animateFloatAsState(if (s.anyOn) 1f else 0f, tween(900), label = "on")
        LaunchedEffect(message) { if (message != null) { delay(4000); message = null } }
        LaunchedEffect(s.tailscale) { if (s.loggedIn && showLogin) { showLogin = false; message = "Accesso a Tailscale riuscito" } }
        // the sheet keeps its address while it slides away
        val sendShown = remember { mutableStateOf<String?>(null) }
        if (sendTo != null) sendShown.value = sendTo
        val sheetOpen = showLogin || importing || sendTo != null || showMore || showApps

        Surface(Modifier.fillMaxSize(), color = DF.Bg) {
            Box(Modifier.fillMaxSize()) {
                Aurora { on.value }
                // on TV the remote must not wander behind an open sheet
                if (!(isTv && sheetOpen)) BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val wide = maxWidth > 720.dp
                    if (wide) {
                        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 16.dp)) {
                            TopBar(s)
                            Row(
                                Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(48.dp),
                            ) {
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Hero(s, 240.dp) }
                                // the padding leaves room for the focused card, which grows
                                Column(
                                    Modifier.weight(1.1f).verticalScroll(rememberScrollState()).padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    UpdateBanner()
                                    Vpns(s)
                                    Routes(s)
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TopBar(s)
                            Hero(s, 236.dp)
                            Spacer(Modifier.height(4.dp))
                            UpdateBanner()
                            Vpns(s)
                            Routes(s)
                        }
                    }
                }
                Sheet(showLogin, "Accedi a Tailscale", Icons.Rounded.Hub, onClose = { showLogin = false }) { LoginContent(s) }
                Sheet(importing, "VPN per internet", Icons.Rounded.Shield, full = isTv, onClose = { importing = false }) { ImportContent() }
                Sheet(sendTo != null, if (sendToPc) "Copia sul PC" else "Copia sulla TV", if (sendToPc) Icons.Rounded.Computer else Icons.Rounded.Tv, onClose = { sendTo = null }) { sendShown.value?.let { SendContent(it) } }
                Sheet(showMore, "Info e strumenti", Icons.Rounded.Tune, onClose = { showMore = false }) { MoreContent() }
                Sheet(showApps, "App e VPN", Icons.Rounded.Apps, full = isTv, onClose = { showApps = false }) { AppsContent() }
                Toast(Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    @Composable
    private fun TopBar(s: Vpn.State) {
        Row(Modifier.fillMaxWidth().height(52.dp).reveal(0), verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(10.dp)
            Image(painterResource(R.drawable.ic_launcher_art), null, Modifier.size(38.dp).clip(shape).border(1.dp, DF.Line, shape))
            Spacer(Modifier.width(12.dp))
            Text("D Net", style = MaterialTheme.typography.titleLarge, color = DF.Text)
            Spacer(Modifier.weight(1f))
            StatusPill(s.anyOn)
            Spacer(Modifier.width(10.dp))
            RoundButton(Icons.Rounded.MoreHoriz, "Altro") { showMore = true }
        }
    }

    @Composable
    private fun StatusPill(on: Boolean) {
        val color by animateColorAsState(if (on) DF.Success else DF.Muted, tween(260), label = "pill")
        Row(
            Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.32f), CircleShape)
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(7.dp))
            AnimatedContent(if (on) "Protetto" else "Spento", label = "pill") {
                Text(it, style = MaterialTheme.typography.labelSmall, color = color)
            }
        }
    }

    @Composable
    private fun Hero(s: Vpn.State, size: Dp) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
        Power(s, size, Modifier.reveal(1).focusRequester(focus))
        AnimatedContent(
            targetState = Vpn.statusText(s) to s.anyOn,
            transitionSpec = {
                (fadeIn(tween(350, 120)) + slideInVertically(tween(520, easing = Motion.Letter)) { it / 2 }) togetherWith
                    (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
            },
            modifier = Modifier.reveal(2),
            label = "status",
        ) { (status, lit) ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Headline(status.first, lit)
                Spacer(Modifier.height(8.dp))
                Text(status.second, style = MaterialTheme.typography.bodyMedium, color = DF.Muted, textAlign = TextAlign.Center)
            }
        }
    }

    /** The status in large type; when on, its last word is gold and gets a hand-drawn underline. */
    @Composable
    private fun Headline(text: String, lit: Boolean) {
        val line = remember { Animatable(0f) }
        LaunchedEffect(Unit) { delay(350); line.animateTo(1f, tween(700, easing = Motion.Reveal)) }
        val style = MaterialTheme.typography.displaySmall
        if (!lit) return Text(text, style = style, color = DF.Text)
        Row {
            Text(text.substringBeforeLast(' ') + " ", style = style, color = DF.Text)
            Text(
                text.substringAfterLast(' '), style = style, color = DF.Primary,
                modifier = Modifier.drawBehind {
                    val y = size.height + 1.dp.toPx()
                    val path = Path().apply {
                        moveTo(0f, y)
                        for (i in 1..(24 * line.value).toInt()) {
                            val f = i / 24f
                            lineTo(size.width * f, y + sin(f * PI.toFloat() * 2.2f) * 2.5.dp.toPx() - f * 3.dp.toPx())
                        }
                    }
                    if (line.value > 0f) drawPath(path, DF.PrimaryStrong, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                },
            )
        }
    }

    /**
     * The power button: a disc that turns to gold, inside one ring for each VPN (outer Tailscale, inner internet).
     * A ring draws itself when its VPN turns on; while working an arc of light runs around both.
     */
    @Composable
    private fun Power(s: Vpn.State, size: Dp, modifier: Modifier) {
        val infinite = rememberInfiniteTransition(label = "power")
        val slow by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "slow")
        val fast by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "fast")
        val on by animateFloatAsState(if (s.anyOn) 1f else 0f, tween(620, easing = Motion.Reveal), label = "on")
        val outer by animateFloatAsState(if (s.tailscaleOn) 1f else 0f, tween(900, easing = Motion.Reveal), label = "outer")
        val inner by animateFloatAsState(if (s.surfshark) 1f else 0f, tween(900, easing = Motion.Reveal), label = "inner")
        val working by animateFloatAsState(if (busy) 1f else 0f, tween(400), label = "busy")
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val focused by source.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (pressed) 0.92f else if (focused) 1.04f else 1f, spring(dampingRatio = 0.42f, stiffness = 380f), label = "press")

        Box(
            modifier.size(size).scale(scale).clip(CircleShape)
                .clickable(interactionSource = source, indication = null, enabled = !busy, role = Role.Button, onClick = ::power),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2
                drawCircle(Brush.radialGradient(listOf(DF.PrimaryStrong.copy(alpha = 0.10f + 0.28f * on), Color.Transparent), center, r), r)
                ring(r * 0.93f, outer, slow)
                ring(r * 0.80f, inner, -slow)
                if (working > 0f) {
                    arc(r * 0.93f, fast, 80f, SolidColor(DF.Secondary.copy(alpha = working)))
                    arc(r * 0.80f, -fast, 80f, SolidColor(DF.Secondary.copy(alpha = working)))
                }
                val disc = r * 0.65f
                val from = Offset(center.x - disc, center.y - disc)
                val to = Offset(center.x + disc, center.y + disc)
                drawCircle(Brush.linearGradient(listOf(lerp(DF.SurfaceHigher, DF.Primary, on), lerp(DF.Surface, DF.PrimaryStrong, on)), from, to), disc)
                drawCircle(lerp(DF.LineStrong, DF.Secondary, on), disc, style = Stroke(1.dp.toPx()))
                if (focused) drawCircle(DF.Text, disc + 6.dp.toPx(), style = Stroke(3.dp.toPx()))
            }
            Icon(
                Icons.Rounded.PowerSettingsNew, if (s.anyOn) "Spegni" else "Accendi",
                Modifier.size(size * 0.24f).graphicsLayer { alpha = 1f - 0.5f * working },
                tint = lerp(DF.Primary, DF.OnPrimary, on),
            )
        }
    }

    private fun DrawScope.ring(radius: Float, level: Float, angle: Float) {
        drawCircle(DF.Line, radius, style = Stroke(2.dp.toPx()))
        // the light turns inside the ring, the ring itself starts from the top
        if (level > 0f) rotate(angle) {
            arc(radius, -90f - angle, 360f * level, Brush.sweepGradient(listOf(DF.PrimaryStrong, DF.PrimaryStrong, DF.Secondary, DF.PrimaryStrong), center))
        }
    }

    private fun DrawScope.arc(radius: Float, start: Float, sweep: Float, brush: Brush) = drawArc(
        brush, start, sweep, false, Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2),
        style = Stroke(4.dp.toPx(), cap = StrokeCap.Round),
    )

    @Composable
    private fun Vpns(s: Vpn.State) {
        VpnCard(
            name = "Tailscale", lane = "Tailnet", icon = Icons.Rounded.Hub, on = s.tailscaleOn,
            detail = when {
                !s.loggedIn -> "Non collegato"
                s.tailscaleOn -> listOfNotNull(s.device, s.ip).joinToString(" · ").ifEmpty { "Connessione…" }
                else -> "Spento" + (s.device?.let { " · $it" } ?: "")
            },
            onClick = ::toggleTailscale,
            action = if (s.loggedIn) "Esci" else "Accedi",
            onAction = { if (s.loggedIn) work { Vpn.logout() } else toggleTailscale() },
            modifier = Modifier.reveal(3),
        )
        VpnCard(
            name = vpnName, lane = "Internet", icon = Icons.Rounded.Shield, on = s.surfshark,
            detail = if (!hasConf) "Non configurato" else if (s.surfshark) country ?: "Traffico protetto" else "Spento" + (country?.let { " · $it" } ?: ""),
            onClick = ::toggleSurfshark,
            action = if (hasConf) "Cambia server" else "Configura",
            onAction = { importing = true },
            modifier = Modifier.reveal(4),
        )
    }

    @Composable
    private fun VpnCard(
        name: String, lane: String, icon: ImageVector, on: Boolean, detail: String,
        onClick: () -> Unit, action: String, onAction: () -> Unit, modifier: Modifier,
    ) {
        val level by animateFloatAsState(if (on) 1f else 0f, tween(500), label = "card")
        @Composable fun Card(modifier: Modifier) = Focusable(
            RoundedCornerShape(26.dp), DF.Card, lerp(DF.Line, DF.Primary.copy(alpha = 0.6f), level),
            modifier, pressedScale = 0.97f, checked = on, onClick = onClick,
        ) {
            Column(Modifier.background(DF.Primary.copy(alpha = 0.06f * level)).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(icon, level)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, color = DF.Text)
                        Text(detail, style = MaterialTheme.typography.bodyMedium, color = DF.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(12.dp))
                    Toggle(level)
                }
                if (!isTv) {
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(lane)
                        Spacer(Modifier.weight(1f))
                        Focusable(RoundedCornerShape(14.dp), SolidColor(DF.Surface), DF.LineStrong, onClick = onAction) {
                            Text(action, Modifier.padding(horizontal = 14.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge, color = DF.Text)
                        }
                    }
                }
            }
        }
        if (!isTv) return Card(modifier.fillMaxWidth())
        // the remote cannot get to a button inside the card: on TV it sits beside it
        Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(Modifier.weight(1f))
            Focusable(RoundedCornerShape(26.dp), DF.Card, DF.LineStrong, Modifier.width(104.dp).fillMaxHeight(), onClick = onAction) {
                Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
                    Text(action, style = MaterialTheme.typography.labelLarge, color = DF.Text, textAlign = TextAlign.Center)
                }
            }
        }
    }

    /** Where the traffic goes right now: one lit lane per destination. */
    @Composable
    private fun Routes(s: Vpn.State) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.reveal(5).fillMaxWidth().clip(shape).background(DF.Card).border(1.dp, DF.Line, shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Percorso del traffico", style = MaterialTheme.typography.titleMedium, color = DF.Text)
            Lane("Tailnet", if (s.tailscaleOn) "Tailscale" else "Spenta", s.tailscaleOn)
            Lane("Internet", if (s.surfshark) vpnName else "Diretto", s.surfshark)
            Lane("Rete di casa", "Diretta", false)
            directApps?.let { (apps, path) -> Lane(apps, path, false) }
        }
    }

    @Composable
    private fun Lane(from: String, to: String, on: Boolean) {
        val level by animateFloatAsState(if (on) 1f else 0f, tween(500), label = "lane")
        val x by rememberInfiniteTransition(label = "flow")
            .animateFloat(-0.3f, 1.3f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "x")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(from, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium, color = DF.Text)
            // light running along the lane: traffic flowing through that VPN
            Canvas(Modifier.weight(1f).height(4.dp).clip(CircleShape)) {
                drawRect(DF.SurfaceHigher)
                if (level > 0f) {
                    val w = size.width
                    drawRect(DF.PrimaryStrong, size = Size(w * level, size.height), alpha = 0.55f)
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, DF.Secondary, Color.Transparent), startX = (x - 0.25f) * w, endX = (x + 0.25f) * w),
                        size = Size(w * level, size.height),
                    )
                }
            }
            AnimatedContent(to, Modifier.widthIn(min = 88.dp).padding(start = 12.dp), label = "to") {
                Text(it, style = MaterialTheme.typography.labelLarge, color = lerp(DF.Muted, DF.Primary, level), textAlign = TextAlign.End)
            }
        }
    }

    /** A gold band with a reflection running across it. */
    @Composable
    private fun UpdateBanner() {
        AnimatedVisibility(update != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val u = update ?: return@AnimatedVisibility
            val x by rememberInfiniteTransition(label = "banner")
                .animateFloat(-0.5f, 2.5f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "x")
            Focusable(RoundedCornerShape(22.dp), DF.Gold, Color.Transparent, Modifier.fillMaxWidth(), pressedScale = 0.97f, onClick = { installUpdate(u) }) {
                Row(
                    Modifier.fillMaxWidth().drawBehind {
                        val c = size.width * x
                        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), Offset(c - 160f, 0f), Offset(c + 160f, size.height)))
                    }.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Downloading, null, tint = DF.OnPrimary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Nuova versione ${u.version}", style = MaterialTheme.typography.titleMedium, color = DF.OnPrimary)
                        Text("Tocca per aggiornare", style = MaterialTheme.typography.bodySmall, color = DF.OnPrimary)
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
            enter = fadeIn() + slideInVertically(spring(dampingRatio = 0.6f, stiffness = 380f)) { it },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            val shape = RoundedCornerShape(18.dp)
            Text(
                shown.value,
                Modifier.clip(shape).background(DF.SurfaceHigher).border(1.dp, DF.LineStrong, shape).padding(horizontal = 18.dp, vertical = 14.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium, color = DF.Text,
            )
        }
    }

    // ───────────────────────────── Building blocks ─────────────────────────────

    /**
     * A pressable surface that shrinks and springs back, and gets an ivory ring under the TV remote's focus.
     * With [checked] screen readers announce it as a switch.
     */
    @Composable
    private fun Focusable(
        shape: Shape, fill: Brush, border: Color, modifier: Modifier = Modifier, pressedScale: Float = 0.95f,
        checked: Boolean? = null, onClick: () -> Unit, content: @Composable () -> Unit,
    ) {
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val pressed by source.collectIsPressedAsState()
        val scale by animateFloatAsState(
            if (pressed) pressedScale else if (focused) 1.02f else 1f,
            spring(dampingRatio = if (pressed) 1f else 0.42f, stiffness = if (pressed) 900f else 380f), label = "press",
        )
        Box(
            modifier.scale(scale).clip(shape).background(fill)
                .border(BorderStroke(if (focused) 2.dp else 1.dp, if (focused) DF.Text else border), shape)
                .semantics { checked?.let { toggleableState = ToggleableState(it) } }
                .clickable(interactionSource = source, indication = null, role = if (checked != null) Role.Switch else Role.Button, onClick = onClick),
        ) { content() }
    }

    @Composable
    private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
        Focusable(CircleShape, SolidColor(DF.Surface), DF.Line, onClick = onClick) {
            Icon(icon, label, Modifier.padding(11.dp).size(22.dp), tint = DF.Text)
        }
    }

    /** An icon in the family's squircle; it fills with gold as [level] goes to 1. */
    @Composable
    private fun IconTile(icon: ImageVector, level: Float = 0f) {
        val shape = RoundedCornerShape(27)
        Box(
            Modifier.size(46.dp).clip(shape).background(DF.SurfaceHigher).drawBehind { drawRect(DF.Gold, alpha = level) }.border(1.dp, DF.Line, shape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(22.dp), tint = lerp(DF.Primary, DF.OnPrimary, level)) }
    }

    @Composable
    private fun Pill(text: String, color: Color = DF.Primary) {
        Text(
            text,
            Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.32f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
        )
    }

    /** Drawn only: the card around it is the switch. */
    @Composable
    private fun Toggle(level: Float) {
        Box(
            Modifier.size(50.dp, 30.dp).clip(CircleShape).background(DF.SurfaceHigher).drawBehind { drawRect(DF.Gold, alpha = level) }
                .border(1.dp, lerp(DF.LineStrong, Color.Transparent, level), CircleShape).padding(4.dp),
        ) {
            Box(Modifier.graphicsLayer { translationX = level * 20.dp.toPx() }.size(22.dp).clip(CircleShape).background(lerp(DF.Muted, DF.OnPrimary, level)))
        }
    }

    @Composable
    private fun GoldButton(label: String, icon: ImageVector, focus: FocusRequester? = null, onClick: () -> Unit) {
        Focusable(
            RoundedCornerShape(18.dp), DF.Gold, Color.Transparent,
            Modifier.fillMaxWidth().let { m -> focus?.let { m.focusRequester(it) } ?: m }, onClick = onClick,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = DF.OnPrimary)
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), color = DF.OnPrimary, textAlign = TextAlign.Center)
            }
        }
    }

    /** A row in a sheet: icon, title and a line of detail; with [checked], a switch. */
    @Composable
    private fun ActionRow(icon: ImageVector, title: String, detail: String, checked: Boolean? = null, onClick: () -> Unit) {
        Focusable(RoundedCornerShape(20.dp), DF.Card, DF.Line, Modifier.fillMaxWidth(), pressedScale = 0.97f, checked = checked, onClick = onClick) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = DF.Text)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = DF.Muted)
                }
                checked?.let { on ->
                    val level by animateFloatAsState(if (on) 1f else 0f, tween(260), label = "toggle")
                    Spacer(Modifier.width(12.dp))
                    Toggle(level)
                }
            }
        }
    }

    /** The list is the last column: without this, Right would jump up to the Close button. */
    private fun Modifier.inTvList() = if (isTv) focusProperties { right = FocusRequester.Cancel } else this

    @Composable
    private fun Hint(text: String) {
        Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = DF.Muted)
    }

    /**
     * A panel over the screen: a bottom sheet on the phone, a centred card on wide screens and TV.
     * Closes with Back or a tap on the dimmed background.
     * With [full] it fills the TV and does not scroll: the content fits, or scrolls its own lists.
     */
    @Composable
    private fun Sheet(visible: Boolean, title: String, icon: ImageVector, full: Boolean = false, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        BackHandler(enabled = visible, onBack = onClose)
        AnimatedVisibility(visible, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            BoxWithConstraints(
                Modifier.fillMaxSize().background(DF.Bg.copy(alpha = 0.75f))
                    // TV: swallow clicks behind without taking the remote's focus
                    .pointerInput(Unit) { detectTapGestures { if (!isTv) onClose() } },
            ) {
                val wide = maxWidth > 720.dp || isTv
                val panel = if (wide) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                Column(
                    Modifier.align(if (wide) Alignment.Center else Alignment.BottomCenter)
                        .then(if (wide) Modifier.safeDrawingPadding().padding(24.dp).widthIn(max = if (full) 912.dp else 560.dp) else Modifier.statusBarsPadding().padding(top = 40.dp).fillMaxWidth())
                        .animateEnterExit(
                            enter = if (wide) scaleIn(tween(520, easing = Motion.Reveal), initialScale = 0.94f) + fadeIn()
                            else slideInVertically(tween(520, easing = Motion.Reveal)) { it },
                            exit = if (wide) scaleOut(targetScale = 0.94f) + fadeOut() else slideOutVertically(tween(220)) { it },
                        )
                        .pointerInput(Unit) { detectTapGestures { } }
                        .clip(panel)
                        .background(DF.BgElevated)
                        .border(1.dp, Brush.verticalGradient(listOf(DF.LineStrong, DF.Line)), panel)
                        // the TV's keyboard covers the lower half, where there are no fields
                        .then(if (full) Modifier.fillMaxHeight() else Modifier.imePadding().verticalScroll(rememberScrollState()))
                        .then(if (wide) Modifier else Modifier.navigationBarsPadding())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!wide) Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(DF.LineStrong))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(icon, 1f)
                        Spacer(Modifier.width(14.dp))
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = DF.Text)
                        RoundButton(Icons.Rounded.Close, "Chiudi", onClose)
                    }
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
                    Column(
                        Modifier.fillMaxWidth().then(if (full) Modifier.weight(1f) else Modifier).focusRequester(focus).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    /** The code to scan, with its address below. */
    @Composable
    private fun Qr(text: String) {
        val bitmap = remember(text) { qr(text) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(
                bitmap.asImageBitmap(), "Codice QR da inquadrare",
                Modifier.border(3.dp, DF.Gold, RoundedCornerShape(26.dp)).padding(8.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(6.dp).size(200.dp),
            )
            Text(text, style = MaterialTheme.typography.bodySmall, color = DF.Muted, textAlign = TextAlign.Center)
        }
    }

    /** On TV a focused text field opens the keyboard over the screen: there it is a button, and OK starts the typing. */
    @Composable
    private fun Field(value: String, onChange: (String) -> Unit, label: String, mono: Boolean = false) {
        var typing by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        if (isTv) {
            var used by remember { mutableStateOf(false) }
            LaunchedEffect(typing) { if (used) runCatching { focus.requestFocus() }; used = true }
            if (!typing) return Focusable(
                RoundedCornerShape(16.dp), SolidColor(DF.Bg), DF.LineStrong, Modifier.fillMaxWidth().focusRequester(focus), onClick = { typing = true },
            ) {
                Row(Modifier.height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        value.ifEmpty { label }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                        color = if (value.isEmpty()) DF.Muted else DF.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Rounded.Keyboard, null, Modifier.size(20.dp), tint = DF.Muted)
                }
            }
        }
        var entered by remember { mutableStateOf(false) }
        OutlinedTextField(
            value, onChange,
            Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (it.isFocused) entered = true else if (entered) { entered = false; typing = false } },
            label = { Text(label) }, singleLine = true,
            keyboardActions = KeyboardActions { defaultKeyboardAction(ImeAction.Done); typing = false },
            shape = RoundedCornerShape(16.dp),
            textStyle = MaterialTheme.typography.bodyLarge.let { if (mono) it.copy(fontFamily = FontFamily.Monospace) else it },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = DF.Text, unfocusedTextColor = DF.Text,
                focusedContainerColor = DF.Bg, unfocusedContainerColor = DF.Bg,
                focusedBorderColor = DF.Primary, unfocusedBorderColor = DF.LineStrong,
                focusedLabelColor = DF.Primary, unfocusedLabelColor = DF.Muted, cursorColor = DF.Primary,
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
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (opens(browser)) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
                GoldButton("Apri nel browser", Icons.Rounded.Language, focus) { startActivity(browser) }
            }
        }
    }

    @Composable
    private fun ColumnScope.ImportContent() {
        val receiver = remember { runCatching { ConfReceiver { runOnUiThread { save(it.conf, it.fastest, it.other) } } }.getOrNull() }
        DisposableEffect(Unit) { onDispose { receiver?.close() } }
        val saved = remember { runCatching { Vpn.surfsharkConf.readText() }.getOrNull() }
        var key by remember { mutableStateOf(Surfshark.keyOf(saved) ?: "") }
        var fastest by remember { mutableStateOf(Vpn.fastest != null) }
        var host by remember { mutableStateOf(Surfshark.hostOf(saved)) }
        var exclude by remember { mutableStateOf(Vpn.fastest.orEmpty()) }
        var query by remember { mutableStateOf("") }
        var servers by remember { mutableStateOf(Surfshark.servers) }
        var loadError by remember { mutableStateOf(false) }
        var fromPhone by remember { mutableStateOf(false) }
        var protonTab by remember { mutableStateOf(Vpn.proton) }
        LaunchedEffect(Unit) {
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Surfshark.load() } }
                .onSuccess { servers = it }.onFailure { loadError = true }
        }
        val noKey = remember { key.isBlank() }
        // With the fastest server the list is of countries, to exclude some
        val rows = if (fastest) Surfshark.countries(servers) else servers.map { it.host to it.label }
        val shown = rows.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) }

        fun use(server: Surfshark.Server?) = when {
            key.isBlank() -> message = if (isTv) "Prima serve la chiave di Surfshark: inquadra il codice con il telefono" else "Incolla la chiave privata di Surfshark"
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

        @Composable fun Provider() = Segmented(
            if (protonTab) 1 else 0, "Surfshark" to Icons.Rounded.Shield, "Proton VPN" to Icons.Rounded.Lock,
        ) { protonTab = it == 1 }
        @Composable fun Proton() {
            Hint(
                "Proton VPN non ha un elenco pubblico dei server: sul sito account.protonvpn.com apri Download → Configurazioni WireGuard, " +
                    "scegli il server e scarica il file .conf, poi " + (if (isTv) "invialo dal telefono. " else "sceglilo qui sotto. ") + "Per cambiare paese importa un altro file. " +
                    "Con Proton Plus evita i server con FREE nel nome (come NL-FREE#160): sono quelli gratuiti, più lenti.",
            )
            if (Vpn.protonConf.exists() && !Vpn.proton) {
                val country = Surfshark.protonCountry(runCatching { Vpn.protonConf.readText() }.getOrNull())
                GoldButton("Usa Proton VPN" + (country?.let { " · $it" } ?: ""), Icons.Rounded.Lock) {
                    work { Vpn.useProton(true); loadConf(); importing = false; message = "Ora usi Proton VPN" }
                }
            }
        }
        @Composable fun Mode() = Segmented(
            if (fastest) 0 else 1, "Il più veloce" to Icons.Rounded.Bolt, "Server fisso" to Icons.Rounded.Place,
        ) { fastest = it == 0; query = "" }
        @Composable fun Loading() = Hint(if (loadError) "Elenco dei server non disponibile: controlla la connessione, oppure usa il file .conf." else "Carico i server…")
        @Composable fun Search() = Field(query, { query = it }, if (fastest) "Cerca i paesi da escludere" else "Cerca paese o città")
        @Composable fun Option(id: String, label: String, modifier: Modifier = Modifier) {
            val selected = if (fastest) id.uppercase() in Surfshark.codes(exclude) else id == host
            val tint = if (fastest) DF.Error else DF.Primary
            Focusable(
                RoundedCornerShape(14.dp), SolidColor(if (selected) tint.copy(alpha = 0.14f) else Color.Transparent), Color.Transparent,
                modifier.fillMaxWidth().inTvList(), pressedScale = 0.97f, checked = selected,
                onClick = {
                    if (fastest) exclude = Surfshark.codes(exclude).let { if (selected) it - id.uppercase() else it + id.uppercase() }.joinToString(",")
                    // on TV the confirm button would be a whole list away: OK on a server uses it
                    else if (isTv) use(servers.firstOrNull { it.host == id })
                    else host = id
                },
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = DF.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                        if (fastest) Pill("Escluso", tint)
                        else Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = tint)
                    }
                }
            }
        }
        @Composable fun Confirm() {
            val server = servers.firstOrNull { it.host == host }
            val excluded = Surfshark.codes(exclude).mapNotNull { c -> servers.firstOrNull { it.code.uppercase() == c }?.country }.joinToString(", ").ifEmpty { null }
            GoldButton(
                when {
                    fastest -> "Usa il più veloce" + (excluded?.let { ", tranne $it" } ?: "")
                    server == null -> "Scegli un server"
                    else -> "Usa ${server.country} · ${server.location}"
                },
                if (fastest) Icons.Rounded.Bolt else Icons.Rounded.Place,
            ) { use(server) }
        }
        @Composable fun ConfFile() {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            if (opens(picker)) {
                ActionRow(Icons.Rounded.Description, "Scegli il file .conf", "Scaricato dal sito Surfshark o Proton VPN") { pickConf.launch(arrayOf("*/*")) }
            }
        }

        // TV: everything on one screen, the code always in sight; only the list scrolls, and Left leaves it
        if (isTv) return Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            receiver?.url?.let { url ->
                Column(Modifier.width(228.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Dal telefono", style = MaterialTheme.typography.titleLarge, color = DF.Text)
                    Text("Inquadra il codice, sulla stessa rete Wi-Fi: copi la configurazione del telefono o inserisci la chiave da lì.", style = MaterialTheme.typography.bodySmall, color = DF.Muted)
                    Qr(url)
                }
            }
            Column(
                (if (protonTab) Modifier.weight(1f) else Modifier.width(264.dp)).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Provider()
                if (protonTab) Proton()
                else {
                    if (noKey) Field(key, { key = it.trim() }, "Chiave privata", mono = true)
                    Mode()
                    if (servers.isNotEmpty()) {
                        if (fastest) Confirm()
                        Hint(if (fastest) "A ogni accensione D Net sceglie il server che risponde prima. Con OK escludi un paese." else "Premi OK su un server per usarlo.")
                    }
                }
                ConfFile()
            }
            if (!protonTab) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (servers.isEmpty()) return@Column Loading()
                Search()
                androidx.compose.runtime.key(fastest) {
                    // opens on the server in use
                    val current = remember { if (fastest) -1 else shown.indexOfFirst { it.first == host } }
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (current >= 0) runCatching { focus.requestFocus() } }
                    LazyColumn(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(DF.Bg).border(1.dp, DF.Line, RoundedCornerShape(20.dp)),
                        rememberLazyListState((current - 2).coerceAtLeast(0)),
                        contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(shown, key = { it.first }) { (id, label) -> Option(id, label, if (id == host && !fastest) Modifier.focusRequester(focus) else Modifier) }
                    }
                }
            }
        }

        Provider()
        if (protonTab) Proton()
        else {
            Hint("Sul sito Surfshark apri VPN → Configurazione manuale → WireGuard e genera una coppia di chiavi. Incolla qui la chiave privata.")
            Field(key, { key = it.trim() }, "Chiave privata", mono = true)

            Step("Server")
            Mode()
            if (servers.isEmpty()) Loading()
            else {
                AnimatedContent(fastest, label = "mode") { f ->
                    Text(
                        if (f) "A ogni accensione D Net sceglie il server che risponde prima. Tocca i paesi da escludere."
                        else "Scegli un server fisso. La chiave resta anche se cambi paese.",
                        style = MaterialTheme.typography.bodyMedium, color = DF.Muted,
                    )
                }
                Search()
                Column(
                    Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(20.dp))
                        .background(DF.Bg).border(1.dp, DF.Line, RoundedCornerShape(20.dp))
                        .verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) { shown.forEach { (id, label) -> Option(id, label) } }
                Confirm()
            }
        }

        Step("Altri modi")
        ConfFile()
        receiver?.url?.let { url ->
            ActionRow(Icons.Rounded.QrCode2, "Dal telefono", if (fromPhone) "Inquadra il codice, sulla stessa rete Wi-Fi" else "Mostra il codice da inquadrare") { fromPhone = !fromPhone }
            AnimatedVisibility(fromPhone, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Hint("Copia la configurazione di D Net del telefono, oppure inserisci la chiave o invia il file da lì.")
                    Qr(url)
                }
            }
        }
    }

    @Composable
    private fun Step(text: String) {
        Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = DF.Text)
    }

    /** A few choices, like "Il più veloce" | "Server fisso". The gold highlight stretches: its leading edge arrives first. */
    @Composable
    private fun Segmented(chosen: Int, vararg choices: Pair<String, ImageVector>, onChoose: (Int) -> Unit) {
        val left = remember { Animatable(chosen / choices.size.toFloat()) }
        val right = remember { Animatable((chosen + 1) / choices.size.toFloat()) }
        LaunchedEffect(chosen) {
            val to = chosen / choices.size.toFloat()
            val back = to < left.value
            launch { left.animateTo(to, tween(if (back) 260 else 620, easing = Motion.Reveal)) }
            launch { right.animateTo((chosen + 1) / choices.size.toFloat(), tween(if (back) 620 else 260, easing = Motion.Reveal)) }
        }
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(CircleShape).background(DF.Surface).border(1.dp, DF.Line, CircleShape).padding(4.dp)
                .drawBehind {
                    drawRoundRect(DF.Gold, Offset(size.width * left.value, 0f), Size(size.width * (right.value - left.value), size.height), CornerRadius(size.height / 2))
                },
        ) {
            choices.forEachIndexed { i, (label, icon) ->
                val active = i == chosen
                val color by animateColorAsState(if (active) DF.OnPrimary else DF.Muted, tween(260), label = "tab")
                Focusable(CircleShape, SolidColor(Color.Transparent), Color.Transparent, Modifier.weight(1f).fillMaxHeight(), checked = active, onClick = { onChoose(i) }) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(16.dp), tint = color)
                        Spacer(Modifier.width(6.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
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
            val both = Vpn.surfsharkConf.exists() && Vpn.protonConf.exists()
            Hint(
                (if (sendToPc) "Il PC" else "La TV") + " (${Uri.parse(url).host}) prende la configurazione " +
                    (if (both) "Surfshark e Proton VPN" else vpnName) + " di questo telefono. " +
                    "Tailscale invece si attiva " + (if (sendToPc) "sul PC" else "sulla TV") + " con il suo accesso.",
            )
            GoldButton(if (sendToPc) "Invia al PC" else "Invia alla TV", if (sendToPc) Icons.Rounded.Computer else Icons.Rounded.Tv) { sendSetup(url) }
        }
    }

    @Composable
    private fun ColumnScope.MoreContent() {
        Hint(
            "Tailscale e $vpnName girano insieme dentro un'unica VPN: la tailnet passa da Tailscale, " +
                "tutto il resto da $vpnName. La rete di casa resta raggiungibile.",
        )
        ActionRow(Icons.Rounded.Apps, "App e VPN", appsText()) { showMore = false; showApps = true }
        // a TV has no mobile data to switch to
        if (!isTv) {
            var restart by remember { mutableStateOf(Vpn.restartOnSwitch) }
            ActionRow(
                Icons.Rounded.SwapHoriz, "Riavvia Tailscale al cambio di rete",
                "Quando passi dal Wi-Fi ai dati mobili, o al contrario, lo spegne e lo riaccende da solo e ti avvisa", restart,
            ) { restart = !restart; Vpn.restartOnSwitch = restart }
        }
        update?.let { u -> GoldButton("Aggiorna alla versione ${u.version}", Icons.Rounded.Downloading) { installUpdate(u) } }
        ActionRow(Icons.Rounded.Refresh, "Cerca aggiornamenti", "Versione installata: $version", onClick = ::checkUpdate)
        ActionRow(Icons.Rounded.Summarize, "Condividi diagnostica", "Stato e log del motore VPN", onClick = ::shareLog)
    }

    /** Is there an app for it? Android TV answers with a placeholder that only says there is none. */
    private fun opens(intent: Intent) = intent.resolveActivity(packageManager)?.packageName?.endsWith(".frameworkpackagestubs") == false

    private fun appsText(): String {
        val n = Vpn.apps.size
        val vpn = vpnOf(Vpn.appsFor)
        return when {
            n == 0 -> "Tutte le app usano la VPN"
            Vpn.onlyApps -> (if (n == 1) "Solo un'app usa " else "Solo $n app usano ") + theVpn(Vpn.appsFor)
            else -> if (n == 1) "Un'app resta senza $vpn" else "$n app restano senza $vpn"
        }
    }

    /** What the choice of the apps is about: "VPN" for both. */
    private fun vpnOf(which: Vpn.AppsFor) = when (which) {
        Vpn.AppsFor.BOTH -> "VPN"
        Vpn.AppsFor.TAILSCALE -> "Tailscale"
        Vpn.AppsFor.INTERNET -> vpnName
    }

    private fun theVpn(which: Vpn.AppsFor) = if (which == Vpn.AppsFor.BOTH) "la VPN" else vpnOf(which)

    private class Choice(val pkg: String, val label: String)

    /** The installed apps with an icon on the phone or TV, the chosen ones first. */
    private fun installedApps(): List<Choice> =
        listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)
            .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }.filter { it.packageName != packageName }
            .map { Choice(it.packageName, it.loadLabel(packageManager).toString()) }
            .sortedWith(compareBy({ it.pkg !in Vpn.apps }, { it.label.lowercase() }))

    @Composable
    private fun ColumnScope.AppsContent() {
        var apps by remember { mutableStateOf<List<Choice>?>(null) }
        var only by remember { mutableStateOf(Vpn.onlyApps) }
        var which by remember { mutableStateOf(Vpn.appsFor) }
        var chosen by remember { mutableStateOf(Vpn.apps) }
        var query by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { installedApps() }
            chosen = chosen intersect found.map { it.pkg }.toSet() // without the ones uninstalled since
            apps = found
        }
        @Composable fun Mode() {
            Segmented(
                if (only) 1 else 0, "Tutte tranne…" to Icons.Rounded.Block, "Solo queste" to Icons.Rounded.Check,
            ) { only = it == 1 }
            Segmented(
                which.ordinal, "Entrambe" to Icons.Rounded.DoneAll, "Tailscale" to Icons.Rounded.Hub, vpnName to Icons.Rounded.Shield,
            ) { which = Vpn.AppsFor.entries[it] }
            AnimatedContent(only to which, label = "mode") { (o, w) ->
                Hint(
                    (if (o) "Solo le app che tocchi usano ${theVpn(w)}: le altre " else "Le app che tocchi ") + when (w) {
                        Vpn.AppsFor.BOTH -> "vanno dirette, senza $vpnName e senza Tailscale."
                        Vpn.AppsFor.TAILSCALE -> "non vedono la tailnet, ma restano dietro $vpnName."
                        Vpn.AppsFor.INTERNET -> "vanno su internet dirette, ma vedono la tailnet. Se un'app rifiuta le VPN, scegli Entrambe."
                    },
                )
            }
        }
        @Composable fun Apps(list: List<Choice>, modifier: Modifier) = LazyColumn(
            modifier.clip(RoundedCornerShape(20.dp)).background(DF.Bg).border(1.dp, DF.Line, RoundedCornerShape(20.dp)),
            contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(list, key = { it.pkg }) { app ->
                val selected = app.pkg in chosen
                val tint = if (only) DF.Primary else DF.Error
                Focusable(
                    RoundedCornerShape(14.dp), SolidColor(if (selected) tint.copy(alpha = 0.14f) else Color.Transparent), Color.Transparent,
                    Modifier.fillMaxWidth().inTvList(), pressedScale = 0.97f, checked = selected,
                    onClick = { chosen = if (selected) chosen - app.pkg else chosen + app.pkg },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app.pkg)
                        Spacer(Modifier.width(12.dp))
                        Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = DF.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            Pill((if (only) "Con " else "Senza ") + vpnOf(which), tint)
                        }
                    }
                }
            }
        }
        @Composable fun Confirm() {
            val n = chosen.size
            GoldButton(
                when {
                    n == 0 -> "Usa la VPN con tutte le app"
                    only -> "Usa ${theVpn(which)} solo con " + if (n == 1) "un'app" else "$n app"
                    else -> "Lascia " + (if (n == 1) "un'app" else "$n app") + " senza ${vpnOf(which)}"
                },
                Icons.Rounded.Check,
            ) { work { Vpn.setApps(only, which, chosen); loadConf(); showApps = false; message = appsText() } }
        }

        val list = apps
        // TV: the button beside the list, one press away from any app
        if (isTv) return Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Mode()
                if (list != null) Confirm() else Hint("Carico le app…")
            }
            if (list != null) Apps(list, Modifier.weight(1f).fillMaxHeight())
        }
        Mode()
        if (list == null) return Hint("Carico le app…")
        Field(query, { query = it }, "Cerca un'app")
        Apps(list.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }, Modifier.fillMaxWidth().height(320.dp))
        Confirm()
    }

    @Composable
    private fun AppIcon(pkg: String) {
        val icon by produceState<ImageBitmap?>(null, pkg) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }
        }
        Box(Modifier.size(32.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
    }
}

private fun qr(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) 0xFF050505.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}
