package ru.klev.diary

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import ru.klev.core.*

val Mint = Color(0xFF81E3C2)
val Orange = Color(0xFFFFA369)
val Muted = Color(0xFFA8BEB7)
val Ink = Color(0xFF0A1718)
val Panel = Color(0xFF152829)
val Foam = Color(0xFFF2F6F1)

@Composable
fun KlevTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint, onPrimary = Ink, secondary = Orange, onSecondary = Ink,
            background = Ink, onBackground = Foam, surface = Panel, onSurface = Foam,
            surfaceVariant = Color(0xFF203838), onSurfaceVariant = Muted,
            secondaryContainer = Color(0xFF245046), onSecondaryContainer = Mint,
            outline = Color(0xFF607D79), outlineVariant = Color(0xFF314747),
            surfaceContainer = Panel, surfaceContainerHigh = Color(0xFF203838)
        ), content = content
    )
}

private object Routes {
    const val JOURNAL = "journal"
    const val EDIT = "edit?id={id}&source={source}"
    fun edit(id: java.util.UUID?) = if (id == null) "edit" else "edit?id=$id"
    fun repeat(source: java.util.UUID) = "edit?source=$source"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        onStartup()
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val factory = (application as KlevApp).graph.factory
        setContent { KlevTheme { KlevRoot(viewModel(factory = factory)) } }
    }
}

@Composable
private fun KlevRoot(vm: JournalViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm, nav) {
        vm.events.collect { event ->
            when (event) {
                Event.Saved -> nav.popBackStack(Routes.JOURNAL, false)
                is Event.Message -> launch { snack.showSnackbar(event.text) }
            }
        }
    }
    if (state.syncDialog) SyncDialog(state.sync,
        close = { vm.dispatch(JournalAction.SyncDialog(false)) },
        connect = vm::connect, disconnect = vm::disconnect, refresh = vm::refresh)
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets.safeDrawing
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.Center) {
            when (state.phase) {
                Phase.LOADING -> CircularProgressIndicator()
                Phase.FAILED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Не удалось открыть дневник")
                    Button(onClick = vm::load) { Text("Повторить") }
                }
                Phase.READY, Phase.SAVING, Phase.DELETING -> NavHost(nav, startDestination = Routes.JOURNAL) {
                    composable(Routes.JOURNAL) {
                        Journal(state, onEdit = { id ->
                            nav.navigate(Routes.edit(id)) {
                                launchSingleTop = true
                            }
                        }, send = vm::dispatch, onDelete = vm::delete, onRepeat = { source ->
                            nav.navigate(Routes.repeat(source)) { launchSingleTop = true }
                        })
                    }
                    composable(Routes.EDIT, arguments = listOf(
                        navArgument("source") { type = NavType.StringType; nullable = true; defaultValue = null },
                        navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }
                    )) { entry ->
                        val id = entry.arguments?.getString("id")
                        val trip = state.trips.find { it.uid.toString() == id }
                        if (id != null && trip == null) {
                            Button(onClick = { nav.popBackStack() }) { Text("Вернуться в дневник") }
                        } else {
                            val source = entry.arguments?.getString("source")
                            val template = state.trips.find { it.uid.toString() == source }
                            Editor(trip, template, state.phase != Phase.READY,
                                onBack = { nav.popBackStack() }, onSave = vm::save)
                        }
                    }
                }
            }
            if (state.phase == Phase.DELETING) LinearProgressIndicator(
                Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

