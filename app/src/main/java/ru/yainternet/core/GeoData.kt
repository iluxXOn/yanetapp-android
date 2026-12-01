package ru.yainternet.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * geoip.dat / geosite.dat for routing rules such as geoip:ru or geosite:category-ru. They are too big
 * to ship in the APK, so they are downloaded the first time a config needs them and refreshed weekly.
 */
object GeoData {
    private const val TAG = "YaGeo"
    /** Russian-focused IP lists: ru, private, ru-blocked and the rest. */
    private const val GEOIP_URL = "https://github.com/runetfreedom/russia-v2ray-rules-dat/releases/latest/download/geoip.dat"
    /** v2fly's domain lists: category-ru, yandex, vk, google and the other standard categories. */
    private const val GEOSITE_URL = "https://github.com/v2fly/domain-list-community/releases/latest/download/dlc.dat"
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun dir(context: Context) = File(context.filesDir, "geo")

    /** Deletes the databases; the next connection that needs them downloads them again. */
    fun clear(context: Context) {
        dir(context).deleteRecursively()
    }

    /** Makes sure both files are there; returns false only if one is missing and could not be fetched. */
    suspend fun ensure(context: Context): Boolean = withContext(Dispatchers.IO) {
        val dir = dir(context).apply { mkdirs() }
        listOf("geoip.dat" to GEOIP_URL, "geosite.dat" to GEOSITE_URL).all { (name, url) ->
            val file = File(dir, name)
            val fresh = file.length() > 0 && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
            fresh || download(url, file) || file.length() > 0
        }
    }

    private fun download(url: String, target: File): Boolean = try {
        val tmp = File(target.parentFile, "${target.name}.part")
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            response.body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        tmp.length() > 0 && (tmp.renameTo(target) || run { tmp.copyTo(target, true); tmp.delete() })
    } catch (e: Exception) {
        Log.w(TAG, "Could not download ${target.name}", e)
        false
    }
}
