package app.dowidget.data.internal

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
internal data class Cached<T>(val savedAt: Long, val data: T)

/** Small JSON-file cache in filesDir with a save timestamp per file. Writes are atomic (temp file + rename). */
internal class DiskCache(context: Context) {
    private val dir = File(context.filesDir, "dowidget-cache")
    private val mutex = Mutex()

    private fun file(name: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(dir, "$safe.json")
    }

    suspend fun <T> read(name: String, serializer: KSerializer<T>): Cached<T>? = withContext(Dispatchers.IO) {
        val f = file(name)
        if (!f.exists()) return@withContext null
        try {
            DoJson.decodeFromString(Cached.serializer(serializer), f.readText())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun <T> write(name: String, serializer: KSerializer<T>, value: T, savedAt: Long) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!dir.exists()) dir.mkdirs()
                val f = file(name)
                val tmp = File(dir, f.name + ".tmp")
                tmp.writeText(DoJson.encodeToString(Cached.serializer(serializer), Cached(savedAt, value)))
                if (!tmp.renameTo(f)) {
                    f.delete()
                    tmp.renameTo(f)
                }
            }
        }
    }
}
