package de.medando.bloodpressure.domain.repository

import de.medando.bloodpressure.domain.model.LegacyFile
import de.medando.bloodpressure.domain.model.LegacyImportResult

interface LegacyImporter {
    /**
     * Reads the `.bpc` file at [uri], a document the user picked.
     *
     * @throws de.medando.bloodpressure.domain.model.InvalidLegacyFileException if it is no such file
     * @throws java.io.IOException if it can't be read
     */
    suspend fun read(uri: String): LegacyFile

    /**
     * Adds the readings of [file] that aren't stored yet, and their devices, in one transaction. A reading counts as
     * stored if one has the same date and time to the minute.
     */
    suspend fun import(file: LegacyFile): LegacyImportResult
}
