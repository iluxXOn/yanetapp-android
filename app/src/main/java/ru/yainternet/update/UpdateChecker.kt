package ru.yainternet.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.yainternet.BuildConfig
import java.io.File
import java.util.concurrent.TimeUnit

/** Checks the app's GitHub releases and installs a newer APK. */
object UpdateChecker {
    data class Release(val version: String, val notes: String, val apkUrl: String, val apkName: String)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** The newest release if it is newer than this build, else null. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"
        val body = client.newCall(
            Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        ).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            response.body.string()
        }
        val json = JsonParser.parseString(body).asJsonObject
        val version = json.get("tag_name").asString.removePrefix("v")
        if (compareVersions(version, BuildConfig.VERSION_NAME) <= 0) return@withContext null
        val assets = json.getAsJsonArray("assets").map { it.asJsonObject }
            .filter { it.get("name").asString.endsWith(".apk") }
        val asset = pickAsset(assets.map { it.get("name").asString }, Build.SUPPORTED_ABIS.toList())
            ?.let { name -> assets.first { it.get("name").asString == name } }
            ?: return@withContext null
        Release(
            version = version,
            notes = json.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
            apkUrl = asset.get("browser_download_url").asString,
            apkName = asset.get("name").asString,
        )
    }

    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, release.apkName)
            client.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                val total = response.body.contentLength().takeIf { it > 0 }
                response.body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total != null) onProgress(done.toFloat() / total)
                        }
                    }
                }
            }
            file
        }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Prefers the APK built for the phone's ABI, then the universal one. */
    fun pickAsset(names: List<String>, abis: List<String>): String? =
        abis.firstNotNullOfOrNull { abi -> names.firstOrNull { it.contains("_$abi.") } }
            ?: names.firstOrNull { it.contains("universal") }

    fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }
}
