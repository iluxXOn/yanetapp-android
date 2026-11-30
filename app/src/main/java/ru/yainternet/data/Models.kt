package ru.yainternet.data

/** One server from a subscription. [outbounds] is a JSON array; its first element is the proxy itself. */
data class Server(
    val id: String,
    val name: String,
    val protocol: String,
    val outbounds: String,
    /** Last measured delay in ms: null = not tested, -1 = failed. */
    val delayMs: Int? = null,
)

/** A subscription and what its panel told us about it in the response headers. */
data class Subscription(
    val id: String,
    val url: String,
    val title: String,
    val servers: List<Server> = emptyList(),
    val updatedAt: Long = 0L,
    val info: SubscriptionInfo = SubscriptionInfo(),
    val collapsed: Boolean = false,
)

enum class PerAppMode { ALL, ONLY, EXCEPT }

data class AppSettings(
    /** Russian sites (.ru, .рф, .su) go directly, not through the server. */
    val ruDirect: Boolean = true,
    val perAppMode: PerAppMode = PerAppMode.ALL,
    val perAppPackages: Set<String> = emptySet(),
    /** Pick the server with the lowest ping before connecting. */
    val autoSelect: Boolean = false,
)

data class AppState(
    val subscriptions: List<Subscription> = emptyList(),
    val selectedServerId: String? = null,
    val settings: AppSettings = AppSettings(),
) {
    val allServers: List<Server> get() = subscriptions.flatMap { it.servers }

    fun findServer(id: String?): Pair<Subscription, Server>? {
        if (id == null) return null
        for (sub in subscriptions) {
            sub.servers.firstOrNull { it.id == id }?.let { return sub to it }
        }
        return null
    }

    /** The selected server, or the first one when nothing valid is selected. */
    fun currentServer(): Pair<Subscription, Server>? =
        findServer(selectedServerId) ?: subscriptions.firstNotNullOfOrNull { sub ->
            sub.servers.firstOrNull()?.let { sub to it }
        }
}
