package com.discounthunter.android.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.discounthunter.android.R

/**
 * The fifteen bundled typefaces.
 *
 * Each id is written to [com.discounthunter.android.data.settings.AppSettings.fontId] verbatim, so
 * adding or renaming an entry here is a persisted-data change. Every entry ships two static TTFs —
 * Regular and Bold — which cover the two weights the app's typography actually uses.
 */
enum class AppFont(
    val id: String,
    val labelRes: Int,
    val family: FontFamily,
) {
    INTER("inter", R.string.font_inter, bundledFont(R.font.inter_regular, R.font.inter_bold)),
    MANROPE("manrope", R.string.font_manrope, bundledFont(R.font.manrope_regular, R.font.manrope_bold)),
    OUTFIT("outfit", R.string.font_outfit, bundledFont(R.font.outfit_regular, R.font.outfit_bold)),
    PLUS_JAKARTA_SANS(
        "plus_jakarta_sans",
        R.string.font_plus_jakarta_sans,
        bundledFont(R.font.plus_jakarta_sans_regular, R.font.plus_jakarta_sans_bold),
    ),
    DM_SANS("dm_sans", R.string.font_dm_sans, bundledFont(R.font.dm_sans_regular, R.font.dm_sans_bold)),
    POPPINS("poppins", R.string.font_poppins, bundledFont(R.font.poppins_regular, R.font.poppins_bold)),
    MONTSERRAT(
        "montserrat",
        R.string.font_montserrat,
        bundledFont(R.font.montserrat_regular, R.font.montserrat_bold),
    ),
    NUNITO_SANS(
        "nunito_sans",
        R.string.font_nunito_sans,
        bundledFont(R.font.nunito_sans_regular, R.font.nunito_sans_bold),
    ),
    WORK_SANS("work_sans", R.string.font_work_sans, bundledFont(R.font.work_sans_regular, R.font.work_sans_bold)),
    LATO("lato", R.string.font_lato, bundledFont(R.font.lato_regular, R.font.lato_bold)),
    ROBOTO("roboto", R.string.font_roboto, bundledFont(R.font.roboto_regular, R.font.roboto_bold)),
    ROBOTO_SLAB(
        "roboto_slab",
        R.string.font_roboto_slab,
        bundledFont(R.font.roboto_slab_regular, R.font.roboto_slab_bold),
    ),
    MERRIWEATHER(
        "merriweather",
        R.string.font_merriweather,
        bundledFont(R.font.merriweather_regular, R.font.merriweather_bold),
    ),
    /** Monospace face used for inline code in release notes, as well as being selectable. */
    JETBRAINS_MONO(
        "jetbrains_mono",
        R.string.font_jetbrains_mono,
        bundledFont(R.font.jetbrains_mono_regular, R.font.jetbrains_mono_bold),
    ),
    IBM_PLEX_MONO(
        "ibm_plex_mono",
        R.string.font_ibm_plex_mono,
        bundledFont(R.font.ibm_plex_mono_regular, R.font.ibm_plex_mono_bold),
    ),
    ;

    companion object {
        /** Unknown or unset ids fall back to Inter, the app's default face. */
        fun fromId(id: String?): AppFont = entries.firstOrNull { it.id == id } ?: INTER
    }
}

private fun bundledFont(regular: Int, bold: Int): FontFamily = FontFamily(
    Font(regular, FontWeight.Normal),
    Font(bold, FontWeight.Bold),
)
