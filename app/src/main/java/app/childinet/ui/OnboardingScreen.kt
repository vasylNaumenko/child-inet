package app.childinet.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.childinet.R
import app.childinet.router.Profile

/** Мастер первого запуска: приветствие → роутер → профили → разрешения. */
@Composable
fun OnboardingScreen(
    step: WizardStep,
    snackbar: SnackbarHostState,
    initialHost: String,
    hasPassword: Boolean,
    connectBusy: Boolean,
    connectResult: Pair<Boolean, String>?,
    profiles: List<Profile>?,
    parentalOff: Boolean,
    refreshing: Boolean,
    routerError: String?,
    onGo: (WizardStep) -> Unit,
    onConnect: (host: String, password: String) -> Unit,
    onCheckAgain: () -> Unit,
    onEnableParental: () -> Unit,
    onFinish: () -> Unit,
) {
    Scaffold(
        containerColor = Palette.Night,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            WizardButtons(
                step = step,
                canGoNextFromRouter = hasPassword,
                onGo = onGo,
                onFinish = onFinish,
            )
        },
    ) { padding ->
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "wizard",
            modifier = Modifier.padding(padding),
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (s == WizardStep.Welcome) {
                    WelcomeArt()
                } else {
                    StepHeader(s)
                }
                Column(
                    Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (s) {
                        WizardStep.Welcome -> {
                            Title(stringResource(R.string.wiz_welcome_title))
                            Body(stringResource(R.string.wiz_welcome_body))
                        }
                        WizardStep.Router -> {
                            Title(stringResource(R.string.wiz_router_title))
                            Body(stringResource(R.string.wiz_router_body))
                            RouterForm(
                                initialHost = initialHost,
                                hasPassword = hasPassword,
                                busy = connectBusy,
                                result = connectResult,
                                buttonText = stringResource(R.string.wiz_connect),
                                onSave = onConnect,
                            )
                        }
                        WizardStep.Profiles -> ProfilesStep(profiles, parentalOff, refreshing, routerError, onCheckAgain, onEnableParental)
                        WizardStep.Permissions -> PermissionsStep()
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeArt() {
    Box(Modifier.fillMaxWidth().height(320.dp)) {
        Image(
            painter = painterResource(R.drawable.header_night),
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop,
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Palette.Night)))
        Image(
            painter = painterResource(R.mipmap.ic_launcher_art),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp)
                .size(88.dp)
                .clip(RoundedCornerShape(26.dp)),
        )
    }
}

@Composable
private fun StepHeader(step: WizardStep) {
    Row(
        Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_art),
            contentDescription = null,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)),
        )
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.wiz_step, step.ordinal + 1, WizardStep.entries.size),
                style = MaterialTheme.typography.labelLarge,
                color = Palette.TextDim,
            )
            StepDots(step)
        }
    }
}

@Composable
private fun StepDots(step: WizardStep) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WizardStep.entries.forEach { s ->
            val active = s == step
            Box(
                Modifier
                    .height(8.dp)
                    .width(if (active) 24.dp else 8.dp)
                    .background(if (s.ordinal <= step.ordinal) Palette.Mint else Palette.Outline, RoundedCornerShape(50)),
            )
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp), color = Palette.Text)

@Composable
private fun Body(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)

@Composable
private fun ProfilesStep(
    profiles: List<Profile>?,
    parentalOff: Boolean,
    refreshing: Boolean,
    routerError: String?,
    onCheckAgain: () -> Unit,
    onEnableParental: () -> Unit,
) {
    Title(stringResource(R.string.wiz_profiles_title))
    when {
        profiles == null && routerError != null -> Notice(routerError)
        profiles == null -> Body(stringResource(R.string.contacting_router))
        profiles.isEmpty() -> {
            Notice(stringResource(R.string.empty_title))
            Body(stringResource(R.string.empty_body))
        }
        else -> {
            Body(stringResource(R.string.wiz_profiles_found))
            profiles.forEach { ProfileRow(it) }
        }
    }
    if (parentalOff) {
        Notice(stringResource(R.string.banner_parental_off))
        Button(
            onClick = onEnableParental,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Coral, contentColor = Palette.NightDeep),
        ) { Text(stringResource(R.string.action_turn_on_parental)) }
    }
    Text(stringResource(R.string.wiz_profiles_tip), style = MaterialTheme.typography.bodyMedium, color = Palette.Lavender)
    OutlinedButton(onClick = onCheckAgain, enabled = !refreshing) {
        Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.wiz_check_again))
    }
}

