package com.example.data

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.model.EqFilter
import com.example.model.EqKind
import com.example.model.EqProfile
import com.example.model.EqShape
import com.example.model.EqTextParser
import com.example.model.EqTunings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class DetectedAudioOutput(
    val deviceKey: String = "builtin:speaker",
    val displayName: String = "Phone Speaker",
    val categoryLabel: String = "Built-in Speaker",
    val matchedProfileId: String = EqualiserStore.PHONE_SPEAKER_ID,
    val isSavedForDevice: Boolean = false,
)

class EqualiserStore(private val context: Context, scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("auris_equaliser", Context.MODE_PRIVATE)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _selectedId = MutableStateFlow(
        prefs.getString(KEY_SELECTED, DEFAULT_FEATURED_ID) ?: DEFAULT_FEATURED_ID,
    )
    val selectedId: StateFlow<String> = _selectedId.asStateFlow()

    private val _autoDetectEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_DETECT, true))
    val autoDetectEnabled: StateFlow<Boolean> = _autoDetectEnabled.asStateFlow()

    private val _detectedOutput = MutableStateFlow(DetectedAudioOutput())
    val detectedOutput: StateFlow<DetectedAudioOutput> = _detectedOutput.asStateFlow()

    // Always pre-seeded synchronously with Default Featured profiles
    private val _headphones = MutableStateFlow<List<EqProfile>>(DEFAULT_FEATURED_HEADPHONES)
    val headphones: StateFlow<List<EqProfile>> = _headphones.asStateFlow()

    private val _imported = MutableStateFlow<List<EqProfile>>(readImported())
    val imported: StateFlow<List<EqProfile>> = _imported.asStateFlow()

    val tunings: List<EqProfile> = EqTunings.ALL

    private val deviceMemory: MutableMap<String, String> = readDeviceMemory()

    val activeProfile: StateFlow<EqProfile> = combine(
        _enabled,
        _selectedId,
        _headphones,
        _imported,
    ) { on, id, phones, imp ->
        if (!on) return@combine EqTunings.FLAT
        (phones + tunings + imp).firstOrNull { it.id == id } ?: DEFAULT_FEATURED_HEADPHONES.first()
    }.stateIn(scope, SharingStarted.Eagerly, EqTunings.FLAT)

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDetectedOutput(applyIfEnabled = true)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDetectedOutput(applyIfEnabled = true)
        }
    }

    init {
        refreshDetectedOutput(applyIfEnabled = _autoDetectEnabled.value && _enabled.value)
        runCatching {
            audioManager?.registerAudioDeviceCallback(
                audioDeviceCallback,
                Handler(Looper.getMainLooper()),
            )
        }
        scope.launch(Dispatchers.IO) {
            val loaded = loadHeadphonesAsset()
            _headphones.value = DEFAULT_FEATURED_HEADPHONES + loaded
            refreshDetectedOutput(applyIfEnabled = _autoDetectEnabled.value && _enabled.value)
        }
    }

    fun setEnabled(on: Boolean) {
        if (on) {
            if (_autoDetectEnabled.value) {
                refreshDetectedOutput(applyIfEnabled = true, forceEnable = true)
                return
            }
            if (_selectedId.value == EqTunings.FLAT.id) {
                _selectedId.value = DEFAULT_FEATURED_ID
                prefs.edit().putString(KEY_SELECTED, DEFAULT_FEATURED_ID).apply()
            }
        }
        _enabled.value = on
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun setAutoDetectEnabled(on: Boolean) {
        _autoDetectEnabled.value = on
        prefs.edit().putBoolean(KEY_AUTO_DETECT, on).apply()
        if (on) {
            refreshDetectedOutput(applyIfEnabled = true, forceEnable = true)
        } else {
            refreshDetectedOutput(applyIfEnabled = false)
        }
    }

    fun selectProfile(id: String) {
        _selectedId.value = id
        prefs.edit().putString(KEY_SELECTED, id).apply()
        val shouldEnable = id != EqTunings.FLAT.id
        if (_enabled.value != shouldEnable) {
            _enabled.value = shouldEnable
            prefs.edit().putBoolean(KEY_ENABLED, shouldEnable).apply()
        }
        if (_autoDetectEnabled.value) {
            val key = _detectedOutput.value.deviceKey
            if (key.isNotBlank()) {
                synchronized(deviceMemory) {
                    deviceMemory[key] = id
                    saveDeviceMemory()
                }
                _detectedOutput.value = _detectedOutput.value.copy(
                    matchedProfileId = id,
                    isSavedForDevice = true,
                )
            }
        }
    }

    fun refreshDetectedOutput(applyIfEnabled: Boolean = true, forceEnable: Boolean = false) {
        val detected = detectCurrentOutput()
        _detectedOutput.value = detected
        if (applyIfEnabled && _autoDetectEnabled.value && (_enabled.value || forceEnable)) {
            val targetId = detected.matchedProfileId
            _selectedId.value = targetId
            prefs.edit().putString(KEY_SELECTED, targetId).apply()
            val shouldEnable = targetId != EqTunings.FLAT.id
            if (_enabled.value != shouldEnable) {
                _enabled.value = shouldEnable
                prefs.edit().putBoolean(KEY_ENABLED, shouldEnable).apply()
            }
        }
    }

    private fun detectCurrentOutput(): DetectedAudioOutput {
        val outputs = runCatching {
            audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()
        }.getOrDefault(emptyList())

        val btDevice = outputs.firstOrNull { isBluetoothOutput(it.type) }
        val usbDevice = outputs.firstOrNull { isUsbOutput(it.type) }
        val wiredDevice = outputs.firstOrNull { isWiredOutput(it.type) }

        val activeDevice = btDevice ?: usbDevice ?: wiredDevice
        val rawName = activeDevice?.productName?.toString()?.trim().orEmpty()
        val cleanName = rawName.takeIf { it.isNotBlank() && !it.equals(Build.MODEL, ignoreCase = true) }

        val deviceKey: String
        val displayName: String
        val categoryLabel: String
        val defaultProfileId: String

        when {
            btDevice != null -> {
                val isSpeaker = isLikelySpeaker(btDevice.type, cleanName)
                displayName = cleanName ?: if (isSpeaker) "Bluetooth Speaker" else "Bluetooth Headphones"
                categoryLabel = if (isSpeaker) "Bluetooth Speaker" else "Bluetooth Earbuds / Headphones"
                deviceKey = "bt:${displayName.lowercase().replace(Regex("\\s+"), "_")}"
                defaultProfileId = findAutoEqMatch(cleanName)
                    ?: if (isSpeaker) BLUETOOTH_SPEAKER_ID else TWS_EARBUDS_ID
            }
            usbDevice != null -> {
                displayName = cleanName ?: "USB-C Audio / DAC"
                categoryLabel = "USB-C / Digital Audio"
                deviceKey = "usb:${displayName.lowercase().replace(Regex("\\s+"), "_")}"
                defaultProfileId = findAutoEqMatch(cleanName) ?: WIRED_STUDIO_ID
            }
            wiredDevice != null -> {
                displayName = cleanName ?: "Wired Headphones"
                categoryLabel = "3.5mm Wired"
                deviceKey = "wired:${displayName.lowercase().replace(Regex("\\s+"), "_")}"
                defaultProfileId = findAutoEqMatch(cleanName) ?: WIRED_STUDIO_ID
            }
            else -> {
                displayName = "Phone Speaker"
                categoryLabel = "Built-in Speaker"
                deviceKey = "builtin:speaker"
                defaultProfileId = PHONE_SPEAKER_ID
            }
        }

        val savedId = synchronized(deviceMemory) { deviceMemory[deviceKey] }
        return DetectedAudioOutput(
            deviceKey = deviceKey,
            displayName = displayName,
            categoryLabel = categoryLabel,
            matchedProfileId = savedId ?: defaultProfileId,
            isSavedForDevice = savedId != null,
        )
    }

    private fun isBluetoothOutput(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                return true
            }
        }
        return false
    }

    private fun isUsbOutput(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_USB_DEVICE) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && type == AudioDeviceInfo.TYPE_USB_HEADSET) {
            return true
        }
        return false
    }

    private fun isWiredOutput(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES

    private fun isLikelySpeaker(type: Int, name: String?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
            return true
        }
        val n = name?.lowercase().orEmpty()
        if (n.isBlank()) return false
        val speakerKeywords = listOf(
            "speaker", "soundbar", "sound outdoor", "sound party", "sound pocket",
            "jbl flip", "jbl charge", "jbl go", "jbl clip", "jbl pulse", "jbl xtreme",
            "tribit", "stormbox", "xsound", "soundcore motion", "soundcore boom",
            "marshall", "emberton", "willen", "boat stone", "party", "car", "homepod", "echo",
        )
        return speakerKeywords.any { n.contains(it) }
    }

    private fun findAutoEqMatch(productName: String?): String? {
        val raw = productName?.trim().orEmpty()
        if (raw.length < 4) return null
        val normDevice = raw.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        if (normDevice.length < 4) return null

        val brandProfiles = _headphones.value.filter { !it.brand.equals("Default", ignoreCase = true) }
        if (brandProfiles.isEmpty()) return null

        return brandProfiles.firstOrNull { profile ->
            val normName = profile.name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
            normName.length >= 4 && (normDevice.contains(normName) || normName.contains(normDevice))
        }?.id
    }

    fun importFromText(fileName: String, content: String): EqProfile? {
        val parsed = EqTextParser.parse(fileName, content) ?: return null
        val updated = listOf(parsed) + _imported.value
        _imported.value = updated
        saveImported(updated)
        selectProfile(parsed.id)
        return parsed
    }

    fun deleteImported(id: String) {
        val updated = _imported.value.filterNot { it.id == id }
        _imported.value = updated
        saveImported(updated)
        if (_selectedId.value == id) {
            selectProfile(DEFAULT_FEATURED_ID)
        }
    }

    private fun readDeviceMemory(): MutableMap<String, String> = runCatching {
        val raw = prefs.getString(KEY_DEVICE_MEMORY, null) ?: return mutableMapOf()
        val obj = JSONObject(raw)
        val out = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k, "")
            if (v.isNotBlank()) out[k] = v
        }
        out
    }.getOrDefault(mutableMapOf())

    private fun saveDeviceMemory() {
        val obj = JSONObject()
        for ((k, v) in deviceMemory) {
            obj.put(k, v)
        }
        prefs.edit().putString(KEY_DEVICE_MEMORY, obj.toString()).apply()
    }

    private fun loadHeadphonesAsset(): List<EqProfile> = runCatching {
        val raw = context.assets.open("eq_headphones.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val brand = obj.optString("b")
                val name = obj.optString("n")
                val by = obj.optString("by")
                val fArr = obj.optJSONArray("f") ?: JSONArray()
                val filters = buildList(fArr.length()) {
                    for (j in 0 until fArr.length()) {
                        val row = fArr.getJSONArray(j)
                        val shape = runCatching { EqShape.valueOf(row.getString(0)) }.getOrDefault(EqShape.PK)
                        add(
                            EqFilter(
                                shape = shape,
                                frequencyHz = row.getDouble(1),
                                gainDb = row.getDouble(2),
                                q = row.getDouble(3),
                            ),
                        )
                    }
                }
                add(
                    EqProfile(
                        id = "hp:${brand.lowercase()}:${name.lowercase()}",
                        name = name,
                        brand = brand,
                        by = by,
                        kind = EqKind.HEADPHONE,
                        filters = filters,
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun readImported(): List<EqProfile> = runCatching {
        val raw = prefs.getString(KEY_IMPORTED, null) ?: return emptyList()
        val arr = JSONArray(raw)
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val fArr = obj.optJSONArray("filters") ?: JSONArray()
                val filters = buildList(fArr.length()) {
                    for (j in 0 until fArr.length()) {
                        val f = fArr.getJSONObject(j)
                        add(
                            EqFilter(
                                shape = runCatching { EqShape.valueOf(f.getString("s")) }.getOrDefault(EqShape.PK),
                                frequencyHz = f.getDouble("fc"),
                                gainDb = f.getDouble("g"),
                                q = f.getDouble("q"),
                            ),
                        )
                    }
                }
                add(
                    EqProfile(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        by = obj.optString("by", "Imported"),
                        kind = EqKind.IMPORTED,
                        filters = filters,
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun saveImported(list: List<EqProfile>) {
        val arr = JSONArray()
        for (p in list) {
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("by", p.by ?: "Imported")
            val fArr = JSONArray()
            for (f in p.filters) {
                fArr.put(
                    JSONObject().apply {
                        put("s", f.shape.name)
                        put("fc", f.frequencyHz)
                        put("g", f.gainDb)
                        put("q", f.q)
                    },
                )
            }
            obj.put("filters", fArr)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_IMPORTED, arr.toString()).apply()
    }

    companion object {
        const val DEFAULT_FEATURED_ID = "hp:default:universal"
        const val TWS_EARBUDS_ID = "hp:default:tws_earbuds"
        const val PHONE_SPEAKER_ID = "hp:default:phone_speaker"
        const val WIRED_STUDIO_ID = "hp:default:wired_studio"
        const val BLUETOOTH_SPEAKER_ID = "hp:default:bluetooth_speaker"

        private const val KEY_ENABLED = "eq_enabled"
        private const val KEY_SELECTED = "eq_selected_id"
        private const val KEY_IMPORTED = "eq_imported_json"
        private const val KEY_AUTO_DETECT = "eq_auto_detect_enabled"
        private const val KEY_DEVICE_MEMORY = "eq_device_memory_json"

        val DEFAULT_FEATURED_HEADPHONES: List<EqProfile> = listOf(
            EqProfile(
                id = DEFAULT_FEATURED_ID,
                name = "Universal Headphones (Featured)",
                brand = "Default",
                by = "Alya Beat Studio",
                note = "Featured balanced curve · crisp vocals, tight sub-bass & smooth highs for any headphone",
                kind = EqKind.HEADPHONE,
                filters = listOf(
                    EqFilter(EqShape.LSC, 85.0, 3.2, 0.70),
                    EqFilter(EqShape.PK, 240.0, -1.4, 0.90),
                    EqFilter(EqShape.PK, 2800.0, 2.0, 1.15),
                    EqFilter(EqShape.PK, 6200.0, -0.8, 2.20),
                    EqFilter(EqShape.HSC, 11000.0, 1.6, 0.70),
                ),
            ),
            EqProfile(
                id = TWS_EARBUDS_ID,
                name = "TWS Earbuds Balanced",
                brand = "Default",
                by = "Alya Beat Studio",
                note = "Tuned for Bluetooth buds · punchy clean bass without bloating voices",
                kind = EqKind.HEADPHONE,
                filters = listOf(
                    EqFilter(EqShape.LSC, 75.0, 2.8, 0.72),
                    EqFilter(EqShape.PK, 210.0, -2.0, 1.00),
                    EqFilter(EqShape.PK, 1600.0, 1.2, 1.10),
                    EqFilter(EqShape.PK, 3400.0, 1.8, 1.30),
                    EqFilter(EqShape.HSC, 10000.0, 1.4, 0.70),
                ),
            ),
            EqProfile(
                id = BLUETOOTH_SPEAKER_ID,
                name = "Bluetooth Speaker Punch",
                brand = "Default",
                by = "Alya Beat Studio",
                note = "Deep controlled low-end & crisp treble projection for portable Bluetooth speakers",
                kind = EqKind.HEADPHONE,
                filters = listOf(
                    EqFilter(EqShape.LSC, 70.0, 3.6, 0.72),
                    EqFilter(EqShape.PK, 260.0, -1.8, 1.00),
                    EqFilter(EqShape.PK, 2200.0, 1.8, 1.10),
                    EqFilter(EqShape.HSC, 9500.0, 2.2, 0.70),
                ),
            ),
            EqProfile(
                id = PHONE_SPEAKER_ID,
                name = "Phone Speaker Clarity",
                brand = "Default",
                by = "Alya Beat Studio",
                note = "Clearer voice & fuller warmth on built-in phone speakers with zero rattle",
                kind = EqKind.HEADPHONE,
                filters = listOf(
                    EqFilter(EqShape.LSC, 140.0, 2.2, 0.75),
                    EqFilter(EqShape.PK, 420.0, -1.5, 1.10),
                    EqFilter(EqShape.PK, 2400.0, 2.6, 1.00),
                    EqFilter(EqShape.HSC, 9000.0, 1.2, 0.70),
                ),
            ),
            EqProfile(
                id = WIRED_STUDIO_ID,
                name = "Wired IEM & Studio Reference",
                brand = "Default",
                by = "Alya Beat Studio",
                note = "Transparent audiophile neutrality with gentle sub-bass extension",
                kind = EqKind.HEADPHONE,
                filters = listOf(
                    EqFilter(EqShape.LSC, 65.0, 1.8, 0.70),
                    EqFilter(EqShape.PK, 3000.0, 1.0, 1.20),
                    EqFilter(EqShape.HSC, 12000.0, 1.2, 0.70),
                ),
            ),
        )
    }
}
