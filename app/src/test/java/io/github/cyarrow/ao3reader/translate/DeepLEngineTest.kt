package io.github.cyarrow.ao3reader.translate

import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fakes DeepL's servers with an interceptor; no network. */
class DeepLEngineTest {
    private val requests = mutableListOf<okhttp3.Request>()

    private fun client(acceptingHost: String) = OkHttpClient.Builder().addInterceptor { chain ->
        val req = chain.request()
        requests += req
        val ok = req.url.host == acceptingHost
        val texts = (req.body as FormBody).let { b -> (0 until b.size).filter { b.name(it) == "text" }.map { b.value(it) } }
        // Pretend to translate: keep the XML placeholders, swap a phrase.
        val json = """{"translations":[${texts.joinToString(",") { "{\"text\":\"" + it.replace("smiled at", "对着").replace("\"", "\\\"") + "微笑。\"}" }}]}"""
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
            .code(if (ok) 200 else 403).message(if (ok) "OK" else "Forbidden")
            .body((if (ok) json else "{}").toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test fun fallsBackToTheOtherHostAndRemembersIt() = runBlocking {
        // A key without ":fx" that actually belongs to the free host (e.g. a newer free plan).
        val engine = DeepLEngine(client("api-free.deepl.com")) { "abc-123" }
        val out = engine.translate(listOf("A <x i=\"1\"/> smiled at <x i=\"2\"/>"))
        assertEquals(listOf("A <x i=\"1\"/> 对着 <x i=\"2\"/>微笑。"), out)
        assertEquals(listOf("api.deepl.com", "api-free.deepl.com"), requests.map { it.url.host })

        requests.clear()
        engine.translate(listOf("again"))
        assertEquals(listOf("api-free.deepl.com"), requests.map { it.url.host })
    }

    @Test fun sendsTagHandlingAndAuthHeader() = runBlocking {
        DeepLEngine(client("api-free.deepl.com")) { "k:fx" }.translate(listOf("hi"))
        val req = requests.single()
        assertEquals("DeepL-Auth-Key k:fx", req.header("Authorization"))
        val body = req.body as FormBody
        val fields = (0 until body.size).associate { body.name(it) to body.value(it) }
        assertEquals("xml", fields["tag_handling"])
        assertEquals("x", fields["ignore_tags"])
    }

    @Test fun rejectedOnEveryHostIsAKeyError() {
        val engine = DeepLEngine(client("nowhere.example")) { "bad-key" }
        val e = runCatching { runBlocking { engine.translate(listOf("hi")) } }.exceptionOrNull()
        assertTrue(e is TranslationError.KeyRejected)
        assertEquals(listOf("api.deepl.com", "api-free.deepl.com"), (e as TranslationError.KeyRejected).hosts)
    }

    @Test fun readsUsage() = runBlocking {
        val usageClient = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val ok = req.url.host == "api-free.deepl.com" && req.url.encodedPath == "/v2/usage"
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(if (ok) 200 else 403).message("x")
                .body((if (ok) "{\"character_count\":1234,\"character_limit\":1000000}" else "{}").toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        assertEquals(1234L to 1_000_000L, DeepLEngine(usageClient) { "k" }.usage())
    }

    @Test fun xmlPlaceholdersProtectAndRestore() {
        val entries = GlossaryEngine.parse("Heeseung = 李羲承\nJake = 沈載倫")
        val escaped = GlossaryEngine.escapeXml("Heeseung & Jake <3")
        val p = GlossaryEngine.protect(escaped, entries, PlaceholderStyle.Xml)
        assertEquals("<x i=\"1\"/> &amp; <x i=\"2\"/> &lt;3", p.text)
        val restored = p.restore("<x i=\"1\"/>和<x i=\"2\"/> &lt;3").text
        assertEquals("李羲承和沈載倫 <3", GlossaryEngine.unescapeXml(restored))
        assertTrue(p.restore("<x i=\"1\"></x>和<x i=\"2\"/>").allSurvived)
    }
}
