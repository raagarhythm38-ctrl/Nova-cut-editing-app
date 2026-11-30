package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import com.example.novacut.settings.AppThemeMode

private fun buildNovaCutScheme(mode: AppThemeMode) = darkColorScheme(
    primary = ElectricViolet,
    onPrimary = TextPrimary,
    primaryContainer = ElectricVioletSoft,
    onPrimaryContainer = TextPrimary,
    secondary = ElectricBlue,
    onSecondary = ObsidianBlack,
    secondaryContainer = ElectricBlueSoft,
    onSecondaryContainer = ElectricBlue,
    tertiary = NeonCyan,
    onTertiary = ObsidianBlack,
    background = when (mode) {
        AppThemeMode.OBSIDIAN_DARK -> ObsidianBlack
        AppThemeMode.AMOLED_BLACK -> AmoledPureBlack
        AppThemeMode.MIDNIGHT_SLATE -> MidnightSlateBg
    },
    onBackground = TextPrimary,
    surface = when (mode) {
        AppThemeMode.OBSIDIAN_DARK -> CharcoalPanel
        AppThemeMode.AMOLED_BLACK -> ObsidianBlack
        AppThemeMode.MIDNIGHT_SLATE -> CharcoalCard
    },
    onSurface = TextPrimary,
    surfaceVariant = CharcoalElevated,
    onSurfaceVariant = TextSecondary,
    outline = GlassBorder,
    outlineVariant = CharcoalElevated,
    error = StatusError,
    onError = TextPrimary
)

@Composable
fun NovaCutTheme(
    themeMode: AppThemeMode = AppThemeMode.OBSIDIAN_DARK,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = buildNovaCutScheme(themeMode),
        typography = Typography,
        content = content
    )
}