@Composable
private fun ProfileRow(p: Profile) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Palette.Card) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(Brush.linearGradient(listOf(Palette.Mint, Palette.Mint.copy(alpha = 0.55f))), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    p.name.trim().take(1).uppercase().ifEmpty { "?" },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Palette.NightDeep,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                if (p.devices.isNotEmpty()) {
                    Text(p.devices.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Palette.Coral)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun PermissionsStep() {
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(notificationsGranted(context)) }
    var background by remember { mutableStateOf(ignoresBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = notificationsGranted(context)
        background = ignoresBatteryOptimizations(context)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }

    Title(stringResource(R.string.wiz_perm_title))
    Body(stringResource(R.string.wiz_perm_body))
    PermissionRow(
        icon = Icons.Filled.Notifications,
        title = stringResource(R.string.wiz_perm_notif),
        description = stringResource(R.string.wiz_perm_notif_desc),
        granted = notifications,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    PermissionRow(
        icon = Icons.Filled.Refresh,
        title = stringResource(R.string.wiz_perm_battery),
        description = stringResource(R.string.wiz_perm_battery_desc),
        granted = background,
    ) { requestIgnoreBatteryOptimizations(context) }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, description: String, granted: Boolean, onAllow: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = Palette.Card) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(Palette.Mint.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Palette.Mint)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                Text(description, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            Spacer(Modifier.width(8.dp))
            if (granted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Palette.Mint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.wiz_allowed), style = MaterialTheme.typography.labelLarge, color = Palette.Mint)
                }
            } else {
                Button(
                    onClick = onAllow,
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Mint, contentColor = Palette.NightDeep),
                ) { Text(stringResource(R.string.wiz_allow)) }
            }
        }
    }
}

@Composable
private fun WizardButtons(
    step: WizardStep,
    canGoNextFromRouter: Boolean,
    onGo: (WizardStep) -> Unit,
    onFinish: () -> Unit,
) {
    val prev = WizardStep.entries.getOrNull(step.ordinal - 1)
    val next = WizardStep.entries.getOrNull(step.ordinal + 1)
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prev != null) {
            TextButton(onClick = { onGo(prev) }) { Text(stringResource(R.string.action_back), color = Palette.TextDim) }
        }
        Spacer(Modifier.weight(1f))
        val primary = ButtonDefaults.buttonColors(containerColor = Palette.Amber, contentColor = Palette.NightDeep)
        when {
            step == WizardStep.Welcome -> Button(
                onClick = { onGo(WizardStep.Router) },
                modifier = Modifier.height(52.dp),
                colors = primary,
            ) { Text(stringResource(R.string.wiz_start), style = MaterialTheme.typography.titleMedium) }
            // С шага роутера дальше — только после успешной проверки (или если пароль уже сохранён).
            step == WizardStep.Router && !canGoNextFromRouter -> Unit
            next != null -> Button(onClick = { onGo(next) }, modifier = Modifier.height(52.dp), colors = primary) {
                Text(stringResource(R.string.wiz_next), style = MaterialTheme.typography.titleMedium)
            }
            else -> Button(onClick = onFinish, modifier = Modifier.height(52.dp), colors = primary) {
                Text(stringResource(R.string.wiz_finish), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

private fun notificationsGranted(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun ignoresBatteryOptimizations(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Системный диалог «Разрешить работу в фоне?»; если его нет — общий список исключений. */
@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    try {
        context.startActivity(direct)
    } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}
