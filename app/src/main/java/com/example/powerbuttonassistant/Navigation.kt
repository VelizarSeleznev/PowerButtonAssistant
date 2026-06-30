package com.example.powerbuttonassistant

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.example.powerbuttonassistant.ui.main.MainScreen

@Composable
fun MainNavigation(isVolumeHolding: Boolean) {
  val backStack = rememberNavBackStack(Main)

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryProvider =
      entryProvider {
        entry<Main> {
          MainScreen(
            isVolumeHolding = isVolumeHolding,
            onItemClick = { navKey -> backStack.add(navKey) },
            modifier = Modifier
          )
        }
      },
  )
}

