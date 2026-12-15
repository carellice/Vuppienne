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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Night = Color(0xFF0B1020)
private val Indigo = Color(0xFF4A5CF7)
private val Violet = Color(0xFF7B5CFF)
private val Teal = Color(0xFF16C4B4)
private val Sky = Color(0xFF0E8FD0)
private val OffTop = Color(0xFF3A4256)
private val OffBottom = Color(0xFF262C3D)

class MainActivity : ComponentActivity() {
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var importing by mutableStateOf(false)
    private var showLogin by mutableStateOf(false)
    private var hasConf by mutableStateOf(false)
    /** Country of the saved Surfshark server, e.g. "🇮🇹 Italia". */
    private var country by mutableStateOf<String?>(null)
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
        enableEdgeToEdge()
        hasConf = Vpn.conf.exists()
        if (hasConf) country = Surfshark.country(Surfshark.hostOf(Vpn.conf.readText()))
        if (Build.VERSION.SDK_INT >= 33 && !isTv) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { MaterialTheme(colorScheme = darkColorScheme(background = Night, surface = Night)) { Screen() } }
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

    /** Sends this phone's Surfshark setup to the TV's page (the same form the manual setup uses). */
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
            message = "Accedi a Tailscale o importa la configurazione Surfshark"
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
        hasConf = true
        country = Surfshark.country(Surfshark.hostOf(text))
        importing = false
        message = "Configurazione Surfshark salvata"
    }

    @Composable
    private fun Screen() {
        val s by Vpn.state.collectAsState()
        val top by animateColorAsState(
            when { s.tailscaleOn && s.surfshark -> Indigo; s.tailscaleOn -> Indigo; s.surfshark -> Teal; else -> OffTop },
            tween(500), label = "top",
        )
        val bottom by animateColorAsState(
            when { s.tailscaleOn && s.surfshark -> Teal; s.tailscaleOn -> Violet; s.surfshark -> Sky; else -> OffBottom },
            tween(500), label = "bottom",
        )
        LaunchedEffect(message) { if (message != null) { delay(4000); message = null } }
        LaunchedEffect(s.tailscale) { if (s.loggedIn && showLogin) { showLogin = false; message = "Accesso a Tailscale riuscito" } }

        Surface(Modifier.fillMaxSize(), color = Night) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top.copy(alpha = 0.28f), Night, Night)))) {
                // on TV the remote must not wander behind an open dialog
                if (!(isTv && (showLogin || importing || sendTo != null))) BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val wide = maxWidth > 720.dp
                    if (wide) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 32.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(56.dp),
                        ) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Hero(s, top, bottom, size = 220.dp)
                            }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Title()
                                Cards(s)
                                Footnote()
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Title()
                            Spacer(Modifier.height(28.dp))
                            Hero(s, top, bottom, size = 190.dp)
                            Spacer(Modifier.height(32.dp))
                            Cards(s)
                            Spacer(Modifier.height(16.dp))
                            Footnote()
                        }
                    }
                }
                if (showLogin) LoginDialog(s)
                if (importing) ImportDialog()
                sendTo?.let { SendDialog(it) }
                AnimatedVisibility(
                    visible = message != null,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(20.dp),
                    enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
                ) {
                    Text(
                        message ?: "", Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E2436)).padding(16.dp, 12.dp),
                        color = Color.White,
                    )
                }
            }
        }
    }

    @Composable
    private fun Title() {
        Text("Vuppienne", Modifier.fillMaxWidth(), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }

    @Composable
    private fun Hero(s: Vpn.State, top: Color, bottom: Color, size: Dp) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
        PowerButton(s.anyOn, busy, top, bottom, size, Modifier.focusRequester(focus), ::power)
        Spacer(Modifier.height(24.dp))
        AnimatedContent(
            targetState = Vpn.statusText(s),
            transitionSpec = { (fadeIn(tween(300)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(200)) + slideOutVertically { -it / 3 }) },
            label = "status",
        ) { (title, detail) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text(detail, fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center)
            }
        }
    }

    @Composable
    private fun Cards(s: Vpn.State) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            VpnCard(
                name = "Tailscale", icon = Icons.Rounded.Hub, a = Indigo, b = Violet,
                on = s.tailscaleOn,
                detail = when {
                    !s.loggedIn -> "Tocca per accedere"
                    s.tailscaleOn -> listOfNotNull(s.device, s.ip).joinToString(" · ").ifEmpty { "Connessione…" }
                    else -> "Spento" + (s.device?.let { " · $it" } ?: "")
                },
                onClick = ::toggleTailscale,
                action = if (s.loggedIn) "Esci" else null,
                onAction = { work { Vpn.logout() } },
            )
            VpnCard(
                name = "Surfshark", icon = Icons.Rounded.Shield, a = Teal, b = Sky,
                on = s.surfshark,
                detail = if (!hasConf) "Tocca per importare la configurazione" else if (s.surfshark) country?.let { "Connesso da $it" } ?: "Traffico protetto" else "Spento",
                onClick = ::toggleSurfshark,
                action = if (hasConf) "Cambia" else null,
                onAction = { importing = true },
            )
        }
    }

    @Composable
    private fun Footnote() {
        Text(
            "Tailscale e Surfshark girano insieme dentro un'unica VPN: la tailnet passa da Tailscale, " +
                "tutto il resto da Surfshark. La rete di casa resta raggiungibile.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f),
        )
        update?.let { u -> Button("Aggiorna alla versione ${u.version}") { installUpdate(u) } }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Focusable(RoundedCornerShape(12.dp), Color.Transparent, Color.Transparent, onClick = ::shareLog) {
                Text("Condividi diagnostica", Modifier.padding(vertical = 8.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
            }
            Focusable(RoundedCornerShape(12.dp), Color.Transparent, Color.Transparent, onClick = ::checkUpdate) {
                Text("Cerca aggiornamenti · $version", Modifier.padding(vertical = 8.dp), fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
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
        val head = "Vuppienne ${packageManager.getPackageInfo(packageName, 0).versionName} · Android ${Build.VERSION.RELEASE}\n" +
            "Tailscale: ${s.tailscale} · Surfshark: ${s.surfshark}\n\n$report\n"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, head + log.takeLast(200_000)), "Diagnostica Vuppienne"))
    }

    @Composable
    private fun PowerButton(on: Boolean, busy: Boolean, top: Color, bottom: Color, size: Dp, modifier: Modifier, onClick: () -> Unit) {
        val infinite = rememberInfiniteTransition(label = "power")
        val wave by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "wave")
        val spin by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "spin")
        val glow by infinite.animateFloat(0.97f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val focused by source.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (pressed) 0.93f else if (focused) 1.06f else 1f, spring(dampingRatio = 0.45f), label = "press")

        Box(Modifier.size(size * 1.37f), contentAlignment = Alignment.Center) {
            if (on) {
                listOf(wave, (wave + 0.5f) % 1f).forEach { t ->
                    Box(
                        Modifier.size(size)
                            .graphicsLayer { scaleX = 1f + t * 0.4f; scaleY = 1f + t * 0.4f; alpha = (1f - t) * 0.45f }
                            .border(BorderStroke(3.dp, top), CircleShape)
                    )
                }
            }
            Box(
                modifier.size(size).scale(scale * if (on) glow else 1f)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(top, bottom)))
                    .then(if (focused) Modifier.border(BorderStroke(4.dp, Color.White), CircleShape) else Modifier)
                    .clickable(interactionSource = source, indication = null, enabled = !busy, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, contentDescription = if (on) "Spegni" else "Accendi",
                    Modifier.size(size * 0.44f), tint = Color.White.copy(alpha = if (busy) 0.4f else 1f),
                )
                if (busy) {
                    Canvas(Modifier.size(size * 0.9f).graphicsLayer { rotationZ = spin }) {
                        drawArc(Color.White, 0f, 100f, useCenter = false, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            }
        }
    }

    /** A focusable surface: grows and gets a white ring under the TV remote's focus. */
    @Composable
    private fun Focusable(
        shape: RoundedCornerShape, fill: Color, border: Color, modifier: Modifier = Modifier,
        onClick: () -> Unit, content: @Composable () -> Unit,
    ) {
        val source = remember { MutableInteractionSource() }
        val focused by source.collectIsFocusedAsState()
        val scale by animateFloatAsState(if (focused) 1.03f else 1f, label = "focus")
        Box(
            modifier.scale(scale).clip(shape).background(fill)
                .border(BorderStroke(2.dp, if (focused) Color.White else border), shape)
                .clickable(interactionSource = source, indication = null, onClick = onClick),
        ) { content() }
    }

    @Composable
    private fun VpnCard(
        name: String, icon: ImageVector, a: Color, b: Color, on: Boolean, detail: String,
        onClick: () -> Unit, action: String?, onAction: () -> Unit,
    ) {
        val border by animateColorAsState(if (on) a else Color.White.copy(alpha = 0.08f), label = "border")
        val fill by animateColorAsState(if (on) a.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f), label = "fill")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Focusable(RoundedCornerShape(20.dp), fill, border, Modifier.weight(1f), onClick) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(a, b))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, null, tint = Color.White) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(detail, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
                    }
                    Toggle(on, a)
                }
            }
            if (action != null) {
                Focusable(RoundedCornerShape(16.dp), Color.White.copy(alpha = 0.06f), Color.Transparent, onClick = onAction) {
                    Text(action, Modifier.padding(horizontal = 14.dp, vertical = 12.dp), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }
        }
    }

    @Composable
    private fun Toggle(on: Boolean, color: Color) {
        val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f), label = "knob")
        val track by animateColorAsState(if (on) color else Color.White.copy(alpha = 0.18f), label = "track")
        Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(track).padding(3.dp)) {
            Box(Modifier.graphicsLayer { translationX = x * 20.dp.toPx() }.size(22.dp).clip(CircleShape).background(Color.White))
        }
    }

    @Composable
    private fun Dialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
        BackHandler(onBack = onClose)
        Box(
            // swallow taps behind the dialog without taking the TV remote's focus
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(true, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                Column(
                    Modifier.safeDrawingPadding().imePadding().padding(24.dp).widthIn(max = 520.dp).clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF151B2C)).verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    content()
                    Button("Chiudi", primary = false, onClick = onClose)
                }
            }
        }
    }

    @Composable
    private fun Button(label: String, primary: Boolean = true, focus: FocusRequester? = null, onClick: () -> Unit) {
        Focusable(
            RoundedCornerShape(16.dp),
            if (primary) Indigo else Color.White.copy(alpha = 0.08f), Color.Transparent,
            Modifier.fillMaxWidth().let { m -> focus?.let { m.focusRequester(it) } ?: m }, onClick,
        ) {
            Text(label, Modifier.fillMaxWidth().padding(14.dp), color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
        }
    }

    @Composable
    private fun Qr(text: String) {
        val bitmap = remember(text) { qr(text) }
        Image(bitmap.asImageBitmap(), null, Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)))
    }

    @Composable
    private fun LoginDialog(s: Vpn.State) {
        Dialog("Accedi a Tailscale", onClose = { showLogin = false }) {
            val url = s.authUrl
            if (url == null) {
                Text("Preparo il link di accesso…", color = Color.White.copy(alpha = 0.7f))
            } else {
                Text(
                    if (isTv) "Inquadra il codice con il telefono e accedi." else "Apri il link e accedi, oppure inquadra il codice da un altro dispositivo.",
                    color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                )
                Qr(url)
                Text(url, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, textAlign = TextAlign.Center)
                val browser = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                if (browser.resolveActivity(packageManager) != null) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (isTv) runCatching { focus.requestFocus() } }
                    Button("Apri nel browser", focus = focus) { startActivity(browser) }
                }
            }
        }
    }

    @Composable
    private fun ImportDialog() {
        val receiver = remember { runCatching { ConfReceiver { text, fastest -> runOnUiThread { save(text, fastest) } } }.getOrNull() }
        DisposableEffect(Unit) { onDispose { receiver?.close() } }
        val saved = remember { runCatching { Vpn.conf.readText() }.getOrNull() }
        var key by remember { mutableStateOf(Surfshark.keyOf(saved) ?: "") }
        var host by remember { mutableStateOf(if (Vpn.fastest != null) ConfReceiver.FASTEST else Surfshark.hostOf(saved)) }
        var exclude by remember { mutableStateOf(Vpn.fastest.orEmpty()) }
        var query by remember { mutableStateOf("") }
        var servers by remember { mutableStateOf(Surfshark.servers) }
        var loadError by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Surfshark.load() } }
                .onSuccess { servers = it }.onFailure { loadError = true }
        }
        Dialog("Configurazione Surfshark", onClose = { importing = false }) {
            Text(
                "Sul sito Surfshark apri VPN → Configurazione manuale → WireGuard e genera una coppia di chiavi. " +
                    "Incolla qui la chiave privata e scegli il server.",
                color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
            )
            Field(key, { key = it.trim() }, "Chiave privata")
            if (servers.isEmpty()) {
                Text(
                    if (loadError) "Elenco dei server non disponibile: controlla la connessione, oppure usa il file .conf." else "Carico i server…",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, textAlign = TextAlign.Center,
                )
            } else {
                val fastest = host == ConfReceiver.FASTEST
                Focusable(
                    RoundedCornerShape(12.dp), if (fastest) Teal.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.04f),
                    if (fastest) Teal else Color.Transparent, Modifier.fillMaxWidth(), onClick = { host = ConfReceiver.FASTEST },
                ) {
                    Text("⚡ Il più veloce", Modifier.padding(12.dp, 10.dp), color = Color.White, fontSize = 15.sp)
                }
                Field(query, { query = it }, if (fastest) "Cerca i paesi da escludere" else "Cerca paese o città")
                if (fastest) Text(
                    "Ogni volta che accendi Surfshark Vuppienne sceglie il server che risponde prima. Puoi escludere dei paesi.",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, textAlign = TextAlign.Center,
                )
                // With the fastest server the list is of countries, to exclude some
                val rows = if (fastest) Surfshark.countries(servers) else servers.map { it.host to it.label }
                val shown = rows.filter { query.isBlank() || it.second.contains(query.trim(), ignoreCase = true) }
                Column(
                    Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.04f)).verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    shown.forEach { (id, label) ->
                        val selected = if (fastest) id in Surfshark.codes(exclude) else id == host
                        Focusable(
                            RoundedCornerShape(12.dp), if (selected) Teal.copy(alpha = 0.25f) else Color.Transparent,
                            if (selected) Teal else Color.Transparent, Modifier.fillMaxWidth(),
                            onClick = {
                                if (fastest) exclude = Surfshark.codes(exclude).let { if (selected) it - id.uppercase() else it + id.uppercase() }.joinToString(",")
                                else host = id
                            },
                        ) {
                            Text(if (fastest && selected) "$label · escluso" else label, Modifier.padding(12.dp, 10.dp), color = Color.White, fontSize = 15.sp)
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
                            hasConf = true
                            country = Surfshark.country(best.host)
                            importing = false
                            message = "Il più veloce ora: ${best.country} · ${best.location}"
                        }
                        server == null -> message = "Scegli un server"
                        else -> save(Surfshark.conf(key, server))
                    }
                }
            }
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            if (picker.resolveActivity(packageManager) != null) {
                Button("Oppure scegli il file .conf", primary = false) { pickConf.launch(arrayOf("*/*")) }
            }
            receiver?.url?.let { url ->
                Text(
                    "Dal telefono, sulla stessa rete Wi-Fi: inquadra il codice e copia la configurazione di Vuppienne " +
                        "del telefono, oppure inserisci la chiave o invia il file da lì.",
                    color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                )
                Qr(url)
                Text(url, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            }
        }
    }

    @Composable
    private fun SendDialog(url: String) {
        Dialog("Copia sulla TV", onClose = { sendTo = null }) {
            if (!hasConf) {
                Text("Su questo telefono Surfshark non è ancora configurato.", color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
            } else {
                Text(
                    "La TV (${Uri.parse(url).host}) prende la configurazione Surfshark di questo telefono. " +
                        "Tailscale invece si attiva sulla TV con il suo accesso.",
                    color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                )
                Button("Invia alla TV") { sendToTv(url) }
            }
        }
    }

    @Composable
    private fun Field(value: String, onChange: (String) -> Unit, label: String) {
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = Teal, unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                focusedLabelColor = Teal, unfocusedLabelColor = Color.White.copy(alpha = 0.6f), cursorColor = Teal,
            ),
        )
    }
}

private fun qr(text: String): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(com.google.zxing.EncodeHintType.MARGIN to 2))
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) 0xFF0B1020.toInt() else 0xFFFFFFFF.toInt()
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}
