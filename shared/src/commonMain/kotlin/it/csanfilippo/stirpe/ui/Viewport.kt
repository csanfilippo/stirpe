package it.csanfilippo.stirpe.ui

/**
 * Which part of the chart the screen shows, and how large: the chart point (x, y) is drawn at
 * (x × [scale] + [offsetX], y × [scale] + [offsetY]) screen pixels.
 */
data class Viewport(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    fun toChartX(screenX: Float): Float = (screenX - offsetX) / scale

    fun toChartY(screenY: Float): Float = (screenY - offsetY) / scale

    fun toScreenX(chartX: Float): Float = chartX * scale + offsetX

    fun toScreenY(chartY: Float): Float = chartY * scale + offsetY

    /** Moved by [dx], [dy] screen pixels: the chart follows the pointer that drags it. */
    fun panBy(dx: Float, dy: Float): Viewport = copy(offsetX = offsetX + dx, offsetY = offsetY + dy)

    /**
     * Zoomed by [factor] around the screen point ([x], [y]), which keeps showing the same point of
     * the chart. The scale stays between [minScale] and [maxScale], unless it is already outside
     * them: a chart fitted below [minScale] can be zoomed in, but not further out.
     */
    fun zoomAt(factor: Float, x: Float, y: Float, minScale: Float, maxScale: Float): Viewport {
        val newScale = (scale * factor).coerceIn(minOf(minScale, scale), maxOf(maxScale, scale))
        return Viewport(newScale, x - toChartX(x) * newScale, y - toChartY(y) * newScale)
    }

    /**
     * Showing the chart point ([x], [y]) in the middle of a view [width] by [height], zoomed in to
     * at least [minScale] so that it can be read, but never past [maxScale].
     */
    fun centeredOn(x: Float, y: Float, width: Float, height: Float, minScale: Float, maxScale: Float): Viewport {
        val newScale = maxOf(scale, minScale).coerceAtMost(maxOf(maxScale, scale))
        return Viewport(newScale, width / 2 - x * newScale, height / 2 - y * newScale)
    }

    companion object {
        /** Space left around a fitted chart, in screen pixels. */
        const val MARGIN = 24f

        /**
         * Showing the whole of a chart [chartWidth] by [chartHeight], centred in a view [width] by
         * [height], but never larger than [maxScale].
         */
        fun fit(chartWidth: Float, chartHeight: Float, width: Float, height: Float, maxScale: Float): Viewport {
            if (chartWidth <= 0f || chartHeight <= 0f) return Viewport(maxScale, MARGIN, MARGIN)
            val room = { size: Float -> maxOf(size - 2 * MARGIN, size / 2, 1f) }
            val scale = minOf(room(width) / chartWidth, room(height) / chartHeight, maxScale)
            return Viewport(scale, (width - chartWidth * scale) / 2, (height - chartHeight * scale) / 2)
        }
    }
}
