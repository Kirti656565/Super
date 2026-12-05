package com.jinda.photostudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.jinda.photostudio.ui.CollageScreen
import com.jinda.photostudio.ui.EditorScreen
import com.jinda.photostudio.ui.HomeScreen
import com.jinda.photostudio.ui.JindaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { JindaTheme { App() } }
    }
}

@Composable
private fun App() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "home") {
        composable("home") { HomeScreen(onOpen = { nav.navigate("edit/$it") }, onCollage = { nav.navigate("collage") }) }
        composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            EditorScreen(entry.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
        }
        composable("collage") {
            CollageScreen(onBack = { nav.popBackStack() }, onOpen = { id -> nav.popBackStack(); nav.navigate("edit/$id") })
        }
    }
}
