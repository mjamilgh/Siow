package com.siow.mobile.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.siow.mobile.data.VoiceMember
import com.siow.mobile.data.VoiceSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.suspendCoroutine
import kotlin.coroutines.resume
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.atomic.AtomicBoolean

data class VoiceProfile(
    val id: String,
    val maxBitrate: Int,
    val opusMaxAverageBitrate: Int,
    val stereo: Boolean,
    val dtx: Boolean,
    val fec: Boolean,
)

fun voiceProfileFor(id: String): VoiceProfile = when (id) {
    "low" -> VoiceProfile("low", 24_000, 24_000, false, true, true)
    "high" -> VoiceProfile("high", 96_000, 96_000, true, false, true)
    else -> VoiceProfile("balanced", 48_000, 48_000, false, false, true)
}

data class VoiceUiState(
    val joining: Boolean = false,
    val joined: Boolean = false,
    val desiredChannelId: String? = null,
    val roomChannelId: String? = null,
    val members: List<VoiceMember> = emptyList(),
    val sharerUserId: String? = null,
    /** Effective microphone mute (manual mute or deafen). */
    val muted: Boolean = false,
    val deafened: Boolean = false,
    val mutedPref: Boolean = false,
    val localError: String? = null,
    val peerStates: Map<String, String> = emptyMap(),
    val peerErrors: Map<String, String> = emptyMap(),
    val speaking: Set<String> = emptySet(),
    val hasLocalMedia: Boolean = false,
)

/**
 * Native WebRTC voice engine mirroring the desktop client's signaling contract:
 *  - deterministic offerer (`myId < peerId` string compare)
 *  - initiator adds 3 transceivers: mic audio (sendrecv), spare audio (sendrecv),
 *    video/placeholder (sendrecv); the non-initiator binds senders from the
 *    remote offer and answers.
 *  - signaling payload kinds: offer | answer | candidate | restart | renegotiate.
 *  - signaling to `siow-music-bot` is routed by the server to the music session
 *    (the bot answers the first audio m-line as sendonly and inactivates others).
 * All PeerConnection work runs on the main thread (WebRTC requires a Looper).
 */
class VoiceEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val host: Host,
) {
    interface Host {
        fun voiceSendWs(obj: JSONObject): Boolean
        fun voiceMyId(): String?
        fun voiceOnline(): Boolean
        fun voiceProfile(): VoiceProfile
        fun voicePrefs(muted: Boolean, deafened: Boolean)
    }

    companion object {
        private const val TAG = "SiowVoice"
        const val MUSIC_BOT_ID = "siow-music-bot"
        private const val SPEAKING_THRESHOLD = 0.018
        private const val JOIN_TIMEOUT_MS = 6000L
        @Volatile private var factoryInitialized = false
    }

    private val _ui = MutableStateFlow(VoiceUiState())
    val ui: StateFlow<VoiceUiState> = _ui.asStateFlow()

    private var factory: PeerConnectionFactory? = null
    private var eglBase: EglBase? = null
    private var adm: JavaAudioDeviceModule? = null
    private var audioSource: AudioSource? = null
    private var localTrack: AudioTrack? = null

    private var desiredChannelId: String? = null
    private var confirmedChannelId: String? = null
    private var awaitingJoin = false
    private var leaving = false
    private var joinSeq = 0
    private var joinTimeoutJob: Job? = null
    private var talkingJob: Job? = null

    private var mutedPref = false
    private var deafened = false

    private val peers = HashMap<String, Peer>()
    private val pendingSignals = HashMap<String, MutableList<JSONObject>>()
    private val videoSinks = HashMap<String, VideoSink>()

    private val latestRemoteLevels = HashMap<String, Double>()
    private var latestLocalLevel = 0.0
    private var lastSpeaking: Set<String> = emptySet()

    private class Peer(
        val id: String,
        val initiator: Boolean,
        val pc: PeerConnection,
    ) {
        var closed = false
        var micSender: RtpSender? = null
        var screenAudioSender: RtpSender? = null
        var videoSender: RtpSender? = null
        var sendersReady = false
        var makingOffer = false
        var signalingState: PeerConnection.SignalingState = PeerConnection.SignalingState.STABLE
        var connectionState: PeerConnection.PeerConnectionState = PeerConnection.PeerConnectionState.NEW
        var remoteMicTrack: AudioTrack? = null
        var remoteScreenAudioTrack: AudioTrack? = null
        var remoteVideoTrack: VideoTrack? = null
        val remoteAudioTracks = ArrayList<AudioTrack>()
        val pendingCandidates = ArrayList<IceCandidate>()
        var iceRestarts = 0
        var restartJob: Job? = null
        val queue = ArrayDeque<suspend () -> Unit>()
        var processing = false
    }

    // ------------------------------------------------------------------ public API

    fun eglContext(): EglBase.Context? = eglBase?.eglBaseContext

    fun join(channelId: String) {
        if (!host.voiceOnline()) {
            setLocalError("@err_not_connected")
            return
        }
        if (desiredChannelId == channelId && (confirmedChannelId == channelId || awaitingJoin)) return
        if (awaitingJoin && desiredChannelId == channelId) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setLocalError("@err_mic_permission")
            return
        }
        val seq = ++joinSeq
        if (confirmedChannelId != null) {
            // Switching rooms: tell the server we left so no stale participant stays behind.
            leaveInternal(notifyServer = true, preservePrefs = true)
        }
        desiredChannelId = channelId
        awaitingJoin = true
        leaving = false
        publish(
            _ui.value.copy(
                joining = true,
                joined = false,
                localError = null,
                desiredChannelId = channelId,
                peerErrors = emptyMap(),
            )
        )
        try {
            ensureFactory()
            ensureLocalMedia()
        } catch (e: Throwable) {
            Log.e(TAG, "media setup failed", e)
            failJoin("@err_voice_media")
            return
        }
        if (seq != joinSeq || !awaitingJoin) return
        startTalkingLoop()
        // Logically we are now seated in the target room while the server
        // confirms; this mirrors the desktop client's `joinedChannelId` and lets
        // room snapshots confirm the join or detect server-side removal.
        confirmedChannelId = channelId
        val sent = host.voiceSendWs(JSONObject().put("type", "voice.join").put("channel_id", channelId))
        if (!sent) {
            failJoin("@err_not_connected")
            return
        }
        joinTimeoutJob?.cancel()
        joinTimeoutJob = scope.launch {
            delay(JOIN_TIMEOUT_MS)
            if (awaitingJoin && seq == joinSeq) failJoin("@err_voice_join_timeout")
        }
        publish(_ui.value.copy(hasLocalMedia = localTrack != null))
    }

    fun leave() {
        leaving = true
        joinSeq++
        val wasInRoom = confirmedChannelId != null || awaitingJoin
        desiredChannelId = null
        joinTimeoutJob?.cancel(); joinTimeoutJob = null
        val channelToLeave = confirmedChannelId
        closeAllPeers()
        teardownLocalMedia()
        awaitingJoin = false
        confirmedChannelId = null
        if (wasInRoom) {
            host.voiceSendWs(JSONObject().put("type", "voice.leave"))
        }
        mutedPref = false
        deafened = false
        host.voicePrefs(mutedPref, deafened)
        leaving = false
        pendingSignals.clear()
        publish(
            VoiceUiState(
                joined = false,
                joining = false,
                desiredChannelId = null,
                muted = false,
                deafened = false,
                mutedPref = false,
                localError = null,
                hasLocalMedia = false,
            )
        )
        // channelToLeave referenced for clarity; nothing else to release.
        if (channelToLeave == null && !wasInRoom) Unit
    }

    fun toggleMute() {
        if (desiredChannelId == null) return
        mutedPref = !mutedPref
        host.voicePrefs(mutedPref, deafened)
        applyMicEnabled()
        sendVoiceState()
        publish(_ui.value.copy(muted = mutedPref || deafened, mutedPref = mutedPref))
    }

    fun toggleDeafen() {
        if (desiredChannelId == null) return
        deafened = !deafened
        host.voicePrefs(mutedPref, deafened)
        applyRemoteAudioEnabled()
        applyMicEnabled()
        sendVoiceState()
        publish(_ui.value.copy(deafened = deafened, muted = mutedPref || deafened, mutedPref = mutedPref))
        refreshSpeaking()
    }

    // ------------------------------------------------------------------ WS callbacks (main thread)

    fun onRoomSnapshot(snapshot: VoiceSnapshot) {
        // Defensive de-duplication by user id: a participant must never appear twice.
        val seen = HashSet<String>()
        val members = snapshot.members.filter { seen.add(it.user.id) }
        val room = snapshot.copy(members = members)
        val myId = host.voiceMyId()
        val inRoom = myId != null && members.any { it.user.id == myId }
        val joinedId = confirmedChannelId

        if (joinedId != null && inRoom) {
            // Confirmed seat in the room (or a room broadcast while seated).
            if (awaitingJoin) {
                awaitingJoin = false
                joinTimeoutJob?.cancel(); joinTimeoutJob = null
            }
            confirmedChannelId = room.channelId ?: joinedId
            // Server seats new participants with mute/deafen reset; re-assert prefs.
            val self = members.firstOrNull { it.user.id == myId }
            val wantMuted = mutedPref || deafened
            if (self != null && (self.muted != wantMuted || self.deafened != deafened)) {
                sendVoiceState()
            }
            val ids = members.map { it.user.id }.toSet()
            val it = peers.keys.iterator()
            while (it.hasNext()) {
                val id = it.next()
                if (id == myId || id !in ids) {
                    peers[id]?.let { closePeer(it) }
                    it.remove()
                    latestRemoteLevels.remove(id)
                }
            }
            for (m in members) {
                if (m.user.id == myId) continue
                ensurePeer(m.user.id)
            }
        } else if (joinedId != null && !inRoom && !awaitingJoin && !leaving) {
            // Removed from the room by the server (restart, permission change, ...).
            joinSeq++
            closeAllPeers()
            teardownLocalMedia()
            confirmedChannelId = null
            desiredChannelId = null
            pendingSignals.clear()
            latestRemoteLevels.clear()
            latestLocalLevel = 0.0
            host.voicePrefs(mutedPref, false)
            publish(
                VoiceUiState(
                    joined = false,
                    joining = false,
                    roomChannelId = room.channelId,
                    members = members,
                    sharerUserId = room.sharerUserId,
                    mutedPref = mutedPref,
                    deafened = false,
                    muted = mutedPref,
                )
            )
            return
        } else if (joinedId == null && !awaitingJoin) {
            // Not seated and not joining: only viewing the room roster.
            closeAllPeers()
        }

        // Recompute peer states and publish.
        val peerStates = HashMap<String, String>()
        for ((id, p) in peers) peerStates[id] = linkState(p.connectionState)
        publish(
            _ui.value.copy(
                joining = awaitingJoin,
                joined = confirmedChannelId != null && inRoom,
                desiredChannelId = desiredChannelId,
                roomChannelId = room.channelId,
                members = members,
                sharerUserId = room.sharerUserId,
                peerStates = peerStates,
                muted = mutedPref || deafened,
                deafened = deafened,
                mutedPref = mutedPref,
                hasLocalMedia = localTrack != null,
            )
        )
        refreshSpeaking()
    }

    fun onSignal(from: String, payload: JSONObject) {
        if (desiredChannelId == null) return
        val peer = peers[from]
        if (peer == null) {
            val list = pendingSignals.getOrPut(from) { ArrayList() }
            if (list.size < 100) list.add(payload)
            return
        }
        enqueue(peer) { processSignal(peer, payload) }
    }

    fun onServerError(message: String) {
        if (awaitingJoin) {
            failJoin(message.ifBlank { "@err_voice_generic" })
        }
    }

    fun onWsDown() {
        if (confirmedChannelId == null && !awaitingJoin) return
        joinSeq++
        joinTimeoutJob?.cancel(); joinTimeoutJob = null
        closeAllPeers()
        teardownLocalMedia()
        confirmedChannelId = null
        awaitingJoin = false
        pendingSignals.clear()
        latestRemoteLevels.clear()
        latestLocalLevel = 0.0
        lastSpeaking = emptySet()
        publish(
            _ui.value.copy(
                joined = false,
                joining = false,
                roomChannelId = null,
                members = emptyList(),
                sharerUserId = null,
                peerStates = emptyMap(),
                peerErrors = emptyMap(),
                speaking = emptySet(),
                muted = mutedPref || deafened,
                hasLocalMedia = false,
            )
        )
    }

    fun onWsOnline() {
        val desired = desiredChannelId
        if (desired != null && confirmedChannelId == null && !awaitingJoin) {
            join(desired)
        }
    }

    fun reset() {
        joinSeq++
        desiredChannelId = null
        leaving = true
        joinTimeoutJob?.cancel(); joinTimeoutJob = null
        closeAllPeers()
        teardownLocalMedia()
        awaitingJoin = false
        confirmedChannelId = null
        pendingSignals.clear()
        mutedPref = false
        deafened = false
        leaving = false
        latestRemoteLevels.clear()
        latestLocalLevel = 0.0
        lastSpeaking = emptySet()
        publish(VoiceUiState())
    }

    /** Called by the system when RECORD_AUDIO is revoked mid-call. */
    fun onMicPermissionLost() {
        if (desiredChannelId != null) {
            scope.launch {
                delay(50)
                if (desiredChannelId != null) {
                    leave()
                    setLocalError("@err_mic_permission")
                }
            }
        }
    }

    // ------------------------------------------------------------------ video rendering

    fun attachRenderer(peerId: String, renderer: SurfaceViewRenderer) {
        attachRenderer(peerId, renderer as VideoSink)
    }

    fun attachRenderer(peerId: String, sink: VideoSink) {
        val old = videoSinks.put(peerId, sink)
        val track = peers[peerId]?.remoteVideoTrack
        if (old != null && old !== sink) {
            try { track?.removeSink(old) } catch (_: Throwable) {}
        }
        if (track != null && old !== sink) {
            try { track.addSink(sink) } catch (_: Throwable) {}
        }
    }

    fun detachRenderer(peerId: String, sink: VideoSink) {
        if (videoSinks[peerId] === sink) videoSinks.remove(peerId)
        try { peers[peerId]?.remoteVideoTrack?.removeSink(sink) } catch (_: Throwable) {}
    }

    // ------------------------------------------------------------------ WebRTC setup

    private fun ensureFactory() {
        if (factory != null) return
        if (!factoryInitialized) {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            factoryInitialized = true
        }
        val egl = EglBase.create()
        eglBase = egl
        val deviceModule = try {
            JavaAudioDeviceModule.builder(context.applicationContext)
                .setUseHardwareAcousticEchoCanceler(JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported())
                .setUseHardwareNoiseSuppressor(JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported())
                .setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .createAudioDeviceModule()
        } catch (e: Throwable) {
            Log.w(TAG, "JavaAudioDeviceModule unavailable, using WebRTC default", e)
            null
        }
        adm = deviceModule
        val builder = PeerConnectionFactory.builder()
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
        if (deviceModule != null) builder.setAudioDeviceModule(deviceModule)
        factory = builder.createPeerConnectionFactory()
    }

    private fun ensureLocalMedia() {
        val f = factory ?: error("factory not ready")
        if (localTrack == null) {
            val source = f.createAudioSource(MediaConstraints())
            val track = f.createAudioTrack("siow-mic", source)
            audioSource = source
            localTrack = track
        }
        applyMicEnabled()
        routeAudioForCall()
    }

    private var audioManager: android.media.AudioManager? = null

    /** Best-effort call audio routing: Bluetooth/wired headset when present, otherwise speakerphone. */
    private fun routeAudioForCall() {
        try {
            val am = context.getSystemService(android.media.AudioManager::class.java) ?: return
            audioManager = am
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val pick = devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                    ?: devices.firstOrNull {
                        it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
                    }
                    ?: devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (pick != null) am.setCommunicationDevice(pick)
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = true
            }
        } catch (_: Throwable) {
        }
    }

    private fun restoreAudioRoute() {
        try {
            val am = audioManager ?: return
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
        } catch (_: Throwable) {
        }
    }

    private fun teardownLocalMedia() {
        stopTalkingLoop()
        restoreAudioRoute()
        try { localTrack?.setEnabled(false) } catch (_: Throwable) {}
        try { localTrack?.dispose() } catch (_: Throwable) {}
        try { audioSource?.dispose() } catch (_: Throwable) {}
        localTrack = null
        audioSource = null
    }

    private fun failJoin(code: String) {
        joinSeq++
        awaitingJoin = false
        desiredChannelId = null
        confirmedChannelId = null
        joinTimeoutJob?.cancel(); joinTimeoutJob = null
        closeAllPeers()
        teardownLocalMedia()
        pendingSignals.clear()
        publish(
            VoiceUiState(
                joining = false,
                joined = false,
                desiredChannelId = null,
                localError = code,
                mutedPref = mutedPref,
                muted = mutedPref,
                deafened = deafened,
                hasLocalMedia = false,
            )
        )
    }

    private fun setLocalError(code: String) {
        publish(_ui.value.copy(localError = code))
    }

    private fun leaveInternal(notifyServer: Boolean, preservePrefs: Boolean) {
        if (notifyServer && (confirmedChannelId != null || awaitingJoin)) {
            host.voiceSendWs(JSONObject().put("type", "voice.leave"))
        }
        joinTimeoutJob?.cancel(); joinTimeoutJob = null
        closeAllPeers()
        teardownLocalMedia()
        awaitingJoin = false
        confirmedChannelId = null
        pendingSignals.clear()
        latestRemoteLevels.clear()
        if (!preservePrefs) {
            mutedPref = false
            deafened = false
            host.voicePrefs(mutedPref, deafened)
        }
    }

    private fun rtcConfig(): PeerConnection.RTCConfiguration {
        val servers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        )
        return PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceCandidatePoolSize = 2
        }
    }

    private fun ensurePeer(peerId: String): Peer? {
        peers[peerId]?.let { if (!it.closed) return it }
        val myId = host.voiceMyId() ?: return null
        val mic = localTrack ?: return null
        val f = factory ?: return null
        val initiator = myId < peerId
        val pc: PeerConnection = try {
            f.createPeerConnection(rtcConfig(), object : PeerConnection.Observer {
                override fun onSignalingChange(newState: PeerConnection.SignalingState) {
                    peers[peerId]?.let { p -> if (!p.closed) p.signalingState = newState }
                }

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
                    if (newState == PeerConnection.IceConnectionState.FAILED) {
                        peers[peerId]?.let { p -> if (!p.closed) attemptRestart(p) }
                    }
                }

                override fun onIceConnectionReceivingChange(receiving: Boolean) {}

                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState) {}

                override fun onIceCandidate(candidate: IceCandidate) {
                    val p = peers[peerId] ?: return
                    if (p.closed) return
                    sendSignal(
                        peerId,
                        JSONObject().put("kind", "candidate").put(
                            "candidate",
                            JSONObject()
                                .put("candidate", candidate.sdp)
                                .put("sdpMid", candidate.sdpMid)
                                .put("sdpMLineIndex", candidate.sdpMLineIndex)
                        )
                    )
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}

                override fun onAddStream(stream: MediaStream) {}

                override fun onRemoveStream(stream: MediaStream) {}

                override fun onDataChannel(channel: DataChannel) {}

                override fun onRenegotiationNeeded() {
                    val p = peers[peerId] ?: return
                    if (p.closed || !p.initiator || p.makingOffer) return
                    if (p.signalingState != PeerConnection.SignalingState.STABLE) return
                    doOffer(p)
                }

                override fun onAddTrack(receiver: RtpReceiver, mediaStreams: Array<out MediaStream>?) {}

                override fun onTrack(transceiver: RtpTransceiver) {
                    val p = peers[peerId] ?: return
                    if (!p.closed) handleRemoteTrack(p, transceiver)
                }

                override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                    val p = peers[peerId] ?: return
                    if (!p.closed) handleConnectionState(p, newState)
                }
            }) ?: throw IllegalStateException("createPeerConnection returned null")
        } catch (e: Throwable) {
            Log.e(TAG, "failed to create peer connection for $peerId", e)
            return null
        }
        val peer = Peer(peerId, initiator, pc)
        peers[peerId] = peer

        if (initiator) {
            val init = RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
            val t0 = pc.addTransceiver(mic, init)
            val t1 = pc.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO, init)
            val t2 = pc.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO, init)
            peer.micSender = t0?.sender
            peer.screenAudioSender = t1?.sender
            peer.videoSender = t2?.sender
            peer.sendersReady = true
            applyAudioBitrate(peer)
            doOffer(peer)
        }

        // Flush signals that arrived before the peer existed.
        val pending = pendingSignals.remove(peerId)
        if (pending != null) {
            for (sig in pending) enqueue(peer) { processSignal(peer, sig) }
        }
        return peer
    }

    private fun closePeer(peer: Peer) {
        if (peer.closed) return
        peer.closed = true
        peer.restartJob?.cancel(); peer.restartJob = null
        peer.queue.clear()
        peer.processing = false
        peer.pendingCandidates.clear()
        val sink = videoSinks.remove(peer.id)
        if (sink != null) {
            try { peer.remoteVideoTrack?.removeSink(sink) } catch (_: Throwable) {}
        }
        try { peer.remoteVideoTrack?.setEnabled(false) } catch (_: Throwable) {}
        try { peer.pc.close() } catch (_: Throwable) {}
        try { peer.pc.dispose() } catch (_: Throwable) {}
        peer.remoteAudioTracks.clear()
        peer.remoteMicTrack = null
        peer.remoteScreenAudioTrack = null
        peer.remoteVideoTrack = null
    }

    private fun closeAllPeers() {
        for (p in peers.values.toList()) closePeer(p)
        peers.clear()
    }

    // ------------------------------------------------------------------ signaling queue & SDP

    private fun enqueue(peer: Peer, task: suspend () -> Unit) {
        if (peer.closed) return
        peer.queue.addLast(task)
        if (!peer.processing) processQueue(peer)
    }

    private fun processQueue(peer: Peer) {
        if (peer.closed) {
            peer.queue.clear()
            peer.processing = false
            return
        }
        val next = peer.queue.removeFirstOrNull()
        if (next == null) {
            peer.processing = false
            return
        }
        peer.processing = true
        scope.launch {
            try {
                next()
            } catch (e: Throwable) {
                Log.w(TAG, "signaling task failed for ${peer.id}: ${e.message}")
            }
            if (peer.closed) {
                peer.queue.clear()
                peer.processing = false
            } else {
                processQueue(peer)
            }
        }
    }

    private fun sendSignal(target: String, payload: JSONObject) {
        host.voiceSendWs(
            JSONObject()
                .put("type", "voice.signal")
                .put("target", target)
                .put("payload", payload)
        )
    }

    private fun doOffer(peer: Peer) {
        if (!peer.initiator || peer.closed) return
        enqueue(peer) {
            if (peer.closed || peer.makingOffer) return@enqueue
            if (peer.signalingState != PeerConnection.SignalingState.STABLE &&
                peer.signalingState != PeerConnection.SignalingState.HAVE_LOCAL_OFFER
            ) return@enqueue
            if (peer.signalingState == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) return@enqueue
            peer.makingOffer = true
            try {
                val offer = createOffer(peer.pc)
                setLocalDescription(peer.pc, offer)
                val local = peer.pc.localDescription ?: offer
                sendSignal(
                    peer.id,
                    JSONObject().put("kind", "offer").put(
                        "sdp",
                        JSONObject().put("type", "offer").put("sdp", local.description)
                    )
                )
            } finally {
                peer.makingOffer = false
            }
        }
    }

    private suspend fun processSignal(peer: Peer, payload: JSONObject) {
        if (peer.closed) return
        val pc = peer.pc
        when (payload.optString("kind")) {
            "offer" -> {
                val sdpObj = payload.optJSONObject("sdp") ?: return
                val remote = SessionDescription(SessionDescription.Type.OFFER, sdpObj.optString("sdp"))
                setRemoteDescription(pc, remote)
                if (!peer.sendersReady) bindSendersFromRemoteOffer(peer)
                flushCandidates(peer)
                val answer = createAnswer(pc)
                setLocalDescription(pc, answer)
                val local = pc.localDescription ?: answer
                sendSignal(
                    peer.id,
                    JSONObject().put("kind", "answer").put(
                        "sdp",
                        JSONObject().put("type", "answer").put("sdp", local.description)
                    )
                )
            }

            "answer" -> {
                val sdpObj = payload.optJSONObject("sdp") ?: return
                setRemoteDescription(pc, SessionDescription(SessionDescription.Type.ANSWER, sdpObj.optString("sdp")))
                flushCandidates(peer)
            }

            "candidate" -> {
                val c = payload.optJSONObject("candidate") ?: return
                val sdpMid: String? = if (!c.isNull("sdpMid")) c.optString("sdpMid") else null
                val cand = IceCandidate(
                    sdpMid,
                    c.optInt("sdpMLineIndex", 0),
                    c.optString("candidate")
                )
                if (pc.remoteDescription != null) {
                    try {
                        pc.addIceCandidate(cand)
                    } catch (e: Throwable) {
                        Log.w(TAG, "addIceCandidate failed for ${peer.id}: ${e.message}")
                    }
                } else {
                    peer.pendingCandidates.add(cand)
                }
            }

            "restart" -> {
                if (peer.initiator && !peer.closed) {
                    peer.iceRestarts += 1
                    try { pc.restartIce() } catch (_: Throwable) {}
                    peer.signalingState = PeerConnection.SignalingState.STABLE
                    doOffer(peer)
                }
            }

            "renegotiate" -> {
                // Media-quality profile changes are not negotiated from this client.
            }
        }
    }

    private suspend fun bindSendersFromRemoteOffer(peer: Peer) {
        val trans = peer.pc.transceivers
        if (trans.isEmpty()) return
        peer.micSender = trans.getOrNull(0)?.sender
        peer.screenAudioSender = trans.getOrNull(1)?.sender
        peer.videoSender = trans.getOrNull(2)?.sender
        val mic = localTrack
        try {
            for (i in 0 until minOf(3, trans.size)) {
                if (trans[i].direction == RtpTransceiver.RtpTransceiverDirection.RECV_ONLY) {
                    trans[i].direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                }
            }
            if (mic != null) trans[0].sender?.setTrack(mic, false)
            trans.getOrNull(1)?.sender?.setTrack(null, false)
            trans.getOrNull(2)?.sender?.setTrack(null, false)
        } catch (e: Throwable) {
            Log.w(TAG, "could not bind senders for ${peer.id}: ${e.message}")
        }
        peer.sendersReady = true
        applyAudioBitrate(peer)
    }

    private suspend fun flushCandidates(peer: Peer) {
        val list = peer.pendingCandidates.toList()
        peer.pendingCandidates.clear()
        for (c in list) {
            try {
                peer.pc.addIceCandidate(c)
            } catch (e: Throwable) {
                Log.w(TAG, "queued addIceCandidate failed for ${peer.id}: ${e.message}")
            }
        }
    }

    private fun handleRemoteTrack(peer: Peer, transceiver: RtpTransceiver) {
        val trans = peer.pc.transceivers
        var index = trans.indexOfFirst { it.mid != null && it.mid == transceiver.mid }
        if (index < 0) index = trans.indexOfFirst { it.receiver === transceiver.receiver }
        val track = transceiver.receiver?.track() ?: return
        if (track is AudioTrack) {
            if (index < 0) index = if (peer.remoteMicTrack == null) 0 else 1
            if (index == 0) {
                peer.remoteMicTrack = track
            } else {
                if (index == 1) peer.remoteScreenAudioTrack = track
            }
            if (!peer.remoteAudioTracks.contains(track)) peer.remoteAudioTracks.add(track)
            try { track.setEnabled(!deafened) } catch (_: Throwable) {}
        } else if (track is VideoTrack) {
            peer.remoteVideoTrack = track
            val sink = videoSinks[peer.id]
            if (sink != null) {
                try { track.addSink(sink) } catch (_: Throwable) {}
            }
        }
    }

    private fun handleConnectionState(peer: Peer, state: PeerConnection.PeerConnectionState) {
        peer.connectionState = state
        val link = linkState(state)
        val cur = _ui.value
        if (cur.peerStates[peer.id] != link) {
            publish(cur.copy(peerStates = cur.peerStates + (peer.id to link)))
        }
        when (state) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
                peer.restartJob?.cancel(); peer.restartJob = null
                peer.iceRestarts = 0
                if (_ui.value.peerErrors.containsKey(peer.id)) {
                    publish(_ui.value.copy(peerErrors = _ui.value.peerErrors - peer.id))
                }
                applyAudioBitrate(peer)
            }

            PeerConnection.PeerConnectionState.FAILED -> attemptRestart(peer)

            PeerConnection.PeerConnectionState.DISCONNECTED -> {
                if (peer.restartJob == null) {
                    peer.restartJob = scope.launch {
                        delay(3500)
                        peer.restartJob = null
                        if (!peer.closed && (peer.connectionState == PeerConnection.PeerConnectionState.DISCONNECTED ||
                                peer.connectionState == PeerConnection.PeerConnectionState.FAILED)
                        ) attemptRestart(peer)
                    }
                }
            }

            else -> {}
        }
        refreshSpeaking()
    }

    private fun attemptRestart(peer: Peer) {
        if (peer.closed) return
        if (peer.iceRestarts >= 2) {
            publish(_ui.value.copy(peerErrors = _ui.value.peerErrors + (peer.id to "ice_failed")))
            return
        }
        peer.iceRestarts += 1
        if (peer.initiator) {
            try { peer.pc.restartIce() } catch (_: Throwable) {}
            // Allow a fresh offer even if a previous local description lingered.
            peer.signalingState = PeerConnection.SignalingState.STABLE
            peer.makingOffer = false
            doOffer(peer)
        } else {
            sendSignal(peer.id, JSONObject().put("kind", "restart"))
        }
    }

    private fun linkState(state: PeerConnection.PeerConnectionState): String = when (state) {
        PeerConnection.PeerConnectionState.NEW -> "new"
        PeerConnection.PeerConnectionState.CONNECTING -> "connecting"
        PeerConnection.PeerConnectionState.CONNECTED -> "connected"
        PeerConnection.PeerConnectionState.DISCONNECTED -> "disconnected"
        PeerConnection.PeerConnectionState.FAILED -> "failed"
        PeerConnection.PeerConnectionState.CLOSED -> "closed"
    }

    // ------------------------------------------------------------------ SDP coroutine bridges

    private fun once(): Pair<AtomicBoolean, (() -> Boolean)> {
        val flag = AtomicBoolean(false)
        return flag to { flag.compareAndSet(false, true) }
    }

    private suspend fun createOffer(pc: PeerConnection): SessionDescription = suspendCoroutine { cont ->
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) { cont.resume(sdp) }
            override fun onCreateFailure(error: String) { cont.resumeWith(Result.failure(IllegalStateException("createOffer: $error"))) }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private suspend fun createAnswer(pc: PeerConnection): SessionDescription = suspendCoroutine { cont ->
        pc.createAnswer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) { cont.resume(sdp) }
            override fun onCreateFailure(error: String) { cont.resumeWith(Result.failure(IllegalStateException("createAnswer: $error"))) }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    private suspend fun setLocalDescription(pc: PeerConnection, sdp: SessionDescription) = suspendCoroutine { cont ->
        val (_, claim) = once()
        pc.setLocalDescription(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
            override fun onSetSuccess() { if (claim()) cont.resume(Unit) }
            override fun onSetFailure(error: String) {
                if (claim()) cont.resumeWith(Result.failure(IllegalStateException("setLocalDescription: $error")))
            }
        }, sdp)
    }

    private suspend fun setRemoteDescription(pc: PeerConnection, sdp: SessionDescription) = suspendCoroutine { cont ->
        val (_, claim) = once()
        pc.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
            override fun onSetSuccess() { if (claim()) cont.resume(Unit) }
            override fun onSetFailure(error: String) {
                if (claim()) cont.resumeWith(Result.failure(IllegalStateException("setRemoteDescription: $error")))
            }
        }, sdp)
    }

    // ------------------------------------------------------------------ audio controls & stats

    private fun applyMicEnabled() {
        val enabled = !(mutedPref || deafened)
        try { localTrack?.setEnabled(enabled) } catch (_: Throwable) {}
    }

    private fun applyRemoteAudioEnabled() {
        for (peer in peers.values) {
            for (t in peer.remoteAudioTracks) {
                try { t.setEnabled(!deafened) } catch (_: Throwable) {}
            }
        }
    }

    private fun sendVoiceState() {
        host.voiceSendWs(
            JSONObject()
                .put("type", "voice.state")
                .put("muted", mutedPref || deafened)
                .put("deafened", deafened)
        )
    }

    private fun applyAudioBitrate(peer: Peer) {
        val profile = host.voiceProfile()
        val senders = listOfNotNull(peer.micSender, peer.screenAudioSender)
        for (sender in senders) {
            try {
                val params = sender.parameters ?: continue
                val enc = params.encodings.firstOrNull() ?: continue
                enc.maxBitrateBps = profile.maxBitrate
                enc.bitratePriority = if (profile.id == "high") 1.0 else 0.5
                try { params.degradationPreference = org.webrtc.RtpParameters.DegradationPreference.BALANCED } catch (_: Throwable) {}
                sender.setParameters(params)
            } catch (e: Throwable) {
                Log.w(TAG, "could not apply audio bitrate: ${e.message}")
            }
        }
    }

    private fun startTalkingLoop() {
        talkingJob?.cancel()
        talkingJob = scope.launch {
            while (isActive) {
                delay(650)
                pollStats()
            }
        }
    }

    private fun stopTalkingLoop() {
        talkingJob?.cancel(); talkingJob = null
    }

    private fun pollStats() {
        val active = peers.values.filter { !it.closed && it.connectionState == PeerConnection.PeerConnectionState.CONNECTED }
        if (active.isEmpty()) {
            latestLocalLevel = 0.0
            latestRemoteLevels.clear()
            refreshSpeaking()
            return
        }
        for (peer in active) {
            try {
                peer.pc.getStats { report ->
                    if (report == null || peer.closed) return@getStats
                    var local = 0.0
                    var remote = 0.0
                    for (s in report.statsMap.values) {
                        val kind = s.members["kind"] as? String
                        val level = (s.members["audioLevel"] as? Number)?.toDouble() ?: continue
                        if (s.type == "media-source" && kind == "audio") {
                            if (level > local) local = level
                        } else if (s.type == "inbound-rtp" && kind == "audio") {
                            if (level > remote) remote = level
                        }
                    }
                    scope.launch {
                        if (peer.closed) return@launch
                        latestRemoteLevels[peer.id] = remote
                        if (local > latestLocalLevel || local == 0.0) {
                            latestLocalLevel = local
                        }
                        refreshSpeaking()
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun refreshSpeaking() {
        val myId = host.voiceMyId()
        val set = HashSet<String>()
        if (!(mutedPref || deafened) && latestLocalLevel > SPEAKING_THRESHOLD && myId != null && confirmedChannelId != null) {
            set.add(myId)
        }
        if (!deafened) {
            for ((pid, lvl) in latestRemoteLevels) {
                if (lvl > SPEAKING_THRESHOLD && peers.containsKey(pid)) set.add(pid)
            }
        }
        if (set != lastSpeaking) {
            lastSpeaking = set
            publish(_ui.value.copy(speaking = set))
        }
    }

    private fun publish(state: VoiceUiState) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            _ui.value = state
        } else {
            Handler(Looper.getMainLooper()).post { _ui.value = state }
        }
    }
}
