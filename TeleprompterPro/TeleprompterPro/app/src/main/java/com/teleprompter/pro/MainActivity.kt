package com.teleprompter.pro

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.teleprompter.pro.core.RemoteBus
import com.teleprompter.pro.ui.EditorScreen
import com.teleprompter.pro.ui.ListScreen
import com.teleprompter.pro.ui.PrompterScreen
import com.teleprompter.pro.ui.RecordScreen
import com.teleprompter.pro.ui.SettingsScreen
import com.teleprompter.pro.ui.TpTheme

class MainActivity : ComponentActivity() {

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { TpTheme { AppNav() } }
    }

    // Ses tuşları / Bluetooth klavye / sunum kumandası -> prompter komutları
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (RemoteBus.handleKey(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (RemoteBus.active &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) return true
        return super.onKeyUp(keyCode, event)
    }
}

@Composable
private fun AppNav() {
    val nav = rememberNavController()
    val idArg = listOf(navArgument("id") { type = NavType.LongType })

    NavHost(navController = nav, startDestination = "list") {
        composable("list") {
            ListScreen(
                onOpen = { id -> nav.navigate("editor/$id") },
                onSettings = { nav.navigate("settings") }
            )
        }
        composable("editor/{id}", arguments = idArg) { e ->
            EditorScreen(
                scriptId = e.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                onPrompter = { id -> nav.navigate("prompter/$id") },
                onRecord = { id -> nav.navigate("record/$id") }
            )
        }
        composable("prompter/{id}", arguments = idArg) { e ->
            PrompterScreen(scriptId = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
        }
        composable("record/{id}", arguments = idArg) { e ->
            RecordScreen(scriptId = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
