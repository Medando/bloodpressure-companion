package de.medando.bloodpressure.ui.widget

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.WidgetTheme
import de.medando.bloodpressure.ui.TopBarTitle
import de.medando.bloodpressure.widget.containerColor
import de.medando.bloodpressure.widget.iconColor

/** Stateful entry point: wires the ViewModel to [WidgetConfigurationContent]. */
@Composable
fun WidgetConfigurationScreen(
    onSaved: (WidgetTheme) -> Unit,
    onCancel: () -> Unit,
    defaultTheme: WidgetTheme = if (isSystemInDarkTheme()) WidgetTheme.DARK else WidgetTheme.LIGHT,
    viewModel: WidgetConfigurationViewModel =
        hiltViewModel<WidgetConfigurationViewModel, WidgetConfigurationViewModel.Factory> { it.create(defaultTheme) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) uiState.theme?.let(currentOnSaved)
    }
    WidgetConfigurationContent(
        theme = uiState.theme,
        onThemeChange = viewModel::onThemeChange,
        onSave = viewModel::save,
        onCancel = onCancel,
    )
}

/** [theme] is `null` while loading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetConfigurationContent(
    theme: WidgetTheme?,
    onThemeChange: (WidgetTheme) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { TopBarTitle(stringResource(R.string.widget_theme_title)) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_cancel))
                    }
                },
                actions = {
                    TextButton(onClick = onSave, enabled = theme != null) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
    ) { innerPadding ->
        if (theme == null) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
        ) {
            WidgetTheme.entries.forEach { option ->
                ThemeOption(theme = option, selected = option == theme, onClick = { onThemeChange(option) })
            }
        }
    }
}

@Composable
private fun ThemeOption(theme: WidgetTheme, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row handles clicks and semantics.
        RadioButton(selected = selected, onClick = null)
        Text(
            text = stringResource(theme.label),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
        )
        ThemePreview(theme)
    }
}

@Composable
private fun ThemePreview(theme: WidgetTheme) {
    val shape = MaterialTheme.shapes.large
    Box(
        modifier = Modifier
            .size(56.dp)
            .background(colorResource(theme.containerColor), shape)
            // Keeps the widget apart from a background of the same colour.
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_widget_add),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = colorResource(theme.iconColor),
        )
    }
}

@get:StringRes
private val WidgetTheme.label: Int
    get() = when (this) {
        WidgetTheme.DARK -> R.string.widget_theme_dark
        WidgetTheme.LIGHT -> R.string.widget_theme_light
        WidgetTheme.RED -> R.string.widget_theme_red
    }
