package ru.yainternet.data

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.Executors

/** App state kept in memory and saved to one JSON file; writes are queued off the main thread. */
object Store {
    private const val TAG = "YaStore"
    private val gson = Gson()
    private val writer = Executors.newSingleThreadExecutor()
    private lateinit var file: File

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    fun init(context: Context) {
        file = File(context.filesDir, "state.json")
        _state.value = load()
    }

    @Synchronized
    fun update(transform: (AppState) -> AppState) {
        val next = transform(_state.value)
        _state.value = next
        val json = gson.toJson(next)
        writer.execute { save(json) }
    }

    private fun load(): AppState = try {
        if (file.exists()) sanitize(gson.fromJson(file.readText(), AppState::class.java)) else AppState()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to read saved state", e)
        AppState()
    }

    private fun save(json: String) {
        try {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save state", e)
        }
    }

    /** Gson skips Kotlin defaults, so fields missing from an older file arrive as null. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_ELVIS")
    private fun sanitize(raw: AppState?): AppState {
        if (raw == null) return AppState()
        val settings = raw.settings ?: AppSettings()
        return AppState(
            subscriptions = (raw.subscriptions ?: emptyList()).filterNotNull().map { sub ->
                Subscription(
                    id = sub.id,
                    url = sub.url ?: "",
                    title = sub.title ?: "",
                    servers = (sub.servers ?: emptyList()).filter { it != null && it.outbounds != null },
                    updatedAt = sub.updatedAt,
                    info = sub.info ?: SubscriptionInfo(),
                    collapsed = sub.collapsed,
                )
            },
            selectedServerId = raw.selectedServerId,
            settings = AppSettings(
                ruDirect = settings.ruDirect,
                perAppMode = settings.perAppMode ?: PerAppMode.ALL,
                perAppPackages = settings.perAppPackages ?: emptySet(),
                autoSelect = settings.autoSelect,
            ),
        )
    }
}
