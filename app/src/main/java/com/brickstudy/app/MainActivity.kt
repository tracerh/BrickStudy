package com.brickstudy.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.brickstudy.app.ui.CarelessScreen
import com.brickstudy.app.ui.FocusTab
import com.brickstudy.app.ui.HomeScreen
import com.brickstudy.app.ui.MistakeDetailScreen
import com.brickstudy.app.ui.MistakeEditScreen
import com.brickstudy.app.ui.MistakeListScreen
import com.brickstudy.app.ui.ReviewScreen
import com.brickstudy.app.ui.SettingsScreen
import com.brickstudy.app.ui.WhitelistScreen
import com.brickstudy.app.ui.theme.BrickTheme

class MainActivity : ComponentActivity() {
    /** 通知点进来时要跳转的页面 */
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingRoute.value = intent?.getStringExtra(EXTRA_ROUTE)
        setContent {
            BrickTheme {
                val askNotify = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                AppRoot(pendingRoute.value) { pendingRoute.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ROUTE)?.let { pendingRoute.value = it }
    }

    companion object {
        const val EXTRA_ROUTE = "route"
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "今天", Icons.Filled.Home),
    Tab("mistakes", "错题本", Icons.AutoMirrored.Filled.List),
    Tab("careless", "低级错误", Icons.Filled.Warning),
    Tab("focus", "自习室", Icons.Filled.Lock),
)

@Composable
private fun AppRoot(pendingRoute: String?, consumeRoute: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route

    LaunchedEffect(pendingRoute) {
        if (pendingRoute != null) {
            nav.navigate(pendingRoute)
            consumeRoute()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabs.any { it.route == current }) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        tabs.forEach { t ->
                            NavigationBarItem(
                                selected = current == t.route,
                                onClick = { nav.switchTab(t.route) },
                                icon = { Icon(t.icon, null) },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(nav) }
            composable("mistakes") { MistakeListScreen(nav) }
            composable("careless") { CarelessScreen(nav) }
            composable("focus") { FocusTab(nav) }
            composable(
                "review?mode={mode}",
                arguments = listOf(navArgument("mode") { type = NavType.StringType; defaultValue = "due" })
            ) { ReviewScreen(nav, mode = it.arguments?.getString("mode") ?: "due") }
            composable("settings") { SettingsScreen(nav) }
            composable("whitelist") { WhitelistScreen(nav) }
            composable(
                "edit?id={id}&careless={careless}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = 0L },
                    navArgument("careless") { type = NavType.BoolType; defaultValue = false },
                )
            ) {
                MistakeEditScreen(
                    nav,
                    id = it.arguments?.getLong("id") ?: 0L,
                    presetCareless = it.arguments?.getBoolean("careless") ?: false,
                )
            }
            composable(
                "detail/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { MistakeDetailScreen(nav, it.arguments?.getLong("id") ?: 0L) }
        }
    }
}

fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
