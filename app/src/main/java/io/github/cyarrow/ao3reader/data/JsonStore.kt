package io.github.cyarrow.ao3reader.data

import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Replaces the file in one step (synced to disk first), so a crash or full disk never leaves half a file. */
fun File.writeAtomically(text: String) {
    parentFile?.mkdirs()
    val atomic = AtomicFile(this)
    val out = atomic.startWrite()
    try {
        out.write(text.toByteArray())
        atomic.finishWrite(out)
    } catch (e: IOException) {
        atomic.failWrite(out)
        throw e
    }
}

/**
 * User data kept in memory and mirrored to one file. Reading a damaged file sets it aside as
 * "<name>.corrupt" instead of letting the next save overwrite it.
 */
class JsonStore<T>(
    private val file: File,
    default: T,
    decode: (String) -> T,
    private val encode: (T) -> String,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    private val _state = MutableStateFlow(load(default, decode))
    val state: StateFlow<T> = _state.asStateFlow()

    private fun load(default: T, decode: (String) -> T): T {
        return try {
            // AtomicFile also recovers the previous version if the last write was interrupted.
            decode(String(AtomicFile(file).readFully()))
        } catch (_: FileNotFoundException) {
            default
        } catch (e: Exception) {
            Log.w("JsonStore", "Cannot read ${file.name}, keeping a copy", e)
            file.renameTo(File(file.path + ".corrupt"))
            default
        }
    }

    fun update(transform: (T) -> T) {
        _state.update(transform)
        scope.launch {
            // Write whatever is newest once it is our turn, so an older snapshot can never win.
            writeLock.withLock {
                try {
                    file.writeAtomically(encode(_state.value))
                } catch (e: IOException) {
                    Log.w("JsonStore", "Cannot save ${file.name}", e)
                }
            }
        }
    }
}
