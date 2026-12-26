package com.siow.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.siow.mobile.SiowApp
import com.siow.mobile.data.Toast
import com.siow.mobile.data.ToastKind
import com.siow.mobile.util.Strings

val LocalLang = compositionLocalOf { "fa" }

@Composable
fun tr(key: String, vararg args: Pair<String, Any?>): String = Strings.t(LocalLang.current, key, *args)

@Composable
fun appContainer(): com.siow.mobile.AppContainer =
    (LocalContext.current.applicationContext as SiowApp).container

data class PresenceInfo(val online: Boolean, val presence: String)

@Composable
fun PresenceDot(online: Boolean, presence: String, size: Dp = 12.dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(presenceColor(presence, online))
            .border(2.dp, SiowColors.Surface, CircleShape)
    )
}

@Composable
fun SiowAvatar(
    initials: String,
    colorHex: String?,
    accentHex: String?,
    avatarUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    presence: PresenceInfo? = null,
    onClick: (() -> Unit)? = null,
    shape: Shape = CircleShape,
) {
    val container = appContainer()
    val url = remember(avatarUrl, container.store) { container.store.fileUrl(avatarUrl) }
    val c1 = hexColor(colorHex, SiowColors.Accent)
    val c2 = hexColor(accentHex ?: colorHex, SiowColors.Accent2)
    val textSize = when {
        size >= 88.dp -> 30.sp
        size >= 64.dp -> 22.sp
        size >= 44.dp -> 16.sp
        size >= 34.dp -> 12.sp
        else -> 10.sp
    }
    Box(modifier.size(size)) {
        val inner = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Brush.linearGradient(listOf(c1, c2)))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        Box(inner, contentAlignment = Alignment.Center) {
            Text(
                text = initials,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = textSize,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
            if (url != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape),
                )
            }
        }
        if (presence != null) {
            PresenceDot(
                online = presence.online,
                presence = presence.presence,
                size = if (size >= 44.dp) 14.dp else 11.dp,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
fun Pill(
    text: String,
    color: Color = SiowColors.Accent,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = if (filled) 0.26f else 0.14f),
        contentColor = if (filled) Color.White else color,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (leading != null) leading()
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun UnreadBadge(count: Long, mention: Boolean = false, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val label = if (count > 99) "99+" else count.toString()
    Box(
        modifier
            .height(20.dp)
            .widthIn(min = 20.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (mention) SiowColors.Danger else SiowColors.Surface3)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (mention) Color.White else SiowColors.Text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = SiowColors.Muted,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(SiowColors.AccentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = SiowColors.Accent, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (!body.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = SiowColors.TextDim,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SiowColors.Accent, contentColor = Color.White),
            ) { Text(actionLabel) }
        }
    }
}

@Composable
fun LoadingState(text: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = SiowColors.Accent, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
        if (!text.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = SiowColors.TextDim)
        }
    }
}

@Composable
fun ErrorState(text: String, onRetry: (() -> Unit)? = null, retryLabel: String = tr("retry"), modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = SiowColors.Danger, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = SiowColors.TextDim, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(12.dp)) { Text(retryLabel) }
        }
    }
}

@Composable
fun InlineError(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = SiowColors.Danger.copy(alpha = 0.14f),
        contentColor = Color(0xFFFFB3C1),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = SiowColors.Danger, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiowColors.Accent,
    unfocusedBorderColor = SiowColors.Outline,
    disabledBorderColor = SiowColors.OutlineSoft,
    focusedLabelColor = SiowColors.Accent,
    unfocusedLabelColor = SiowColors.Muted,
    cursorColor = SiowColors.Accent,
    focusedContainerColor = SiowColors.Surface2,
    unfocusedContainerColor = SiowColors.Surface2,
    disabledContainerColor = SiowColors.Surface2.copy(alpha = 0.5f),
    focusedTextColor = SiowColors.Text,
    unfocusedTextColor = SiowColors.Text,
    disabledTextColor = SiowColors.Muted,
    focusedPlaceholderColor = SiowColors.Muted,
    unfocusedPlaceholderColor = SiowColors.Muted,
)

@Composable
fun SiowField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 6,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        maxLines = maxLines,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError,
        shape = shape,
        textStyle = textStyle,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = fieldColors(),
    )
}

@Composable
fun SiowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    accent: Color = SiowColors.Accent,
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        enabled = enabled && !loading,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = Color.White,
            disabledContainerColor = SiowColors.Surface3,
            disabledContentColor = SiowColors.Muted,
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        if (loading || icon != null) Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String? = null,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    dismissLabel: String = tr("cancel"),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SiowColors.Surface,
        titleContentColor = SiowColors.Text,
        textContentColor = SiowColors.TextDim,
        shape = RoundedCornerShape(20.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = if (body != null) ({ Text(body, style = MaterialTheme.typography.bodyMedium) }) else null,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) SiowColors.Danger else SiowColors.Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel, color = SiowColors.TextDim) }
        },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    singleLine: Boolean = false,
    maxLength: Int? = null,
    hint: String? = null,
    enabled: Boolean = true,
    placeholder: String? = null,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SiowColors.Surface,
        titleContentColor = SiowColors.Text,
        textContentColor = SiowColors.TextDim,
        shape = RoundedCornerShape(20.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                SiowField(
                    value = value,
                    onValueChange = { v -> value = if (maxLength != null) v.take(maxLength) else v },
                    label = label,
                    placeholder = placeholder,
                    singleLine = singleLine,
                    maxLines = if (singleLine) 1 else 8,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hint != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = SiowColors.Muted)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = enabled && value.trim().isNotEmpty(),
            ) { Text(confirmLabel, color = if (value.trim().isNotEmpty() && enabled) SiowColors.Accent else SiowColors.Muted, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("cancel"), color = SiowColors.TextDim) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiowSheet(
    title: String?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = SiowColors.Surface,
        contentColor = SiowColors.Text,
        scrimColor = Color(0xB3000000),
        dragHandle = { BottomSheetDefaults.DragHandle(color = SiowColors.Outline) },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        if (title != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = tr("close"), tint = SiowColors.TextDim) }
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }
        Column(Modifier.navigationBarsPadding(), content = content)
    }
}

@Composable
fun ToastHost(toasts: List<Toast>, onDismiss: (Long) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (t in toasts.takeLast(3)) {
            val accent = when (t.kind) {
                ToastKind.ERROR -> SiowColors.Danger
                ToastKind.OK -> SiowColors.Success
                ToastKind.INFO -> SiowColors.Accent2
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SiowColors.Surface3,
                contentColor = SiowColors.Text,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clickable { onDismiss(t.id) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(t.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Full-screen dim scrim + centered/bottom content used for lightweight custom overlays. */
@Composable
fun Scrim(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .clickable(onClick = onDismiss),
    ) { content() }
}
