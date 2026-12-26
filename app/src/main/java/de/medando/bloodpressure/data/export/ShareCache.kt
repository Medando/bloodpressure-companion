package de.medando.bloodpressure.data.export

import android.content.Context
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import de.medando.bloodpressure.di.IoDispatcher
import de.medando.bloodpressure.domain.repository.ExportedFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Files for the share sheet: written to the cache directory, shared through the app's `FileProvider`, one at a time. */
@Singleton
class ShareCache @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
) {

    /** Keeps a clear from deleting a file while it is written. */
    private val mutex = Mutex()

    /**
     * Has [content] write a file called [name], replacing earlier ones so they don't pile up. [content] runs on the
     * IO dispatcher.
     */
    // Locked before switching threads, so calls take turns in the order they were made.
    suspend fun write(name: String, mimeType: String, content: (OutputStream) -> Unit): ExportedFile =
        mutex.withLock {
            withContext(dispatcher) {
                val directory = directory().apply {
                    deleteRecursively()
                    mkdirs()
                }
                val file = File(directory, name)
                file.outputStream().buffered().use(content)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                ExportedFile(uri.toString(), mimeType)
            }
        }

    suspend fun clear() {
        mutex.withLock { withContext(dispatcher) { directory().deleteRecursively() } }
    }

    /** Matches `res/xml/file_paths.xml`. */
    private fun directory() = File(context.cacheDir, "exports")
}
