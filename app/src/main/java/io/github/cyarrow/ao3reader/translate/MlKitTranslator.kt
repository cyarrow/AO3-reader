package io.github.cyarrow.ao3reader.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** On-device English -> Chinese translation with Google ML Kit (offline once the language pack is downloaded). */
class MlKitTranslator {
    private val translator = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.CHINESE)
            .build()
    )
    private val chineseModel = TranslateRemoteModel.Builder(TranslateLanguage.CHINESE).build()

    suspend fun isModelDownloaded(): Boolean =
        RemoteModelManager.getInstance().isModelDownloaded(chineseModel).await()

    /** Downloads the Chinese language pack (about 30MB) if it is not on the device yet. */
    suspend fun downloadModel(wifiOnly: Boolean) {
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        translator.downloadModelIfNeeded(conditions).await()
    }

    /** Translates paragraph by paragraph (ML Kit works best on short inputs); output is Simplified Chinese. */
    suspend fun translate(text: String): String =
        text.split('\n').map { line -> if (line.isBlank()) line else translator.translate(line).await() }.joinToString("\n")

    fun close() = translator.close()
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
