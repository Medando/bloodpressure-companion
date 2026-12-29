package de.medando.bloodpressure.common

import de.medando.bloodpressure.domain.model.DateRange
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Both days in the locale's medium format, joined by [join]; a single day only once. */
internal fun dateRangeFormatter(locale: Locale, join: (String, String) -> String): (DateRange) -> String {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return { range ->
        if (range.first == range.last) {
            format.format(range.first)
        } else {
            join(format.format(range.first), format.format(range.last))
        }
    }
}
