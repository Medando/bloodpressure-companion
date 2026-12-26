package de.medando.bloodpressure.ui.reading.list

import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.categories
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryBandTest {

    private val severityOrder = listOf(
        R.color.category_low, R.color.category_optimal, R.color.category_normal, R.color.category_elevated,
        R.color.category_raised, R.color.category_high, R.color.category_severe,
    )

    @Test
    fun `every category of a guideline has its own band, in severity order`() {
        for (guideline in Guideline.entries) {
            val bands = guideline.categories.map { it.band }
            assertEquals(guideline.name, bands.sortedBy(severityOrder::indexOf).distinct(), bands)
        }
    }
}
