package com.exosynk.planr.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key

/**
 * How far a list is scrolled, remembered from when what it shows has been [read]. While it is still
 * empty it has no place to keep, and would start at the top each time you come back to it.
 */
@Composable
fun <S> onceRead(read: Boolean, state: @Composable () -> S): S = key(read) { state() }
