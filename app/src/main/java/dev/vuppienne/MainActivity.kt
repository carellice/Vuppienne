package dev.vuppienne

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.wireguard.config.Config
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Night = Color(0xFF0B1020)
private val OffTop = Color(0xFF3A4256)
private val OffBottom = Color(0xFF262C3D)
private val Kind.top get() = Color(color)
private val Kind.bottom get() = if (this == Kind.TAILSCALE) Color(0xFF7B5CFF) else Color(0xFF0E8FD0)
private val Kind.icon: ImageVector get() = if (this == Kind.TAILSCALE) Icons.Rounded.Hub else Icons.Rounded.Shield

class MainActivity : ComponentActivity() {
    private var busy by mutableStateOf(false)
    private var selected by mutableStateOf(Kind.SURFSHARK)
    private var message by mutableStateOf<String?>(null)
    private var hasConf by mutableStateOf(false)

    private var consent: CompletableDeferred<Boolean>? = null
    private val askVpn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        consent?.complete(it.resultCode == RESULT_OK)
    }
    private val pickConf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::import) }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { Vpn.refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        selected = Kind.valueOf(getPreferences(MODE_PRIVATE).getString("kind", Kind.SURFSHARK.name)!!)
        hasConf = Vpn.hasSurfshark()
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Night, surface = Night)) {
                Screen()
            }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        Vpn.refresh()
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == Vpn.ACTION_TOGGLE) toggle()
    }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try { block() } catch (e: Exception) { message = e.message ?: "Qualcosa non ha funzionato" }
            busy = false
        }
    }

    private fun toggle() = work { if (Vpn.active.value != null) Vpn.turnOff() else connect(selected) }

    private fun choose(kind: Kind) {
        selected = kind
        getPreferences(MODE_PRIVATE).edit().putString("kind", kind.name).apply()
        val running = Vpn.active.value
        if (running != null && running != kind) work { connect(kind) }
    }

    private suspend fun connect(kind: Kind) {
        when (kind) {
            Kind.SURFSHARK -> {
                if (!Vpn.hasSurfshark()) {
                    message = "Importa prima la configurazione WireGuard di Surfshark"
                    return
                }
                VpnService.prepare(this)?.let { ask ->
                    consent = CompletableDeferred<Boolean>().also { askVpn.launch(ask) }
                    if (consent?.await() != true) return
                }
                Vpn.turnOn(Kind.SURFSHARK)
            }
            Kind.TAILSCALE -> {
                if (!Vpn.hasTailscale()) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${Vpn.TAILSCALE_PACKAGE}")))
                    return
                }
                Vpn.turnOn(Kind.TAILSCALE)
                repeat(10) {
                    if (Vpn.active.value == Kind.TAILSCALE) return
                    delay(400)
                    Vpn.refresh()
                }
                // after another VPN ran, Android asks Tailscale for permission again: that needs its own screen
                packageManager.getLaunchIntentForPackage(Vpn.TAILSCALE_PACKAGE)?.let(::startActivity)
                message = "In Tailscale tocca Connetti e conferma il permesso VPN"
            }
        }
    }

    private fun import(uri: Uri) = work {
        val text = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        try { Config.parse(text.inputStream()) } catch (e: Exception) {
            message = "Questo file non è una configurazione WireGuard valida"
            return@work
        }
        Vpn.conf.writeBytes(text)
        hasConf = true
        message = "Configurazione Surfshark salvata"
        selected = Kind.SURFSHARK
        if (Vpn.active.value == Kind.SURFSHARK) Vpn.turnOn(Kind.SURFSHARK) // reload with the new server
    }

    @Composable
    private fun Screen() {
        val active by Vpn.active.collectAsState()
        val shown = active ?: selected
        val top by animateColorAsState(if (active != null) shown.top else OffTop, tween(500), label = "top")
        val bottom by animateColorAsState(if (active != null) shown.bottom else OffBottom, tween(500), label = "bottom")

        LaunchedEffect(message) { if (message != null) { delay(3500); message = null } }

        Surface(Modifier.fillMaxSize(), color = Night) {
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(top.copy(alpha = 0.28f), Night, Night)))
            ) {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Vuppienne", Modifier.fillMaxWidth(),
                        fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    )
                    Spacer(Modifier.height(36.dp))
                    PowerButton(on = active != null, busy = busy, top = top, bottom = bottom, onClick = ::toggle)
                    Spacer(Modifier.height(28.dp))
                    AnimatedContent(
                        targetState = active,
                        transitionSpec = {
                            (fadeIn(tween(300)) + slideInVertically { it / 3 }) togetherWith
                                (fadeOut(tween(200)) + slideOutVertically { -it / 3 })
                        },
                        label = "status",
                    ) { now ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (now == null) "Disconnesso" else "${now.label} attivo",
                                fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                            )
                            Text(
                                when (now) {
                                    Kind.TAILSCALE -> "Connesso alla tua tailnet"
                                    Kind.SURFSHARK -> "Il tuo traffico è protetto"
                                    null -> "Tocca il pulsante per accendere ${selected.label}"
                                },
                                fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f),
                            )
                        }
                    }
                    Spacer(Modifier.height(36.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Kind.entries.forEach { kind ->
                            VpnCard(
                                kind = kind,
                                selected = kind == selected,
                                running = kind == active,
                                detail = when {
                                    kind == active -> "Acceso"
                                    kind == Kind.SURFSHARK && !hasConf -> "Da configurare"
                                    kind == Kind.TAILSCALE && !Vpn.hasTailscale() -> "Da installare"
                                    else -> "Spento"
                                },
                                modifier = Modifier.weight(1f),
                                onClick = { choose(kind) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { pickConf.launch(arrayOf("*/*")) }) {
                        Text(if (hasConf) "Cambia configurazione Surfshark" else "Importa configurazione Surfshark")
                    }
                    Text(
                        "Surfshark: dal sito apri Configurazione manuale, scegli WireGuard, genera la chiave e scarica il file .conf. " +
                            "Android tiene accesa una sola VPN alla volta: scegli quale e Vuppienne passa dall'una all'altra.",
                        fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f), textAlign = TextAlign.Center,
                    )
                }
                AnimatedVisibility(
                    visible = message != null,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(20.dp),
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { it },
                ) {
                    Text(
                        message ?: "",
                        Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E2436)).padding(16.dp, 12.dp),
                        color = Color.White,
                    )
                }
            }
        }
    }

    @Composable
    private fun PowerButton(on: Boolean, busy: Boolean, top: Color, bottom: Color, onClick: () -> Unit) {
        val infinite = rememberInfiniteTransition(label = "power")
        val wave by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "wave")
        val spin by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "spin")
        val glow by infinite.animateFloat(0.85f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
        val press = remember { MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.45f), label = "press")

        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            if (on) {
                // two rings breathing outwards, half a cycle apart
                listOf(wave, (wave + 0.5f) % 1f).forEach { t ->
                    Box(
                        Modifier.size(190.dp)
                            .graphicsLayer { scaleX = 1f + t * 0.4f; scaleY = 1f + t * 0.4f; alpha = (1f - t) * 0.45f }
                            .border(BorderStroke(3.dp, top), CircleShape)
                    )
                }
            }
            Box(
                Modifier.size(190.dp).scale(scale * if (on) glow.coerceAtLeast(0.97f) else 1f)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(top, bottom)))
                    .clickable(interactionSource = press, indication = null, enabled = !busy, onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PowerSettingsNew, contentDescription = if (on) "Spegni" else "Accendi",
                    Modifier.size(84.dp), tint = Color.White.copy(alpha = if (busy) 0.4f else 1f),
                )
                if (busy) {
                    Canvas(Modifier.size(170.dp).graphicsLayer { rotationZ = spin }) {
                        drawArc(Color.White, 0f, 100f, useCenter = false, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            }
        }
    }

    @Composable
    private fun VpnCard(kind: Kind, selected: Boolean, running: Boolean, detail: String, modifier: Modifier, onClick: () -> Unit) {
        val border by animateColorAsState(if (selected) kind.top else Color.White.copy(alpha = 0.08f), label = "border")
        val fill by animateColorAsState(if (selected) kind.top.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f), label = "fill")
        Column(
            modifier.clip(RoundedCornerShape(20.dp)).background(fill)
                .border(BorderStroke(2.dp, border), RoundedCornerShape(20.dp))
                .clickable(onClick = onClick).padding(16.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(kind.top, kind.bottom))),
                contentAlignment = Alignment.Center,
            ) { Icon(kind.icon, null, tint = Color.White) }
            Spacer(Modifier.height(12.dp))
            Text(kind.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (running) Color(0xFF3DDC84) else Color.White.copy(alpha = 0.3f))
                )
                Spacer(Modifier.size(6.dp))
                Text(detail, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            }
        }
    }
}
