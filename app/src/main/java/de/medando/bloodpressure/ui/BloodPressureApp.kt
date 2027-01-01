package de.medando.bloodpressure.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import de.medando.bloodpressure.ui.analysis.AnalysisScreen
import de.medando.bloodpressure.ui.device.DevicesScreen
import de.medando.bloodpressure.ui.export.ExportScreen
import de.medando.bloodpressure.ui.help.HelpScreen
import de.medando.bloodpressure.ui.navigation.AnalysisRoute
import de.medando.bloodpressure.ui.navigation.DevicesRoute
import de.medando.bloodpressure.ui.navigation.ExportRoute
import de.medando.bloodpressure.ui.navigation.HelpRoute
import de.medando.bloodpressure.ui.navigation.ReadingDetailRoute
import de.medando.bloodpressure.ui.navigation.ReadingEditorRoute
import de.medando.bloodpressure.ui.navigation.ReadingsRoute
import de.medando.bloodpressure.ui.navigation.SettingsRoute
import de.medando.bloodpressure.ui.navigation.TopLevelDestination
import de.medando.bloodpressure.ui.navigation.rememberNavigationState
import de.medando.bloodpressure.ui.navigation.toEntries
import de.medando.bloodpressure.ui.reading.detail.ReadingDetailScreen
import de.medando.bloodpressure.ui.reading.editor.ReadingEditorScreen
import de.medando.bloodpressure.ui.reading.editor.rememberOpenEditor
import de.medando.bloodpressure.ui.reading.list.ReadingsScreen
import de.medando.bloodpressure.ui.settings.SettingsScreen

/** [newReadingRequested] asks for the editor from outside the app, e.g. from the widget. */
@Composable
fun BloodPressureApp(
    newReadingRequested: Boolean,
    onNewReadingRequestTaken: () -> Unit,
) {
    val navigation = rememberNavigationState()
    val openEditor = rememberOpenEditor()
    val currentOnNewReadingRequestTaken by rememberUpdatedState(onNewReadingRequestTaken)
    LaunchedEffect(newReadingRequested) {
        if (newReadingRequested) {
            navigation.openNewReading(keepOpenEditor = openEditor.hasInput)
            currentOnNewReadingRequestTaken()
        }
    }
    // Hidden on detail screens.
    val layoutType = if (navigation.isAtTopLevel) {
        navigationSuiteType(currentWindowAdaptiveInfoV2())
    } else {
        NavigationSuiteType.None
    }

    // Navigation result: the detail screen hands a deletion to the list, which deletes with undo.
    var deletionRequest by rememberSaveable { mutableStateOf<Long?>(null) }

    val openHelp = { navigation.navigate(HelpRoute) }

    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                item(
                    selected = destination == navigation.topLevel,
                    onClick = { navigation.select(destination) },
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = {
                        NavigationLabel(
                            text = stringResource(destination.label),
                            inRail = layoutType == NavigationSuiteType.NavigationRail,
                        )
                    },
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
                            onOpenHelp = openHelp,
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
                            openEditor = openEditor,
                        )
                    }
                    // Opened from the editor or from Settings, on top of that tab.
                    entry<DevicesRoute> { DevicesScreen(onBack = { navigation.back(from = DevicesRoute) }) }
                    // Opened from any tab's top bar, on top of that tab.
                    entry<HelpRoute> { HelpScreen(onBack = { navigation.back(from = HelpRoute) }) }
                    entry<AnalysisRoute> { AnalysisScreen(onOpenHelp = openHelp) }
                    entry<ExportRoute> { ExportScreen(onOpenHelp = openHelp) }
                    entry<SettingsRoute> {
                        SettingsScreen(
                            onManageDevices = { navigation.navigate(DevicesRoute) },
                            onOpenHelp = openHelp,
                        )
                    }
                },
            ),
            onBack = navigation::back,
        )
    }
}

/**
 * Bar on phones in portrait, rail on larger windows and wherever the height is compact
 * (phones in landscape), where the default would keep the bar.
 */
internal fun navigationSuiteType(adaptiveInfo: WindowAdaptiveInfo): NavigationSuiteType =
    if (adaptiveInfo.windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)) {
        NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo)
    } else {
        NavigationSuiteType.NavigationRail
    }

/** Room for the longest label (DE "Einstellungen") at its smallest size, without ellipsis. */
private val RAIL_LABEL_MAX_WIDTH = 96.dp

/**
 * Largest font scale for rail labels, so four items fit the height of a phone in landscape.
 * Approximate: with nonlinear font scaling the actual size can differ a little.
 */
private const val RAIL_LABEL_MAX_FONT_SCALE = 1.5f

/**
 * One line, shrunk to fit at large font scales instead of breaking inside a word.
 * At most halved, so at font scale 2.0 never smaller than at 1.0; ellipsized beyond that.
 * The rail would grow with its labels in both directions: in every rail (tablets too) they are
 * capped in width and size, and the line height follows the text size.
 */
@Composable
internal fun NavigationLabel(text: String, inRail: Boolean = false) {
    val style = LocalTextStyle.current
    val fontSize = style.fontSize
    val minFontSize = fontSize / 2
    // Both in sp, so their ratio gives the line height in em; otherwise the style stays as it is.
    val labelStyle = if (inRail && style.lineHeight.isSp && fontSize.isSp) {
        style.copy(lineHeight = (style.lineHeight.value / fontSize.value).em)
    } else {
        style
    }
    val fontScale = LocalDensity.current.fontScale
    val maxFontSize = if (inRail && fontScale > RAIL_LABEL_MAX_FONT_SCALE) {
        (fontSize * (RAIL_LABEL_MAX_FONT_SCALE / fontScale)).value.coerceAtLeast(minFontSize.value).sp
    } else {
        fontSize
    }
    Text(
        text = text,
        modifier = if (inRail) Modifier.widthIn(max = RAIL_LABEL_MAX_WIDTH) else Modifier,
        style = labelStyle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minFontSize, maxFontSize = maxFontSize),
    )
}
