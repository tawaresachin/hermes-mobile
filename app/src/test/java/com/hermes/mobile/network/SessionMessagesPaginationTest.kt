package com.hermes.mobile.network

import android.content.Context
import android.content.SharedPreferences
import com.hermes.mobile.data.model.ServerConfig
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Regression for the >500-message history truncation bug: the app must use
 * the server's cursor contract (order=latest + before_cursor + pagination)
 * and walk every page instead of asking for an unbounded limit.
 */
class SessionMessagesPaginationTest {
    private var server: FakeHttpServer? = null

    @After
    fun tearDown() {
        server?.close()
    }

    private fun mockContext(): Context {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.getString(any(), any()) } returns null
        val context = mockk<Context>(relaxed = true)
        every { context.getSharedPreferences(any(), any()) } returns prefs
        return context
    }

    private fun passThroughAuth(): AuthInterceptor {
        val auth = mockk<AuthInterceptor>()
        every { auth.intercept(any()) } answers {
            val chain = firstArg<Interceptor.Chain>()
            chain.proceed(chain.request())
        }
        return auth
    }

    private fun newService(baseUrl: String): HermesApiService {
        val api = HermesApiService(mockContext(), passThroughAuth())
        val field = HermesApiService::class.java.getDeclaredField("config")
        field.isAccessible = true
        field.set(api, ServerConfig(baseUrl = baseUrl))
        return api
    }

    @Test
    fun `latest page parses pagination envelope and walks older pages`() = runBlocking {
        val paths = java.util.Collections.synchronizedList(mutableListOf<String>())
        val total = 650
        val srv = FakeHttpServer { path ->
            paths.add(path)
            val uri = java.net.URI("http://x$path")
            val query = uri.query.orEmpty().split("&").associate {
                val i = it.indexOf('=')
                if (i < 0) it to "" else it.substring(0, i) to it.substring(i + 1)
            }
            val cursor = query["before_cursor"]
            val start = if (cursor == null) total - 200 else ((cursor.removePrefix("c")).toInt() - 200)
            val from = maxOf(0, start)
            val to = if (cursor == null) total else cursor.removePrefix("c").toInt()
            val items = (from until to).joinToString(",") {
                """{"role":"user","content":"m$it","timestamp":${1_700_000_000 + it}}"""
            }
            val hasMore = from > 0
            val next = if (hasMore) """"next_cursor":"c$from"""" else """"next_cursor":null"""
            val body = """{"object":"list","data":[$items],"pagination":{"limit":200,"returned":${to - from},"has_more":$hasMore,$next}}"""
            200 to body
        }
        server = srv
        val api = newService("http://127.0.0.1:${srv.port}")

        val all = mutableListOf<String>()
        var page = api.fetchSessionMessagesPage("s1")
        assertNotNull(page)
        assertEquals(200, page!!.messages.size)
        assertTrue(page.hasMore)
        assertNotNull(page.nextCursor)
        var cursor = page.nextCursor
        all += page.messages.map { it.getString("content") }
        while (cursor != null) {
            val older = api.fetchSessionMessagesPage("s1", beforeCursor = cursor)!!
            all += older.messages.map { it.getString("content") }
            assertTrue(older.messages.isNotEmpty())
            cursor = if (older.hasMore) older.nextCursor else null
        }
        assertEquals(total, all.size)
        assertEquals(total, all.toSet().size)
        assertTrue(all.contains("m0"))
        assertTrue(all.contains("m649"))
        assertEquals("m450", all.first())
        assertTrue(paths.first().contains("order=latest"))
        assertTrue(paths.first().contains("limit=200"))
        assertTrue(paths.first().contains("include_compacted=true"))
        assertFalse(paths.first().contains("limit=10000"))
        assertTrue(paths.drop(1).all { it.contains("before_cursor=") })
    }

    @Test
    fun `null next cursor is not treated as a cursor`() = runBlocking {
        val srv = FakeHttpServer {
            200 to """{"data":[{"role":"user","content":"a"}],"pagination":{"has_more":false,"next_cursor":null}}"""
        }
        server = srv
        val api = newService("http://127.0.0.1:${srv.port}")
        val page = api.fetchSessionMessagesPage("s1")
        assertNotNull(page)
        assertNull(page!!.nextCursor)
        assertFalse(page.hasMore)
    }

    private class FakeHttpServer(private val handler: (path: String) -> Pair<Int, String>) {
        private val socket = ServerSocket(0)
        private val running = AtomicBoolean(true)
        val port: Int get() = socket.localPort
        private val thread = Thread {
            while (running.get()) {
                try {
                    socket.accept().use { serve(it) }
                } catch (_: Exception) {
                    if (running.get()) continue else break
                }
            }
        }.apply { isDaemon = true; start() }

        private fun serve(c: Socket) {
            val reader = BufferedReader(InputStreamReader(c.getInputStream()))
            val requestLine = reader.readLine() ?: return
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val path = requestLine.split(" ").getOrNull(1).orEmpty()
            val (code, body) = handler(path)
            val bytes = body.toByteArray()
            c.getOutputStream().write(
                ("HTTP/1.1 $code OK\r\nContent-Type: application/json\r\n" +
                    "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
            )
            c.getOutputStream().write(bytes)
        }

        fun close() {
            running.set(false)
            try { socket.close() } catch (_: Exception) { }
            thread.interrupt()
        }
    }
}
