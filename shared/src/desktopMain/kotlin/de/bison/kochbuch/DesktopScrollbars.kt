package de.bison.kochbuch

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.ui.Scrollbars

object DesktopScrollbars : Scrollbars {
    @Composable private fun style() = MaterialTheme.colorScheme.onSurface.let {
        ScrollbarStyle(minimalHeight = 40.dp, thickness = 8.dp, shape = CircleShape, hoverDurationMillis = 200,
            unhoverColor = it.copy(alpha = 0.16f), hoverColor = it.copy(alpha = 0.45f))
    }
    @Composable override fun Vertical(state: ScrollState, modifier: Modifier) = VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style())
    @Composable override fun Vertical(state: LazyGridState, modifier: Modifier) = VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style())
}
