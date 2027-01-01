package de.medando.bloodpressure.domain.model

import de.medando.bloodpressure.domain.model.Category.ELEVATED
import de.medando.bloodpressure.domain.model.Category.GRADE_1
import de.medando.bloodpressure.domain.model.Category.GRADE_2
import de.medando.bloodpressure.domain.model.Category.GRADE_3
import de.medando.bloodpressure.domain.model.Category.HIGH_NORMAL
import de.medando.bloodpressure.domain.model.Category.HYPERTENSION
import de.medando.bloodpressure.domain.model.Category.LOW
import de.medando.bloodpressure.domain.model.Category.NON_ELEVATED
import de.medando.bloodpressure.domain.model.Category.NORMAL
import de.medando.bloodpressure.domain.model.Category.OPTIMAL
import de.medando.bloodpressure.domain.model.Category.SEVERE
import de.medando.bloodpressure.domain.model.Category.STAGE_1
import de.medando.bloodpressure.domain.model.Category.STAGE_2
import de.medando.bloodpressure.domain.model.ClassificationBasis.DIASTOLIC
import de.medando.bloodpressure.domain.model.ClassificationBasis.SYSTOLIC
import de.medando.bloodpressure.domain.model.Guideline.AHA_ACC_2025
import de.medando.bloodpressure.domain.model.Guideline.ESC_2024
import de.medando.bloodpressure.domain.model.Guideline.ESH_2023
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant

class ClassificationTest {

    @Test
    fun `ESC 2024 systolic boundaries`() = ESC_2024.assertSystolic(
        0 to LOW, 89 to LOW, 90 to NON_ELEVATED, 119 to NON_ELEVATED, 120 to ELEVATED,
        139 to ELEVATED, 140 to HYPERTENSION, 300 to HYPERTENSION,
    )

    @Test
    fun `ESC 2024 diastolic boundaries`() = ESC_2024.assertDiastolic(
        0 to LOW, 59 to LOW, 60 to NON_ELEVATED, 69 to NON_ELEVATED, 70 to ELEVATED,
        89 to ELEVATED, 90 to HYPERTENSION, 300 to HYPERTENSION,
    )

    @Test
    fun `ESH 2023 systolic boundaries`() = ESH_2023.assertSystolic(
        89 to LOW, 90 to OPTIMAL, 119 to OPTIMAL, 120 to NORMAL, 129 to NORMAL, 130 to HIGH_NORMAL,
        139 to HIGH_NORMAL, 140 to GRADE_1, 159 to GRADE_1, 160 to GRADE_2, 179 to GRADE_2, 180 to GRADE_3,
    )

    @Test
    fun `ESH 2023 diastolic boundaries`() = ESH_2023.assertDiastolic(
        59 to LOW, 60 to OPTIMAL, 79 to OPTIMAL, 80 to NORMAL, 84 to NORMAL, 85 to HIGH_NORMAL,
        89 to HIGH_NORMAL, 90 to GRADE_1, 99 to GRADE_1, 100 to GRADE_2, 109 to GRADE_2, 110 to GRADE_3,
    )

    @Test
    fun `AHA ACC 2025 systolic boundaries`() = AHA_ACC_2025.assertSystolic(
        89 to LOW, 90 to NORMAL, 119 to NORMAL, 120 to ELEVATED, 129 to ELEVATED, 130 to STAGE_1,
        139 to STAGE_1, 140 to STAGE_2, 180 to STAGE_2, 181 to SEVERE,
    )

    @Test
    fun `AHA ACC 2025 diastolic boundaries, elevated is systolic only`() = AHA_ACC_2025.assertDiastolic(
        59 to LOW, 60 to NORMAL, 79 to NORMAL, 80 to STAGE_1, 89 to STAGE_1, 90 to STAGE_2,
        120 to STAGE_2, 121 to SEVERE,
    )

