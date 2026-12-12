package com.codeeditor.core.designsystem

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.codeeditor.R
import com.codeeditor.editor.TokenType
import com.codeeditor.settings.EditorFont

@Immutable
class EditorColors(
    val isDark: Boolean,
    val background: Color,
    val editorBackground: Color,
    val sidebar: Color,
    val accent: Color,
    val text: Color,
    val secondaryText: Color,
    val divider: Color,
    val error: Color,
    val warning: Color,
    val success: Color,
    val keyword: Color,
    val type: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val preprocessor: Color,
    val function: Color,
    val builtin: Color,
    val decorator: Color
) {
    fun colorFor(t: TokenType): Color = when (t) {
        TokenType.KEYWORD -> keyword
        TokenType.TYPE -> type
        TokenType.STRING -> string
        TokenType.NUMBER -> number
        TokenType.COMMENT -> comment
        TokenType.PREPROCESSOR -> preprocessor
        TokenType.FUNCTION -> function
        TokenType.BUILTIN -> builtin
        TokenType.DECORATOR -> decorator
    }
}

val DarkEditorColors = EditorColors(
    isDark = true,
    background = Color(0xFF15171E),
    editorBackground = Color(0xFF1B1D27),
    sidebar = Color(0xFF20232D),
    accent = Color(0xFF4C8DFF),
    text = Color(0xFFE6E8EF),
    secondaryText = Color(0xFF9299A8),
    divider = Color(0xFF2C303C),
    error = Color(0xFFFF6B6B),
    warning = Color(0xFFE5C07B),
    success = Color(0xFF6BCB77),
    keyword = Color(0xFFC586C0),
    type = Color(0xFF4EC9B0),
    string = Color(0xFFCE9178),
    number = Color(0xFFB5CEA8),
    comment = Color(0xFF6A9955),
    preprocessor = Color(0xFF9CDCFE),
    function = Color(0xFFDCDCAA),
    builtin = Color(0xFF61AFEF),
    decorator = Color(0xFFD7BA7D)
)

val LightEditorColors = EditorColors(
    isDark = false,
    background = Color(0xFFF3F4F8),
    editorBackground = Color(0xFFFFFFFF),
    sidebar = Color(0xFFE9EBF2),
    accent = Color(0xFF2F6FE0),
    text = Color(0xFF1B1D27),
    secondaryText = Color(0xFF5F6678),
    divider = Color(0xFFD5D8E2),
    error = Color(0xFFD13438),
    warning = Color(0xFF9A6700),
    success = Color(0xFF1E8E3E),
    keyword = Color(0xFFAF00DB),
    type = Color(0xFF267F99),
    string = Color(0xFFA31515),
    number = Color(0xFF098658),
    comment = Color(0xFF6A9955),
    preprocessor = Color(0xFF0451A5),
    function = Color(0xFF795E26),
    builtin = Color(0xFF0070C1),
    decorator = Color(0xFF795E26)
)

val LocalEditorColors = staticCompositionLocalOf { DarkEditorColors }

object Ui {
    val colors: EditorColors
        @Composable @ReadOnlyComposable get() = LocalEditorColors.current
}

val JetBrainsMono = FontFamily(Font(R.font.jetbrains_mono_regular))

fun editorFontFamily(font: EditorFont): FontFamily = when (font) {
    EditorFont.JETBRAINS_MONO -> JetBrainsMono
    EditorFont.SYSTEM_MONO -> FontFamily.Monospace
}

@Composable
fun CodeEditorTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkEditorColors else LightEditorColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = Color.White,
            secondaryContainer = c.accent.copy(alpha = 0.22f), onSecondaryContainer = c.text,
            background = c.background, onBackground = c.text,
            surface = c.sidebar, onSurface = c.text,
            surfaceVariant = c.editorBackground, onSurfaceVariant = c.secondaryText,
            outline = c.divider, outlineVariant = c.divider,
            error = c.error
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White,
            secondaryContainer = c.accent.copy(alpha = 0.16f), onSecondaryContainer = c.text,
            background = c.background, onBackground = c.text,
            surface = c.sidebar, onSurface = c.text,
            surfaceVariant = c.editorBackground, onSurfaceVariant = c.secondaryText,
            outline = c.divider, outlineVariant = c.divider,
            error = c.error
        )
    }
    CompositionLocalProvider(
        LocalEditorColors provides c,
        LocalTextSelectionColors provides TextSelectionColors(
            handleColor = c.accent,
            backgroundColor = c.accent.copy(alpha = 0.35f)
        )
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
