package de.medando.bloodpressure.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow

/** One line, ellipsized at large font scales instead of breaking inside a word. */
@Composable
internal fun TopBarTitle(text: String) {
    Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