    @Test
    fun `the worse of systolic and diastolic wins`() {
        assertEquals(ELEVATED, ESC_2024.categorize(110, 75))
        assertEquals(HYPERTENSION, ESC_2024.categorize(125, 95))
        assertEquals(NORMAL, ESH_2023.categorize(125, 70))
        assertEquals(GRADE_3, ESH_2023.categorize(150, 112))
        assertEquals(GRADE_2, ESH_2023.categorize(165, 85))
        assertEquals(STAGE_1, AHA_ACC_2025.categorize(125, 80))
        assertEquals(ELEVATED, AHA_ACC_2025.categorize(125, 79))
        assertEquals(SEVERE, AHA_ACC_2025.categorize(150, 121))
        assertEquals(SEVERE, AHA_ACC_2025.categorize(181, 70))
    }

    @Test
    fun `low on one axis outranks normal on the other`() {
        assertEquals(LOW, ESC_2024.categorize(85, 65))
        assertEquals(LOW, ESC_2024.categorize(110, 55))
        assertEquals(LOW, ESH_2023.categorize(85, 84))
        assertEquals(LOW, ESH_2023.categorize(129, 55))
        assertEquals(LOW, AHA_ACC_2025.categorize(85, 79))
        assertEquals(LOW, AHA_ACC_2025.categorize(85, 55))
    }

    @Test
    fun `raised on one axis outranks low on the other`() {
        assertEquals(ELEVATED, ESC_2024.categorize(85, 70))
        assertEquals(ELEVATED, ESC_2024.categorize(120, 55))
        assertEquals(HYPERTENSION, ESC_2024.categorize(150, 55))
        assertEquals(HIGH_NORMAL, ESH_2023.categorize(85, 85))
        assertEquals(HIGH_NORMAL, ESH_2023.categorize(130, 55))
        assertEquals(GRADE_1, ESH_2023.categorize(145, 55))
        assertEquals(ELEVATED, AHA_ACC_2025.categorize(120, 55))
        assertEquals(STAGE_1, AHA_ACC_2025.categorize(85, 80))
        assertEquals(STAGE_2, AHA_ACC_2025.categorize(150, 55))
    }

    @Test
    fun `single axis ignores the other value`() {
        assertEquals(HYPERTENSION, ESC_2024.categorize(150, 55, SYSTOLIC))
        assertEquals(LOW, ESC_2024.categorize(150, 55, DIASTOLIC))
        assertEquals(OPTIMAL, ESH_2023.categorize(110, 120, SYSTOLIC))
        assertEquals(GRADE_3, ESH_2023.categorize(110, 120, DIASTOLIC))
        assertEquals(ELEVATED, AHA_ACC_2025.categorize(125, 85, SYSTOLIC))
        assertEquals(STAGE_1, AHA_ACC_2025.categorize(125, 85, DIASTOLIC))
    }

    @Test
    fun `categories are ordered by pressure, low first`() {
        assertEquals(listOf(LOW, NON_ELEVATED, ELEVATED, HYPERTENSION), ESC_2024.categories)
        assertEquals(listOf(LOW, OPTIMAL, NORMAL, HIGH_NORMAL, GRADE_1, GRADE_2, GRADE_3), ESH_2023.categories)
        assertEquals(listOf(LOW, NORMAL, ELEVATED, STAGE_1, STAGE_2, SEVERE), AHA_ACC_2025.categories)
    }

    @Test
    fun `every category a guideline yields is one of its categories`() {
        Guideline.entries.forEach { guideline ->
            val yielded = ClassificationBasis.entries.flatMap { basis ->
                Reading.VALUE_RANGE.flatMap { sys ->
                    Reading.VALUE_RANGE.step(5).map { dia -> guideline.categorize(sys, dia, basis) }
                }
            }.toSet()
            assertEquals(guideline.name, guideline.categories.toSet(), yielded)
        }
    }

    @Test
    fun `default guideline is ESC 2024`() {
        assertEquals(ESC_2024, Settings().guideline)
    }

