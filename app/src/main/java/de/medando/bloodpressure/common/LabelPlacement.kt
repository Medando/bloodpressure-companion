package de.medando.bloodpressure.common

/** Left edges of labels centred on [centers], each kept within 0 to [width]. */
internal fun labelLefts(centers: List<Float>, labelWidths: List<Float>, width: Float): List<Float> =
    centers.zip(labelWidths) { center, labelWidth ->
        (center - labelWidth / 2f).coerceIn(0f, (width - labelWidth).coerceAtLeast(0f))
    }

/** Whether labels at [lefts] keep at least [gap] between neighbours. */
internal fun labelsFit(lefts: List<Float>, labelWidths: List<Float>, gap: Float): Boolean =
    lefts.indices.drop(1).all { lefts[it] - (lefts[it - 1] + labelWidths[it - 1]) >= gap }
