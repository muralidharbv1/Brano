package com.music.musix.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.music.musix.BuildConfig
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Lightweight per-device remote access check against the developer's
 * Brano Access Cloud Run endpoint. Adds zero extra SDKs and blocks both
 * UI and playback when locked or unable to verify access online.
 */
object RemoteAccessLock {
    private const val CHECK_URL =
        "https://brano-access.cloud.run/v1/check"
    private const val PREFS_NAME = "brano_access"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_LOCKED = "locked"
    private const val KEY_LOCK_MESSAGE = "lock_message"
    private const val KEY_CONTACT = "contact"
    private const val DEFAULT_LOCK_MESSAGE = "Your access to Brano has been locked by the developer."
    private const val DEFAULT_OFFLINE_MESSAGE = "Connect to the internet to verify your access to Brano."
    private const val DEFAULT_CONTACT = "Contact +91 9347800715"
    private const val RECHECK_INTERVAL_MS = 15_000L

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy {
        Http.client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    sealed interface State {
        data object Checking : State
        data object Unlocked : State
        data class Locked(
            val message: String,
            val contact: String,
            val offline: Boolean,
        ) : State
    }

    private val _state = MutableStateFlow<State>(State.Checking)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val checkMutex = Mutex()

    @Volatile
    private var cachedDeviceId: String? = null

    @Volatile
    private var cachedName: String = ""

    @Volatile
    private var lastSuccessMs: Long = 0L

    fun isLockedOrChecking(): Boolean = _state.value !is State.Unlocked

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        deviceId(context)
        cachedName = prefs.getString(KEY_USER_NAME, "").orEmpty()
        if (prefs.getBoolean(KEY_LOCKED, false)) {
            _state.value = State.Locked(
                message = prefs.getString(KEY_LOCK_MESSAGE, null).takeUnless { it.isNullOrBlank() }
                    ?: DEFAULT_LOCK_MESSAGE,
                contact = prefs.getString(KEY_CONTACT, null).takeUnless { it.isNullOrBlank() }
                    ?: DEFAULT_CONTACT,
                offline = false,
            )
        } else if (prefs.contains(KEY_LOCKED)) {
            _state.value = State.Unlocked
        }
    }

    fun deviceId(context: Context): String {
        cachedDeviceId?.let { return it }
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.length in 8..64 }?.let {
            cachedDeviceId = it
            return it
        }
        val raw = runCatching {
            Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("brano:$raw".toByteArray(Charsets.UTF_8))
        val shortId = digest.take(6).joinToString("") { "%02X".format(it) }
        prefs.edit().putString(KEY_DEVICE_ID, shortId).apply()
        cachedDeviceId = shortId
        return shortId
    }

    fun userName(context: Context): String {
        if (cachedName.isNotBlank()) return cachedName
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cachedName = prefs.getString(KEY_USER_NAME, "").orEmpty()
        return cachedName
    }

    fun saveName(context: Context, name: String) {
        val clean = name.trim().take(100)
        if (clean.isEmpty()) return
        cachedName = clean
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_USER_NAME, clean)
            .apply()
    }

    suspend fun check(
        context: Context,
        accountName: String? = null,
        accountEmail: String? = null,
        force: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        if (!force && checkMutex.isLocked) return@withContext
        checkMutex.withLock {
            val now = SystemClock.elapsedRealtime()
            if (!force && _state.value is State.Unlocked && (now - lastSuccessMs) < RECHECK_INTERVAL_MS) {
                return@withLock
            }
            _checking.value = true
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val id = deviceId(app)
            val chosenName = userName(app).ifBlank { accountName.orEmpty().trim() }.take(100)
            val email = accountEmail.orEmpty().trim().lowercase().take(320)

            try {
                val payload = buildJsonObject {
                    put("deviceId", id)
                    put("name", chosenName)
                    put("email", email)
                    put("version", BuildConfig.VERSION_NAME)
                }.toString()
                val req = Request.Builder()
                    .url(CHECK_URL)
                    .post(payload.toRequestBody(JSON_MEDIA))
                    .build()
                val result = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body.string()
                }
                val obj = json.parseToJsonElement(result) as? JsonObject ?: error("Invalid response")
                val locked = obj["locked"]?.jsonPrimitive?.booleanOrNull == true
                val message = obj["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_LOCK_MESSAGE
                val contact = obj["contact"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_CONTACT

                lastSuccessMs = SystemClock.elapsedRealtime()
                prefs.edit()
                    .putBoolean(KEY_LOCKED, locked)
                    .putString(KEY_LOCK_MESSAGE, message)
                    .putString(KEY_CONTACT, contact)
                    .apply()

                _state.value = if (locked) {
                    State.Locked(message = message, contact = contact, offline = false)
                } else {
                    State.Unlocked
                }
            } catch (_: Throwable) {
                val hasVerified = prefs.contains(KEY_LOCKED)
                val wasLocked = prefs.getBoolean(KEY_LOCKED, false)
                if (hasVerified && !wasLocked) {
                    _state.value = State.Unlocked
                } else {
                    val savedMsg = prefs.getString(KEY_LOCK_MESSAGE, null).takeUnless { it.isNullOrBlank() }
                    val savedContact = prefs.getString(KEY_CONTACT, null).takeUnless { it.isNullOrBlank() }
                        ?: DEFAULT_CONTACT
                    _state.value = State.Locked(
                        message = if (wasLocked) (savedMsg ?: DEFAULT_LOCK_MESSAGE) else DEFAULT_OFFLINE_MESSAGE,
                        contact = savedContact,
                        offline = !wasLocked,
                    )
                }
            } finally {
                _checking.value = false
            }
        }
    }
}
