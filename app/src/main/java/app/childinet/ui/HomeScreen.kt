package app.childinet.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.childinet.R
import app.childinet.data.Schedule
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Profile state as the parent sees it. */
private enum class Phase(val color: Color, @StringRes val label: Int) {
    Online(Palette.Mint, R.string.phase_online),
    Playing(Palette.Amber, R.string.phase_playing),
    Resting(Palette.Lavender, R.string.phase_resting),
    Blocked(Palette.Coral, R.string.phase_blocked),
    Unknown(Palette.TextDim, R.string.phase_unknown),
}

private val EXTEND_STEPS = listOf(5, 10, 15, 30)

@Composable
fun HomeScreen(
    cards: List<ProfileCard>,
    routerError: String?,
    link: Link,
    parentalOff: Boolean,
    refreshing: Boolean,
    snackbar: SnackbarHostState,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    onEnableParental: () -> Unit,
    onStart: (id: String, playMinutes: Int, offMinutes: Int) -> Unit,
    onExtend: (id: String, minutes: Int) -> Unit,
    onCancelTimer: (String) -> Unit,
    onAllow: (String) -> Unit,
    onBlock: (String) -> Unit,
) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }

    Scaffold(
        containerColor = Palette.Night,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(link, refreshing, onRefresh, onSettings) }
            routerError?.let { item { Banner(it, Modifier.padding(horizontal = 16.dp)) } }
            if (parentalOff) {
                item {
                    Banner(
                        stringResource(R.string.banner_parental_off),
                        Modifier.padding(horizontal = 16.dp),
                        action = stringResource(R.string.action_turn_on_parental) to onEnableParental,
                    )
                }
            }
            if (cards.isEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        if (link == Link.Connecting) {
                            Text(stringResource(R.string.contacting_router), color = Palette.TextDim)
                        } else if (routerError == null) {
                            EmptyState()
                        }
                    }
                }
            }
            items(cards, key = { it.id }) { card ->
                ProfileCardView(
                    card = card,
                    now = now,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onStart = { play, off -> onStart(card.id, play, off) },
                    onExtend = { minutes -> onExtend(card.id, minutes) },
                    onCancelTimer = { onCancelTimer(card.id) },
                    onAllow = { onAllow(card.id) },
                    onBlock = { onBlock(card.id) },
                )
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

// ---- header ----

@Composable
private fun Header(link: Link, refreshing: Boolean, onRefresh: () -> Unit, onSettings: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(270.dp)) {
        Image(
            painter = painterResource(R.drawable.header_night),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0.5f, 0f),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to Palette.NightDeep.copy(alpha = 0.8f), 0.6f to Color.Transparent)
            )
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.5f to Color.Transparent, 1f to Palette.Night)
            )
        )
        Text(
            stringResource(R.string.header_title),
            modifier = Modifier.statusBarsPadding().padding(start = 20.dp, top = 28.dp),
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, lineHeight = 38.sp),
            color = Palette.Text,
        )
        // Buttons sit at the bottom of the header so they don't cover the moon in the top right.
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinkPill(link)
            Spacer(Modifier.weight(1f))
            GlassButton(Icons.Filled.Refresh, stringResource(R.string.action_refresh), onRefresh, spinning = refreshing)
            Spacer(Modifier.width(10.dp))
            GlassButton(Icons.Filled.Settings, stringResource(R.string.action_settings), onSettings)
        }
    }
}

@Composable
private fun GlassButton(icon: ImageVector, description: String, onClick: () -> Unit, spinning: Boolean = false) {
    Box(
        Modifier.size(44.dp).background(Color.Black.copy(alpha = 0.28f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (spinning) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Text)
        } else {
            IconButton(onClick = onClick) { Icon(icon, contentDescription = description, tint = Palette.Text) }
        }
    }
}

