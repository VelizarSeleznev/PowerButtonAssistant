package com.example.powerbuttonassistant

import kotlinx.coroutines.flow.MutableStateFlow

object HoldingState {
    val isHolding = MutableStateFlow(false)
}
