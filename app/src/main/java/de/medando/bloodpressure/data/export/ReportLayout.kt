package de.medando.bloodpressure.data.export

/** A piece of a report: kept whole on one page, or a table whose rows may continue on the next pages. */
internal sealed interface ReportBlock {
    data class Whole(val height: Float) : ReportBlock

    /** [titleHeight] is drawn on the first page only, [headerHeight] on every page the table spans. */
    data class Table(val titleHeight: Float, val headerHeight: Float, val rowHeights: List<Float>) : ReportBlock
}

/** Block [block] placed at [top]; for a table, its [rows] on this page, the title too if they start at 0. */
internal data class Placement(val block: Int, val top: Float, val rows: IntRange = IntRange.EMPTY)

/**
 * Places [blocks] in order on pages whose content runs from [top] to [bottom], with [spacing] between blocks.
 * A block that doesn't fit below the previous one starts a new page; a table starts one only if its title, header
 * and first row don't fit, then breaks between rows. A block or row taller than a page is placed anyway, so
 * pagination always ends; callers keep them within a page.
 */
internal fun paginate(
    blocks: List<ReportBlock>,
    top: Float,
    bottom: Float,
    spacing: Float = 0f,
): List<List<Placement>> {
    val pages = mutableListOf(mutableListOf<Placement>())
    var y = top
    // Whether something is on the current page, so a new page would win room.
    var isPageUsed = false
    fun newPage() {
        pages += mutableListOf<Placement>()
        y = top
        isPageUsed = false
    }
    fun fits(height: Float) = y + height <= bottom
    blocks.forEachIndexed { index, block ->
        if (isPageUsed) y += spacing
        when (block) {
            is ReportBlock.Whole -> {
                if (!fits(block.height) && isPageUsed) newPage()
                pages.last() += Placement(index, y)
                y += block.height
                isPageUsed = true
            }
            is ReportBlock.Table -> {
                val firstRow = block.rowHeights.firstOrNull() ?: 0f
                if (!fits(block.titleHeight + block.headerHeight + firstRow) && isPageUsed) newPage()
                var row = 0
                var isFirstSlice = true
                while (isFirstSlice || row < block.rowHeights.size) {
                    val sliceTop = y
                    y += block.headerHeight + if (isFirstSlice) block.titleHeight else 0f
                    val from = row
                    while (row < block.rowHeights.size && (fits(block.rowHeights[row]) || row == from)) {
                        y += block.rowHeights[row]
                        row++
                    }
                    pages.last() += Placement(index, sliceTop, from until row)
                    isPageUsed = true
                    isFirstSlice = false
                    if (row < block.rowHeights.size) newPage()
                }
            }
        }
    }
    return pages
}
