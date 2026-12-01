package ru.podhod.app.feature.navigation.components

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import ru.podhod.app.feature.navigation.PodhodTab

@Composable
fun PodhodBottomBar(selectedRoute: String, onTabSelected: (PodhodTab) -> Unit) {
    val navigationLabelSize = if (LocalDensity.current.fontScale >= 1.25f) 10.sp else MaterialTheme.typography.labelSmall.fontSize
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        PodhodTab.entries.forEach { tab ->
            NavigationBarItem(
                modifier = Modifier.testTag("main-tab-${tab.route}"),
                selected = selectedRoute == tab.route,
                onClick = { onTabSelected(tab) },
                icon = { Text(text = tab.glyph) },
                label = {
                    Text(
                        text = stringResource(tab.labelRes),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = navigationLabelSize),
                        maxLines = 1,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}
