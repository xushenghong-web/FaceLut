// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FaceLutColors = darkColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    background = Background,
    onBackground = TextPrimary,
    outline = Divider,
    error = ErrorRed,
)

@Composable
fun FaceLutTheme(content: @Composable () -> Unit) {
    // UI-SPEC tokens 是暗色系，固定暗色主题（与设计稿一致）
    MaterialTheme(colorScheme = FaceLutColors, content = content)
}
