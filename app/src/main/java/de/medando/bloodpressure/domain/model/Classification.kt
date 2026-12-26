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

/** Only meaningful together with a [Guideline]; ordered by [Guideline.categories], not by ordinal. */
enum class Category {
    LOW,
    OPTIMAL, NON_ELEVATED, NORMAL, ELEVATED, HIGH_NORMAL,
    HYPERTENSION, GRADE_1, GRADE_2, GRADE_3,
    STAGE_1, STAGE_2, SEVERE,
}

/** Which values a category is evaluated on. */
enum class ClassificationBasis { SYSTOLIC, DIASTOLIC, BOTH }

/** This guideline's categories from lowest to highest pressure, [Category.LOW] first. */
val Guideline.categories: List<Category>
    get() = listOf(LOW) + scale.map { it.category }.filter { it != LOW }

/**
 * Systolic and diastolic are categorized separately; with [ClassificationBasis.BOTH] the more severe wins.
 * [Category.LOW] (below 90 systolic or 60 diastolic) outranks the normal categories but no raised one,
 * so a low value never hides a high one.
 */
fun Guideline.categorize(
    systolic: Int,
    diastolic: Int,
    basis: ClassificationBasis = ClassificationBasis.BOTH,
): Category {
    val severities = buildList {
        if (basis != ClassificationBasis.DIASTOLIC) add(scale.severityOf(systolic, LOW_SYSTOLIC, Band::systolicFrom))
        if (basis != ClassificationBasis.SYSTOLIC) add(scale.severityOf(diastolic, LOW_DIASTOLIC, Band::diastolicFrom))
    }
    return scale[severities.max()].category
}

fun Reading.category(guideline: Guideline, basis: ClassificationBasis = ClassificationBasis.BOTH): Category =
    guideline.categorize(systolic, diastolic, basis)

/**
 * The highest values still in this guideline's "normal" category, each axis on its own,
 * e.g. 119/69 for ESC 2024 (non-elevated <120/<70).
 */
val Guideline.defaultTargetRange: TargetRange
    get() {
        val above = scale.drop(scale.indexOfFirst { it.category == normalCategory } + 1)
        return TargetRange(
            maxSystolic = above.firstNotNullOf(Band::systolicFrom) - 1,
            maxDiastolic = above.firstNotNullOf(Band::diastolicFrom) - 1,
        )
    }

private val Guideline.normalCategory: Category
    get() = when (this) {
        Guideline.ESC_2024 -> NON_ELEVATED
        Guideline.ESH_2023, Guideline.AHA_ACC_2025 -> NORMAL
    }

/** Inclusive lower bounds; `null` if the category isn't reached on that axis alone. */
private class Band(val category: Category, val systolicFrom: Int?, val diastolicFrom: Int?)

internal const val LOW_SYSTOLIC = 90
internal const val LOW_DIASTOLIC = 60
private val LOW_BAND = Band(LOW, null, null)

private fun List<Band>.severityOf(value: Int, lowBelow: Int, from: (Band) -> Int?): Int =
    if (value < lowBelow) indexOf(LOW_BAND) else indexOfLast { band -> from(band)?.let { value >= it } == true }

/** Ascending severity. */
private val Guideline.scale: List<Band>
    get() = when (this) {
        Guideline.ESC_2024 -> ESC_2024_SCALE
        Guideline.ESH_2023 -> ESH_2023_SCALE
        Guideline.AHA_ACC_2025 -> AHA_ACC_2025_SCALE
    }

// 2024 ESC Guidelines, Table 5 (office BP)
private val ESC_2024_SCALE = listOf(
    Band(NON_ELEVATED, 0, 0),
    LOW_BAND,
    Band(ELEVATED, 120, 70),
    Band(HYPERTENSION, 140, 90),
)

// 2023 ESH Guidelines, classification of office BP
private val ESH_2023_SCALE = listOf(
    Band(OPTIMAL, 0, 0),
    Band(NORMAL, 120, 80),
    LOW_BAND,
    Band(HIGH_NORMAL, 130, 85),
    Band(GRADE_1, 140, 90),
    Band(GRADE_2, 160, 100),
    Band(GRADE_3, 180, 110),
)

// 2025 AHA/ACC Guideline, BP categories (office BP); severe hypertension: >180 and/or >120
private val AHA_ACC_2025_SCALE = listOf(
    Band(NORMAL, 0, 0),
    LOW_BAND,
    Band(ELEVATED, 120, null),
    Band(STAGE_1, 130, 80),
    Band(STAGE_2, 140, 90),
    Band(SEVERE, 181, 121),
)
