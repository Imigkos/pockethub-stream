package com.pockethub.launcher.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.pockethub.launcher.R

/**
 * The faces behind the type voices, bundled so every handheld renders the same letters. All are
 * licensed under the SIL Open Font License 1.1 (see docs/THEMES.md).
 */
internal object ConsoleFonts {
    val barlow = FontFamily(Font(R.font.barlow_regular, FontWeight.Normal), Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold), Font(R.font.barlow_bold, FontWeight.Bold))
    val barlowCondensed = FontFamily(Font(R.font.barlow_condensed_medium, FontWeight.Medium),
        Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold), Font(R.font.barlow_condensed_bold, FontWeight.Bold))
    val nunito = FontFamily(Font(R.font.nunito_regular, FontWeight.Normal), Font(R.font.nunito_semibold, FontWeight.SemiBold),
        Font(R.font.nunito_bold, FontWeight.Bold), Font(R.font.nunito_extrabold, FontWeight.ExtraBold))
    val vt323 = FontFamily(Font(R.font.vt323_regular, FontWeight.Normal))
    val cinzel = FontFamily(Font(R.font.cinzel_medium, FontWeight.Medium), Font(R.font.cinzel_bold, FontWeight.Bold))
    val pixelify = FontFamily(Font(R.font.pixelify_regular, FontWeight.Normal), Font(R.font.pixelify_semibold, FontWeight.SemiBold))
    val fredoka = FontFamily(Font(R.font.fredoka_medium, FontWeight.Medium), Font(R.font.fredoka_semibold, FontWeight.SemiBold),
        Font(R.font.fredoka_bold, FontWeight.Bold))
    val rajdhani = FontFamily(Font(R.font.rajdhani_semibold, FontWeight.SemiBold), Font(R.font.rajdhani_bold, FontWeight.Bold))
    val uncial = FontFamily(Font(R.font.uncial_antiqua_regular, FontWeight.Normal))
    val ebGaramond = FontFamily(Font(R.font.ebgaramond_medium, FontWeight.Medium), Font(R.font.ebgaramond_semibold, FontWeight.SemiBold))
    val cormorantSc = FontFamily(Font(R.font.cormorant_sc_semibold, FontWeight.SemiBold), Font(R.font.cormorant_sc_bold, FontWeight.Bold))
    val cormorant = FontFamily(Font(R.font.cormorant_garamond_semibold, FontWeight.SemiBold), Font(R.font.cormorant_garamond_bold, FontWeight.Bold))
}
