package com.siow.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siow.mobile.BuildConfig
import com.siow.mobile.data.AppState
import com.siow.mobile.data.Endpoints
import com.siow.mobile.data.Store

@Composable
fun ConnectScreen(store: Store, state: AppState) {
    val lang = LocalLang.current
    val focus = LocalFocusManager.current
    var server by rememberSaveable { mutableStateOf(state.serverUrl) }
    var tab by rememberSaveable { mutableStateOf("login") }
    var username by rememberSaveable { mutableStateOf(state.lastUsername) }
    var password by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    val normalizedInput = remember(server) { runCatching { Endpoints.normalizeServerUrl(server) }.getOrNull() }
    val probeMatches = normalizedInput != null && state.probeUrl == normalizedInput
    val busy = state.loginBusy

    fun submit() {
        focus.clearFocus()
        if (tab == "login") store.login(server, username, password)
        else store.register(server, invite, username, displayName, password)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF15142E), SiowColors.Bg, SiowColors.Bg)))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                LangSwitch(lang, onChange = { store.setLanguage(it) })
            }
            Spacer(Modifier.height(18.dp))
            // Brand block
            Box(
                Modifier
                    .size(64.dp)
                    .background(SiowColors.BrandBrush, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("S", color = Color.White, fontWeight = FontWeight.Black, fontSize = 34.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text(tr("connect.title"), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(
                tr("connect.subtitle"),
                style = MaterialTheme.typography.bodyMedium,
                color = SiowColors.TextDim,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))

            Surface(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = SiowColors.Surface.copy(alpha = 0.96f),
                border = androidx.compose.foundation.BorderStroke(1.dp, SiowColors.OutlineSoft),
                tonalElevation = 0.dp,
            ) {
                Column(Modifier.padding(16.dp)) {
                    // Server address
                    SiowField(
                        value = server,
                        onValueChange = { server = it.take(300) },
                        label = tr("connect.server"),
                        placeholder = tr("connect.server_hint"),
                        leadingIcon = { Icon(Icons.Default.Public, null, tint = SiowColors.Muted, modifier = Modifier.size(20.dp)) },
                        keyboardType = KeyboardType.Uri,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { focus.clearFocus(); store.probeServer(server) },
                            enabled = !state.probeBusy && !busy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(40.dp),
                        ) {
                            if (state.probeBusy) {
                                CircularProgressIndicator(color = SiowColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(tr("connect.checking"), style = MaterialTheme.typography.labelMedium)
                            } else {
                                Text(tr("connect.check"), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            onClick = {
                                server = Endpoints.OFFICIAL
                                store.probeServer(Endpoints.OFFICIAL)
                            },
                            enabled = !busy,
                        ) { Text(tr("connect.official"), style = MaterialTheme.typography.labelMedium, color = SiowColors.Accent2) }
                    }
                    if (state.probeBusy && state.probeUrl.isNotEmpty()) {
                        // spinner already shown on the button
                    } else if (probeMatches && state.probe != null) {
                        val h = state.probe
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(SiowColors.Success.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.CheckCircle, null, tint = SiowColors.Success, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    tr("connect.health_ok", "name" to h.name, "version" to h.version),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SiowColors.Text,
                                )
                                Text(
                                    if (h.maxUsers > 0) tr("connect.health_members", "users" to h.users, "max" to h.maxUsers)
                                    else tr("connect.health_unlimited", "users" to h.users),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SiowColors.TextDim,
                                )
                            }
                        }
                    } else if (state.probeError != null && (state.probeUrl == normalizedInput || normalizedInput == null) && !state.probeBusy) {
                        InlineError(state.probeError)
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Lock, null, tint = SiowColors.Muted, modifier = Modifier.padding(top = 2.dp).size(13.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("connect.security_note"), style = MaterialTheme.typography.bodySmall, color = SiowColors.Muted)
                    }

                    Spacer(Modifier.height(16.dp))
                    // Login / register segmented switch
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(SiowColors.Surface2, RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SegmentButton(tr("connect.login_tab"), tab == "login", Modifier.weight(1f)) { tab = "login" }
                        SegmentButton(tr("connect.register_tab"), tab == "register", Modifier.weight(1f)) { tab = "register" }
                    }
                    Spacer(Modifier.height(14.dp))

                    if (tab == "register") {
                        SiowField(
                            value = displayName,
                            onValueChange = { displayName = it.take(32) },
                            label = tr("connect.display_name"),
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    SiowField(
                        value = username,
                        onValueChange = { username = it.take(32) },
                        label = tr("connect.username"),
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    SiowField(
                        value = password,
                        onValueChange = { password = it.take(128) },
                        label = tr("connect.password"),
                        enabled = !busy,
                        keyboardType = KeyboardType.Password,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null,
                                    tint = SiowColors.Muted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Visual transformation needs a separate wrapper because SiowField takes plain text.
                    if (tab == "register") {
                        Spacer(Modifier.height(10.dp))
                        SiowField(
                            value = invite,
                            onValueChange = { invite = it.take(64) },
                            label = tr("connect.invite"),
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    val err = state.loginError
                    if (!err.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        InlineError(err)
                    }
                    Spacer(Modifier.height(16.dp))
                    SiowButton(
                        text = if (tab == "login") tr("connect.sign_in") else tr("connect.create_account"),
                        onClick = { submit() },
                        enabled = server.isNotBlank() && username.isNotBlank() && password.isNotBlank() &&
                            (tab != "register" || invite.isNotBlank()),
                        loading = busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        tr("connect.remember"),
                        style = MaterialTheme.typography.bodySmall,
                        color = SiowColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            tab = if (tab == "login") "register" else "login"
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        enabled = !busy,
                    ) {
                        Text(
                            if (tab == "login") tr("connect.register_tab") else tr("connect.login_tab"),
                            color = SiowColors.Accent2,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Siow for Android ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = SiowColors.Muted,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
fun SegmentButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(40.dp)
            .background(if (selected) SiowColors.Accent else Color.Transparent, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else SiowColors.TextDim,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
fun LangSwitch(lang: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .background(SiowColors.Surface2, RoundedCornerShape(50))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((code, labelKey) in listOf("fa" to "persian", "en" to "english")) {
            val selected = lang == code
            Box(
                Modifier
                    .background(if (selected) SiowColors.Accent else Color.Transparent, RoundedCornerShape(50))
                    .clickable { if (!selected) onChange(code) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    tr(labelKey),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color.White else SiowColors.TextDim,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}
