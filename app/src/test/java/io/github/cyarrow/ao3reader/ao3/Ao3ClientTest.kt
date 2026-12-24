package io.github.cyarrow.ao3reader.ao3

import io.github.cyarrow.ao3reader.ui.common.PagedWorks
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ao3ClientTest {
    /** Fakes AO3; "/slow" hangs until its call is cancelled. */
    private val client = Ao3Client(OkHttpClient.Builder().addInterceptor { chain ->
        val path = chain.request().url.encodedPath
        while (path == "/slow" && !chain.call().isCanceled()) Thread.sleep(5)
        if (chain.call().isCanceled()) throw java.io.IOException("Canceled")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(if (path == "/busy") 429 else 200).message("").header("Retry-After", "30").body("ok".toResponseBody()).build()
    }.build())

    @Test fun leavingASlowPageFreesTheQueue() = runBlocking {
        val slow = launch(kotlinx.coroutines.Dispatchers.Default) { client.fetch("${Ao3Client.BASE}/slow") }
        delay(200)
        withTimeout(3_000) {
            slow.cancelAndJoin()
            assertEquals("ok", client.fetch("${Ao3Client.BASE}/next").html)
        }
    }

    @Test fun rateLimitIsReported() = runBlocking {
        val e = runCatching { client.fetch("${Ao3Client.BASE}/busy") }.exceptionOrNull()
        assertTrue(e is Ao3Exception.RateLimited && e.retryAfterSeconds == 30L)
    }

    @Test fun workRepeatedOnTheNextPageIsKeptOnce() {
        fun w(id: Long) = WorkSummary(id, "t$id", emptyList())
        val list = PagedWorks().plus(listOf(w(1), w(2)), 1, true).plus(listOf(w(2), w(3)), 2, false)
        assertEquals(listOf(1L, 2L, 3L), list.works.map { it.id })
        assertEquals(2, list.page)
    }
}
