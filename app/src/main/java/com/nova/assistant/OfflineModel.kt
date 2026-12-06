package com.nova.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object OfflineModel {
    // Qwen3 0.6B LiteRT-LM build. Expect a large first download; keep on device afterward.
    const val MODEL_URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm"
    const val MODEL_NAME = "Qwen3-0.6B.litertlm"

    fun file(context: Context) = File(context.filesDir, MODEL_NAME)

    suspend fun download(context: Context, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val target = file(context)
        val temp = File(context.filesDir, "$MODEL_NAME.part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "NOVA-Android")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) error("دریافت مدل ناموفق بود: HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                temp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(1024 * 128)
                    var received = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        if (total > 0) onProgress(((received * 100) / total).toInt().coerceIn(0, 100))
                    }
                }
            }
            if (temp.length() < 100_000_000L) error("فایل مدل ناقص یا نامعتبر است")
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) error("ذخیره مدل انجام نشد")
            onProgress(100)
            target
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally { connection.disconnect() }
    }
}
