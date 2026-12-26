package de.medando.bloodpressure.domain.model

/** Inclusive upper limits: a reading is above the range if either value exceeds its limit. */
data class TargetRange(val maxSystolic: Int, val maxDiastolic: Int) {

    /** Limits below the "low" threshold would put low readings above the range. */
    val isValid: Boolean
        get() = maxSystolic in SYSTOLIC_LIMITS && maxDiastolic in DIASTOLIC_LIMITS && maxDiastolic < maxSystolic

    fun isExceededBy(systolic: Int, diastolic: Int): Boolean = systolic > maxSystolic || diastolic > maxDiastolic

    companion object {
        val SYSTOLIC_LIMITS = LOW_SYSTOLIC..Reading.VALUE_RANGE.last
        val DIASTOLIC_LIMITS = LOW_DIASTOLIC..Reading.VALUE_RANGE.last
    }
}

/** The user's range, else the guideline's default. */
val Settings.effectiveTargetRange: TargetRange
    get() = targetRange ?: guideline.defaultTargetRange

fun Reading.isAboveTarget(range: TargetRange): Boolean = range.isExceededBy(systolic, diastolic)

/** Systolic and diastolic target bands, up from the "low" thresholds, the lowest limits a target range may have. */
fun TargetRange.bands(): List<IntRange> = listOf(
    TargetRange.SYSTOLIC_LIMITS.first..maxSystolic,
    TargetRange.DIASTOLIC_LIMITS.first..maxDiastolic,
)
