package de.medando.bloodpressure.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import de.medando.bloodpressure.ui.analysis.AnalysisScreen
import de.medando.bloodpressure.ui.device.DevicesScreen
import de.medando.bloodpressure.ui.export.ExportScreen
import de.medando.bloodpressure.ui.navigation.AnalysisRoute
import de.medando.bloodpressure.ui.navigation.DevicesRoute
import de.medando.bloodpressure.ui.navigation.ExportRoute
import de.medando.bloodpressure.ui.navigation.ReadingDetailRoute
import de.medando.bloodpressure.ui.navigation.ReadingEditorRoute
import de.medando.bloodpressure.ui.navigation.ReadingsRoute
import de.medando.bloodpressure.ui.navigation.SettingsRoute
import de.medando.bloodpressure.ui.navigation.TopLevelDestination
import de.medando.bloodpressure.ui.navigation.rememberNavigationState
import de.medando.bloodpressure.ui.navigation.toEntries
import de.medando.bloodpressure.ui.reading.detail.ReadingDetailScreen
import de.medando.bloodpressure.ui.reading.editor.ReadingEditorScreen
import de.medando.bloodpressure.ui.reading.list.ReadingsScreen
import de.medando.bloodpressure.ui.settings.SettingsScreen

@Composable
fun BloodPressureApp() {
    val navigation = rememberNavigationState()
    // Bar on phones, rail on larger windows; hidden on detail screens.
    val layoutType = if (navigation.isAtTopLevel) {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfoV2())
    } else {
        NavigationSuiteType.None
    }

    // Navigation result: the detail screen hands a deletion to the list, which deletes with undo.
    var deletionRequest by rememberSaveable { mutableStateOf<Long?>(null) }

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                item(
                    selected = destination == navigation.topLevel,
                    onClick = { navigation.select(destination) },
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = { NavigationLabel(stringResource(destination.label)) },
                )
            }
        },
    ) {
        NavDisplay(
            entries = navigation.toEntries(
                entryProvider<NavKey> {
                    entry<ReadingsRoute> {
                        ReadingsScreen(
                            onAddReading = { navigation.navigate(ReadingEditorRoute()) },
                            onOpenReading = { navigation.navigate(ReadingDetailRoute(it)) },
                            deletionRequest = deletionRequest,
                            onDeletionRequestTaken = { deletionRequest = null },
                        )
                    }
                    entry<ReadingDetailRoute> { route ->
                        ReadingDetailScreen(
                            id = route.id,
                            onEdit = { navigation.navigate(ReadingEditorRoute(route.id)) },
                            onDelete = {
                                deletionRequest = route.id
                                navigation.back(from = route)
                            },
                            onDone = { navigation.back(from = route) },
                        )
                    }
                    entry<ReadingEditorRoute> { route ->
                        ReadingEditorScreen(
                            id = route.id,
                            onDone = { navigation.back(from = route) },
                            onManageDevices = { navigation.navigate(DevicesRoute) },
                        )
                    }
                    // Opened from the editor or from Settings, on top of that tab.
                    entry<DevicesRoute> { DevicesScreen(onBack = { navigation.back(from = DevicesRoute) }) }
                    entry<AnalysisRoute> { AnalysisScreen() }
                    entry<ExportRoute> { ExportScreen() }
                    entry<SettingsRoute> { SettingsScreen(onManageDevices = { navigation.navigate(DevicesRoute) }) }
                },
            ),
            onBack = navigation::back,
        )
    }
}

/**
 * One line, shrunk to fit at large font scales instead of breaking inside a word.
 * At most halved, so at font scale 2.0 never smaller than at 1.0; ellipsized beyond that.
 */
@Composable
internal fun NavigationLabel(text: String) {
    val fontSize = LocalTextStyle.current.fontSize
    Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = fontSize / 2, maxFontSize = fontSize),
    )
}
