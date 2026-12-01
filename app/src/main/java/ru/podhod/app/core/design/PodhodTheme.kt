package ru.podhod.app.core.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class PodhodThemeOption(val storageKey: String) {
    QUIET_FOREST("quiet_forest"),
    GRAPHITE("graphite"),
    WARM_LIGHT("warm_light"),
    CAPPUCCINO("cappuccino"),
    LAVENDER_MIST("lavender_mist"),
    BLUE_DUSK("blue_dusk"),
    LOCKER("locker");

    val isLight: Boolean
        get() = this in setOf(WARM_LIGHT, CAPPUCCINO, LAVENDER_MIST)

    companion object {
        fun fromStorageKey(value: String?): PodhodThemeOption =
            entries.firstOrNull { it.storageKey == value } ?: LOCKER
    }
}

data class PodhodPalette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceLow: Color,
    val surfaceHigh: Color,
    val text: Color,
    val secondaryText: Color,
    val accent: Color,
    val onAccent: Color,
    val divider: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
)

fun PodhodThemeOption.palette(): PodhodPalette = when (this) {
    PodhodThemeOption.QUIET_FOREST -> PodhodPalette(
        background = Color(0xFF171C19),
        surface = Color(0xFF222A25),
        surfaceVariant = Color(0xFF2B352F),
        surfaceLow = Color(0xFF1D241F),
        surfaceHigh = Color(0xFF354039),
        text = Color(0xFFE7ECE7),
        secondaryText = Color(0xFFB3BFB6),
        accent = Color(0xFFB1C5AD),
        onAccent = Color(0xFF1B241C),
        divider = Color(0xFF68756A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
    PodhodThemeOption.GRAPHITE -> PodhodPalette(
        background = Color(0xFF18191D),
        surface = Color(0xFF23252B),
        surfaceVariant = Color(0xFF30323A),
        surfaceLow = Color(0xFF1E2025),
        surfaceHigh = Color(0xFF393B44),
        text = Color(0xFFE9E9EE),
        secondaryText = Color(0xFFB9BBC6),
        accent = Color(0xFFB6BAC9),
        onAccent = Color(0xFF202128),
        divider = Color(0xFF70727C),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
    PodhodThemeOption.WARM_LIGHT -> PodhodPalette(
        background = Color(0xFFF2F4F0),
        surface = Color(0xFFFCFDF9),
        surfaceVariant = Color(0xFFE7ECE6),
        surfaceLow = Color(0xFFEEF1EC),
        surfaceHigh = Color(0xFFDDE4DC),
        text = Color(0xFF202923),
        secondaryText = Color(0xFF4F5E53),
        accent = Color(0xFF637C6B),
        onAccent = Color(0xFFFFFFFF),
        divider = Color(0xFF778579),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
    PodhodThemeOption.CAPPUCCINO -> PodhodPalette(
        background = Color(0xFFF4EDE5),
        surface = Color(0xFFFFFAF5),
        surfaceVariant = Color(0xFFECE2D8),
        surfaceLow = Color(0xFFEEE6DE),
        surfaceHigh = Color(0xFFE5D8CA),
        text = Color(0xFF2D251F),
        secondaryText = Color(0xFF625850),
        accent = Color(0xFF73533B),
        onAccent = Color(0xFFFFFFFF),
        divider = Color(0xFF8A7764),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
    PodhodThemeOption.LAVENDER_MIST -> PodhodPalette(
        background = Color(0xFFF3F0F7),
        surface = Color(0xFFFEFBFF),
        surfaceVariant = Color(0xFFEAE5F0),
        surfaceLow = Color(0xFFEEEAF3),
        surfaceHigh = Color(0xFFE3DDEA),
        text = Color(0xFF2E2737),
        secondaryText = Color(0xFF625B6B),
        accent = Color(0xFF67557F),
        onAccent = Color(0xFFFFFFFF),
        divider = Color(0xFF81758F),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )
    PodhodThemeOption.BLUE_DUSK -> PodhodPalette(
        background = Color(0xFF19202B),
        surface = Color(0xFF25313F),
        surfaceVariant = Color(0xFF2F3D4D),
        surfaceLow = Color(0xFF202A37),
        surfaceHigh = Color(0xFF39495B),
        text = Color(0xFFEFF3F7),
        secondaryText = Color(0xFFBAC6D4),
        accent = Color(0xFFAAC9E2),
        onAccent = Color(0xFF182536),
        divider = Color(0xFF7289A3),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
    PodhodThemeOption.LOCKER -> PodhodPalette(
        background = Color(0xFF111513),
        surface = Color(0xFF1D2520),
        surfaceVariant = Color(0xFF252F29),
        surfaceLow = Color(0xFF171C18),
        surfaceHigh = Color(0xFF303A33),
        text = Color(0xFFF4F3EA),
        secondaryText = Color(0xFFB4BEB5),
        accent = Color(0xFFC6EE52),
        onAccent = Color(0xFF17200D),
        divider = Color(0xFF78857A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
    )
}

@Composable
fun PodhodTheme(
    theme: PodhodThemeOption = PodhodThemeOption.LOCKER,
    content: @Composable () -> Unit,
) {
    val palette = theme.palette()
    val scheme = when (theme) {
        in setOf(PodhodThemeOption.WARM_LIGHT, PodhodThemeOption.CAPPUCCINO, PodhodThemeOption.LAVENDER_MIST) -> lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = if (theme == PodhodThemeOption.LOCKER) palette.accent else palette.surfaceHigh,
            onPrimaryContainer = if (theme == PodhodThemeOption.LOCKER) palette.onAccent else palette.text,
            inversePrimary = palette.accent,
            primaryFixed = palette.accent,
            primaryFixedDim = palette.accent,
            onPrimaryFixed = palette.onAccent,
            onPrimaryFixedVariant = palette.background,
            secondary = palette.secondaryText,
            onSecondary = palette.background,
            secondaryContainer = palette.surfaceVariant,
            onSecondaryContainer = palette.text,
            secondaryFixed = palette.secondaryText,
            secondaryFixedDim = palette.secondaryText,
            onSecondaryFixed = palette.background,
            onSecondaryFixedVariant = palette.background,
            tertiary = palette.accent,
            onTertiary = palette.onAccent,
            tertiaryContainer = palette.surfaceHigh,
            onTertiaryContainer = palette.text,
            tertiaryFixed = palette.accent,
            tertiaryFixedDim = palette.accent,
            onTertiaryFixed = palette.onAccent,
            onTertiaryFixedVariant = palette.background,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.secondaryText,
            inverseSurface = palette.text,
            inverseOnSurface = palette.surface,
            surfaceTint = palette.accent,
            surfaceDim = palette.surfaceLow,
            surfaceBright = palette.surfaceHigh,
            surfaceContainerLowest = palette.surface,
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceVariant,
            surfaceContainerHighest = palette.surfaceHigh,
            outline = palette.divider,
            outlineVariant = palette.divider,
            scrim = Color(0x99000000),
            error = palette.error,
            onError = palette.onError,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
        )
        else -> darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = if (theme == PodhodThemeOption.LOCKER) palette.accent else palette.surfaceHigh,
            onPrimaryContainer = if (theme == PodhodThemeOption.LOCKER) palette.onAccent else palette.text,
            inversePrimary = palette.accent,
            primaryFixed = palette.accent,
            primaryFixedDim = palette.accent,
            onPrimaryFixed = palette.onAccent,
            onPrimaryFixedVariant = palette.background,
            secondary = palette.secondaryText,
            onSecondary = palette.background,
            secondaryContainer = palette.surfaceHigh,
            onSecondaryContainer = palette.text,
            secondaryFixed = palette.secondaryText,
            secondaryFixedDim = palette.secondaryText,
            onSecondaryFixed = palette.background,
            onSecondaryFixedVariant = palette.background,
            tertiary = palette.accent,
            onTertiary = palette.onAccent,
            tertiaryContainer = palette.surfaceHigh,
            onTertiaryContainer = palette.text,
            tertiaryFixed = palette.accent,
            tertiaryFixedDim = palette.accent,
            onTertiaryFixed = palette.onAccent,
            onTertiaryFixedVariant = palette.background,
            background = palette.background,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.secondaryText,
            inverseSurface = palette.text,
            inverseOnSurface = palette.background,
            surfaceTint = palette.accent,
            surfaceDim = palette.background,
            surfaceBright = palette.surfaceHigh,
            surfaceContainerLowest = palette.background,
            surfaceContainerLow = palette.surfaceLow,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceVariant,
            surfaceContainerHighest = palette.surfaceHigh,
            outline = palette.divider,
            outlineVariant = palette.divider,
            scrim = Color(0x99000000),
            error = palette.error,
            onError = palette.onError,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer,
        )
    }
    val defaultTypography = Typography()
    val typography = if (theme == PodhodThemeOption.LOCKER) defaultTypography.copy(
        headlineLarge = defaultTypography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
        headlineMedium = defaultTypography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
        headlineSmall = defaultTypography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleLarge = defaultTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = defaultTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    ) else defaultTypography
    MaterialTheme(
        colorScheme = scheme,
        typography = typography,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}
