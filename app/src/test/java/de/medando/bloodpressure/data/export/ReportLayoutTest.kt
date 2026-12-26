package de.medando.bloodpressure.data.export

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportLayoutTest {

    private fun whole(height: Float) = ReportBlock.Whole(height)
    private fun table(rows: Int, rowHeight: Float = 10f, title: Float = 20f, header: Float = 10f) =
        ReportBlock.Table(title, header, List(rows) { rowHeight })

    @Test
    fun `blocks that fit share a page, with spacing between them`() {
        val pages = paginate(listOf(whole(30f), whole(40f)), top = 10f, bottom = 110f, spacing = 5f)

        assertEquals(listOf(listOf(Placement(0, 10f), Placement(1, 45f))), pages)
    }

    @Test
    fun `a block that doesn't fit starts the next page`() {
        val pages = paginate(listOf(whole(60f), whole(50f)), top = 10f, bottom = 110f, spacing = 5f)

        assertEquals(listOf(listOf(Placement(0, 10f)), listOf(Placement(1, 10f))), pages)
    }

    @Test
    fun `a block taller than a page is placed anyway`() {
        val pages = paginate(listOf(whole(500f), whole(10f)), top = 0f, bottom = 100f)

        assertEquals(listOf(listOf(Placement(0, 0f)), listOf(Placement(1, 0f))), pages)
    }

    @Test
    fun `table rows continue on the next pages under a repeated header`() {
        // 100 high: title 20 + header 10 + 7 rows on the first page, header 10 + 9 rows on the next.
        val pages = paginate(listOf(table(rows = 20)), top = 0f, bottom = 100f)

        assertEquals(
            listOf(
                listOf(Placement(0, 0f, 0 until 7)),
                listOf(Placement(0, 0f, 7 until 16)),
                listOf(Placement(0, 0f, 16 until 20)),
            ),
            pages,
        )
    }

    @Test
    fun `a table starts below the previous block if its title, header and first row fit`() {
        val pages = paginate(listOf(whole(50f), table(rows = 5)), top = 0f, bottom = 100f)

        assertEquals(
            listOf(listOf(Placement(0, 0f), Placement(1, 50f, 0 until 2)), listOf(Placement(1, 0f, 2 until 5))),
            pages,
        )
    }

    @Test
    fun `a table starts on a new page if its first row wouldn't fit`() {
        val pages = paginate(listOf(whole(65f), table(rows = 2)), top = 0f, bottom = 100f)

        assertEquals(listOf(listOf(Placement(0, 0f)), listOf(Placement(1, 0f, 0 until 2))), pages)
    }

    @Test
    fun `a row taller than a page gets a page of its own`() {
        val blocks = listOf(ReportBlock.Table(0f, 10f, listOf(10f, 200f, 10f)))

        val pages = paginate(blocks, top = 0f, bottom = 100f)

        assertEquals(
            listOf(
                listOf(Placement(0, 0f, 0 until 1)),
                listOf(Placement(0, 0f, 1 until 2)),
                listOf(Placement(0, 0f, 2 until 3)),
            ),
            pages,
        )
    }

    @Test
    fun `a table without rows shows its title and header`() {
        val pages = paginate(listOf(table(rows = 0)), top = 0f, bottom = 100f)

        assertEquals(listOf(listOf(Placement(0, 0f, 0 until 0))), pages)
    }

    @Test
    fun `a block after a table follows its last row`() {
        val pages = paginate(listOf(table(rows = 2), whole(10f)), top = 0f, bottom = 100f, spacing = 5f)

        assertEquals(listOf(listOf(Placement(0, 0f, 0 until 2), Placement(1, 55f))), pages)
    }
}
