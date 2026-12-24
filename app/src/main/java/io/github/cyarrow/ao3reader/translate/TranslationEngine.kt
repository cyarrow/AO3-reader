package io.github.cyarrow.ao3reader.translate

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * A translation backend. Engines receive English paragraphs and return Chinese (either script; the
 * pipeline converts to Traditional afterwards). New engines (e.g. an on-device LLM) plug in here.
 */
interface TranslationEngine {
    val id: String

    /** How glossary terms are protected for this engine. */
    val placeholderStyle: PlaceholderStyle get() = PlaceholderStyle.Letters

    /** Whether the engine can translate right now (language pack present, key set...). */
    suspend fun isReady(): Boolean

    suspend fun translate(paragraphs: List<String>): List<String>
}

/** [translator] is created on first use, so ML Kit only starts when something is actually translated. */
class MlKitEngine(private val translator: () -> MlKitTranslator) : TranslationEngine {
    override val id = "mlkit"
    override suspend fun isReady() = runCatching { translator().isModelDownloaded() }.getOrDefault(false)
    override suspend fun translate(paragraphs: List<String>): List<String> =
        paragraphs.map { if (it.isBlank()) it else translator().translate(it) }
}

/** Translation failures with a specific, user-facing reason (not shown as a generic network error). */
sealed class TranslationError(message: String) : Exception(message) {
    class NoKey : TranslationError("No DeepL key")
    /** Every host refused the key: it is wrong, incomplete, or not activated yet. */
    class KeyRejected(val hosts: List<String>) : TranslationError("DeepL rejected the key on ${hosts.joinToString()}")
    class QuotaExceeded : TranslationError("DeepL quota used up")
    class RateLimited : TranslationError("DeepL rate limited")
    class Http(val code: Int, val detail: String) : TranslationError("DeepL HTTP $code $detail")
}

/** DeepL REST API. Free keys end with ":fx" and use the api-free host. */
class DeepLEngine(private val client: OkHttpClient, private val apiKey: () -> String?) : TranslationEngine {
    override val id = "deepl"
    override val placeholderStyle = PlaceholderStyle.Xml
    override suspend fun isReady() = !apiKey().isNullOrBlank()

    /** The host that last worked for this key; plans differ (":fx" keys use api-free). */
    @Volatile private var workingHost: String? = null

    override suspend fun translate(paragraphs: List<String>): List<String> = withContext(Dispatchers.IO) {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw TranslationError.NoKey()
        val out = ArrayList<String>(paragraphs.size)
        // DeepL accepts up to 50 texts per request.
        for (batch in paragraphs.chunked(50)) out += onWorkingHost(key) { host -> request(host, key, batch) }
        out
    }

    private class WrongEndpoint : IOException()

    private fun hostsFor(key: String): List<String> {
        val preferred = if (key.endsWith(":fx")) FREE_HOST else PRO_HOST
        return listOfNotNull(workingHost, preferred, if (preferred == FREE_HOST) PRO_HOST else FREE_HOST).distinct()
    }

    /** Runs [call] on the remembered host, else tries each host; a 403 means "try the other one". */
    private fun <T> onWorkingHost(key: String, call: (String) -> T): T {
        val hosts = hostsFor(key)
        for (host in hosts) {
            try {
                return call(host).also { workingHost = host }
            } catch (_: WrongEndpoint) {
            }
        }
        throw TranslationError.KeyRejected(hosts.map { it.removePrefix("https://") })
    }

    /** Characters used and allowed this billing period; also a quick way to check the key works. */
    suspend fun usage(): Pair<Long, Long> = withContext(Dispatchers.IO) {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw TranslationError.NoKey()
        onWorkingHost(key) { host ->
            val request = Request.Builder().url("$host/v2/usage").header("Authorization", "DeepL-Auth-Key $key").get().build()
            client.newCall(request).execute().use { resp ->
                check(resp)
                val json = Json.parseToJsonElement(resp.body.string()) as JsonObject
                (json["character_count"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L) to
                    (json["character_limit"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L)
            }
        }
    }

    private fun check(resp: Response) {
        when (resp.code) {
            403 -> throw WrongEndpoint()
            456 -> throw TranslationError.QuotaExceeded()
            429 -> throw TranslationError.RateLimited()
        }
        if (!resp.isSuccessful) {
            val detail = runCatching { resp.peekBody(300).string() }.getOrDefault("")
            throw TranslationError.Http(resp.code, detail)
        }
    }

    /** One request; a 403 may mean "this key belongs to the other host", so the caller tries the next host. */
    private fun request(host: String, key: String, batch: List<String>): List<String> {
        val body = FormBody.Builder().apply {
            batch.forEach { add("text", it) }
            add("source_lang", "EN")
            add("target_lang", "ZH-HANS")
            add("preserve_formatting", "1")
            // Glossary placeholders are XML tags; DeepL keeps them intact and places them naturally.
            add("tag_handling", "xml")
            add("ignore_tags", "x")
        }.build()
        val request = Request.Builder().url("$host/v2/translate")
            .header("Authorization", "DeepL-Auth-Key $key")
            .post(body).build()
        client.newCall(request).execute().use { resp ->
            check(resp)
            val json = Json.parseToJsonElement(resp.body.string()) as JsonObject
            val translations = json["translations"] as JsonArray
            return translations.map { (it as JsonObject)["text"]!!.jsonPrimitive.content }
        }
    }

    companion object {
        const val FREE_HOST = "https://api-free.deepl.com"
        const val PRO_HOST = "https://api.deepl.com"
    }
}
