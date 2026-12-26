package com.siow.mobile.data

import android.os.Build
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiClient(val baseUrl: String, var token: String? = null) {

    companion object {
        private val JSON: MediaType = "application/json; charset=utf-8".toMediaType()
        const val USER_AGENT = "Siow-Android/1.0.0"

        val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                // Never follow redirects silently: an HTTPS endpoint must not be
                // able to bounce authenticated requests to plaintext HTTP.
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(true)
                .connectionPool(ConnectionPool(6, 2, TimeUnit.MINUTES))
                .build()
        }

        val uploadHttp: OkHttpClient by lazy {
            http.newBuilder()
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        val downloadHttp: OkHttpClient by lazy {
            http.newBuilder()
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        private fun parseRetryAfter(value: String?): Int? {
            val raw = value?.trim().orEmpty()
            if (raw.isEmpty()) return null
            raw.toLongOrNull()?.let { return if (it > 0) it.toInt() else null }
            return try {
                val date = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
                    .parse(raw)?.time ?: return null
                val secs = ((date - System.currentTimeMillis()) + 999) / 1000
                if (secs > 0) secs.toInt() else 1
            } catch (_: Throwable) {
                null
            }
        }
    }

    /** Network calls are blocking; callers run them on Dispatchers.IO. */

    private fun execute(
        method: String,
        path: String,
        body: JSONObject? = null,
        query: Map<String, String?> = emptyMap(),
        rawBody: RequestBody? = null,
        client: OkHttpClient = http,
    ): String {
        val base = (baseUrl + path).toHttpUrlOrNull() ?: throw NetworkException("invalid url")
        val ub = base.newBuilder()
        for ((k, v) in query) if (v != null) ub.addQueryParameter(k, v)
        val rb: RequestBody? = rawBody ?: body?.toString()?.toRequestBody(JSON)
        val builder = Request.Builder()
            .url(ub.build())
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .header("Cache-Control", "no-store")
        token?.let { builder.header("Authorization", "Bearer $it") }
        when {
            rb != null -> builder.method(method, rb)
            method == "POST" || method == "PUT" || method == "PATCH" -> builder.method(method, "".toRequestBody(null))
            else -> builder.method(method, null)
        }
        val request = builder.build()
        val response: Response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw NetworkException(e.message ?: "network error")
        }
        response.use { res ->
            val text = try {
                res.body?.string() ?: ""
            } catch (e: IOException) {
                throw NetworkException(e.message ?: "network error")
            }
            if (!res.isSuccessful) {
                var message = if (res.code == 413) "file is too large" else "request failed with status ${res.code}"
                var retry = parseRetryAfter(res.header("Retry-After"))
                try {
                    val obj = JSONObject(text)
                    if (obj.has("error") && !obj.isNull("error")) {
                        val e = obj.optString("error", "").trim()
                        if (e.isNotEmpty()) message = e
                    }
                    if (obj.has("retry_after_secs") && !obj.isNull("retry_after_secs")) {
                        val s = obj.optLong("retry_after_secs", 0)
                        if (s > 0) retry = s.toInt()
                    } else if (obj.has("retry_at") && !obj.isNull("retry_at")) {
                        val at = obj.optLong("retry_at", 0)
                        val secs = ((at - System.currentTimeMillis() / 1000) + 1).toInt()
                        if (secs > 0) retry = secs
                    }
                } catch (_: Throwable) {
                }
                throw ApiException(res.code, message, retry)
            }
            return text
        }
    }

    private fun obj(method: String, path: String, body: JSONObject? = null, query: Map<String, String?> = emptyMap()): JSONObject =
        JSONObject(execute(method, path, body, query))

    private fun arr(method: String, path: String, body: JSONObject? = null, query: Map<String, String?> = emptyMap()): JSONArray =
        JSONArray(execute(method, path, body, query))

    // ------------------------------------------------------------------ auth & server

    fun health(): HealthInfo {
        val o = obj("GET", "/api/health")
        return HealthInfo(
            ok = o.optBool("ok", true),
            name = o.optStr("name", "Siow"),
            version = o.optStr("version"),
            secure = o.optBool("secure"),
            users = o.optLong("users").toInt(),
            maxUsers = o.optLong("max_users").toInt(),
        )
    }

    private fun clientInfo(): JSONObject = JSONObject()
        .put("clientName", "Siow Android")
        .put("clientVersion", "1.0.0")
        .put("platform", "Android ${Build.VERSION.RELEASE}")

    fun login(username: String, password: String): LoginResponse {
        val o = obj(
            "POST", "/api/auth/login",
            JSONObject().put("username", username).put("password", password).put("client", clientInfo())
        )
        return LoginResponse(o.optStr("token"), parseUser(o.getJSONObject("user")), parseServerInfo(o.objOrNull("server")))
    }

    fun register(inviteCode: String, username: String, displayName: String, password: String): LoginResponse {
        val o = obj(
            "POST", "/api/auth/register",
            JSONObject()
                .put("invite_code", inviteCode)
                .put("username", username)
                .put("display_name", displayName)
                .put("password", password)
                .put("client", clientInfo())
        )
        return LoginResponse(o.optStr("token"), parseUser(o.getJSONObject("user")), parseServerInfo(o.objOrNull("server")))
    }

    fun logout() {
        try {
            execute("POST", "/api/auth/logout")
        } catch (_: Throwable) {
        }
    }

    fun me(): User {
        val o = obj("GET", "/api/me")
        // The server returns { user, server, permissions }; tolerate a bare user too.
        return parseUser(o.objOrNull("user") ?: o)
    }

    fun users(): List<User> = arr("GET", "/api/users").objs().map { parseUser(it) }

    // ------------------------------------------------------------------ channels & messages

    fun channels(): List<Channel> = arr("GET", "/api/channels").objs().map { parseChannel(it) }

    fun createChannel(name: String, kind: String, topic: String?): Channel =
        parseChannel(obj("POST", "/api/channels", JSONObject().put("name", name).put("kind", kind).put("topic", topic ?: JSONObject.NULL)))

    fun updateChannel(id: String, patch: JSONObject): Channel = parseChannel(obj("PATCH", "/api/channels/${enc(id)}", patch))

    fun deleteChannel(id: String) {
        execute("DELETE", "/api/channels/${enc(id)}")
    }

    fun messages(channelId: String, beforeId: Long? = null, afterId: Long? = null, aroundId: Long? = null, limit: Int = 50): List<Message> {
        val q = HashMap<String, String?>()
        if (beforeId != null) q["before_id"] = beforeId.toString()
        if (afterId != null) q["after_id"] = afterId.toString()
        if (aroundId != null) q["around_id"] = aroundId.toString()
        q["limit"] = limit.toString()
        return arr("GET", "/api/channels/${enc(channelId)}/messages", query = q).objs().mapNotNull { parseMessage(it) }
    }

    fun editMessage(id: Long, content: String): Message =
        parseMessage(obj("PATCH", "/api/messages/$id", JSONObject().put("content", content))) ?: throw ApiException(500, "invalid response")

    fun deleteMessage(id: Long) {
        execute("DELETE", "/api/messages/$id")
    }

    fun toggleReaction(id: Long, emoji: String): List<Reaction> =
        parseReactions(obj("POST", "/api/messages/$id/reactions", JSONObject().put("emoji", emoji)).arrOrNull("reactions"))

    fun removeReaction(id: Long, emoji: String): List<Reaction> =
        parseReactions(obj("DELETE", "/api/messages/$id/reactions/${enc(emoji)}").arrOrNull("reactions"))

    fun setPin(id: Long, pinned: Boolean): Message =
        parseMessage(obj("POST", "/api/messages/$id/pin", JSONObject().put("pinned", pinned))) ?: throw ApiException(500, "invalid response")

    fun pinnedMessages(channelId: String): List<Message> =
        arr("GET", "/api/channels/${enc(channelId)}/pins").objs().mapNotNull { parseMessage(it) }

    fun markRead(channelId: String, messageId: Long?): UnreadInfo {
        val body = JSONObject().put("message_id", messageId ?: JSONObject.NULL)
        return parseUnread(obj("POST", "/api/channels/${enc(channelId)}/read", body))
    }

    fun search(q: String, channelId: String? = null, sender: String? = null, limit: Int = 30): List<SearchHit> {
        val query = HashMap<String, String?>()
        query["q"] = q
        if (!channelId.isNullOrEmpty()) query["channel_id"] = channelId
        if (!sender.isNullOrEmpty()) query["sender"] = sender
        query["limit"] = limit.toString()
        return arr("GET", "/api/search", query = query).objs().mapNotNull { parseSearchHit(it) }
    }

    fun searchChannel(channelId: String, q: String, limit: Int = 30): List<SearchHit> {
        val query = HashMap<String, String?>()
        query["q"] = q
        query["channel_id"] = channelId
        query["limit"] = limit.toString()
        return arr("GET", "/api/search", query = query).objs().mapNotNull { parseSearchHit(it) }
    }

    // ------------------------------------------------------------------ uploads & files

    private class ProgressBody(
        private val file: File,
        private val contentType: MediaType,
        private val onProgress: ((Long, Long) -> Unit)?,
    ) : RequestBody() {
        override fun contentType(): MediaType = contentType
        override fun contentLength(): Long = file.length()
        override fun writeTo(sink: BufferedSink) {
            val total = file.length()
            var written = 0L
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    sink.write(buf, 0, n)
                    written += n
                    onProgress?.invoke(written, total)
                }
            }
        }
    }

    fun upload(file: File, filename: String, mime: String, onProgress: ((Long, Long) -> Unit)? = null): Attachment {
        val mt = mime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, ProgressBody(file, mt, onProgress))
            .build()
        val text = execute("POST", "/api/uploads", rawBody = body, client = uploadHttp)
        return parseAttachment(JSONObject(text))
    }

    fun uploadProfileImage(kind: String, file: File, filename: String, mime: String): Pair<OwnProfile, ProfileLimits> {
        val mt = mime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, ProgressBody(file, mt, null))
            .build()
        val text = execute("POST", "/api/profile/$kind", rawBody = body, client = uploadHttp)
        return parseProfileResponse(JSONObject(text))
    }

    fun deleteProfileImage(kind: String): Pair<OwnProfile, ProfileLimits> =
        parseProfileResponse(obj("DELETE", "/api/profile/$kind"))

    fun gifSearch(q: String): GifSearchResponse =
        parseGifResponse(obj("GET", "/api/gifs/search", query = mapOf("q" to q)))

    fun gifIngest(id: String): Attachment =
        parseAttachment(obj("POST", "/api/gifs/ingest", JSONObject().put("id", id)))

    /** Authenticated URL for an attachment path, with the session token as query parameter. */
    fun fileUrl(path: String): String {
        if (path.isBlank()) return ""
        val sep = if (path.contains("?")) "&" else "?"
        val abs = if (path.startsWith("http://") || path.startsWith("https://")) path else baseUrl + path
        return "$abs${sep}token=${enc(token ?: "")}"
    }

    // ------------------------------------------------------------------ profile

    fun profile(): Pair<OwnProfile, ProfileLimits> = parseProfileResponse(obj("GET", "/api/profile"))

    fun updateProfile(patch: JSONObject): Pair<OwnProfile, ProfileLimits> =
        parseProfileResponse(obj("PATCH", "/api/profile", patch))

    fun publicProfile(userId: String): PublicProfile {
        val o = obj("GET", "/api/users/${enc(userId)}/profile")
        return parsePublicProfile(o.objOrNull("profile") ?: o)
    }

    // ------------------------------------------------------------------ friends, blocks & DMs

    fun friends(): FriendsSnapshot = parseFriendsSnapshot(obj("GET", "/api/friends"))

    fun lookupUser(username: String): UserLookup =
        parseUserLookup(obj("GET", "/api/users/lookup", query = mapOf("username" to username)))
            ?: throw ApiException(404, "user not found")

    fun sendFriendRequest(username: String): FriendsSnapshot =
        parseFriendsSnapshot(obj("POST", "/api/friends/requests", JSONObject().put("username", username)))

    fun acceptFriendRequest(id: Long): FriendsSnapshot =
        parseFriendsSnapshot(obj("POST", "/api/friends/requests/$id/accept"))

    fun declineFriendRequest(id: Long): FriendsSnapshot =
        parseFriendsSnapshot(obj("POST", "/api/friends/requests/$id/decline"))

    fun cancelFriendRequest(id: Long): FriendsSnapshot =
        parseFriendsSnapshot(obj("DELETE", "/api/friends/requests/$id"))

    fun removeFriend(userId: String): FriendsSnapshot =
        parseFriendsSnapshot(obj("DELETE", "/api/friends/${enc(userId)}"))

    fun blockUser(userId: String): FriendsSnapshot =
        parseFriendsSnapshot(obj("POST", "/api/blocks", JSONObject().put("user_id", userId)))

    fun unblockUser(userId: String): FriendsSnapshot =
        parseFriendsSnapshot(obj("DELETE", "/api/blocks/${enc(userId)}"))

    fun dms(): List<DmConversation> = arr("GET", "/api/dms").objs().mapNotNull { parseDmConversation(it) }

    fun openDm(userId: String): DmConversation =
        parseDmConversation(obj("POST", "/api/dms", JSONObject().put("user_id", userId)))
            ?: throw ApiException(500, "invalid response")

    fun dmMessages(conversationId: String, beforeId: Long? = null, limit: Int = 50): List<DmMessage> {
        val q = HashMap<String, String?>()
        if (beforeId != null) q["before_id"] = beforeId.toString()
        q["limit"] = limit.toString()
        return arr("GET", "/api/dms/${enc(conversationId)}/messages", query = q).objs().mapNotNull { parseDmMessage(it) }
    }

    fun markDmRead(conversationId: String, messageId: Long?): DmConversation =
        parseDmConversation(obj("POST", "/api/dms/${enc(conversationId)}/read", JSONObject().put("message_id", messageId ?: JSONObject.NULL)))
            ?: throw ApiException(500, "invalid response")

    /**
     * Opens a streaming GET for a file/image URL. The caller must close the response.
     * Redirects are never followed (the client is configured with followRedirects=false).
     */
    fun openFileStream(path: String, withTokenQuery: Boolean): Response {
        val url = if (withTokenQuery) fileUrl(path) else if (path.startsWith("http")) path else baseUrl + path
        val builder = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        if (!withTokenQuery) token?.let { builder.header("Authorization", "Bearer $it") }
        return try {
            downloadHttp.newCall(builder.build()).execute()
        } catch (e: IOException) {
            throw NetworkException(e.message ?: "network error")
        }
    }

    fun newCall(request: Request): Call = http.newCall(request)
}
