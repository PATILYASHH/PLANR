package com.exosynk.planr.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** The time to the minute, kept right while a screen is open and when PLANR comes back to it. */
@Composable
fun rememberNow(clock: () -> LocalDateTime = LocalDateTime::now): LocalDateTime {
    fun minute() = clock().truncatedTo(ChronoUnit.MINUTES)
    var now by remember { mutableStateOf(minute()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = minute() } }
    LifecycleResumeEffect(Unit) {
        now = minute()
        onPauseOrDispose { }
    }
    return now
}
