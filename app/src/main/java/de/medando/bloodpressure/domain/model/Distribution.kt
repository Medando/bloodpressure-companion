package de.medando.bloodpressure.domain.model

/** Readings in one category; [percent] is of all readings in the [Distribution]. */
data class CategoryShare(val category: Category, val count: Int, val percent: Int)

/** Empty without readings, else a share per category of the guideline, empty ones included, in its order. */
data class Distribution(val shares: List<CategoryShare> = emptyList()) {
    val total: Int get() = shares.sumOf { it.count }

    companion object {
        /**
         * Percentages are rounded half up to whole numbers on their own: equal counts get equal ones, but together
         * they may miss 100 by a few, and a category with few readings may get 0.
         */
        fun of(readings: List<Reading>, guideline: Guideline, basis: ClassificationBasis): Distribution {
            if (readings.isEmpty()) return Distribution()
            val counts = readings.groupingBy { it.category(guideline, basis) }.eachCount()
            val total = readings.size
            return Distribution(
                guideline.categories.map { category ->
                    val count = counts[category] ?: 0
                    CategoryShare(category, count, (count * 100 + total / 2) / total)
                },
            )
        }
    }
}

val ClassificationBasis.considersSystolic: Boolean get() = this != ClassificationBasis.DIASTOLIC
val ClassificationBasis.considersDiastolic: Boolean get() = this != ClassificationBasis.SYSTOLIC

/** The basis considering the given values; `null` for neither, as at least one is needed. */
fun classificationBasis(systolic: Boolean, diastolic: Boolean): ClassificationBasis? = when {
    systolic && diastolic -> ClassificationBasis.BOTH
    systolic -> ClassificationBasis.SYSTOLIC
    diastolic -> ClassificationBasis.DIASTOLIC
    else -> null
}
