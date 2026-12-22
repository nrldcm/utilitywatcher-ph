package ph.utilitywatcher.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ph.utilitywatcher.core.ApiErrorBody
import ph.utilitywatcher.core.ApiJson
import ph.utilitywatcher.core.Contribution
import ph.utilitywatcher.core.Items
import ph.utilitywatcher.core.Kind
import ph.utilitywatcher.core.Leaderboard
import ph.utilitywatcher.core.Me
import ph.utilitywatcher.core.NewContribution
import ph.utilitywatcher.core.Session
import ph.utilitywatcher.core.Submitted
import ph.utilitywatcher.core.Utility
import ph.utilitywatcher.core.VerifiedRate
import ph.utilitywatcher.core.VoteResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** [message] is written for people. [code] is the server's stable error code, or "offline". */
class ApiException(val code: String, override val message: String) : Exception(message)

class Api(context: Context, private val baseUrl: String, private val session: SessionStore) {
    private val cache = File(context.filesDir, "utilities.json")
    private val prefs = context.getSharedPreferences("cache", Context.MODE_PRIVATE)

    // --- Account ---
    suspend fun startSignIn(email: String) { send("POST", "/v1/auth/start", buildJsonObject { put("email", email) }) }

    suspend fun verify(email: String, code: String, name: String?): Session {
        val s = decode<Session>(send("POST", "/v1/auth/verify", buildJsonObject { put("email", email); put("code", code); name?.let { put("displayName", it) } }))
        withContext(Dispatchers.IO) { session.save(s.token) }
        return s
    }

    suspend fun signOut() { runCatching { send("POST", "/v1/auth/sign-out", JsonObject(emptyMap())) }; session.clear() }
    suspend fun deleteAccount() { send("DELETE", "/v1/me"); session.clear() }
    suspend fun me(): Me? = withContext(Dispatchers.IO) { session.load() }?.let { decode<Me>(send("GET", "/v1/me")) }
    suspend fun myContributions(): List<Contribution> = decode<Items<Contribution>>(send("GET", "/v1/me/contributions?limit=50")).items

    // --- Public data ---
    /** Last good copy, so the app opens with rates even without signal. */
    suspend fun cachedUtilities(): List<Utility>? = withContext(Dispatchers.IO) { runCatching { decode<Items<Utility>>(cache.readText()).items }.getOrNull() }

    /** Null = nothing changed since the cached copy. */
    suspend fun utilities(): List<Utility>? = withContext(Dispatchers.IO) {
        val etag = prefs.getString("etag", null)?.takeIf { cache.exists() }
        val res = request("GET", "/v1/utilities", null, etag)
        if (res.status == 304) return@withContext null
        val items = decode<Items<Utility>>(res.body).items // parse first: never cache something broken
        val tmp = File(cache.path + ".tmp").apply { writeText(res.body) }
        if (tmp.renameTo(cache)) prefs.edit().putString("etag", res.etag).apply()
        items
    }

    suspend fun history(id: String): List<VerifiedRate> = decode<Items<VerifiedRate>>(send("GET", "/v1/utilities/$id/history")).items
    suspend fun leaderboard(allTime: Boolean): Leaderboard = decode(send("GET", "/v1/leaderboard?span=" + if (allTime) "all" else "month"))

    // --- Contribute ---
    suspend fun submit(c: NewContribution): Submitted = decode(send("POST", "/v1/contributions", ApiJson.encodeToJsonElement(NewContribution.serializer(), c) as JsonObject))
    suspend fun reviewQueue(): Items<Contribution> = decode(send("GET", "/v1/contributions/review?limit=20"))
    suspend fun vote(id: Long, agrees: Boolean): VoteResult = decode(send("POST", "/v1/contributions/$id/votes", buildJsonObject { put("agrees", agrees) }))
    suspend fun decide(id: Long, verify: Boolean): VoteResult = decode(send("POST", "/v1/contributions/$id/decision", buildJsonObject { put("verdict", if (verify) "verified" else "rejected") }))
    suspend fun suggestUtility(kind: Kind, name: String, area: String) {
        send("POST", "/v1/utility-suggestions", buildJsonObject { put("kind", if (kind == Kind.WATER) "water" else "electric"); put("name", name); put("area", area) })
    }

    // --- Transport ---
    private class Response(val status: Int, val body: String, val etag: String?)

    private suspend fun send(method: String, path: String, body: JsonObject? = null): String = withContext(Dispatchers.IO) { request(method, path, body, null).body }

    private fun request(method: String, path: String, body: JsonObject?, etag: String?): Response {
        val res = try {
            val c = URL(baseUrl + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.instanceFollowRedirects = false // never carry the token to another address
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.useCaches = false
                c.setRequestProperty("Accept", "application/json")
                session.load()?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                etag?.let { c.setRequestProperty("If-None-Match", it) }
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val status = c.responseCode
                val stream = if (status < 400) c.inputStream else c.errorStream
                Response(status, stream?.use(::readCapped).orEmpty(), c.getHeaderField("ETag"))
            } finally {
                c.disconnect()
            }
        } catch (e: IOException) {
            throw ApiException("offline", "Can't reach UtilityWatcher. Check your connection and try again.")
        }
        if (res.status in 200..299 || res.status == 304) return res
        val err = runCatching { ApiJson.decodeFromString<ApiErrorBody>(res.body).error }.getOrNull()
        throw ApiException(err?.code ?: "http_${res.status}", err?.message ?: "Something went wrong. Try again.")
    }

    private inline fun <reified T> decode(text: String): T = try {
        ApiJson.decodeFromString<T>(text)
    } catch (e: IllegalArgumentException) {
        throw ApiException("bad_response", "The server sent something this version can't read. Try updating the app.")
    }

    private fun readCapped(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toString("UTF-8")
            out.write(buf, 0, n)
            if (out.size() > 2 * 1024 * 1024) throw IOException("response too large")
        }
    }
}
