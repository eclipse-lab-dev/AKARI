package com.example.remote

import org.json.JSONArray
import org.json.JSONObject

data class RemoteBanner(
    val id: String = "",
    val enabled: Boolean = false,
    val title: String = "",
    val message: String = "",
    val ctaText: String = "",
    val ctaUrl: String = "",
    val severity: String = "info" // "info", "warning", "success", "error"
)

data class DynamicLabModule(
    val id: String,
    val title: String,
    val description: String = "",
    val enabled: Boolean = true,
    val type: String = "url", // "url" or "inline_html"
    val url: String = "",
    val inlineHtml: String = ""
)

data class EclipseRemoteConfig(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "Alya Beat is currently undergoing scheduled maintenance. Please check back shortly.",
    val forceUpdate: Boolean = false,
    val minVersionCode: Int = 0,
    val forceUpdateMessage: String = "A required update is available. Please update Alya Beat to continue.",
    val banner: RemoteBanner? = null,
    val featureFlags: Map<String, Boolean> = emptyMap(),
    val remoteVars: Map<String, String> = emptyMap(),
    val dynamicModules: List<DynamicLabModule> = emptyList(),
    val lastUpdatedMs: Long = 0L
) {
    val enabledModules: List<DynamicLabModule>
        get() = dynamicModules.filter { it.enabled }

    fun requiresForceUpdate(currentVersionCode: Int): Boolean =
        if (minVersionCode > 0) currentVersionCode < minVersionCode else forceUpdate

    fun isFeatureEnabled(key: String, default: Boolean = false): Boolean =
        featureFlags[key] ?: default

    fun getRemoteVar(key: String, default: String = ""): String =
        remoteVars[key] ?: default

    companion object {
        private const val DEFAULT_MAINTENANCE_MSG =
            "Alya Beat is currently undergoing scheduled maintenance. Please check back shortly."
        private const val DEFAULT_FORCE_UPDATE_MSG =
            "A required update is available. Please update Alya Beat to continue."

        fun parseAppConfig(rawJson: String, appId: String, timestampMs: Long = System.currentTimeMillis()): EclipseRemoteConfig? {
            if (rawJson.isBlank()) return null
            return try {
                val root = JSONObject(rawJson)
                val appsObj = root.optJSONObject("apps") ?: return null
                val appObj = appsObj.optJSONObject(appId) ?: return null

                val maintenanceMode = appObj.optBoolean("maintenanceMode", false)
                val maintenanceMessage = appObj.optString("maintenanceMessage", "")
                    .trim()
                    .ifEmpty { DEFAULT_MAINTENANCE_MSG }

                val forceUpdate = appObj.optBoolean("forceUpdate", false)
                val minVersionCode = appObj.optInt(
                    "minVersionCode",
                    appObj.optInt("minSupportedVersionCode", appObj.optInt("latestVersionCode", 0).takeIf { forceUpdate } ?: 0)
                )
                val forceUpdateMessage = appObj.optString("forceUpdateMessage", "")
                    .trim()
                    .ifEmpty { DEFAULT_FORCE_UPDATE_MSG }

                // Standard Eclipse Core keys first (noticeBanner, remoteVariables), legacy keys fallback
                val banner = parseBanner(
                    appObj.optJSONObject("noticeBanner") ?: appObj.optJSONObject("banner")
                )
                val featureFlags = parseBooleanMap(appObj.optJSONObject("featureFlags"))
                val remoteVars = parseStringMap(
                    appObj.optJSONObject("remoteVariables") ?: appObj.optJSONObject("remoteVars")
                )
                val dynamicModules = parseDynamicModules(appObj.optJSONArray("dynamicModules"))

                EclipseRemoteConfig(
                    maintenanceMode = maintenanceMode,
                    maintenanceMessage = maintenanceMessage,
                    forceUpdate = forceUpdate,
                    minVersionCode = minVersionCode,
                    forceUpdateMessage = forceUpdateMessage,
                    banner = banner,
                    featureFlags = featureFlags,
                    remoteVars = remoteVars,
                    dynamicModules = dynamicModules,
                    lastUpdatedMs = timestampMs
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun parseBanner(obj: JSONObject?): RemoteBanner? {
            if (obj == null) return null
            val enabled = obj.optBoolean("enabled", false)
            val title = obj.optString("title", "").trim()
            val message = obj.optString("message", "").trim()
            if (!enabled || (title.isEmpty() && message.isEmpty())) return null

            val ctaText = obj.optString("ctaText", "")
                .ifBlank { obj.optString("actionText", "") }
                .trim()
            val ctaUrl = obj.optString("ctaUrl", "")
                .ifBlank { obj.optString("actionUrl", "") }
                .trim()
            val severity = obj.optString("severity", "")
                .ifBlank { obj.optString("type", "info") }
                .trim()
                .lowercase()
            val id = obj.optString("id", "").trim()
                .ifEmpty { "${title.hashCode()}_${message.hashCode()}" }

            return RemoteBanner(
                id = id,
                enabled = true,
                title = title,
                message = message,
                ctaText = ctaText,
                ctaUrl = ctaUrl,
                severity = severity
            )
        }

        private fun parseBooleanMap(obj: JSONObject?): Map<String, Boolean> {
            if (obj == null) return emptyMap()
            val result = LinkedHashMap<String, Boolean>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.opt(key)
                when (value) {
                    is Boolean -> result[key] = value
                    is String -> result[key] = value.equals("true", ignoreCase = true)
                    is Number -> result[key] = value.toInt() != 0
                }
            }
            return result
        }

        private fun parseStringMap(obj: JSONObject?): Map<String, String> {
            if (obj == null) return emptyMap()
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!obj.isNull(key)) {
                    result[key] = obj.optString(key, "")
                }
            }
            return result
        }

        private fun parseDynamicModules(arr: JSONArray?): List<DynamicLabModule> {
            if (arr == null) return emptyList()
            val list = ArrayList<DynamicLabModule>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val enabled = item.optBoolean("enabled", true)
                val title = item.optString("title", "").trim()
                val type = item.optString("type", "url").trim().lowercase()
                val url = item.optString("url", "").trim()
                val inlineHtml = item.optString("inline_html", "")
                    .ifBlank { item.optString("inlineHtml", "") }
                    .ifBlank { item.optString("html", "") }

                if (title.isEmpty()) continue
                if (type == "url" && url.isEmpty()) continue
                if (type == "inline_html" && inlineHtml.isBlank()) continue

                val id = item.optString("id", "").trim().ifEmpty { "lab_$i" }
                val description = item.optString("description", "").trim()

                list.add(
                    DynamicLabModule(
                        id = id,
                        title = title,
                        description = description,
                        enabled = enabled,
                        type = if (type == "inline_html") "inline_html" else "url",
                        url = url,
                        inlineHtml = inlineHtml
                    )
                )
            }
            return list
        }
    }
}
