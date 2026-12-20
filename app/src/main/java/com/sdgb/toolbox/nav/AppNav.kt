package com.sdgb.toolbox.nav

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sdgb.toolbox.data.AppStore
import com.sdgb.toolbox.data.PcBridgeHolder
import com.sdgb.toolbox.data.PcConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import com.sdgb.toolbox.ui.components.MainTab
import com.sdgb.toolbox.ui.screens.AccountChangeScreen
import com.sdgb.toolbox.ui.screens.AccountSwitchScreen
import com.sdgb.toolbox.ui.screens.AreaScreen
import com.sdgb.toolbox.ui.screens.CameraScreen
import com.sdgb.toolbox.ui.screens.ChartPreviewScreen
import com.sdgb.toolbox.ui.screens.ChartScreen
import com.sdgb.toolbox.ui.screens.DifficultyScreen
import com.sdgb.toolbox.ui.screens.FavoritesScreen
import com.sdgb.toolbox.ui.screens.HomeScreen
import com.sdgb.toolbox.ui.screens.AddAccountScreen
import com.sdgb.toolbox.ui.screens.LoginScreen
import com.sdgb.toolbox.ui.screens.MapScreen
import com.sdgb.toolbox.ui.screens.ProfileScreen
import com.sdgb.toolbox.ui.screens.RenderScreen
import com.sdgb.toolbox.ui.screens.SongDetailScreen
import com.sdgb.toolbox.ui.screens.SongInfoScreen
import com.sdgb.toolbox.ui.screens.SongsScreen
import com.sdgb.toolbox.ui.screens.ToolDetailScreen
import com.sdgb.toolbox.ui.screens.ToolsScreen
import com.sdgb.toolbox.ui.screens.UpdateAccountScreen

object Routes {
    const val HOME = "home"
    const val SONGS = "songs"
    const val MAP = "map"
    const val PROFILE = "profile"
    const val RENDER = "render"
    const val SONG = "song/{songId}"
    const val SONG_INFO = "songinfo?title={title}&type={type}"
    const val DIFF = "diff/{songId}/{level}"
    const val CHART = "chart/{songId}/{level}"
    const val CHART_PREVIEW = "chartpreview?song={song}&kind={kind}&diff={diff}"
    const val ADD_ACCOUNT = "account_add"
    const val UPDATE_ACCOUNT = "account_update"
    const val ACCOUNT_SWITCH = "switch"
    const val CAMERA = "camera"
    const val FAVORITES = "favorites"
    const val AREA = "area"
    const val TOOLS = "tools"
    const val TOOL_DETAIL = "tool/{toolId}"
    const val ACCOUNT_CHANGE = "account_change"
    const val LOGIN = "login"

    fun song(songId: Int) = "song/$songId"
    fun songInfo(title: String, type: String) =
        "songinfo?title=" + android.net.Uri.encode(title) + "&type=" + android.net.Uri.encode(type)
    fun diff(songId: Int, level: Int) = "diff/$songId/$level"
    fun chart(songId: Int, level: Int) = "chart/$songId/$level"
    fun chartPreview(song: Int, kind: String, diff: Int) = "chartpreview?song=$song&kind=$kind&diff=$diff"
    fun tool(toolId: String) = "tool/$toolId"
}

/** 底部导航切换：把目标页压到首页之上，保留首页作为栈底。 */
fun NavController.switchTab(tab: MainTab) {
    if (currentDestination?.route == tab.route) return
    navigate(tab.route) {
        popUpTo(Routes.HOME) { inclusive = false }
        launchSingleTop = true
    }
}

private const val SPRING_DAMPING = 0.80f
private const val SPRING_STIFFNESS = 420f

/** 右侧滑入，带轻微回弹。 */
private fun forwardIn(): androidx.compose.animation.EnterTransition =
    slideInHorizontally(
        animationSpec = spring(dampingRatio = SPRING_DAMPING, stiffness = SPRING_STIFFNESS)
    ) { fullWidth -> fullWidth } + fadeIn(animationSpec = tween(180))

private fun forwardOut(): androidx.compose.animation.ExitTransition =
    slideOutHorizontally(animationSpec = tween(260)) { fullWidth -> -fullWidth / 4 } +
        fadeOut(animationSpec = tween(200))

private fun backwardIn(): androidx.compose.animation.EnterTransition =
    slideInHorizontally(animationSpec = tween(260)) { fullWidth -> -fullWidth / 4 } +
        fadeIn(animationSpec = tween(200))

private fun backwardOut(): androidx.compose.animation.ExitTransition =
    slideOutHorizontally(
        animationSpec = spring(dampingRatio = SPRING_DAMPING, stiffness = SPRING_STIFFNESS)
    ) { fullWidth -> fullWidth } + fadeOut(animationSpec = tween(180))