    @Test
    fun `reading is categorized by the given guideline`() {
        val reading = Reading(measuredAt = Instant.EPOCH, systolic = 135, diastolic = 82, pulse = 70)
        assertEquals(ELEVATED, reading.category(ESC_2024))
        assertEquals(HIGH_NORMAL, reading.category(ESH_2023))
        assertEquals(STAGE_1, reading.category(AHA_ACC_2025))
        assertEquals(STAGE_1, reading.category(AHA_ACC_2025, SYSTOLIC))
        assertEquals(NORMAL, reading.category(ESH_2023, DIASTOLIC))
    }

    @Test
    fun `limits list every category in order`() {
        Guideline.entries.forEach { guideline ->
            assertEquals(guideline.name, guideline.categories, guideline.categoryLimits.map { it.category })
        }
    }

    @Test
    fun `limits of AHA ACC 2025, elevated has no diastolic range of its own`() {
        assertEquals(
            listOf(
                CategoryLimits(LOW, ValueLimits(null, 89), ValueLimits(null, 59), needsBoth = false),
                CategoryLimits(NORMAL, ValueLimits(90, 119), ValueLimits(60, 79), needsBoth = true),
                CategoryLimits(ELEVATED, ValueLimits(120, 129), ValueLimits(null, 79), needsBoth = true),
                CategoryLimits(STAGE_1, ValueLimits(130, 139), ValueLimits(80, 89), needsBoth = false),
                CategoryLimits(STAGE_2, ValueLimits(140, 180), ValueLimits(90, 120), needsBoth = false),
                CategoryLimits(SEVERE, ValueLimits(181, null), ValueLimits(121, null), needsBoth = false),
            ),
            AHA_ACC_2025.categoryLimits,
        )
    }

    @Test
    fun `limits agree with categorize at their bounds`() = Guideline.entries.forEach { guideline ->
        guideline.categoryLimits.forEach { limits ->
            val name = "$guideline $limits"
            fun check(axis: ValueLimits, categorize: (Int) -> Category) {
                listOfNotNull(axis.from, axis.to).forEach { assertEquals(name, limits.category, categorize(it)) }
                axis.from?.let { assertNotEquals(name, limits.category, categorize(it - 1)) }
                axis.to?.let { assertNotEquals(name, limits.category, categorize(it + 1)) }
            }
            check(limits.systolic) { guideline.categorize(it, 300, SYSTOLIC) }
            // Without a range of its own, the axis only has an upper limit for the combined category.
            if (limits.category != LOW && limits.diastolic.from == null) {
                check(limits.diastolic) { guideline.categorize(limits.systolic.from!!, it) }
            } else {
                check(limits.diastolic) { guideline.categorize(300, it, DIASTOLIC) }
            }
        }
    }

    @Test
    fun `limits read as a table give the category of every reading`() = Guideline.entries.forEach { guideline ->
        val table = guideline.categoryLimits
        for (sys in Reading.VALUE_RANGE) for (dia in Reading.VALUE_RANGE) {
            val matching = table.filter {
                val systolic = sys in it.systolic
                val diastolic = dia in it.diastolic
                if (it.needsBoth) systolic && diastolic else systolic || diastolic
            }.map { it.category }
            val category = guideline.categorize(sys, dia)
            // Low is first in the table but outranks ESH normal.
            val expected = if (LOW in matching && matching.last() == NORMAL) LOW else matching.last()
            assertEquals("$guideline $sys/$dia", expected, category)
        }
    }

    private operator fun ValueLimits.contains(value: Int) = value >= (from ?: 0) && value <= (to ?: Int.MAX_VALUE)

    /** Checks the systolic-only result and, with a normal diastolic, the combined one. */
    private fun Guideline.assertSystolic(vararg expected: Pair<Int, Category>) = expected.forEach { (sys, category) ->
        assertEquals("$name $sys", category, categorize(sys, 300, SYSTOLIC))
        assertEquals("$name $sys/65", category, categorize(sys, 65))
    }

    /** Checks the diastolic-only result and, with a normal systolic, the combined one. */
    private fun Guideline.assertDiastolic(vararg expected: Pair<Int, Category>) = expected.forEach { (dia, category) ->
        assertEquals("$name $dia", category, categorize(0, dia, DIASTOLIC))
        assertEquals("$name 100/$dia", category, categorize(100, dia))
    }
}