@Composable
private fun LinkPill(link: Link) {
    val (color, text) = when (link) {
        Link.Online -> Palette.Mint to stringResource(R.string.link_online)
        Link.Connecting -> Palette.Amber to stringResource(R.string.link_connecting)
        Link.Offline -> Palette.Coral to stringResource(R.string.link_offline)
    }
    Pill(color, text, background = Color.Black.copy(alpha = 0.3f))
}

@Composable
private fun Pill(color: Color, text: String, background: Color = color.copy(alpha = 0.14f)) {
    Row(
        Modifier.background(background, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

// ---- profile card ----

@Composable
private fun ProfileCardView(
    card: ProfileCard,
    now: Long,
    modifier: Modifier,
    onStart: (Int, Int) -> Unit,
    onExtend: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onAllow: () -> Unit,
    onBlock: () -> Unit,
) {
    val s = card.schedule
    val phase = when {
        s?.playing == true -> Phase.Playing
        s != null -> Phase.Resting
        card.blocked == true -> Phase.Blocked
        card.blocked == false -> Phase.Online
        else -> Phase.Unknown
    }
    val border by animateColorAsState(phase.color.copy(alpha = 0.35f), label = "border")

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = Palette.Card,
        border = BorderStroke(1.dp, border),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(card.name, phase.color)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(card.name, style = MaterialTheme.typography.titleLarge, color = Palette.Text)
                    if (card.devices.isNotEmpty()) {
                        Text(
                            card.devices.joinToString { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.TextDim,
                        )
                    }
                }
                Pill(phase.color, stringResource(phase.label))
            }
            if (card.busy) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth(),
                    color = phase.color,
                    trackColor = phase.color.copy(alpha = 0.15f),
                )
            }
            when (phase) {
                Phase.Playing -> PlayingBody(s!!, now, card.busy, onExtend, onCancelTimer, onBlockNow = { onStart(0, s.offMinutes) })
                Phase.Resting -> RestingBody(s!!, now, card.busy, onAllow)
                else -> IdleBody(card, phase, onStart, onAllow, onBlock)
            }
        }
    }
}

@Composable
private fun Avatar(name: String, color: Color) {
    Box(
        Modifier.size(52.dp).background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = Palette.NightDeep,
        )
    }
}

@Composable
private fun PlayingBody(
    s: Schedule,
    now: Long,
    busy: Boolean,
    onExtend: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onBlockNow: () -> Unit,
) {
    val end = s.blockAt!!
    var extendOpen by remember { mutableStateOf(false) }
    TimerRow(
        color = Palette.Amber,
        left = end - now,
        total = end - s.phaseStart,
        caption = stringResource(R.string.ring_until_off),
        title = stringResource(R.string.off_at, timeOf(end)),
        subtitle = stringResource(R.string.then_offline, s.offMinutes),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { extendOpen = !extendOpen },
            modifier = Modifier.weight(1f).height(52.dp),
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Amber, contentColor = Palette.NightDeep),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.extend))
        }
        OutlinedButton(
            onClick = onBlockNow,
            modifier = Modifier.weight(1f).height(52.dp),
            enabled = !busy,
            border = BorderStroke(1.dp, Palette.Coral.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Coral),
        ) { Text(stringResource(R.string.block_now), maxLines = 1) }
    }
    AnimatedVisibility(extendOpen) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EXTEND_STEPS.forEach { m ->
                Button(
                    onClick = {
                        onExtend(m)
                        extendOpen = false
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Palette.Amber.copy(alpha = 0.16f),
                        contentColor = Palette.Amber,
                    ),
                    contentPadding = PaddingValues(0.dp),
                ) { Text(stringResource(R.string.extend_by, m)) }
            }
        }
    }
    TextButton(onClick = onCancelTimer, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.cancel_timer), color = Palette.TextDim)
    }
}

