package it.csanfilippo.stirpe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import it.csanfilippo.stirpe.layout.ChartCard
import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_WIDTH
import it.csanfilippo.stirpe.layout.LineStyle
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.Sex
import kotlin.math.pow

/**
 * The chart [layout]: drag or scroll to pan, Ctrl+wheel to zoom at the pointer, a click to select a
 * card. Its keys ([chartKey]) are the window's.
 */
@Composable
internal fun ChartView(state: StirpeState, layout: ChartLayout, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current.density
    val painter = remember(layout, fontFamilyResolver, layoutDirection) {
        // Text is measured in chart units, at one pixel per unit, and scales with the chart.
        ChartPainter(layout, TextMeasurer(fontFamilyResolver, Density(1f), layoutDirection, cacheSize = 0))
    }
    // Read while drawing, and moved on when cards were left without their text, so that the
    // next frame measures more of them.
    val textRound = remember(painter) { mutableIntStateOf(0) }
    Canvas(
        modifier
            .testTag(CHART_TAG)
            .clipToBounds()
            .onSizeChanged { state.viewSized(it.width.toFloat(), it.height.toFloat(), density) }
            .focusRequester(focusRequester)
            .focusable()
            .pointerInput(state) {
                detectTapGestures(onTap = { point ->
                    focusRequester.requestFocus()
                    state.tapAt(point.x, point.y)
                })
            }
            .pointerInput(state) {
                detectDragGestures { change, amount ->
                    change.consume()
                    state.panBy(amount.x, amount.y)
                }
            }
            .pointerInput(state) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val change = event.changes.first()
                        val delta = change.scrollDelta
                        val keys = event.keyboardModifiers
                        val step = WHEEL_STEP * density
                        when {
                            keys.isCtrlPressed || keys.isMetaPressed ->
                                state.zoomAt(WHEEL_ZOOM.pow(-delta.y), change.position.x, change.position.y)
                            keys.isShiftPressed && delta.x == 0f -> state.panBy(-delta.y * step, 0f)
                            else -> state.panBy(-delta.x * step, -delta.y * step)
                        }
                        change.consume()
                    }
                }
            },
    ) {
        textRound.intValue
        painter.draw(this, state.viewport, state.selected, state.matchSet, state.currentMatch, ChartColors.Light)
        if (painter.textPending) textRound.intValue++
    }
}

/** The test tag of the chart, for UI tests. */
internal const val CHART_TAG = "chart"

/**
 * Does what [key] does to the chart, at [density] pixels per density-independent one: +/− zoom at
 * the middle, 0 fits, the arrows pan and Escape clears the selection. Says whether it did anything.
 */
internal fun chartKey(state: StirpeState, key: Key, density: Float): Boolean {
    val step = KEY_STEP * density
    when (key) {
        Key.Plus, Key.Equals, Key.NumPadAdd -> state.zoomIn()
        Key.Minus, Key.NumPadSubtract -> state.zoomOut()
        Key.Zero, Key.NumPad0 -> state.fit()
        Key.DirectionLeft -> state.panBy(step, 0f)
        Key.DirectionRight -> state.panBy(-step, 0f)
        Key.DirectionUp -> state.panBy(0f, step)
        Key.DirectionDown -> state.panBy(0f, -step)
        Key.Escape -> state.select(null)
        else -> return false
    }
    return true
}

/** How far one notch of the wheel pans, and one press of an arrow key, in density-independent pixels. */
private const val WHEEL_STEP = 40f
private const val KEY_STEP = 60f

/** How much one notch of the wheel zooms. */
private const val WHEEL_ZOOM = 1.15f

@Immutable
internal data class ChartColors(
    val line: Color,
    val text: Color,
    val secondaryText: Color,
    val border: Color,
    val male: Color,
    val maleFill: Color,
    val female: Color,
    val femaleFill: Color,
    val unknown: Color,
    val unknownFill: Color,
    val selection: Color,
    val match: Color,
    val matchFill: Color,
    val currentMatch: Color,
    val labelBackground: Color,
) {
    companion object {
        val Light = ChartColors(
            line = Color(0xFF6E7781),
            text = Color(0xFF1F2328),
            secondaryText = Color(0xFF59636E),
            border = Color(0xFFC4CBD3),
            male = Color(0xFF3D72B8),
            maleFill = Color(0xFFEDF3FB),
            female = Color(0xFFB8467A),
            femaleFill = Color(0xFFFBEEF4),
            unknown = Color(0xFF8C959F),
            unknownFill = Color(0xFFF3F4F6),
            selection = Color(0xFF1F5FBF),
            match = Color(0xFFD9A400),
            matchFill = Color(0xFFFFF4C2),
            currentMatch = Color(0xFFE06C00),
            labelBackground = Color(0xFFFFFFFF),
        )
    }
}

