package com.onel.bazooka

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.onel.bazooka.library.LibraryScreen
import com.onel.bazooka.network.NetworkScreen
import com.onel.bazooka.player.PlayerScreen
import com.onel.bazooka.session.TogetherScreen
import com.onel.bazooka.settings.SettingsScreen
import com.onel.bazooka.ui.AmbientBackdrop
import com.onel.bazooka.ui.CineNavBar
import com.onel.bazooka.ui.NavItem
import com.onel.bazooka.ui.SlashLoader
import com.onel.bazooka.ui.WelcomeScreen
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.onel.bazooka.ui.theme.CineVaultTheme
import com.onel.bazooka.ui.theme.LocalFancy

object Routes {
    const val LIBRARY = "library"
    const val NETWORK = "network"
    const val TOGETHER = "together"
    const val SETTINGS = "settings"
    const val PLAYER = "player?uri={uri}&title={title}&room={room}"

    /** [room] = true when the movie was started from a Together room, so playback is synced. */
    fun player(uri: Uri, title: String, room: Boolean = false) =
        "player?uri=${Uri.encode(uri.toString())}&title=${Uri.encode(title)}&room=$room"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.LIBRARY, "Library", Icons.Filled.VideoLibrary),
    Tab(Routes.NETWORK, "Network", Icons.Filled.Lan),
    Tab(Routes.TOGETHER, "Together", Icons.Filled.Groups),
    Tab(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val launchUri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data

        setContent {
            val theme by bazooka.themeStore.theme.collectAsState()
            val mode by bazooka.themeStore.mode.collectAsState()
            CineVaultTheme(theme, mode) {
                val nav = rememberNavController()
                var splash by remember { mutableStateOf(true) }
                var welcomed by remember { mutableStateOf(bazooka.profile.onboarded) }
                LaunchedEffect(Unit) { delay(1400); splash = false }
                LaunchedEffect(launchUri) {
                    launchUri?.let { nav.navigate(Routes.player(it, it.lastPathSegment ?: "Video")) }
                }
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    AppScaffold(nav)
                    // first run only: a short welcome that also asks for a name and a look
                    AnimatedVisibility(!welcomed && !splash, enter = fadeIn(tween(400)), exit = fadeOut(tween(400))) {
                        WelcomeScreen(onDone = { bazooka.profile.onboarded = true; welcomed = true })
                    }
                    // opening splash: the name gets slashed, then the whole thing fades and zooms away
                    AnimatedVisibility(
                        splash,
                        enter = fadeIn(),
                        exit = fadeOut(tween(450)) + scaleOut(tween(450), targetScale = 1.15f),
                    ) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                            SlashLoader(fontSize = 40.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppScaffold(nav: NavHostController) {
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBar = current != Routes.PLAYER

    val ambient by LocalContext.current.bazooka.themeStore.ambient.collectAsState()
    if (ambient && showBar && LocalFancy.current) AmbientBackdrop()

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            if (showBar) CineNavBar(
                items = tabs.map { NavItem(it.route, it.label, it.icon) },
                selectedRoute = current,
                onSelect = { route ->
                    nav.navigate(route) {
                        popUpTo(Routes.LIBRARY) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.LIBRARY,
            modifier = if (showBar) Modifier.padding(padding) else Modifier,
            enterTransition = { fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.96f) },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(260)) },
            popExitTransition = { fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.06f) },
        ) {
            composable(Routes.LIBRARY) {
                LibraryScreen(onPlay = { uri, title -> nav.navigate(Routes.player(uri, title)) })
            }
            composable(Routes.NETWORK) {
                NetworkScreen(onPlay = { uri, title -> nav.navigate(Routes.player(uri, title)) })
            }
            composable(Routes.TOGETHER) {
                TogetherScreen(onPlayRoom = { uri, title -> nav.navigate(Routes.player(uri, title, room = true)) })
            }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(
                Routes.PLAYER,
                arguments = listOf(
                    navArgument("uri") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "" },
                    navArgument("room") { type = NavType.BoolType; defaultValue = false },
                )
            ) { entry ->
                val uri = Uri.parse(entry.arguments!!.getString("uri")!!)
                val title = entry.arguments!!.getString("title").orEmpty()
                val room = entry.arguments?.getBoolean("room") ?: false
                PlayerScreen(uri = uri, title = title, room = room, onBack = { nav.popBackStack() })
            }
        }
    }
}