@Composable
private fun RestingBody(s: Schedule, now: Long, busy: Boolean, onAllow: () -> Unit) {
    val end = s.unblockAt!!
    TimerRow(
        color = Palette.Lavender,
        left = end - now,
        total = end - s.phaseStart,
        caption = stringResource(R.string.ring_until_on),
        title = stringResource(R.string.on_at, timeOf(end)),
        subtitle = stringResource(R.string.break_for, s.offMinutes),
    )
    Button(
        onClick = onAllow,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        enabled = !busy,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Mint, contentColor = Palette.NightDeep),
    ) { Text(stringResource(R.string.enable_now)) }
}

@Composable
private fun IdleBody(
    card: ProfileCard,
    phase: Phase,
    onStart: (Int, Int) -> Unit,
    onAllow: () -> Unit,
    onBlock: () -> Unit,
) {
    var play by remember(card.id) { mutableIntStateOf(card.preset.playMinutes) }
    var off by remember(card.id) { mutableIntStateOf(card.preset.offMinutes) }

    ValueSlider(
        label = stringResource(R.string.slider_play),
        valueText = if (play == 0) stringResource(R.string.value_block_now) else stringResource(R.string.minutes, play),
        value = play, range = 0..60, step = 1, color = Palette.Amber, enabled = !card.busy,
    ) { play = it }
    ValueSlider(
        label = stringResource(R.string.slider_off),
        valueText = stringResource(R.string.minutes, off),
        value = off, range = 5..60, step = 5, color = Palette.Lavender, enabled = !card.busy,
    ) { off = it }

    Button(
        onClick = { onStart(play, off) },
        modifier = Modifier.fillMaxWidth().height(56.dp),
        enabled = !card.busy,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Amber, contentColor = Palette.NightDeep),
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(
            if (play == 0) stringResource(R.string.start_block, off) else stringResource(R.string.start_play, play),
            style = MaterialTheme.typography.titleMedium,
        )
    }

    val allowButton = @Composable { m: Modifier, text: String ->
        OutlinedButton(
            onClick = onAllow, modifier = m.height(48.dp), enabled = !card.busy,
            border = BorderStroke(1.dp, Palette.Mint.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Mint),
        ) { Text(text) }
    }
    val blockButton = @Composable { m: Modifier, text: String ->
        OutlinedButton(
            onClick = onBlock, modifier = m.height(48.dp), enabled = !card.busy,
            border = BorderStroke(1.dp, Palette.Coral.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Coral),
        ) { Text(text) }
    }
    when (phase) {
        Phase.Blocked -> allowButton(Modifier.fillMaxWidth(), stringResource(R.string.allow_no_timer))
        Phase.Online -> blockButton(Modifier.fillMaxWidth(), stringResource(R.string.block_no_timer))
        else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            allowButton(Modifier.weight(1f), stringResource(R.string.allow))
            blockButton(Modifier.weight(1f), stringResource(R.string.block))
        }
    }
}

@Composable
private fun ValueSlider(
    label: String,
    valueText: String,
    value: Int,
    range: IntRange,
    step: Int,
    color: Color,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.titleMedium, color = color)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange((it / step).roundToInt() * step) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = color.copy(alpha = 0.18f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun TimerRow(color: Color, left: Long, total: Long, caption: String, title: String, subtitle: String) {
    val progress by animateFloatAsState(
        (left.coerceAtLeast(0).toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f),
        label = "ring",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(124.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 11.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2, stroke / 2)
                drawArc(color.copy(alpha = 0.16f), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(color, -90f, 360f * progress, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (left > 0) formatLeft(left) else "0:00",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    color = Palette.Text,
                )
                Text(caption, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = color)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

// ---- misc ----

@Composable
private fun Banner(text: String, modifier: Modifier = Modifier, action: Pair<String, () -> Unit>? = null) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Palette.Coral)
            Spacer(Modifier.width(12.dp))
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            action?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label, color = Palette.Coral) } }
        }
    }
}

@Composable
private fun EmptyState() {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = Palette.Card) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
        }
    }
}

private fun timeOf(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

internal fun formatLeft(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
