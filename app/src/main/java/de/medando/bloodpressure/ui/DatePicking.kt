package de.medando.bloodpressure.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// The Material date picker works with UTC midnight of the selected day.

internal fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun pickerMillisToDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
