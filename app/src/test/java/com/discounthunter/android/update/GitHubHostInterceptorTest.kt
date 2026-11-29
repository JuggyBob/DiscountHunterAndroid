package com.discounthunter.android.update

import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The download guard has to run on the *network* chain.
 *
 * OkHttp resolves a 302 before the network interceptors run, so a guard installed as an application
 * interceptor validates only the first URL and a redirect to an arbitrary host is fetched unchecked.
 * These tests drive the guard with the request a redirect would produce and assert that `proceed` is
 * never reached for a host outside GitHub.
 */
class GitHubHostInterceptorTest {

    private class FakeChain(request: Request) : Interceptor.Chain {
        var proceedCount = 0
        private val request = request

        override fun request(): Request = request

        override fun proceed(request: Request): Response {
            proceedCount++
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .build()
        }

        // The guard never asks for these; they are present only to satisfy the interface.
        override fun connection(): Connection = throw UnsupportedOperationException()
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    @Test
    fun `a cross-host redirect target is rejected before the request proceeds`() {
        val chain = FakeChain(Request.Builder().url("https://evil.example/app.apk").build())

        assertThrows(IOException::class.java) { GitHubHostInterceptor.intercept(chain) }

        assertEquals("the guard must abort before fetching the redirect target", 0, chain.proceedCount)
    }

    @Test
    fun `a host that merely looks like GitHub is rejected too`() {
        val chain = FakeChain(
            Request.Builder().url("https://github.com.evil.example/app.apk").build(),
        )
        assertThrows(IOException::class.java) { GitHubHostInterceptor.intercept(chain) }
        assertEquals(0, chain.proceedCount)
    }

    @Test
    fun `a GitHub asset host proceeds`() {
        val chain = FakeChain(
            Request.Builder().url("https://objects.githubusercontent.com/asset.apk").build(),
        )
        val response = GitHubHostInterceptor.intercept(chain)
        assertEquals(1, chain.proceedCount)
        assertTrue(response.isSuccessful)
    }
}
