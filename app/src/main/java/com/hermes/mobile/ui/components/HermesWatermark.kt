package com.hermes.mobile.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.hermes.mobile.R

/**
 * Faded Hermes glyph watermark — theme-tinted vector, purely decorative.
 * Drop it as the FIRST child of any screen's root so it sits behind the
 * content. Same look on every screen (centered). Non-interactive.
 */
@Composable
fun HermesWatermark(
    modifier: Modifier = Modifier,
    size: Int = 240,
    alpha: Float = 0.10f
) {
    Box(
        modifier = modifier.fillMaxSize()
    ) {
        Icon(
            painter = painterResource(R.drawable.hermes_glyph),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.Center)
                .size(size.dp)
                .alpha(alpha)
        )
    }
}
