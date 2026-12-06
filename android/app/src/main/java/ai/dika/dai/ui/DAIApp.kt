package ai.dika.dai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ai.dika.dai.ui.screens.*
import ai.dika.dai.ui.theme.DAITheme

private data class Destination(val route: String, val label: String)

private val bottomDestinations = listOf(
    Destination("home", "Home"),
    Destination("agent", "Agent"),
    Destination("browser", "Browser"),
    Destination("memory", "Memory"),
    Destination("settings", "Settings"),
)

@Composable
fun DAIApp(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val nav = rememberNavController()

    DAITheme(themeMode = settings.theme, reducedMotion = settings.reducedMotion) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = { DaiBottomBar(nav) },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(vm, onOpen = { route -> nav.navigate(route) { launchSingleTop = true } })
                    }
                    composable("agent") {
                        AgentScreen(vm, onOpen = { route -> nav.navigate(route) { launchSingleTop = true } })
                    }
                    composable("providers") { ProvidersScreen(vm, onOpenModels = { nav.navigate("models") }) }
                    composable("models") { ModelsScreen(vm, onOpenProviders = { nav.navigate("providers") }) }
                    composable("browser") { BrowserScreen(vm, onOpenAgent = { nav.navigate("agent") { launchSingleTop = true } }) }
                    composable("vision") { VisionScreen(vm) }
                    composable("translation") { TranslationScreen(vm) }
                    composable("automation") {
                        AutomationScreen(vm, onOpenAgent = { nav.navigate("agent") { launchSingleTop = true } })
                    }
                    composable("workflows") {
                        WorkflowsScreen(vm, onOpenAgent = { nav.navigate("agent") { launchSingleTop = true } })
                    }
                    composable("memory") { MemoryScreen(vm) }
                    composable("history") {
                        HistoryScreen(vm, onOpenAgent = { nav.navigate("agent") { launchSingleTop = true } })
                    }
                    composable("settings") { SettingsScreen(vm) }
                }
            }
        }
    }
}

@Composable
private fun DaiBottomBar(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            bottomDestinations.forEach { destination ->
                val selected = current == destination.route
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            nav.navigate(destination.route) {
                                launchSingleTop = true
                                popUpTo("home") { saveState = true }
                                restoreState = true
                            }
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(width = 18.dp, height = 3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        destination.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
