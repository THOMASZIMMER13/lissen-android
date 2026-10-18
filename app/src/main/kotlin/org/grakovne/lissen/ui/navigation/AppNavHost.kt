package org.grakovne.lissen.ui.navigation

import android.annotation.SuppressLint
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import coil3.ImageLoader
import org.grakovne.lissen.R
import org.grakovne.lissen.common.NetworkService
import org.grakovne.lissen.common.announcement.AnnouncementBus
import org.grakovne.lissen.persistence.preferences.PlaybackPreferences
import org.grakovne.lissen.persistence.preferences.SessionPreferences
import org.grakovne.lissen.ui.screens.home.HomeScreen
import org.grakovne.lissen.ui.screens.library.LibraryScreen
import org.grakovne.lissen.ui.screens.library.composables.MiniPlayerComposable
import org.grakovne.lissen.ui.screens.login.LoginScreen
import org.grakovne.lissen.ui.screens.player.PlayerScreen
import org.grakovne.lissen.ui.screens.search.SearchScreen
import org.grakovne.lissen.ui.screens.settings.SettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.AdvancedSettingsComposable
import org.grakovne.lissen.ui.screens.settings.advanced.AppearancePreferencesScreen
import org.grakovne.lissen.ui.screens.settings.advanced.ClientCertificateSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.ConfigBackupSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.ConnectionSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.CustomHeadersSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.LocalUrlSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.PlaybackPreferencesScreen
import org.grakovne.lissen.ui.screens.settings.advanced.SeekSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.SleepTimerSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.cache.CacheSettingsScreen
import org.grakovne.lissen.ui.screens.settings.advanced.cache.CachedItemsSettingsScreen
import org.grakovne.lissen.viewmodel.PlayerViewModel

private val enterTransition: EnterTransition =
  slideInHorizontally(initialOffsetX = { it }, animationSpec = tween()) +
    fadeIn(animationSpec = tween())

private val exitTransition: ExitTransition =
  slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween()) +
    fadeOut(animationSpec = tween())

private val popEnterTransition: EnterTransition =
  slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween()) +
    fadeIn(animationSpec = tween())

