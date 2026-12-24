package de.medando.bloodpressure.ui.reading

import androidx.annotation.StringRes
import de.medando.bloodpressure.R
import de.medando.bloodpressure.domain.model.BodyPosition
import de.medando.bloodpressure.domain.model.Category
import de.medando.bloodpressure.domain.model.MeasurementSite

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
        Category.CRISIS -> R.string.category_name_crisis
    }