/**
 * Draws a [ChartLayout]. The lines are built once; the text of each card is measured the first time
 * the card is drawn large enough to read, then kept. Only what is in view is drawn.
 *
 * Measuring text is slow, so a frame measures the text of [TEXT_PER_FRAME] cards at most: zoomed
 * into a crowded part of a large chart, the rest of the cards show their text a frame or two later
 * (see [textPending]) instead of the first frame taking a fraction of a second.
 */
internal class ChartPainter(private val layout: ChartLayout, private val measurer: TextMeasurer) {

    private val paths: List<Path> = layout.lines.map { line ->
        Path().apply {
            moveTo(line.points[0].x, line.points[0].y)
            for (point in line.points.drop(1)) lineTo(point.x, point.y)
        }
    }

    private val bounds: List<Rect> = layout.lines.map { line ->
        Rect(line.points.minOf { it.x }, line.points.minOf { it.y }, line.points.maxOf { it.x }, line.points.maxOf { it.y })
    }

    private class CardText(val givenName: TextLayoutResult, val surname: TextLayoutResult?, val lifeSpan: TextLayoutResult?)

    private val cardTexts = HashMap<IndividualXref, CardText>()
    private val labelTexts = HashMap<Int, TextLayoutResult>()
    private val dagger by lazy { measure("†", DAGGER_STYLE, CARD_WIDTH) }
    private var textBudget = 0

    /** Whether the last frame drew a card in view without its text, for want of time to measure it. */
    var textPending: Boolean = false
        private set

    /** How many cards' text has been measured so far. */
    internal val measuredCards: Int get() = cardTexts.size

