package de.medando.bloodpressure.domain.model

import de.medando.bloodpressure.domain.model.Category.CRISIS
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
import de.medando.bloodpressure.domain.model.Category.STAGE_1
import de.medando.bloodpressure.domain.model.Category.STAGE_2
import de.medando.bloodpressure.domain.model.ClassificationBasis.BOTH
import de.medando.bloodpressure.domain.model.ClassificationBasis.DIASTOLIC
import de.medando.bloodpressure.domain.model.ClassificationBasis.SYSTOLIC
import de.medando.bloodpressure.domain.model.Guideline.ACC_AHA_2017
import de.medando.bloodpressure.domain.model.Guideline.ESC_2024
import de.medando.bloodpressure.domain.model.Guideline.ESH_2023
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class DistributionTest {

    private fun reading(systolic: Int, diastolic: Int) =
        Reading(measuredAt = Instant.EPOCH, systolic = systolic, diastolic = diastolic, pulse = 70)

    private fun readings(count: Int, systolic: Int, diastolic: Int) = List(count) { reading(systolic, diastolic) }

    private fun Distribution.counts() = shares.associate { it.category to it.count }
    private fun Distribution.percents() = shares.associate { it.category to it.percent }

    // Systolic elevated, diastolic hypertension, and the other way round, under ESC 2024.
    private val mixed = listOf(reading(130, 95), reading(150, 75), reading(110, 65))

    @Test
    fun `no readings give no shares`() {
        val distribution = Distribution.of(emptyList(), ESC_2024, BOTH)

        assertEquals(Distribution(), distribution)
        assertEquals(0, distribution.total)
    }

    @Test
    fun `every category of the guideline is listed in its order, empty ones too`() {
        listOf(
            ESC_2024 to listOf(LOW, NON_ELEVATED, ELEVATED, HYPERTENSION),
            ESH_2023 to listOf(LOW, OPTIMAL, NORMAL, HIGH_NORMAL, GRADE_1, GRADE_2, GRADE_3),
            ACC_AHA_2017 to listOf(LOW, NORMAL, ELEVATED, STAGE_1, STAGE_2, CRISIS),
        ).forEach { (guideline, categories) ->
            val distribution = Distribution.of(listOf(reading(125, 82)), guideline, BOTH)

            assertEquals(categories, distribution.shares.map { it.category })
            assertEquals(1, distribution.total)
        }
    }

    @Test
    fun `both counts the more severe value`() {
        assertEquals(
            mapOf(LOW to 0, NON_ELEVATED to 1, ELEVATED to 0, HYPERTENSION to 2),
            Distribution.of(mixed, ESC_2024, BOTH).counts(),
        )
    }

    @Test
    fun `systolic and diastolic count only their own value`() {
        assertEquals(
            mapOf(LOW to 0, NON_ELEVATED to 1, ELEVATED to 1, HYPERTENSION to 1),
            Distribution.of(mixed, ESC_2024, SYSTOLIC).counts(),
        )
        assertEquals(
            mapOf(LOW to 0, NON_ELEVATED to 1, ELEVATED to 1, HYPERTENSION to 1),
            Distribution.of(mixed, ESC_2024, DIASTOLIC).counts(),
        )
        // Low diastolic only.
        val low = listOf(reading(125, 55))
        assertEquals(0, Distribution.of(low, ESC_2024, SYSTOLIC).counts()[LOW])
        assertEquals(1, Distribution.of(low, ESC_2024, DIASTOLIC).counts()[LOW])
        assertEquals(0, Distribution.of(low, ESC_2024, BOTH).counts()[LOW])
    }

    @Test
    fun `counts follow the guideline`() {
        val readings = listOf(reading(125, 82), reading(165, 85), reading(185, 95), reading(85, 55))

        assertEquals(
            mapOf(LOW to 1, OPTIMAL to 0, NORMAL to 1, HIGH_NORMAL to 0, GRADE_1 to 0, GRADE_2 to 1, GRADE_3 to 1),
            Distribution.of(readings, ESH_2023, BOTH).counts(),
        )
        assertEquals(
            mapOf(LOW to 1, NORMAL to 0, ELEVATED to 0, STAGE_1 to 1, STAGE_2 to 1, CRISIS to 1),
            Distribution.of(readings, ACC_AHA_2017, BOTH).counts(),
        )
        assertEquals(
            mapOf(LOW to 1, NORMAL to 0, ELEVATED to 1, STAGE_1 to 0, STAGE_2 to 1, CRISIS to 1),
            Distribution.of(readings, ACC_AHA_2017, SYSTOLIC).counts(),
        )
    }

    @Test
    fun `exact percentages are kept`() {
        val readings = readings(1, 85, 55) + readings(1, 110, 65) + readings(2, 150, 95)

        assertEquals(
            mapOf(LOW to 25, NON_ELEVATED to 25, ELEVATED to 0, HYPERTENSION to 50),
            Distribution.of(readings, ESC_2024, BOTH).percents(),
        )
    }

    @Test
    fun `percentages are rounded half up on their own`() {
        // 14.29 %, 28.57 %, 57.14 %.
        val sevenths = readings(1, 110, 65) + readings(2, 130, 75) + readings(4, 150, 95)
        assertEquals(
            mapOf(LOW to 0, NON_ELEVATED to 14, ELEVATED to 29, HYPERTENSION to 57),
            Distribution.of(sevenths, ESC_2024, BOTH).percents(),
        )

        // 0.5 % and 99.5 %.
        val halves = readings(1, 150, 95) + readings(199, 110, 65)
        assertEquals(
            mapOf(LOW to 0, NON_ELEVATED to 100, ELEVATED to 0, HYPERTENSION to 1),
            Distribution.of(halves, ESC_2024, BOTH).percents(),
        )
    }

    @Test
    fun `equal counts get equal percentages, even if they miss 100`() {
        // 33.33 % each.
        val thirds = readings(1, 85, 55) + readings(1, 110, 65) + readings(1, 150, 95)
        assertEquals(
            mapOf(LOW to 33, NON_ELEVATED to 33, ELEVATED to 0, HYPERTENSION to 33),
            Distribution.of(thirds, ESC_2024, BOTH).percents(),
        )

        // 14.29 % and 28.57 % three times.
        val sevenths = readings(1, 85, 55) + readings(2, 110, 65) + readings(2, 130, 75) + readings(2, 150, 95)
        assertEquals(
            mapOf(LOW to 14, NON_ELEVATED to 29, ELEVATED to 29, HYPERTENSION to 29),
            Distribution.of(sevenths, ESC_2024, BOTH).percents(),
        )
    }

    @Test
    fun `a category with few readings may round down to 0 percent`() {
        // 0.4 %.
        val readings = readings(1, 150, 95) + readings(249, 110, 65)

        val distribution = Distribution.of(readings, ESC_2024, BOTH)
        assertEquals(0, distribution.percents()[HYPERTENSION])
        assertEquals(1, distribution.counts()[HYPERTENSION])
    }

    @Test
    fun `basis considers systolic, diastolic or both`() {
        assertTrue(BOTH.considersSystolic && BOTH.considersDiastolic)
        assertTrue(SYSTOLIC.considersSystolic)
        assertFalse(SYSTOLIC.considersDiastolic)
        assertFalse(DIASTOLIC.considersSystolic)
        assertTrue(DIASTOLIC.considersDiastolic)
    }

    @Test
    fun `basis needs at least one value`() {
        assertEquals(BOTH, classificationBasis(systolic = true, diastolic = true))
        assertEquals(SYSTOLIC, classificationBasis(systolic = true, diastolic = false))
        assertEquals(DIASTOLIC, classificationBasis(systolic = false, diastolic = true))
        assertNull(classificationBasis(systolic = false, diastolic = false))
    }
}
