package app.vikey.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * The keyboard colors, ported from the mini_qwerty_keyboard palettes. Four looks share one shape:
 * light, dark, OLED black (pixels stay off) and e-ink (white page, black outlines, no accent).
 * Only the fill/text values come from mini_qwerty; the accent stays Vikey's brand indigo
 * (design/BRAND.md) so the wordmark and the keyboard agree. E-ink has no accent because an
 * orange or indigo turns into a flat grey on a grayscale panel.
 */
class Palette private constructor(
    val bg: Int,          // the page behind the keys (also the IME root + nav-bar tint)
    val key: Int,         // character / space-bar fill
    val modifierKey: Int, // shift, backspace, return, layer, language, emoji, clipboard
    val pressed: Int,     // a held key, and the cursor-mode key floor
    val border: Int,      // key outline; transparent except on e-ink
    val fg: Int,          // primary label ink
    val secondary: Int,   // hint / secondary ink
    val brand: Int,       // the one accent color (language key, caret, highlights)
    val popup: Int,       // alternates / skin-tone popup fill
    val shadow: Int,      // the 1 dp drop shadow under each key; transparent on e-ink
    val isDark: Boolean,
) {
    companion object {
        val light = Palette(
            bg = 0xFFD5D9DE.toInt(),
            key = 0xFFEEEEEE.toInt(),
            modifierKey = 0xFFDDE0E4.toInt(),
            pressed = 0xFFCFD3D7.toInt(),
            border = Color.TRANSPARENT,
            fg = 0xFF2A2A2A.toInt(),
            secondary = 0xFF8A8A8A.toInt(),
            brand = 0xFF4F46E5.toInt(),
            popup = Color.WHITE,
            shadow = 0x38000000,
            isDark = false,
        )

        val dark = Palette(
            bg = 0xFF292E32.toInt(),
            key = 0xFF484C4F.toInt(),
            modifierKey = 0xFF373C40.toInt(),
            pressed = 0xFF5A5F64.toInt(),
            border = Color.TRANSPARENT,
            fg = Color.WHITE,
            secondary = 0xFF8F8F8F.toInt(),
            brand = 0xFF8C87FF.toInt(),
            popup = 0xFF5A5F64.toInt(),
            shadow = 0x38000000,
            isDark = true,
        )

        val oled = Palette(
            bg = Color.BLACK,
            key = 0xFF1B1B1D.toInt(),
            modifierKey = 0xFF111113.toInt(),
            pressed = 0xFF2A2A2C.toInt(),
            border = Color.TRANSPARENT,
            fg = Color.WHITE,
            secondary = 0xFF6E6E73.toInt(),
            brand = 0xFF8C87FF.toInt(),
            popup = 0xFF2A2A2C.toInt(),
            shadow = 0x38000000,
            isDark = true,
        )

        val eink = Palette(
            bg = Color.WHITE,
            key = Color.WHITE,
            modifierKey = 0xFFEDEDED.toInt(),
            pressed = 0xFFC4C4C4.toInt(),
            border = Color.BLACK,
            fg = Color.BLACK,
            secondary = 0xFF4D4D4D.toInt(),
            brand = Color.BLACK,
            popup = Color.WHITE,
            shadow = Color.TRANSPARENT,
            isDark = false,
        )

        /** The palette for the saved theme mode; system follows the phone's night mode. */
        fun resolve(context: Context): Palette {
            val mode = Settings.prefs(context).getInt(Settings.THEME, Settings.THEME_SYSTEM)
            return when (mode) {
                Settings.THEME_LIGHT -> light
                Settings.THEME_DARK -> dark
                Settings.THEME_BLACK -> oled
                Settings.THEME_EINK -> eink
                else -> if (night(context)) dark else light
            }
        }

        private fun night(context: Context) =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}
