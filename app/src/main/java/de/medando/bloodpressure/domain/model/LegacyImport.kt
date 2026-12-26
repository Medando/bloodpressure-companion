package de.medando.bloodpressure.domain.model

/** The readings of a `.bpc` file from the old app, in file order; [invalid] rows could not be read. */
data class LegacyFile(val readings: List<Reading>, val invalid: Int)

data class LegacyImportResult(val added: Int, val skipped: Int, val invalid: Int)

/** The file is no `.bpc` file from the old app, or it is too large. */
class InvalidLegacyFileException(message: String) : Exception(message)
