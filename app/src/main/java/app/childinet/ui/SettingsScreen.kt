package app.childinet.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.childinet.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initialHost: String,
    hasPassword: Boolean,
    busy: Boolean,
    result: Pair<Boolean, String>?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSave: (host: String, password: String) -> Unit,
    onOpenAppSettings: () -> Unit,
    onRerunSetup: () -> Unit,
) {
    Scaffold(
        containerColor = Palette.Night,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Night),
                navigationIcon = {
                    if (hasPassword) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_art),
                contentDescription = null,
                modifier = Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)),
            )
            Text(stringResource(R.string.settings_intro), style = MaterialTheme.typography.bodyMedium)
            RouterForm(
                initialHost = initialHost,
                hasPassword = hasPassword,
                busy = busy,
                result = result,
                buttonText = stringResource(R.string.save_and_check),
                onSave = onSave,
            )

            HorizontalDivider()
            Text(stringResource(R.string.battery_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.battery_body), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.open_app_settings))
            }
            TextButton(onClick = onRerunSetup, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.rerun_setup), color = Palette.TextDim)
            }
        }
    }
}

/** Router address and password with a test button, shared by settings and the wizard. */
@Composable
fun RouterForm(
    initialHost: String,
    hasPassword: Boolean,
    busy: Boolean,
    result: Pair<Boolean, String>?,
    buttonText: String,
    onSave: (host: String, password: String) -> Unit,
) {
    var host by rememberSaveable { mutableStateOf(initialHost) }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val canSave = !busy && host.isNotBlank() && (password.isNotEmpty() || hasPassword)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedTextField(
            value = host,
            onValueChange = { host = it.trim() },
            label = { Text(stringResource(R.string.router_address)) },
            supportingText = { Text(stringResource(R.string.router_address_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.router_password)) },
            supportingText = {
                Text(stringResource(if (hasPassword) R.string.password_saved else R.string.password_hint))
            },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showPassword = !showPassword }) {
                    Text(stringResource(if (showPassword) R.string.hide else R.string.show))
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSave) onSave(host, password) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onSave(host, password) },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Mint, contentColor = Palette.NightDeep),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            } else {
                Text(buttonText)
            }
        }
        result?.let { (ok, text) ->
            Text(text, color = if (ok) Palette.Mint else MaterialTheme.colorScheme.error)
        }
    }
}
