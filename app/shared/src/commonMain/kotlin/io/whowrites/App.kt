package io.whowrites

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.whowrites.ui.theme.BgMain
import io.whowrites.ui.theme.WhoWritesTheme

@Composable
fun App(
    modifier: Modifier = Modifier,
) {
    WhoWritesTheme {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = BgMain,
        ) {
            Box(modifier = Modifier.fillMaxSize())
        }
    }
}
