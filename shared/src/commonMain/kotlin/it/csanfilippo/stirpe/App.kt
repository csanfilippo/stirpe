package it.csanfilippo.stirpe

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.csanfilippo.stirpe.ui.ChartView
import it.csanfilippo.stirpe.ui.DetailsPanel
import it.csanfilippo.stirpe.ui.GedcomFiles
import it.csanfilippo.stirpe.ui.LoadReportDialog
import it.csanfilippo.stirpe.ui.ReportText
import it.csanfilippo.stirpe.ui.StirpeState
import it.csanfilippo.stirpe.ui.chartKey
import kotlinx.coroutines.launch

/**
 * The Stirpe window's content: a toolbar, the chart with the details of the selected individual
 * beside it, and a status bar. [files] opens files, if the platform can; [startupFile] is opened
 * at once, such as a file given on the command line.
 */
@Composable
fun App(
    state: StirpeState = remember { StirpeState() },
    files: GedcomFiles? = null,
    startupFile: String? = null,
) {
    val scope = rememberCoroutineScope()
    val rootFocus = remember { FocusRequester() }
    val chartFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    var searching by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val open: () -> Unit = {
        if (files != null && state.opening == null) {
            scope.launch { files.choose()?.let { state.open(it, files) } }
        }
    }
    LaunchedEffect(startupFile) {
        if (startupFile != null && files != null) state.open(startupFile, files)
    }
    LaunchedEffect(Unit) { rootFocus.requestFocus() }
    LaunchedEffect(state.document) { if (state.document != null) chartFocus.requestFocus() }

    MaterialTheme(colorScheme = StirpeColors) {
        Surface(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event -> event.type == KeyEventType.KeyDown && shortcut(event, state, open, searchFocus) }
                // The chart's keys work wherever the focus is, such as on a button just clicked,
                // except in the search box, where they edit the text.
                .onKeyEvent { event ->
                    event.type == KeyEventType.KeyDown && !searching && state.document != null && chartKey(state, event.key, density)
                }
                .focusRequester(rootFocus)
                .focusable(),
        ) {
            Column {
                Toolbar(state, files != null, open, searchFocus, chartFocus, onSearching = { searching = it })
                HorizontalDivider()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val document = state.document
                    if (document == null) {
                        NothingOpen(files != null && state.opening == null, open, Modifier.align(Alignment.Center))
                    } else {
                        Row {
                            ChartView(state, state.chart, chartFocus, Modifier.weight(1f).fillMaxHeight())
                            VerticalDivider()
                            DetailsPanel(state, document, Modifier.width(320.dp).fillMaxHeight())
                        }
                    }
                    if (state.opening != null) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
                HorizontalDivider()
                StatusBar(state)
            }
        }

        val document = state.document
        if (state.reportVisible && document != null) LoadReportDialog(document, onDismiss = state::hideReport)
        state.error?.let { error ->
            AlertDialog(
                onDismissRequest = state::dismissError,
                confirmButton = { TextButton(onClick = state::dismissError) { Text("OK") } },
                title = { Text("The file could not be opened") },
                text = { Text(error) },
            )
        }
    }
}

/** The window's keyboard shortcuts, wherever the focus is. */
private fun shortcut(event: KeyEvent, state: StirpeState, open: () -> Unit, searchFocus: FocusRequester): Boolean {
    val command = event.isCtrlPressed || event.isMetaPressed
    when {
        command && event.key == Key.O -> open()
        command && event.key == Key.F -> searchFocus.requestFocus()
        command && (event.key == Key.Equals || event.key == Key.Plus || event.key == Key.NumPadAdd) -> state.zoomIn()
        command && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> state.zoomOut()
        command && (event.key == Key.Zero || event.key == Key.NumPad0) -> state.fit()
        event.key == Key.F3 -> if (event.isShiftPressed) state.previousMatch() else state.nextMatch()
        else -> return false
    }
    return true
}

/**
 * Open, zoom, focus and find, in one row. When the window is narrow, the name of the individual the
 * chart is focused on gives way first, so that every control stays in reach.
 */
