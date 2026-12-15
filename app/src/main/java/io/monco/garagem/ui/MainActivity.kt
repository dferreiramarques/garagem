package io.monco.garagem.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import io.monco.garagem.data.Store

val Ink = Color(0xFF1F2A33)
val Amber = Color(0xFFE8A33D)
val Paper = Color(0xFFF6F5F2)
val Red = Color(0xFFB3412F)

private val scheme = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE3E8),
    onPrimaryContainer = Ink,
    secondary = Amber,
    onSecondary = Ink,
    // Pílula da barra de navegação e outros realces (evita o lilás por defeito do M3).
    secondaryContainer = Color(0xFFF6E3C4),
    onSecondaryContainer = Ink,
    tertiary = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color.White,
    onSurfaceVariant = Color(0xFF5B6670),
    // Diálogos, menus e trilhos: neutros em vez de lilás.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFECEAE6),
    outline = Color(0xFF8A939B),
    outlineVariant = Color(0xFFDDDAD4),
    error = Red,
)

private data class Tab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("Painel", Icons.Filled.Home),
    Tab("Viagens", Icons.AutoMirrored.Filled.List),
    Tab("Tarefas", Icons.Filled.Build),
    Tab("Leitura", Icons.Filled.Info),
    Tab("Definições", Icons.Filled.Settings),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        setContent {
            MaterialTheme(colorScheme = scheme) { App() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App() {
    var tab by rememberSaveable { mutableIntStateOf(if (Store.settings.isSetUp) 0 else 4) }
    Scaffold(
        containerColor = Paper,
        topBar = {
            TopAppBar(
                title = { Text(if (tab == 0) "Garagem" else tabs[tab].label) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Paper),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.padding(inner)) {
            when (tab) {
                0 -> DashboardScreen(goToSettings = { tab = 4 }, goToTasks = { tab = 2 })
                1 -> TripsScreen()
                2 -> TasksScreen()
                3 -> ObdScreen(goToSettings = { tab = 4 })
                else -> SettingsScreen()
            }
        }
    }
}