    fun draw(
        scope: DrawScope,
        viewport: Viewport,
        selected: IndividualXref?,
        matches: Set<IndividualXref>,
        currentMatch: IndividualXref?,
        colors: ChartColors,
    ) = with(scope) {
        val scale = viewport.scale
        val pixel = 1f / scale
        textBudget = TEXT_PER_FRAME
        textPending = false
        val visible = Rect(viewport.toChartX(0f), viewport.toChartY(0f), viewport.toChartX(size.width), viewport.toChartY(size.height))
        withTransform({
            translate(viewport.offsetX, viewport.offsetY)
            scale(scale, scale, Offset.Zero)
        }) {
            val width = maxOf(1.5f, 1.2f * pixel)
            val stretch = maxOf(1f, pixel)
            val solid = Stroke(width)
            val dashed = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f * stretch, 5f * stretch)))
            val dotted = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * stretch, 3.5f * stretch)))
            for (index in layout.lines.indices) {
                if (!bounds[index].touches(visible)) continue
                val style = when (layout.lines[index].style) {
                    LineStyle.Solid -> solid
                    LineStyle.Dashed -> dashed
                    LineStyle.Dotted -> dotted
                }
                drawPath(paths[index], colors.line, style = style)
            }

            val readable = scale >= TEXT_SCALE
            if (readable) {
                for ((index, label) in layout.labels.withIndex()) {
                    if (label.right < visible.left || label.left > visible.right || label.bottom < visible.top || label.top > visible.bottom) continue
                    val text = labelTexts.getOrPut(index) { measure(label.text, LABEL_STYLE, CARD_WIDTH * 2) }
                    // The box is the room the layout kept clear for the label, so that it hides no one else's line.
                    drawRoundRect(
                        colors.labelBackground,
                        topLeft = Offset(label.left, label.top),
                        size = Size(label.width, label.height),
                        cornerRadius = CornerRadius(3f),
                    )
                    drawText(text, colors.secondaryText, Offset(label.center.x - text.size.width / 2f, label.center.y - text.size.height / 2f))
                }
            }

            for (card in layout.cards) {
                if (card.right < visible.left || card.x > visible.right || card.bottom < visible.top || card.y > visible.bottom) continue
                drawCard(card, readable, pixel, card.individual == selected, card.individual in matches, card.individual == currentMatch, colors)
            }
        }
    }

    private fun DrawScope.drawCard(
        card: ChartCard,
        readable: Boolean,
        pixel: Float,
        selected: Boolean,
        match: Boolean,
        currentMatch: Boolean,
        colors: ChartColors,
    ) {
        val (accent, fill) = when (card.sex) {
            Sex.Male -> colors.male to colors.maleFill
            Sex.Female -> colors.female to colors.femaleFill
            Sex.Unknown -> colors.unknown to colors.unknownFill
        }
        val topLeft = Offset(card.x, card.y)
        val size = Size(CARD_WIDTH, CARD_HEIGHT)
        if (!readable && pixel > DOT_PIXEL) {
            // Too small to see anything but where the card is.
            val color = when {
                selected -> colors.selection
                currentMatch -> colors.currentMatch
                match -> colors.match
                else -> accent
            }
            drawRect(color, topLeft, size)
            return
        }
        val corner = CornerRadius(CORNER)
        drawRoundRect(accent, topLeft, size, corner)
        drawRoundRect(if (match) colors.matchFill else fill, topLeft + Offset(STRIPE, 0f), Size(CARD_WIDTH - STRIPE, CARD_HEIGHT), corner)
        val (border, borderWidth) = when {
            selected -> colors.selection to 3f * maxOf(1f, pixel)
            currentMatch -> colors.currentMatch to 3f * maxOf(1f, pixel)
            match -> colors.match to 2f * maxOf(1f, pixel)
            else -> colors.border to pixel
        }
        drawRoundRect(border, topLeft, size, corner, style = Stroke(borderWidth))
        if (!readable) return

        val text = cardTexts[card.individual] ?: if (textBudget > 0) {
            textBudget--
            val room = CARD_WIDTH - PADDING - STRIPE - DAGGER_ROOM
            CardText(
                givenName = measure(card.givenName, GIVEN_NAME_STYLE, room),
                surname = card.surname.takeIf { it.isNotEmpty() }?.let { measure(it, SURNAME_STYLE, room) },
                lifeSpan = card.lifeSpan.takeIf { it.isNotEmpty() }?.let { measure(it, LIFE_SPAN_STYLE, CARD_WIDTH - PADDING - STRIPE) },
            ).also { cardTexts[card.individual] = it }
        } else {
            textPending = true
            return
        }
        val left = card.x + STRIPE + PADDING
        drawText(text.givenName, colors.text, Offset(left, card.y + 6f))
        text.surname?.let { drawText(it, colors.text, Offset(left, card.y + 25f)) }
        text.lifeSpan?.let { drawText(it, colors.secondaryText, Offset(left, card.y + 44f)) }
        if (card.deceased) drawText(dagger, colors.secondaryText, Offset(card.right - DAGGER_ROOM, card.y + 5f))
    }

    private fun measure(text: String, style: TextStyle, maxWidth: Float): TextLayoutResult = measurer.measure(
        AnnotatedString(text),
        style,
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        constraints = Constraints(maxWidth = maxWidth.toInt()),
    )

    /** Whether a line's bounds, which may have no width or height, meet [other]. */
    private fun Rect.touches(other: Rect): Boolean =
        right >= other.left && left <= other.right && bottom >= other.top && top <= other.bottom

    companion object {
        /** The most cards whose text one frame measures: about 15 ms of work. */
        const val TEXT_PER_FRAME = 40

        /** Below this many pixels per unit, card text is too small to read and is not drawn. */
        const val TEXT_SCALE = 0.4f

        /** Above this many units per pixel, a card is a few pixels wide and is drawn as a plain block. */
        const val DOT_PIXEL = 6f

        const val STRIPE = 5f
        const val PADDING = 8f
        const val CORNER = 6f
        const val DAGGER_ROOM = 16f

        val GIVEN_NAME_STYLE = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        val SURNAME_STYLE = TextStyle(fontSize = 13.sp)
        val LIFE_SPAN_STYLE = TextStyle(fontSize = 11.5.sp)
        val LABEL_STYLE = TextStyle(fontSize = 11.sp)
        val DAGGER_STYLE = TextStyle(fontSize = 13.sp)
    }
}