@Composable
fun AppNav(store: AppStore) {
    val nav = rememberNavController()
    val config by store.pcConfig.collectAsState(initial = PcConfig())
    val token by store.desktopToken.collectAsState(initial = "")

    // 服务器地址固定到内网穿透入口：升级后不会残留旧的局域网 IP。
    LaunchedEffect(Unit) { store.pinServerUrl() }

    // 已连接电脑端时，每 4 秒拉一次待执行指令。
    LaunchedEffect(config.baseUrl, token) {
        if (token.isBlank() || config.baseUrl.isBlank()) return@LaunchedEffect
        val client = PcBridgeHolder.client
        while (true) {
            val since = store.lastCommandId.first()
            client.pollCommands(config.baseUrl, token, since).onSuccess { commands ->
                commands.forEach { command ->
                    val id = command.optLong("id")
                    when (command.optString("type")) {
                        "switch_account", "change_account" -> {
                            val target = command.optString("payload")
                            if (target.isNotBlank()) store.setCurrentAccount(target)
                        }
                    }
                    client.ackCommand(config.baseUrl, token, id)
                    store.setLastCommandId(id)
                }
            }
            delay(4000)
        }
    }

    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { forwardIn() },
        exitTransition = { forwardOut() },
        popEnterTransition = { backwardIn() },
        popExitTransition = { backwardOut() }
    ) {
        mainGraph(nav, store)
    }
}

private fun NavGraphBuilder.mainGraph(nav: NavHostController, store: AppStore) {
    composable(Routes.HOME) { HomeScreen(store, nav) }
    composable(Routes.MAP) { MapScreen(store, nav) }
    composable(Routes.PROFILE) { ProfileScreen(store, nav) }
    composable(Routes.SONGS) { SongsScreen(store, nav) }
    composable(Routes.RENDER) { RenderScreen(store, nav) }
    composable(Routes.ADD_ACCOUNT) { AddAccountScreen(store, nav) }
    composable(Routes.UPDATE_ACCOUNT) { UpdateAccountScreen(store, nav) }
    composable(Routes.ACCOUNT_SWITCH) { AccountSwitchScreen(store, nav) }
    composable(Routes.CAMERA) { CameraScreen(nav) }
    composable(Routes.FAVORITES) { FavoritesScreen(store, nav) }
    composable(Routes.AREA) { AreaScreen(store, nav) }
    composable(Routes.TOOLS) { ToolsScreen(store, nav) }
    composable(Routes.ACCOUNT_CHANGE) { AccountChangeScreen(store, nav) }
    composable(Routes.LOGIN) { LoginScreen(store, nav) }

    composable(
        route = Routes.SONG,
        arguments = listOf(navArgument("songId") { type = NavType.IntType })
    ) { entry: NavBackStackEntry ->
        SongDetailScreen(store, nav, entry.arguments?.getInt("songId") ?: 0)
    }

    composable(
        route = Routes.SONG_INFO,
        arguments = listOf(
            navArgument("title") { type = NavType.StringType; defaultValue = "" },
            navArgument("type") { type = NavType.StringType; defaultValue = "" }
        )
    ) { entry ->
        SongInfoScreen(
            store = store,
            nav = nav,
            title = entry.arguments?.getString("title").orEmpty(),
            type = entry.arguments?.getString("type").orEmpty()
        )
    }

    composable(
        route = Routes.DIFF,
        arguments = listOf(
            navArgument("songId") { type = NavType.IntType },
            navArgument("level") { type = NavType.IntType }
        )
    ) { entry ->
        DifficultyScreen(
            store = store,
            nav = nav,
            songId = entry.arguments?.getInt("songId") ?: 0,
            level = entry.arguments?.getInt("level") ?: 0
        )
    }

    composable(
        route = Routes.CHART,
        arguments = listOf(
            navArgument("songId") { type = NavType.IntType },
            navArgument("level") { type = NavType.IntType }
        )
    ) { entry ->
        ChartScreen(
            nav = nav,
            songId = entry.arguments?.getInt("songId") ?: 0,
            level = entry.arguments?.getInt("level") ?: 0
        )
    }

    composable(
        route = Routes.CHART_PREVIEW,
        arguments = listOf(
            navArgument("song") { type = NavType.IntType; defaultValue = 0 },
            navArgument("kind") { type = NavType.StringType; defaultValue = "dx" },
            navArgument("diff") { type = NavType.IntType; defaultValue = 5 }
        )
    ) { entry ->
        ChartPreviewScreen(
            nav = nav,
            song = entry.arguments?.getInt("song") ?: 0,
            kind = entry.arguments?.getString("kind").orEmpty(),
            diff = entry.arguments?.getInt("diff") ?: 5
        )
    }

    composable(
        route = Routes.TOOL_DETAIL,
        arguments = listOf(navArgument("toolId") { type = NavType.StringType })
    ) { entry ->
        ToolDetailScreen(store, nav, entry.arguments?.getString("toolId").orEmpty())
    }
}
