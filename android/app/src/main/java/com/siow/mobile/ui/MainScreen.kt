package com.siow.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siow.mobile.data.AppState
import com.siow.mobile.data.Channel as SiowChannel
import com.siow.mobile.data.ConnStatus
import com.siow.mobile.data.Store
import com.siow.mobile.data.ToastKind
import com.siow.mobile.voice.VoiceUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAB_CHATS = "chats"
private const val TAB_FRIENDS = "friends"
private const val TAB_VOICE = "voice"
private const val TAB_ME = "me"

@Composable
fun MainScreen(
    store: Store,
    state: AppState,
    onJoinVoice: (String) -> Unit,
    onRequestNotifPermission: (Boolean) -> Unit,
    pendingOpenChannel: String?,
    pendingOpenDm: String?,
    onPendingOpenConsumed: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(TAB_CHATS) }
    var voiceChannelId by rememberSaveable { mutableStateOf<String?>(null) }
    var profileUserId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateChannel by rememberSaveable { mutableStateOf(false) }

    val voiceUi by store.voice.ui.collectAsState()

    // One-time notification permission prompt (API 33+) shortly after reaching the main UI.
    LaunchedEffect(Unit) {
        delay(1200)
        onRequestNotifPermission(false)
    }

    // Notification deep links (tap on a message / DM notification).
    LaunchedEffect(pendingOpenChannel, state.channels) {
        val id = pendingOpenChannel ?: return@LaunchedEffect
        val ch = state.channels.firstOrNull { it.id == id } ?: return@LaunchedEffect
        profileUserId = null
        if (ch.isText) {
            store.setViewingChannel(id)
            tab = TAB_CHATS
        } else {
            voiceChannelId = id
            tab = TAB_VOICE
            store.musicQuery(id)
        }
        onPendingOpenConsumed()
    }
    LaunchedEffect(pendingOpenDm, state.dms) {
        val id = pendingOpenDm ?: return@LaunchedEffect
        if (state.dms.none { it.id == id }) return@LaunchedEffect
        profileUserId = null
        store.setViewingDm(id)
        tab = TAB_FRIENDS
        onPendingOpenConsumed()
    }

    // Safety net: drop stale viewing ids if the target disappeared (deleted channel / removed DM).
    LaunchedEffect(state.viewingChannelId, state.channels, state.connection.everConnected) {
        val v = state.viewingChannelId ?: return@LaunchedEffect
        if (state.connection.everConnected && state.channels.none { it.id == v && it.isText }) store.clearViewingChannel(v)
    }
    LaunchedEffect(state.viewingDmId, state.dms, state.connection.everConnected) {
        val v = state.viewingDmId ?: return@LaunchedEffect
        if (state.connection.everConnected && state.dms.none { it.id == v }) store.clearViewingDm(v)
    }
    LaunchedEffect(voiceChannelId, state.channels, state.connection.everConnected) {
        val v = voiceChannelId ?: return@LaunchedEffect
        if (state.connection.everConnected && state.channels.none { it.id == v && it.isVoice }) voiceChannelId = null
    }

    val viewingChannel = state.viewingChannelId?.let { id -> state.channels.firstOrNull { it.id == id && it.isText } }
    val viewingDm = state.viewingDmId?.let { id -> state.dms.firstOrNull { it.id == id } }
    val viewedVoiceId = voiceChannelId?.takeIf { id -> state.channels.any { it.id == id && it.isVoice } }

    fun selectTab(target: String) {
        if (target == tab) {
            // Re-tapping the current tab pops back to its root screen.
            when (target) {
                TAB_CHATS -> viewingChannel?.let { store.clearViewingChannel(it.id) }
                TAB_FRIENDS -> viewingDm?.let { store.clearViewingDm(it.id) }
                TAB_VOICE -> voiceChannelId = null
            }
        } else {
            tab = target
        }
    }

    val canBack = profileUserId != null || tab != TAB_CHATS || viewingChannel != null || viewingDm != null || viewedVoiceId != null
    BackHandler(enabled = canBack) {
        when {
            profileUserId != null -> profileUserId = null
            tab == TAB_CHATS && viewingChannel != null -> store.clearViewingChannel(viewingChannel.id)
            tab == TAB_FRIENDS && viewingDm != null -> store.clearViewingDm(viewingDm.id)
            tab == TAB_VOICE && viewedVoiceId != null -> voiceChannelId = null
            tab != TAB_CHATS -> tab = TAB_CHATS
            else -> Unit
        }
    }

    val activeVoiceChannelId = voiceUi.desiredChannelId ?: voiceUi.roomChannelId?.takeIf { voiceUi.joined || voiceUi.joining }
    val inCall = voiceUi.desiredChannelId != null || voiceUi.joining || voiceUi.joined
    val viewingActiveCall = tab == TAB_VOICE && viewedVoiceId != null && viewedVoiceId == activeVoiceChannelId
    val showMiniBar = inCall && !viewingActiveCall

    val chatsUnread = state.channels.filter { it.isText }.sumOf { state.unread[it.id] ?: 0L }
    val chatsMentions = state.channels.filter { it.isText }.sumOf { state.unreadInfo[it.id]?.mentions ?: 0L }
    val friendsUnread = state.dms.sumOf { it.unread } + state.friends.incoming.size

    BoxWithConstraints(Modifier.fillMaxSize().background(SiowColors.Bg)) {
        val expanded = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (expanded) {
                NavigationRail(
                    modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
                    containerColor = SiowColors.Surface,
                    contentColor = SiowColors.Text,
                    header = {
                        Box(
                            modifier = Modifier
                                .padding(top = 14.dp, bottom = 8.dp)
                                .size(46.dp)
                                .background(SiowColors.BrandBrush, RoundedCornerShape(15.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("S", color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp)
                        }
                    },
                ) {
                    NavItems(
                        vertical = true,
                        selected = tab,
                        chatsBadge = chatsUnread,
                        chatsMention = chatsMentions > 0,
                        friendsBadge = friendsUnread,
                        voiceActive = inCall,
                        onSelect = { selectTab(it) },
                    )
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.padding(bottom = 12.dp)) {
                        state.me?.let { me ->
                            SiowAvatar(
                                initials = me.brief.initials,
                                colorHex = me.avatarColor,
                                accentHex = me.accentColor,
                                avatarUrl = me.avatarUrl,
                                size = 40.dp,
                                onClick = { selectTab(TAB_ME) },
                            )
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        TAB_CHATS -> {
                            if (viewingChannel != null) {
                                ChatScreen(
                                    store = store,
                                    state = state,
                                    channel = viewingChannel,
                                    onBack = { store.clearViewingChannel(viewingChannel.id) },
                                    onOpenProfile = { profileUserId = it },
                                )
                            } else {
                                ChatsHome(
                                    store = store,
                                    state = state,
                                    voiceUi = voiceUi,
                                    onOpenChannel = { ch -> store.setViewingChannel(ch.id) },
                                    onOpenVoiceChannel = { ch ->
                                        voiceChannelId = ch.id
                                        tab = TAB_VOICE
                                        store.musicQuery(ch.id)
                                    },
                                    onCreateChannel = { showCreateChannel = true },
                                    onOpenMe = { selectTab(TAB_ME) },
                                )
                            }
                        }
                        TAB_FRIENDS -> {
                            if (viewingDm != null) {
                                DmChatScreen(
                                    store = store,
                                    state = state,
                                    conversation = viewingDm,
                                    onBack = { store.clearViewingDm(viewingDm.id) },
                                    onOpenProfile = { profileUserId = it },
                                )
                            } else {
                                FriendsScreen(
                                    store = store,
                                    state = state,
                                    onOpenDm = { id -> store.setViewingDm(id) },
                                    onOpenProfile = { profileUserId = it },
                                )
                            }
                        }
                        TAB_VOICE -> {
                            if (viewedVoiceId != null) {
                                val vch = state.channels.firstOrNull { it.id == viewedVoiceId && it.isVoice }
                                if (vch != null) {
                                    VoiceRoomScreen(
                                        store = store,
                                        state = state,
                                        voiceUi = voiceUi,
                                        channel = vch,
                                        onBack = { voiceChannelId = null },
                                        onJoin = { onJoinVoice(vch.id) },
                                        onOpenProfile = { profileUserId = it },
                                        onReturnToCall = {
                                            activeVoiceChannelId?.let { activeId ->
                                                voiceChannelId = activeId
                                                store.musicQuery(activeId)
                                            }
                                        },
                                    )
                                }
                            } else {
                                VoiceHome(
                                    store = store,
                                    state = state,
                                    voiceUi = voiceUi,
                                    onOpenRoom = { ch ->
                                        voiceChannelId = ch.id
                                        store.musicQuery(ch.id)
                                    },
                                )
                            }
                        }
                        else -> {
                            ProfileScreen(
                                store = store,
                                state = state,
                                voiceUi = voiceUi,
                                onRequestNotifPermission = { onRequestNotifPermission(true) },
                            )
                        }
                    }
                }
                ConnectionBanner(state, onRetry = { store.reconnectNow() })
                if (showMiniBar) {
                    val vch = state.channels.firstOrNull { it.id == activeVoiceChannelId }
                    MiniVoiceBar(
                        channelName = vch?.name ?: "",
                        voiceUi = voiceUi,
                        online = state.connection.status == ConnStatus.ONLINE,
                        onReturn = {
                            if (activeVoiceChannelId != null) {
                                voiceChannelId = activeVoiceChannelId
                                tab = TAB_VOICE
                                store.musicQuery(activeVoiceChannelId)
                            }
                        },
                        onMute = { store.voice.toggleMute() },
                        onDeafen = { store.voice.toggleDeafen() },
                        onLeave = { store.leaveVoice() },
                    )
                }
                if (!expanded) {
                    NavigationBar(
                        modifier = Modifier.navigationBarsPadding(),
                        containerColor = SiowColors.Surface,
                        contentColor = SiowColors.Text,
                        tonalElevation = 0.dp,
                    ) {
                        NavItems(
                            vertical = false,
                            selected = tab,
                            chatsBadge = chatsUnread,
                            chatsMention = chatsMentions > 0,
                            friendsBadge = friendsUnread,
                            voiceActive = inCall,
                            onSelect = { selectTab(it) },
                            barScope = this,
                        )
                    }
                }
            }
        }
    }

    if (showCreateChannel) {
        CreateChannelDialog(
            store = store,
            onDismiss = { showCreateChannel = false },
            onCreated = { ch ->
                showCreateChannel = false
                if (ch.isText) {
                    store.setViewingChannel(ch.id)
                    tab = TAB_CHATS
                } else {
                    voiceChannelId = ch.id
                    tab = TAB_VOICE
                }
            },
        )
    }

    val uid = profileUserId
    if (uid != null) {
        SiowSheet(title = tr("profile.title"), onDismiss = { profileUserId = null }) {
            ProfileSheetContent(
                store = store,
                state = state,
                userId = uid,
                onOpenVoiceChannel = { cid ->
                    if (state.channels.any { it.id == cid && it.isVoice }) {
                        profileUserId = null
                        voiceChannelId = cid
                        tab = TAB_VOICE
                        store.musicQuery(cid)
                    }
                },
                onMessage = { targetId ->
                    scope.launch {
                        val convId = store.openDmWithUser(targetId)
                        if (convId != null) {
                            profileUserId = null
                            voiceChannelId = voiceChannelId
                            store.setViewingDm(convId)
                            tab = TAB_FRIENDS
                        }
                    }
                },
                onClose = { profileUserId = null },
            )
        }
    }
}

