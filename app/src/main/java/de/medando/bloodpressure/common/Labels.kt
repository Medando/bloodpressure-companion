package de.medando.bloodpressure.common

import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.Guideline
import de.medando.bloodpressure.domain.model.MeasurementSite
import de.medando.bloodpressure.domain.model.Period
import de.medando.bloodpressure.domain.model.TimeOfDay
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@get:StringRes
internal val MeasurementSite.label: Int
    get() = when (this) {
        MeasurementSite.RIGHT_ARM -> R.string.site_right_arm
        MeasurementSite.LEFT_ARM -> R.string.site_left_arm
        MeasurementSite.RIGHT_THIGH -> R.string.site_right_thigh
        MeasurementSite.LEFT_THIGH -> R.string.site_left_thigh
        MeasurementSite.RIGHT_WRIST -> R.string.site_right_wrist
        MeasurementSite.LEFT_WRIST -> R.string.site_left_wrist
        MeasurementSite.RIGHT_ANKLE -> R.string.site_right_ankle
        MeasurementSite.LEFT_ANKLE -> R.string.site_left_ankle
        MeasurementSite.FINGER -> R.string.site_finger
        MeasurementSite.TOE -> R.string.site_toe
        MeasurementSite.INTRA_ARTERIAL -> R.string.site_intra_arterial
    }

@get:StringRes
internal val BodyPosition.label: Int
    get() = when (this) {
        BodyPosition.SITTING -> R.string.position_sitting
        BodyPosition.STANDING -> R.string.position_standing
        BodyPosition.RECLINING -> R.string.position_reclining
        BodyPosition.LYING -> R.string.position_lying
        BodyPosition.LYING_TILTED_LEFT -> R.string.position_lying_tilted_left
    }

@get:StringRes
internal val Category.label: Int
    get() = when (this) {
        Category.LOW -> R.string.category_name_low
        Category.OPTIMAL -> R.string.category_name_optimal
        Category.NON_ELEVATED -> R.string.category_name_non_elevated
        Category.NORMAL -> R.string.category_name_normal
        Category.ELEVATED -> R.string.category_name_elevated
        Category.HIGH_NORMAL -> R.string.category_name_high_normal
        Category.HYPERTENSION -> R.string.category_name_hypertension
        Category.GRADE_1 -> R.string.category_name_grade_1
        Category.GRADE_2 -> R.string.category_name_grade_2
        Category.GRADE_3 -> R.string.category_name_grade_3
        Category.STAGE_1 -> R.string.category_name_stage_1
        Category.STAGE_2 -> R.string.category_name_stage_2
        Category.SEVERE -> R.string.category_name_severe
    }

/**
 * Bands group categories of similar severity across guidelines, e.g. ESH grade 1 and AHA/ACC stage 1 share one,
 * though their thresholds differ. Within a guideline every category has its own band.
 */
@get:ColorRes
internal val Category.band: Int
    get() = when (this) {
        Category.LOW -> R.color.category_low
        Category.OPTIMAL -> R.color.category_optimal
        Category.NON_ELEVATED, Category.NORMAL -> R.color.category_normal
        Category.ELEVATED, Category.HIGH_NORMAL -> R.color.category_elevated
        Category.GRADE_1, Category.STAGE_1 -> R.color.category_raised
        Category.HYPERTENSION, Category.GRADE_2, Category.STAGE_2 -> R.color.category_high
        Category.GRADE_3, Category.SEVERE -> R.color.category_severe
    }

@get:StringRes
internal val Period.label: Int
    get() = when (this) {
        Period.TODAY -> R.string.period_today
        Period.CURRENT_WEEK -> R.string.period_current_week
        Period.LAST_7_DAYS -> R.string.period_last_7_days
        Period.CURRENT_MONTH -> R.string.period_current_month
        Period.LAST_30_DAYS -> R.string.period_last_30_days
        Period.CURRENT_YEAR -> R.string.period_current_year
        Period.LAST_365_DAYS -> R.string.period_last_365_days
        Period.ALL -> R.string.period_all
        Period.CUSTOM -> R.string.period_custom
    }

@get:StringRes
internal val TimeOfDay?.label: Int
    get() = when (this) {
        null -> R.string.time_of_day_all
        TimeOfDay.MORNING -> R.string.time_of_day_morning
        TimeOfDay.AFTERNOON -> R.string.time_of_day_afternoon
        TimeOfDay.EVENING -> R.string.time_of_day_evening
        TimeOfDay.NIGHT -> R.string.time_of_day_night
    }

@get:StringRes
internal val Guideline.label: Int
    get() = when (this) {
        Guideline.ESC_2024 -> R.string.guideline_esc_2024
        Guideline.ESH_2023 -> R.string.guideline_esh_2023
        Guideline.AHA_ACC_2025 -> R.string.guideline_aha_acc_2025
    }

/** Capitalised, as standalone weekday names are lowercase in many languages. */
internal fun DayOfWeek.shortName(locale: Locale): String =
    getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
