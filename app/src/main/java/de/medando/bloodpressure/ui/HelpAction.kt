package de.medando.bloodpressure.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import de.medando.bloodpressure.R

/** Opens the help from a tab's top bar: the last action, only the overflow menu comes after it. */
@Composable
internal fun HelpAction(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_help), stringResource(R.string.action_help))
    }
}
