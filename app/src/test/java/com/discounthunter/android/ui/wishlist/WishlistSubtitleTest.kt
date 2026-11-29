package com.discounthunter.android.ui.wishlist

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The wishlist row's text is derived from the view model's English `addedLabel` and from the row's
 * sale state. These are pure functions, so the resource/localisation behaviour can be pinned without
 * inflating a single Composable — and, crucially, without depending on the English literals the
 * view model happens to emit today.
 */
class WishlistSubtitleTest {

    // Deliberately different from the English text the view model produces, so a test fails if the
    // production code ever falls back to a hard-coded label instead of the passed-in resource.
    private val today = "Ajouté aujourd'hui"
    private val yesterday = "Ajouté hier"
    private val daysFmt = "Ajouté il y a %1\$d jours"
    private val monthsFmt = "Ajouté il y a %1\$d mois"

    private fun localise(added: String) = localiseAddedLabel(
        addedLabel = added,
        addedToday = today,
        addedYesterday = yesterday,
        daysFmt = daysFmt,
        monthsFmt = monthsFmt,
    )

    @Test
    fun `today and yesterday use the supplied resources`() {
        assertEquals(today, localise("Added today"))
        assertEquals(yesterday, localise("Added yesterday"))
    }

    @Test
    fun `day and month counts are formatted into the supplied resources`() {
        assertEquals("Ajouté il y a 3 jours", localise("Added 3 days ago"))
        assertEquals("Ajouté il y a 2 mois", localise("Added 2 months ago"))
        assertEquals("Ajouté il y a 1 mois", localise("Added 1 month ago"))
    }

    @Test
    fun `an unrecognised fallback date is passed through unchanged`() {
        assertEquals("Ajouté le 12 mars", localise("Ajouté le 12 mars"))
    }

    @Test
    fun `an empty added label stays empty`() {
        assertEquals("", localise(""))
    }

    @Test
    fun `the sale tag reflects the sale state`() {
        assertEquals("ON SALE", saleTagLabel(true))
        assertEquals(NOT_ON_SALE_LABEL, saleTagLabel(false))
    }
}
