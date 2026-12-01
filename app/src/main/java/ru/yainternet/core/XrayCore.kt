package ru.yainternet.core

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import libXray.DialerController
import libXray.LibXray

/** Thin wrapper over libXray's single JSON entry point (API version 3). */
object XrayCore {
    class XrayException(message: String) : Exception(message)

    private fun call(method: String, payload: JsonObject = JsonObject()): JsonElement? {
        val request = JsonObject().apply {
            addProperty("apiVersion", 3)
            addProperty("method", method)
            add("payload", payload)
        }
        val response = JsonParser.parseString(LibXray.invoke(request.toString())).asJsonObject
        if (!response.get("success").asBoolean) {
            throw XrayException(response.get("error")?.takeIf { !it.isJsonNull }?.asString ?: method)
        }
        return response.get("data")?.takeIf { !it.isJsonNull }
    }

    /** Share links, Base64 lists or Xray JSON -> buildable outbounds; each outbound's tag is its name. */
    fun convertShareLinks(text: String): JsonArray {
        val data = call("convertShareLinksToXrayJson", JsonObject().apply { addProperty("text", text) })
        return data?.asJsonObject?.getAsJsonArray("outbounds") ?: JsonArray()
    }

    /**
     * Delay in ms for each config (its outbounds, plus the tag of the outbound to measure),
     * -1 when the server did not answer.
     */
    fun pingBatch(configs: List<Pair<String, String?>>, url: String = PING_URL, timeoutSec: Int = 6): List<Int> {
        val payload = JsonObject().apply {
            add("configs", JsonArray().apply {
                configs.forEach { (cfg, tag) ->
                    add(JsonObject().apply {
                        addProperty("xrayJson", cfg)
                        if (tag != null) addProperty("outboundTag", tag)
                    })
                }
            })
            addProperty("timeout", timeoutSec)
            addProperty("url", url)
            addProperty("warm", true)
        }
        val results = call("pingBatch", payload)?.asJsonObject?.getAsJsonArray("results")
            ?: return configs.map { -1 }
        return results.map { item ->
            val obj = item.asJsonObject
            if (obj.get("success")?.asBoolean == true) obj.get("delay").asInt else -1
        }
    }

    fun run(configJson: String) {
        call("runXray", JsonObject().apply { addProperty("xrayJson", configJson) })
    }

    fun stop() {
        try {
            call("stopXray")
        } catch (_: XrayException) {
            // Already stopped.
        }
    }

    fun version(): String = try {
        call("xrayVersion")?.asJsonObject?.get("version")?.asString.orEmpty()
    } catch (_: Exception) {
        ""
    }

    /** Lets Xray's own sockets bypass the VPN, so its traffic does not loop back into the tunnel. */
    fun registerProtector(protect: (Int) -> Boolean) {
        val controller = DialerController { fd -> protect(fd.toInt()) }
        LibXray.registerDialerController(controller)
        LibXray.registerListenerController(controller)
        LibXray.setDNS(controller, "1.1.1.1:53")
    }

    fun resetDns() {
        LibXray.resetDNS()
    }

    const val PING_URL = "https://cp.cloudflare.com/"
    const val PING_BATCH_LIMIT = 5
}