@Composable
private fun NavItems(
    vertical: Boolean,
    selected: String,
    chatsBadge: Long,
    chatsMention: Boolean,
    friendsBadge: Long,
    voiceActive: Boolean,
    onSelect: (String) -> Unit,
    barScope: RowScope? = null,
) {
    val items = listOf(
        Triple(TAB_CHATS, "tab.chats", Icons.Default.Forum),
        Triple(TAB_FRIENDS, "tab.friends", Icons.Default.People),
        Triple(TAB_VOICE, "tab.voice", Icons.Default.GraphicEq),
        Triple(TAB_ME, "tab.me", Icons.Default.Person),
    )
    for ((key, labelKey, icon) in items) {
        val badgeCount = when (key) {
            TAB_CHATS -> chatsBadge
            TAB_FRIENDS -> friendsBadge
            else -> 0L
        }
        val badgeColor = when {
            key == TAB_CHATS && chatsMention -> SiowColors.Danger
            key == TAB_FRIENDS && friendsBadge > 0 -> SiowColors.Accent2
            else -> SiowColors.Surface3
        }
        val iconContent: @Composable () -> Unit = {
            BadgedBox(
                badge = {
                    if (badgeCount > 0) {
                        Badge(containerColor = badgeColor, contentColor = Color.White) {
                            Text(if (badgeCount > 99) "99+" else badgeCount.toString(), fontSize = 10.sp)
                        }
                    } else if (key == TAB_VOICE && voiceActive) {
                        Badge(containerColor = SiowColors.Success)
                    }
                },
            ) {
                Icon(icon, contentDescription = tr(labelKey), modifier = Modifier.size(24.dp))
            }
        }
        if (vertical) {
            NavigationRailItem(
                selected = selected == key,
                onClick = { onSelect(key) },
                icon = iconContent,
                label = { Text(tr(labelKey), maxLines = 1) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = SiowColors.Text,
                    indicatorColor = SiowColors.Accent,
                    unselectedIconColor = SiowColors.Muted,
                    unselectedTextColor = SiowColors.Muted,
                ),
            )
        } else if (barScope != null) {
            with(barScope) {
                NavigationBarItem(
                    selected = selected == key,
                    onClick = { onSelect(key) },
                    icon = iconContent,
                    label = { Text(tr(labelKey), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = SiowColors.Text,
                        indicatorColor = SiowColors.Accent,
                        unselectedIconColor = SiowColors.Muted,
                        unselectedTextColor = SiowColors.Muted,
                    ),
                )
            }
        }
    }
}

@Composable
fun ConnectionBanner(state: AppState, onRetry: () -> Unit) {
    val conn = state.connection
    if (conn.status != ConnStatus.RECONNECTING && conn.status != ConnStatus.STOPPED) return
    val stopped = conn.status == ConnStatus.STOPPED
    val bg = if (stopped) Color(0xFF3A2A12) else Color(0xFF33270F)
    Surface(color = bg, contentColor = Color(0xFFFFD9A0)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(color = SiowColors.Warning, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (stopped) tr("connect.waiting_server") else tr("reconnecting"),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFFFE2B8),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!stopped && conn.attempt > 0) {
                    Text(
                        text = tr("me.diag_attempt") + ": " + conn.attempt,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD9B685),
                        maxLines = 1,
                    )
                }
            }
            TextButton(onClick = onRetry, modifier = Modifier.height(30.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(tr("connect.retry_now"), color = Color(0xFFFFD08A), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun MiniVoiceBar(
    channelName: String,
    voiceUi: VoiceUiState,
    online: Boolean,
    onReturn: () -> Unit,
    onMute: () -> Unit,
    onDeafen: () -> Unit,
    onLeave: () -> Unit,
) {
    val connected = voiceUi.joined
    val statusText = when {
        connected -> tr("voice.connected")
        !online -> tr("voice.reconnecting")
        else -> tr("voice.joining")
    }
    Surface(color = SiowColors.Surface3, contentColor = SiowColors.Text) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onReturn)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (connected) SiowColors.Success.copy(alpha = 0.2f) else SiowColors.Accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (connected) Icons.Default.GraphicEq else Icons.Default.HeadsetMic,
                        contentDescription = null,
                        tint = if (connected) SiowColors.Success else SiowColors.Accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (channelName.isNotBlank()) tr("voice.active_room", "channel" to "#$channelName") else tr("voice.room"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connected) SiowColors.Success else SiowColors.Warning,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = onMute) {
                    Icon(
                        if (voiceUi.muted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (voiceUi.muted) tr("voice.unmute") else tr("voice.mute"),
                        tint = if (voiceUi.muted) SiowColors.Danger else SiowColors.Text,
                    )
                }
                IconButton(onClick = onDeafen) {
                    Icon(
                        if (voiceUi.deafened) Icons.AutoMirrored.Filled.VolumeUp else Icons.Default.VolumeOff,
                        contentDescription = if (voiceUi.deafened) tr("voice.undeafen") else tr("voice.deafen"),
                        tint = if (voiceUi.deafened) SiowColors.Danger else SiowColors.Text,
                    )
                }
                IconButton(onClick = onLeave) {
                    Icon(Icons.Default.CallEnd, contentDescription = tr("voice.leave_call"), tint = SiowColors.Danger)
                }
            }
        }
    }
}

