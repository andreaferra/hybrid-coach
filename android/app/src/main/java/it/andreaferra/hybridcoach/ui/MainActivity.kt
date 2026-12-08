package it.andreaferra.hybridcoach.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import it.andreaferra.hybridcoach.HybridCoachApp

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Today("today", "Oggi", Icons.Filled.Today),
    Gym("gym", "Registra", Icons.Filled.AddCircle),
    Settings("settings", "Impostazioni", Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Barre di sistema chiare su sfondo scuro, sempre (l'app ha solo il tema scuro)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val factory = appViewModelFactory((application as HybridCoachApp).container)
        setContent {
            HybridCoachTheme {
                AppScaffold(factory)
            }
        }
    }
}

@Composable
private fun AppScaffold(factory: androidx.lifecycle.ViewModelProvider.Factory) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        containerColor = HcColors.Background,
        bottomBar = {
            NavigationBar(containerColor = HcColors.Card, tonalElevation = 0.dp) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(Tab.Today.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.Black,
                            indicatorColor = HcColors.Accent,
                            selectedTextColor = HcColors.Accent,
                            unselectedIconColor = HcColors.Muted,
                            unselectedTextColor = HcColors.Muted,
                        ),
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = Tab.Today.route, modifier = Modifier.padding(padding)) {
            composable(Tab.Today.route) { TodayScreen(viewModel(factory = factory), viewModel(factory = factory)) }
            composable(Tab.Gym.route) { GymScreen(viewModel(factory = factory)) }
            composable(Tab.Settings.route) { SettingsScreen(viewModel(factory = factory), viewModel(factory = factory)) }
        }
    }
}
