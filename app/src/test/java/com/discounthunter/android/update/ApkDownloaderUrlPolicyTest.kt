package com.discounthunter.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Download addresses are data from the release feed, so they are validated like untrusted input. */
class ApkDownloaderUrlPolicyTest {

    @Test
    fun `github release urls and github asset hosts are allowed`() {
        assertTrue(
            DownloadUrlPolicy.isAllowed(
                "https://github.com/JuggyBob/DiscountHunterAndroid/releases/download/v1.1.2/discount-hunter-1.1.2.apk",
            ),
        )
        assertTrue(DownloadUrlPolicy.isAllowed("https://objects.githubusercontent.com/asset.apk"))
        assertTrue(DownloadUrlPolicy.isAllowed("https://github-releases.githubusercontent.com/asset.apk"))
    }

    @Test
    fun `plain http is never allowed`() {
        assertFalse(DownloadUrlPolicy.isAllowed("http://github.com/owner/repo/releases/download/a.apk"))
    }

    @Test
    fun `a lookalike host is rejected`() {
        assertFalse(DownloadUrlPolicy.isAllowed("https://github.com.evil.example/app.apk"))
        assertFalse(DownloadUrlPolicy.isAllowed("https://evil.example/github.com/app.apk"))
        assertFalse(DownloadUrlPolicy.isAllowed("https://objects.githubusercontent.com.evil.example/a.apk"))
    }

    @Test
    fun `malformed and empty addresses are rejected`() {
        assertFalse(DownloadUrlPolicy.isAllowed(""))
        assertFalse(DownloadUrlPolicy.isAllowed("not a url"))
    }

    @Test
    fun `byte cap follows the declared size but never exceeds the hard ceiling`() {
        assertEquals(10L + 1024L * 1024L, DownloadUrlPolicy.byteLimit(10L))
        assertEquals(256L * 1024L * 1024L, DownloadUrlPolicy.byteLimit(0))
        assertEquals(256L * 1024L * 1024L, DownloadUrlPolicy.byteLimit(1024L * 1024L * 1024L))
    }
}
