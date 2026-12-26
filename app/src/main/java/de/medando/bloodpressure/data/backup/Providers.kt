package de.medando.bloodpressure.data.backup

import java.io.IOException

/** Runs a call to a documents provider. Providers fail with these too, some passed on through Binder. */
internal inline fun <T> provider(block: () -> T): T = try {
    block()
} catch (e: SecurityException) {
    throw IOException(e)
} catch (e: IllegalArgumentException) {
    throw IOException(e)
} catch (e: IllegalStateException) {
    throw IOException(e)
} catch (e: UnsupportedOperationException) {
    throw IOException(e)
}
