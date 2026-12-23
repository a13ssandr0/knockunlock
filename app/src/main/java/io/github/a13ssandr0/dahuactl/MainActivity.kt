package io.github.a13ssandr0.dahuactl

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.a13ssandr0.dahuactl.data.DeviceStore
import io.github.a13ssandr0.dahuactl.ui.DahuaTheme
import io.github.a13ssandr0.dahuactl.ui.DeviceEditScreen
import io.github.a13ssandr0.dahuactl.ui.DeviceListScreen
import io.github.a13ssandr0.dahuactl.ui.TileConfigScreen
import io.github.a13ssandr0.dahuactl.ui.findFragmentActivity

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val route = intent.getStringExtra(EXTRA_ROUTE)
        setContent { DahuaTheme { AppNav(startOnTiles = route == ROUTE_TILES) } }
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        const val ROUTE_TILES = "tiles"
    }
}

@Composable
private fun AppNav(startOnTiles: Boolean) {
    val nav = rememberNavController()
    val ctx = LocalContext.current
    val store = remember { DeviceStore.get(ctx) }
    val back: () -> Unit = { if (!nav.popBackStack()) ctx.findFragmentActivity().finish() }

    NavHost(nav, startDestination = if (startOnTiles) "tiles" else "list") {
        composable("list") {
            DeviceListScreen(
                store,
                onAdd = { nav.navigate("edit") },
                onEdit = { nav.navigate("edit?id=$it") },
                onTiles = { nav.navigate("tiles") },
            )
        }
        composable(
            "edit?id={id}",
            arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            DeviceEditScreen(store, entry.arguments?.getString("id"), onDone = back)
        }
        composable("tiles") { TileConfigScreen(store, onBack = back) }
    }
}
