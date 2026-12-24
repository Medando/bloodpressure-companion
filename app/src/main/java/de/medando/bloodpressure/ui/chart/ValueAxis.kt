package de.medando.bloodpressure.ui.chart

/** Evenly spaced round ticks; the first and last bound the axis. */
data class ValueAxis(val ticks: List<Int>) {
    val start: Int get() = ticks.first()
    val end: Int get() = ticks.last()

    /** Where [value] lies from [start] (0) to [end] (1). */
    fun fraction(value: Int): Float = (value - start).toFloat() / (end - start)

    companion object {
        /** The fewest ticks covering [min] to [max], at most [maxTicks], spaced 1, 2 or 5 times a power of ten. */
        fun covering(min: Int, max: Int, maxTicks: Int = 6): ValueAxis {
            require(min <= max && maxTicks >= 2)
            val step = generateSequence(1) { it * 10 }
                .flatMap { magnitude -> sequenceOf(1, 2, 5).map { it * magnitude } }
                .first { tickRange(min, max, it).count() <= maxTicks }
            return ValueAxis(tickRange(min, max, step).map { it * step })
        }

        /** Tick indexes; at least two, so a single value doesn't collapse the axis. */
        private fun tickRange(min: Int, max: Int, step: Int): IntRange {
            val first = Math.floorDiv(min, step)
            return first..maxOf(-Math.floorDiv(-max, step), first + 1)
        }
    }
}
