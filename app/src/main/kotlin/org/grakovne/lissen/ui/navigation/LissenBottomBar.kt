package org.grakovne.lissen.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import org.grakovne.lissen.R

/**
 * A single destination shown in the bottom navigation bar.
 *
 * @param routePattern the NavHost route pattern used to mark this tab as selected.
 * @param icon the tab icon.
 * @param labelRes the visible (and accessible) label.
 * @param navigate performs the navigation when the tab is tapped.
 */
data class BottomTab(
  val routePattern: String,
  val icon: ImageVector,
  @param:StringRes val labelRes: Int,
  val navigate: (AppNavigationService) -> Unit,
)

/**
 * The AudioBooth-style bottom navigation: Home, Library, Collections, Downloads, Search.
 * Library and Downloads render real screens; Home, Collections and Search show a temporary
 * placeholder until their real screens are built.
 */
val bottomTabs: List<BottomTab> =
  listOf(
    BottomTab(
      routePattern = ROUTE_HOME,
      icon = Icons.Filled.Home,
      labelRes = R.string.bottom_tab_home,
      navigate = { it.showHome() },
    ),
    BottomTab(
      routePattern = ROUTE_LIBRARY_PATTERN,
      icon = Icons.AutoMirrored.Filled.MenuBook,
      labelRes = R.string.library_screen_library_title,
      navigate = { it.showLibraryTab() },
    ),
    BottomTab(
      routePattern = ROUTE_COLLECTIONS,
      icon = Icons.Filled.Collections,
      labelRes = R.string.bottom_tab_collections,
      navigate = { it.showCollections() },
    ),
    BottomTab(
      routePattern = ROUTE_DOWNLOADS,
      icon = Icons.Filled.Download,
      labelRes = R.string.bottom_tab_downloads,
      navigate = { it.showDownloads() },
    ),
    BottomTab(
      routePattern = ROUTE_SEARCH,
      icon = Icons.Filled.Search,
      labelRes = R.string.bottom_tab_search,
      navigate = { it.showSearch() },
    ),
  )

/** Routes on which the bottom navigation bar should be visible. */
val bottomBarRoutes: Set<String> = bottomTabs.map { it.routePattern }.toSet()

/**
 * Native Material 3 bottom navigation bar. Each item is a proper [NavigationBarItem], so
 * TalkBack announces it as a selected/among-N tab automatically — the accessibility that a
 * WebView tab strip cannot provide.
 */
@Composable
fun LissenBottomBar(
  currentRoute: String?,
  navigationService: AppNavigationService,
) {
  NavigationBar {
    bottomTabs.forEach { tab ->
      val selected = currentRoute == tab.routePattern
      NavigationBarItem(
        selected = selected,
        onClick = { if (!selected) tab.navigate(navigationService) },
        icon = { Icon(imageVector = tab.icon, contentDescription = null) },
        label = { Text(stringResource(tab.labelRes)) },
      )
    }
  }
}
