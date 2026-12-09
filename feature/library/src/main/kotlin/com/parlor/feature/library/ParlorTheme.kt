package com.parlor.feature.library

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.parlor.core.design.LocalBoardSkin
import com.parlor.core.design.LocalGameColors
import com.parlor.core.design.gameColors
import com.parlor.core.design.roomColors
import com.parlor.core.model.RoomTheme
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextDirection

@OptIn(ExperimentalTextApi::class)
@Composable
fun ParlorTheme(theme: RoomTheme = RoomTheme.LINEN, dark: Boolean = false, content: @Composable () -> Unit) {
    val colors = remember(theme, dark) { roomColors(theme, dark) }
    val game = remember(colors) { gameColors(colors.board) }
    val family = remember {
        FontFamily(listOf(400 to FontWeight.Normal, 500 to FontWeight.Medium, 600 to FontWeight.SemiBold,
            700 to FontWeight.Bold, 800 to FontWeight.ExtraBold, 900 to FontWeight.Black).map { (axis, weight) ->
            Font(R.font.nunito, weight, variationSettings = FontVariation.Settings(FontVariation.weight(axis)))
        })
    }
    val defaults = Typography()
    fun TextStyle.parlor(weight: FontWeight) = copy(fontFamily = family, fontWeight = weight, textDirection = TextDirection.Content)
    // Headings carry weight, like a game's title card; body copy stays easy to read.
    val typography = defaults.copy(
        displayLarge = defaults.displayLarge.parlor(FontWeight.Black),
        displayMedium = defaults.displayMedium.parlor(FontWeight.Black),
        displaySmall = defaults.displaySmall.parlor(FontWeight.ExtraBold),
        headlineLarge = defaults.headlineLarge.parlor(FontWeight.ExtraBold).copy(fontSize = 32.sp, lineHeight = 38.sp),
        headlineMedium = defaults.headlineMedium.parlor(FontWeight.ExtraBold),
        headlineSmall = defaults.headlineSmall.parlor(FontWeight.ExtraBold),
        titleLarge = defaults.titleLarge.parlor(FontWeight.ExtraBold),
        titleMedium = defaults.titleMedium.parlor(FontWeight.Bold).copy(fontSize = 17.sp),
        titleSmall = defaults.titleSmall.parlor(FontWeight.Bold),
        bodyLarge = defaults.bodyLarge.parlor(FontWeight.Medium).copy(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = defaults.bodyMedium.parlor(FontWeight.Medium).copy(fontSize = 16.sp, lineHeight = 23.sp),
        bodySmall = defaults.bodySmall.parlor(FontWeight.Medium).copy(fontSize = 15.sp, lineHeight = 21.sp),
        labelLarge = defaults.labelLarge.parlor(FontWeight.Bold).copy(fontSize = 16.sp, lineHeight = 22.sp),
        labelMedium = defaults.labelMedium.parlor(FontWeight.Bold),
        labelSmall = defaults.labelSmall.parlor(FontWeight.Bold),
    )
    CompositionLocalProvider(LocalBoardSkin provides colors.board, LocalGameColors provides game) {
        MaterialTheme(colorScheme = colors.scheme, typography = typography, content = content)
    }
}
