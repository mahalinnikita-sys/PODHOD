package ru.podhod.app.feature.navigation

import androidx.annotation.StringRes
import ru.podhod.app.R

enum class PodhodTab(
    val route: String,
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int,
    val glyph: String,
    @StringRes val placeholderRes: Int,
) {
    Today("today", R.string.tab_today, R.string.today_title, "⌂", R.string.today_placeholder),
    Progress("progress", R.string.tab_progress, R.string.progress_title, "↗", R.string.progress_placeholder),
    Program("program", R.string.tab_program, R.string.program_title, "≡", R.string.program_placeholder),
    Settings("settings", R.string.tab_settings, R.string.settings_title, "⚙", R.string.settings_placeholder),
}