private val popExitTransition: ExitTransition =
  slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween()) +
    fadeOut(animationSpec = tween())

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun AppNavHost(
  navController: NavHostController,
  playbackPreferences: PlaybackPreferences,
  sessionPreferences: SessionPreferences,
  networkService: NetworkService,
  announcementBus: AnnouncementBus,
  navigationService: AppNavigationService,
  imageLoader: ImageLoader,
  appLaunchAction: AppLaunchAction,
) {
  // Only consumed once, when the graph is first laid out, so resolve it a single time rather
  // than re-reading preferences on every recomposition.
  val startDestination =
    remember {
      val book = playbackPreferences.getPlayingItem()

      when {
        sessionPreferences.hasCredentials().not() -> {
          ROUTE_LOGIN
        }

        appLaunchAction == AppLaunchAction.MANAGE_DOWNLOADS -> {
          ROUTE_DOWNLOADS
        }

        appLaunchAction == AppLaunchAction.CONTINUE_PLAYBACK && book != null -> {
          playerRoute(book.id, book.title, book.subtitle, startInstantly = true)
        }

        else -> {
          ROUTE_HOME
        }
      }
    }

  // Track the current destination so the bottom navigation bar can show its selected tab and
  // hide itself on non-top-level screens (player, login, settings sub-screens).
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route

  // One player view model for the app-wide pieces (mini player, interruption announcements);
  // the screens' own instances read the same MediaRepository singleton.
  val playerViewModel: PlayerViewModel = hiltViewModel()
  val playingBook by playerViewModel.book.collectAsStateWithLifecycle()

  PlaybackInterruptionAnnouncer(playerViewModel)

  // Outcome of asynchronous actions (downloads, favorites, failures), spoken from any screen.
  val snackbarHostState = remember { SnackbarHostState() }
  AnnouncementHost(bus = announcementBus, snackbarHostState = snackbarHostState)

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      if (currentRoute in bottomBarRoutes) {
        // The mini player sits above the tabs on every tab: TalkBack reaches it after the
        // screen content and before the tab bar.
        Column {
          playingBook?.let { book ->
            Surface(shadowElevation = 4.dp) {
              MiniPlayerComposable(
                navController = navigationService,
                book = book,
                imageLoader = imageLoader,
                playerViewModel = playerViewModel,
                libraryType = book.libraryType ?: playerViewModel.preferredLibraryType(),
              )
            }
          }

          LissenBottomBar(
            currentRoute = currentRoute,
            navigationService = navigationService,
          )
        }
      }
    },
  ) { innerPadding ->
    NavHost(
      navController = navController,
      startDestination = startDestination,
      // consumeWindowInsets: the system bar insets this Scaffold already applies are not added
      // again by the screens' own systemBarsPadding() / Scaffold insets (edge-to-edge app).
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .consumeWindowInsets(innerPadding),
      enterTransition = { enterTransition },
      exitTransition = { exitTransition },
      popEnterTransition = { popEnterTransition },
      popExitTransition = { popExitTransition },
      predictivePopEnterTransition = { _ -> popEnterTransition },
      predictivePopExitTransition = { _ -> popExitTransition },
    ) {
      composable(route = ROUTE_SETTINGS_CACHED_ITEMS) {
        CachedItemsSettingsScreen(
          onBack = navigationService::goBack,
          imageLoader = imageLoader,
        )
      }

      composable(route = ROUTE_SETTINGS_CACHE) {
        CacheSettingsScreen(
          navController = navigationService,
          onBack = navigationService::goBack,
        )
      }

      composable(
        route = ROUTE_LIBRARY_PATTERN,
        arguments =
          listOf(
            navArgument(ARG_LINKED_SEARCH_TOKEN) {
              type = NavType.StringType
              nullable = true
            },
          ),
      ) { backStackEntry ->
        // The Navigation component already URL-decodes argument values, so read them as-is.
        val linkedSearchToken = backStackEntry.arguments?.getString(ARG_LINKED_SEARCH_TOKEN)

        ScreenPane(title = stringResource(R.string.library_screen_library_title)) {
          LibraryScreen(
            navController = navigationService,
            imageLoader = imageLoader,
            networkService = networkService,
            linkedSearchToken = linkedSearchToken,
          )
        }
      }

      composable(
        route = ROUTE_PLAYER_PATTERN,
        arguments =
          listOf(
            navArgument(ARG_BOOK_ID) { type = NavType.StringType },
            navArgument(ARG_BOOK_TITLE) {
              type = NavType.StringType
              nullable = true
            },
            navArgument(ARG_BOOK_SUBTITLE) {
              type = NavType.StringType
              nullable = true
            },
            navArgument(ARG_START_INSTANTLY) {
              type = NavType.BoolType
              nullable = false
            },
          ),
      ) { navigationStack ->
        val bookId = navigationStack.arguments?.getString(ARG_BOOK_ID) ?: return@composable
        val bookTitle = navigationStack.arguments?.getString(ARG_BOOK_TITLE) ?: ""
        val bookSubtitle = navigationStack.arguments?.getString(ARG_BOOK_SUBTITLE)
        val startInstantly = navigationStack.arguments?.getBoolean(ARG_START_INSTANTLY) ?: false

        val playerPaneTitle =
          when (bookTitle.isBlank()) {
            true -> stringResource(R.string.a11y_pane_player)
            false -> stringResource(R.string.a11y_pane_player_with_title, bookTitle)
          }

        ScreenPane(title = playerPaneTitle) {
          PlayerScreen(
            navController = navigationService,
            imageLoader = imageLoader,
            bookId = bookId,
            bookTitle = bookTitle,
            bookSubtitle = bookSubtitle,
            playInstantly = startInstantly,
          )
        }
      }

      composable(route = ROUTE_LOGIN) {
        ScreenPane(title = stringResource(R.string.login_screen_title)) {
          LoginScreen(navigationService)
        }
      }

      // Bottom-navigation tabs. Downloads reuses the existing cached-items screen. Each tab is
      // wrapped in a ScreenPane so TalkBack announces the tab's name when it is shown.
      composable(route = ROUTE_HOME) {
        ScreenPane(title = stringResource(R.string.bottom_tab_home)) {
          HomeScreen(navController = navigationService)
        }
      }

      composable(route = ROUTE_SEARCH) {
        ScreenPane(title = stringResource(R.string.bottom_tab_search)) {
          SearchScreen(navController = navigationService)
        }
      }

      composable(route = ROUTE_DOWNLOADS) {
        // The downloads tab reuses the cached-items list but presents as a tab root:
        // "Downloads" title and no back arrow.
        ScreenPane(title = stringResource(R.string.bottom_tab_downloads)) {
          CachedItemsSettingsScreen(
            onBack = { navigationService.showLibraryTab() },
            imageLoader = imageLoader,
            titleRes = R.string.bottom_tab_downloads,
            showBackButton = false,
            grouped = true,
            navController = navigationService,
          )
        }
      }

      composable(route = ROUTE_SETTINGS) {
        SettingsScreen(
          onBack = navigationService::goBack,
          navController = navigationService,
        )
      }

      composable(route = ROUTE_SETTINGS_LOCAL_URL) {
        LocalUrlSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_CUSTOM_HEADERS) {
        CustomHeadersSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_CLIENT_CERTIFICATE) {
        ClientCertificateSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_CONNECTION) {
        ConnectionSettingsScreen(
          navController = navigationService,
          onBack = navigationService::goBack,
        )
      }

      composable(route = ROUTE_SETTINGS_ADVANCED) {
        AdvancedSettingsComposable(
          onBack = navigationService::goBack,
          navController = navigationService,
        )
      }

      composable(route = ROUTE_SETTINGS_CONFIG_BACKUP) {
        ConfigBackupSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_SEEK) {
        SeekSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_SLEEP_TIMER) {
        SleepTimerSettingsScreen(onBack = navigationService::goBack)
      }

      composable(route = ROUTE_SETTINGS_PLAYBACK) {
        PlaybackPreferencesScreen(
          navController = navigationService,
          onBack = navigationService::goBack,
        )
      }

      composable(route = ROUTE_SETTINGS_APPEARANCE) {
        AppearancePreferencesScreen(onBack = navigationService::goBack)
      }
    }
  }
}

/**
 * Root of a screen: a bottom-navigation tab, the player or sign-in. The pane title makes
 * TalkBack announce the screen's name when its content appears, so moving to it is not a
 * silent context change. (Settings screens get theirs from SettingsTopAppBar.)
 */
@Composable
private fun ScreenPane(
  title: String,
  content: @Composable () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize().semantics { paneTitle = title }) {
    content()
  }
}
