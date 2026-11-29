package com.discounthunter.android.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/** Registration test: the persisted font ids must always resolve to a bundled face. */
class AppFontTest {

    @Test
    fun `all fifteen bundled fonts are registered`() {
        assertEquals(15, AppFont.entries.size)
        // The default in AppSettings.fontId must name a real enum entry.
        assertEquals(AppFont.INTER, AppFont.fromId("inter"))
    }

    @Test
    fun `every font id round trips through fromId`() {
        val ids = AppFont.entries.map { it.id }
        assertEquals(15, ids.toSet().size)
        AppFont.entries.forEach { font ->
            assertEquals(font, AppFont.fromId(font.id))
        }
    }

    @Test
    fun `jetbrains mono resolves from its persisted id`() {
        assertEquals(AppFont.JETBRAINS_MONO, AppFont.fromId("jetbrains_mono"))
    }

    @Test
    fun `unknown or missing ids fall back to inter`() {
        assertEquals(AppFont.INTER, AppFont.fromId(null))
        assertEquals(AppFont.INTER, AppFont.fromId(""))
        assertEquals(AppFont.INTER, AppFont.fromId("comic_sans"))
    }
}
