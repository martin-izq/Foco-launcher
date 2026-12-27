package com.martin.foco.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * The current time, moving exactly when the minute does, so nothing on screen disagrees with the
 * status bar's clock. Re-read every time the screen comes back: a plain delay stands still while
 * the phone sleeps. [alsoAt] (epoch ms) adds one tick at that instant, for a focus that ends
 * mid-minute.
 */
@Composable
fun rememberNow(alsoAt: Long? = null): LocalDateTime {
    val owner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(owner, alsoAt) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = LocalDateTime.now()
                val ms = System.currentTimeMillis()
                val toEnd = alsoAt?.minus(ms)?.takeIf { it > 0 } ?: Long.MAX_VALUE
                delay(minOf(60_000 - ms % 60_000, toEnd) + 5)
            }
        }
    }
    return now
}
