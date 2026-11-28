package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.preferences.UserSettings
import com.example.ui.components.ErrorRecoveryScreen
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.navigation.XztRoutes
import com.example.ui.screens.DetailScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SourcesScreen
import com.example.ui.screens.WatchlistScreen
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.XztStreamTheme
import com.example.ui.viewmodel.DetailViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.PlayerViewModel
import com.example.ui.viewmodel.SearchViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.SourcesViewModel
import com.example.ui.viewmodel.WatchlistViewModel

private data class TopLevelTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private fun buildTopLevelTabs(strings: AppStrings): List<TopLevelTab> = listOf(
    TopLevelTab(
        route = XztRoutes.HOME,
        label = strings.navHome,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home"
    ),
    TopLevelTab(
        route = XztRoutes.SEARCH,
        label = strings.navSearch,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_search"
    ),
    TopLevelTab(
        route = XztRoutes.WATCHLIST,
        label = strings.navWatchlist,
        selectedIcon = Icons.Filled.Bookmark,
        unselectedIcon = Icons.Outlined.BookmarkBorder,
        testTag = "nav_watchlist"
    ),
    TopLevelTab(
        route = XztRoutes.SOURCES,
        label = strings.navSources,
        selectedIcon = Icons.Filled.Extension,
        unselectedIcon = Icons.Outlined.Extension,
        testTag = "nav_sources"
    ),
    TopLevelTab(
        route = XztRoutes.SETTINGS,
        label = strings.navSettings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as XztStreamApplication
        setContent {
            val userSettings by app.container.settingsStore.settings.collectAsStateWithLifecycle(
                initialValue = UserSettings()
            )
            XztStreamTheme(
                themeAccent = userSettings.themeAccent,
                pureOledBlack = userSettings.pureOledBlack,
                language = userSettings.language
            ) {
                val boundaryError by app.boundaryError.collectAsStateWithLifecycle()
                if (boundaryError != null) {
                    ErrorRecoveryScreen(
                        title = "Session Recovery",
                        message = boundaryError?.localizedMessage
                            ?: "An unexpected runtime error occurred. Your Watchlist and playback progress remain safely saved.",
                        primaryActionLabel = "Recover XZTstream",
                        onPrimaryAction = { app.clearBoundaryError() }
                    )
                } else {
                    XztStreamRootApp(container = app.container)
                }
            }
        }
    }
}

@Composable
fun XztStreamRootApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val strings = LocalAppStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val topLevelTabs = buildTopLevelTabs(strings)
    val showTopLevelChrome = currentRoute in setOf(
        XztRoutes.HOME,
        XztRoutes.SEARCH,
        XztRoutes.WATCHLIST,
        XztRoutes.SOURCES,
        XztRoutes.SETTINGS
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        val useNavigationRail = maxWidth >= 600.dp && showTopLevelChrome

        if (useNavigationRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = colorScheme.surface,
                    contentColor = TextPrimary,
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    topLevelTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(navController, tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = {
                                Text(
                                    text = tab.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = colorScheme.primary,
                                selectedTextColor = TextPrimary,
                                indicatorColor = colorScheme.surfaceVariant,
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
                VerticalDivider(color = colorScheme.outline, thickness = 1.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    XztNavHost(
                        navController = navController,
                        container = container
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = colorScheme.background,
                contentWindowInsets = if (showTopLevelChrome) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showTopLevelChrome) {
                        Column {
                            HorizontalDivider(color = colorScheme.outline, thickness = 1.dp)
                            NavigationBar(
                                containerColor = colorScheme.surface,
                                contentColor = TextPrimary,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                topLevelTabs.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(navController, tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = tab.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = colorScheme.primary,
                                            selectedTextColor = TextPrimary,
                                            indicatorColor = colorScheme.surfaceVariant,
                                            unselectedIconColor = TextMuted,
                                            unselectedTextColor = TextMuted
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                XztNavHost(
                    navController = navController,
                    container = container,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun XztNavHost(
    navController: NavHostController,
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModel.Factory(container.repository)
    )
    val searchViewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.Factory(container.repository)
    )
    val watchlistViewModel: WatchlistViewModel = viewModel(
        factory = WatchlistViewModel.Factory(container.repository)
    )
    val sourcesViewModel: SourcesViewModel = viewModel(
        factory = SourcesViewModel.Factory(container.repository, container.settingsStore)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(container.repository, container.settingsStore)
    )

    NavHost(
        navController = navController,
        startDestination = XztRoutes.HOME,
        modifier = modifier.fillMaxSize()
    ) {
        composable(XztRoutes.HOME) {
            HomeScreen(
                viewModel = homeViewModel,
                onOpenDetail = { titleId ->
                    navController.navigate(XztRoutes.detailRoute(titleId))
                },
                onPlayTitle = { titleId ->
                    navController.navigate(XztRoutes.playerRoute(titleId, restart = false))
                }
            )
        }

        composable(XztRoutes.SEARCH) {
            SearchScreen(
                viewModel = searchViewModel,
                onOpenDetail = { titleId ->
                    navController.navigate(XztRoutes.detailRoute(titleId))
                }
            )
        }

        composable(XztRoutes.WATCHLIST) {
            WatchlistScreen(
                viewModel = watchlistViewModel,
                onOpenDetail = { titleId ->
                    navController.navigate(XztRoutes.detailRoute(titleId))
                },
                onPlayTitle = { titleId ->
                    navController.navigate(XztRoutes.playerRoute(titleId, restart = false))
                },
                onBrowseCatalog = {
                    navigateTopLevel(navController, XztRoutes.HOME)
                }
            )
        }

        composable(XztRoutes.SOURCES) {
            SourcesScreen(viewModel = sourcesViewModel)
        }

        composable(XztRoutes.SETTINGS) {
            SettingsScreen(viewModel = settingsViewModel)
        }

        composable(
            route = XztRoutes.DETAIL,
            arguments = listOf(navArgument("titleId") { type = NavType.StringType })
        ) { entry ->
            val titleId = entry.arguments?.getString("titleId").orEmpty()
            val detailViewModel: DetailViewModel = viewModel(
                key = "detail_$titleId",
                factory = DetailViewModel.Factory(titleId, container.repository)
            )
            DetailScreen(
                viewModel = detailViewModel,
                onBack = { navController.popBackStack() },
                onPlay = { id, restart ->
                    navController.navigate(XztRoutes.playerRoute(id, restart))
                },
                onOpenDetail = { relatedId ->
                    navController.navigate(XztRoutes.detailRoute(relatedId))
                }
            )
        }

        composable(
            route = XztRoutes.PLAYER,
            arguments = listOf(
                navArgument("titleId") { type = NavType.StringType },
                navArgument("restart") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            val titleId = entry.arguments?.getString("titleId").orEmpty()
            val restart = entry.arguments?.getBoolean("restart") ?: false
            val playerViewModel: PlayerViewModel = viewModel(
                key = "player_${titleId}_$restart",
                factory = PlayerViewModel.Factory(
                    titleId = titleId,
                    restartFromStart = restart,
                    repository = container.repository,
                    settingsStore = container.settingsStore
                )
            )
            PlayerScreen(
                viewModel = playerViewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

private fun navigateTopLevel(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