@Composable
private fun Toolbar(
    state: StirpeState,
    canOpen: Boolean,
    open: () -> Unit,
    searchFocus: FocusRequester,
    chartFocus: FocusRequester,
    onSearching: (Boolean) -> Unit,
) {
    val hasDocument = state.document != null
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        FilledTonalButton(
            onClick = open,
            enabled = canOpen && state.opening == null,
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) { Text("Open…") }
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = state::fit, enabled = hasDocument) { Text("Fit") }
        SmallButton("−", "Zoom out", state::zoomOut, enabled = hasDocument)
        Text(
            if (hasDocument) "${state.zoomPercent}%" else "",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(48.dp),
        )
        SmallButton("+", "Zoom in", state::zoomIn, enabled = hasDocument)
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { FocusControls(state) }
        SearchField(state, hasDocument, searchFocus, chartFocus, onSearching)
        Text(
            when {
                state.query.isBlank() -> ""
                state.matches.isEmpty() -> "No match"
                else -> "${state.matchIndex + 1} of ${state.matches.size}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(68.dp),
        )
        SmallButton("↑", "Previous match", state::previousMatch, enabled = state.matches.size > 1)
        SmallButton("↓", "Next match", state::nextMatch, enabled = state.matches.size > 1)
    }
}

/** A button of one symbol, such as + or ↑, which [description] names for screen readers. */
@Composable
private fun SmallButton(symbol: String, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.width(40.dp).semantics { contentDescription = description },
    ) { Text(symbol) }
}

/** Switches between the whole tree and the part around one individual, and sets how many generations that part has. */
@Composable
private fun RowScope.FocusControls(state: StirpeState) {
    val focus = state.focus
    if (focus == null) {
        val selected = state.selected
        TextButton(onClick = { selected?.let(state::focusOn) }, enabled = selected != null) { Text("Focus on selected") }
        return
    }
    val name = state.document?.tree?.individual(focus)?.name?.fullName?.ifEmpty { null } ?: "(no name)"
    Text(
        "Around $name",
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false).widthIn(max = 220.dp).padding(start = 8.dp, end = 4.dp),
    )
    SmallButton("−", "Fewer generations", state::fewerGenerations, enabled = state.focusGenerations > 1)
    Text(
        ReportText.count(state.focusGenerations, "generation"),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
    SmallButton("+", "More generations", state::moreGenerations, enabled = state.focusGenerations < StirpeState.MAX_GENERATIONS)
    TextButton(onClick = state::showWholeTree) { Text("Whole tree") }
}

/** Finds by name as you type; Enter shows the next match, Shift+Enter the previous, Escape clears. */
@Composable
private fun SearchField(
    state: StirpeState,
    enabled: Boolean,
    searchFocus: FocusRequester,
    chartFocus: FocusRequester,
    onSearching: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = state.query,
        onValueChange = state::search,
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        modifier = Modifier
            .width(200.dp)
            .onFocusChanged { onSearching(it.isFocused) }
            .focusRequester(searchFocus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter -> if (event.isShiftPressed) state.previousMatch() else state.nextMatch()
                    Key.Escape -> {
                        state.search("")
                        chartFocus.requestFocus()
                    }
                    else -> return@onPreviewKeyEvent false
                }
                true
            },
        decorationBox = { field ->
            Box(
                Modifier
                    .border(1.dp, colors.outline, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                if (state.query.isEmpty()) {
                    Text("Find by name", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                field()
            }
        },
    )
}

@Composable
private fun NothingOpen(canOpen: Boolean, open: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("No family tree open", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = open, enabled = canOpen) { Text("Open a GEDCOM file…") }
        Spacer(Modifier.height(8.dp))
        Text("or press Ctrl+O", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusBar(state: StirpeState) {
    val document = state.document
    Row(
        Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val text = when {
            state.opening != null -> "Opening ${state.opening}…"
            document == null -> "No file open"
            else -> "${document.fileName}: ${ReportText.counts(document)}" +
                document.report.problems.size.let { if (it > 0) ", ${ReportText.count(it, "problem")} while reading" else "" }
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (document != null && state.opening == null) {
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = state::showReport) { Text("Load report", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private val StirpeColors = lightColorScheme(
    primary = Color(0xFF2B5C8F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E3F5),
    onPrimaryContainer = Color(0xFF0F2A47),
    secondaryContainer = Color(0xFFDDE6F1),
    onSecondaryContainer = Color(0xFF1A2E45),
    surface = Color(0xFFFCFCFD),
    surfaceContainerLow = Color(0xFFF5F7F9),
    surfaceContainerHigh = Color(0xFFF0F2F5),
    outline = Color(0xFFAEB7C0),
    outlineVariant = Color(0xFFDCE1E6),
)