@Composable
private fun ChatsHome(
    store: Store,
    state: AppState,
    voiceUi: VoiceUiState,
    onOpenChannel: (SiowChannel) -> Unit,
    onOpenVoiceChannel: (SiowChannel) -> Unit,
    onCreateChannel: () -> Unit,
    onOpenMe: () -> Unit,
) {
    val textChannels = state.channels.filter { it.isText }.sortedBy { it.position }
    val voiceChannels = state.channels.filter { it.isVoice }.sortedBy { it.position }
    val canManage = store.canManageChannels()
    val me = state.me
    val serverName = state.server?.name?.takeIf { it.isNotBlank() } ?: state.session?.serverName?.takeIf { it.isNotBlank() } ?: tr("app_name")

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(SiowColors.BrandBrush, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    serverName.trim().take(1).uppercase().ifEmpty { "S" },
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 21.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    serverName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionPill(state)
                    val members = state.server?.userCount ?: state.users.size
                    if (members > 0) {
                        Text(
                            tr("chats.server_members", "n" to members),
                            style = MaterialTheme.typography.labelSmall,
                            color = SiowColors.Muted,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (canManage) {
                IconButton(onClick = onCreateChannel) {
                    Icon(Icons.Default.Add, contentDescription = tr("chats.create_channel"), tint = SiowColors.Accent2)
                }
            }
            if (me != null) {
                SiowAvatar(
                    initials = me.brief.initials,
                    colorHex = me.avatarColor,
                    accentHex = me.accentColor,
                    avatarUrl = me.avatarUrl,
                    size = 38.dp,
                    onClick = onOpenMe,
                )
            }
        }

        if (state.channels.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (!state.connection.everConnected) {
                    LoadingState(tr("connecting"))
                } else {
                    EmptyState(
                        icon = Icons.Default.Forum,
                        title = tr("chats.empty"),
                        body = tr("chat.empty_body"),
                        actionLabel = if (canManage) tr("chats.create_channel") else null,
                        onAction = if (canManage) onCreateChannel else null,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                item { SectionTitle(tr("chats.text_channels"), Modifier.padding(horizontal = 18.dp)) }
                if (textChannels.isEmpty()) {
                    item {
                        Text(
                            tr("chats.no_text"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SiowColors.Muted,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                }
                items(textChannels.size, key = { "tc:" + textChannels[it].id }) { idx ->
                    val ch = textChannels[idx]
                    val unread = state.unread[ch.id] ?: 0L
                    val info = state.unreadInfo[ch.id]
                    val mentions = info?.mentions ?: 0L
                    val typing = state.typing[ch.id].orEmpty()
                    ChannelRow(
                        channel = ch,
                        subtitle = when {
                            typing.isNotEmpty() -> typingText(typing)
                            !ch.topic.isNullOrBlank() -> ch.topic
                            info != null && unread > 0 && info.lastReadMessageId > 0 -> tr("chat.new_messages", "n" to unread)
                            else -> null
                        },
                        subtitleAccent = typing.isNotEmpty(),
                        unread = unread,
                        mention = mentions > 0,
                        onClick = { onOpenChannel(ch) },
                    )
                }

                item { SectionTitle(tr("chats.voice_channels"), Modifier.padding(horizontal = 18.dp)) }
                if (voiceChannels.isEmpty()) {
                    item {
                        Text(
                            tr("chats.no_voice"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SiowColors.Muted,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                }
                items(voiceChannels.size, key = { "vc:" + voiceChannels[it].id }) { idx ->
                    val ch = voiceChannels[idx]
                    val activeHere = voiceUi.roomChannelId == ch.id || state.voiceRoom.channelId == ch.id
                    val members = when {
                        voiceUi.roomChannelId == ch.id && voiceUi.members.isNotEmpty() -> voiceUi.members
                        state.voiceRoom.channelId == ch.id -> state.voiceRoom.members
                        else -> emptyList()
                    }
                    val joinedHere = activeHere && voiceUi.desiredChannelId == ch.id
                    ChannelRow(
                        channel = ch,
                        subtitle = when {
                            joinedHere -> tr("voice.connected")
                            members.isNotEmpty() -> members.take(3).joinToString(", ") { it.user.displayName.ifBlank { it.user.username } } +
                                if (members.size > 3) " +${members.size - 3}" else ""
                            else -> null
                        },
                        subtitleAccent = joinedHere,
                        liveCount = members.size,
                        joinedHere = joinedHere,
                        onClick = { onOpenVoiceChannel(ch) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    channel: SiowChannel,
    subtitle: String?,
    subtitleAccent: Boolean = false,
    unread: Long = 0L,
    mention: Boolean = false,
    liveCount: Int = 0,
    joinedHere: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (joinedHere) SiowColors.Success.copy(alpha = 0.16f) else SiowColors.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            if (channel.isText) {
                Text("#", color = SiowColors.Accent2, fontWeight = FontWeight.Black, fontSize = 19.sp)
            } else {
                Icon(
                    Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = if (joinedHere) SiowColors.Success else SiowColors.Accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (unread > 0 || joinedHere) SiowColors.Text else SiowColors.TextDim,
                fontWeight = if (unread > 0 || joinedHere) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (subtitleAccent) SiowColors.Accent2 else SiowColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (liveCount > 0) {
            Pill(
                text = liveCount.toString(),
                color = if (joinedHere) SiowColors.Success else SiowColors.TextDim,
                filled = joinedHere,
            )
        }
        if (unread > 0) UnreadBadge(unread, mention = mention)
    }
}

@Composable
fun ConnectionPill(state: AppState) {
    val conn = state.connection
    val (color, text) = when (conn.status) {
        ConnStatus.ONLINE -> SiowColors.Success to tr("online")
        ConnStatus.CONNECTING -> SiowColors.Accent2 to tr("connecting")
        ConnStatus.RECONNECTING -> SiowColors.Warning to tr("reconnecting")
        ConnStatus.STOPPED -> SiowColors.Warning to tr("connect.retry_now")
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun CreateChannelDialog(
    store: Store,
    onDismiss: () -> Unit,
    onCreated: (SiowChannel) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("text") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = SiowColors.Surface,
        titleContentColor = SiowColors.Text,
        textContentColor = SiowColors.TextDim,
        shape = RoundedCornerShape(20.dp),
        title = { Text(tr("chats.create_channel"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SiowColors.Surface2, RoundedCornerShape(13.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SegmentButton(tr("chats.channel_kind_text"), kind == "text", Modifier.weight(1f)) { kind = "text" }
                    SegmentButton(tr("chats.channel_kind_voice"), kind == "voice", Modifier.weight(1f)) { kind = "voice" }
                }
                Spacer(Modifier.height(12.dp))
                SiowField(
                    value = name,
                    onValueChange = { name = it.take(48) },
                    label = tr("chats.channel_name"),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == "text") {
                    Spacer(Modifier.height(10.dp))
                    SiowField(
                        value = topic,
                        onValueChange = { topic = it.take(256) },
                        label = tr("chats.channel_topic"),
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val err = error
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    InlineError(err)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (busy) return@TextButton
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val ch = store.createChannel(name.trim(), kind, if (kind == "text") topic else null)
                            store.toast(ToastKind.OK, store.str("chats.channel_created"))
                            busy = false
                            onCreated(ch)
                        } catch (e: Throwable) {
                            busy = false
                            error = store.errorText(e)
                        }
                    }
                },
                enabled = !busy && name.trim().isNotEmpty(),
            ) {
                if (busy) {
                    CircularProgressIndicator(color = SiowColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    tr("chats.create"),
                    color = if (!busy && name.trim().isNotEmpty()) SiowColors.Accent else SiowColors.Muted,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("cancel"), color = SiowColors.TextDim) }
        },
    )
}
