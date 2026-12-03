package io.github.cyarrow.ao3reader.translate

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * A translation backend. Engines receive English paragraphs and return Chinese (either script; the
 * pipeline converts to Traditional afterwards). New engines (e.g. an on-device LLM) plug in here.
 */
interface TranslationEngine {
    val id: String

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

/** DeepL REST API. Free keys end with ":fx" and use the api-free host. */
class DeepLEngine(private val client: OkHttpClient, private val apiKey: () -> String?) : TranslationEngine {
    override val id = "deepl"
    override suspend fun isReady() = !apiKey().isNullOrBlank()

    override suspend fun translate(paragraphs: List<String>): List<String> = withContext(Dispatchers.IO) {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw IOException("DeepL key not set")
        val host = if (key.endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        val out = ArrayList<String>(paragraphs.size)
        // DeepL accepts up to 50 texts per request.
        for (batch in paragraphs.chunked(50)) {
            val body = FormBody.Builder().apply {
                batch.forEach { add("text", it) }
                add("source_lang", "EN")
                add("target_lang", "ZH-HANS")
                add("preserve_formatting", "1")
            }.build()
            val request = Request.Builder().url("$host/v2/translate")
                .header("Authorization", "DeepL-Auth-Key $key")
                .post(body).build()
            client.newCall(request).execute().use { resp ->
                when (resp.code) {
                    403 -> throw IOException("DeepL rejected the key (403)")
                    456 -> throw IOException("DeepL monthly quota used up (456)")
                    429 -> throw IOException("DeepL is rate limiting, try again shortly (429)")
                }
                if (!resp.isSuccessful) throw IOException("DeepL HTTP ${resp.code}")
                val json = Json.parseToJsonElement(resp.body.string()) as JsonObject
                val translations = json["translations"] as JsonArray
                translations.forEach { out += (it as JsonObject)["text"]!!.jsonPrimitive.content }
            }
        }
        out
    }
}
