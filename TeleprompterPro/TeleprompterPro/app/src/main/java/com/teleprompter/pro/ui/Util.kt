package com.teleprompter.pro.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun Context.hasPermission(p: String): Boolean =
    ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

suspend fun <T> ListenableFuture<T>.awaitFuture(ctx: Context): T =
    suspendCancellableCoroutine { c ->
        addListener({
            try {
                c.resume(get())
            } catch (e: Exception) {
                c.resumeWithException(e)
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

/** Mikrofon izni varsa eylemi hemen çalıştırır; yoksa izin ister, verilirse çalıştırır. */
@Composable
fun rememberAudioGate(): (() -> Unit) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke()
        pending = null
    }
    return remember {
        { action: () -> Unit ->
            if (ctx.hasPermission(Manifest.permission.RECORD_AUDIO)) action()
            else {
                pending = action
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}
