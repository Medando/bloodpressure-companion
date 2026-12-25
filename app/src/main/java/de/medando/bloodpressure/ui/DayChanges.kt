package de.medando.bloodpressure.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Provider

/** Ticks now and at every following midnight, so "today" moves on while a screen stays open. */
internal fun dayChanges(clock: Clock, zone: Provider<ZoneId>): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        val zone = zone.get()
        val now = clock.instant()
        val nextDay = LocalDate.ofInstant(now, zone).plusDays(1).atStartOfDay(zone).toInstant()
        delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
    }
}
