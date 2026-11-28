package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.StreamApiService
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "xztstream_settings"
)

enum class AppLanguage(val code: String, val label: String) {
    INDONESIAN("id", "Indonesia"),
    ENGLISH("en", "English")
}

enum class ThemeAccent(val hex: Long, val labelId: String, val labelEn: String) {
    CRIMSON(0xFFE50914, "Merah Crimson", "Crimson Red"),
    COBALT(0xFF2563EB, "Biru Kobalt", "Cobalt Blue"),
    EMERALD(0xFF10B981, "Hijau Zamrud", "Emerald"),
    AMBER(0xFFF59E0B, "Emas Amber", "Amber Gold")
}

enum class DefaultStreamQuality(val label: String, val maxHeight: Int) {
    AUTO("Auto", Int.MAX_VALUE),
    HD_1080("1080p", 1080),
    HD_720("720p", 720),
    SD_480("480p", 480)
}

@JsonClass(generateAdapter = true)
data class LocalAccount(
    val id: String,
    val name: String,
    val handle: String
)

data class UserSettings(
    val language: AppLanguage = AppLanguage.INDONESIAN,
    val themeAccent: ThemeAccent = ThemeAccent.CRIMSON,
    val pureOledBlack: Boolean = true,
    val defaultQuality: DefaultStreamQuality = DefaultStreamQuality.AUTO,
    val subtitlesDefaultOn: Boolean = true,
    val autoResumeEnabled: Boolean = true,
    val wifiOnlyStreaming: Boolean = false,
    val activeAccount: LocalAccount? = LocalAccount(
        id = "acct-main",
        name = "XZT Viewer",
        handle = "@xztviewer"
    ),
    val savedAccounts: List<LocalAccount> = listOf(
        LocalAccount(id = "acct-main", name = "XZT Viewer", handle = "@xztviewer"),
        LocalAccount(id = "acct-cinema", name = "Cinema Mode", handle = "@cinemanight")
    ),
    val baseApiUrl: String = StreamApiService.DEFAULT_BASE_API_URL
)

class UserSettingsStore(context: Context) {
    private val dataStore = context.applicationContext.userSettingsDataStore

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val accountListType = Types.newParameterizedType(List::class.java, LocalAccount::class.java)
    private val accountListAdapter = moshi.adapter<List<LocalAccount>>(accountListType)

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_code")
        val ACCENT = stringPreferencesKey("theme_accent")
        val PURE_OLED = booleanPreferencesKey("pure_oled_black")
        val QUALITY = stringPreferencesKey("default_quality")
        val SUBTITLES_ON = booleanPreferencesKey("subtitles_default_on")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume_enabled")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_streaming")
        val ACTIVE_ACCOUNT_ID = stringPreferencesKey("active_account_id")
        val SAVED_ACCOUNTS_JSON = stringPreferencesKey("saved_accounts_json")
        val SIGNED_OUT = booleanPreferencesKey("signed_out")
        val BASE_API_URL = stringPreferencesKey("base_api_url")
    }

    private val defaultAccounts = listOf(
        LocalAccount(id = "acct-main", name = "XZT Viewer", handle = "@xztviewer"),
        LocalAccount(id = "acct-cinema", name = "Cinema Mode", handle = "@cinemanight")
    )

    val settings: Flow<UserSettings> = dataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
            ?: AppLanguage.INDONESIAN
        val accent = ThemeAccent.entries.firstOrNull { it.name == prefs[Keys.ACCENT] }
            ?: ThemeAccent.CRIMSON
        val quality = DefaultStreamQuality.entries.firstOrNull { it.name == prefs[Keys.QUALITY] }
            ?: DefaultStreamQuality.AUTO

        val accounts = prefs[Keys.SAVED_ACCOUNTS_JSON]?.let { raw ->
            runCatching { accountListAdapter.fromJson(raw) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: defaultAccounts

        val isSignedOut = prefs[Keys.SIGNED_OUT] ?: false
        val activeId = prefs[Keys.ACTIVE_ACCOUNT_ID] ?: accounts.first().id
        val activeAccount = if (isSignedOut) {
            null
        } else {
            accounts.firstOrNull { it.id == activeId } ?: accounts.first()
        }

        UserSettings(
            language = lang,
            themeAccent = accent,
            pureOledBlack = prefs[Keys.PURE_OLED] ?: true,
            defaultQuality = quality,
            subtitlesDefaultOn = prefs[Keys.SUBTITLES_ON] ?: true,
            autoResumeEnabled = prefs[Keys.AUTO_RESUME] ?: true,
            wifiOnlyStreaming = prefs[Keys.WIFI_ONLY] ?: false,
            activeAccount = activeAccount,
            savedAccounts = accounts,
            baseApiUrl = prefs[Keys.BASE_API_URL]
                ?.takeIf { it.isNotBlank() }
                ?: StreamApiService.DEFAULT_BASE_API_URL
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeAccent(accent: ThemeAccent) {
        dataStore.edit { it[Keys.ACCENT] = accent.name }
    }

    suspend fun setPureOledBlack(enabled: Boolean) {
        dataStore.edit { it[Keys.PURE_OLED] = enabled }
    }

    suspend fun setDefaultQuality(quality: DefaultStreamQuality) {
        dataStore.edit { it[Keys.QUALITY] = quality.name }
    }

    suspend fun setSubtitlesDefaultOn(enabled: Boolean) {
        dataStore.edit { it[Keys.SUBTITLES_ON] = enabled }
    }

    suspend fun setAutoResumeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_RESUME] = enabled }
    }

    suspend fun setWifiOnlyStreaming(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun switchAccount(accountId: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_ACCOUNT_ID] = accountId
            prefs[Keys.SIGNED_OUT] = false
        }
    }

    suspend fun addAndSwitchAccount(name: String, handle: String) {
        val cleanName = name.trim().ifEmpty { "XZT Member" }
        val cleanHandle = handle.trim().let { raw ->
            if (raw.isEmpty()) "@${cleanName.lowercase().replace(" ", "")}"
            else if (raw.startsWith("@")) raw else "@$raw"
        }
        val newAccount = LocalAccount(
            id = "acct-${System.currentTimeMillis()}",
            name = cleanName,
            handle = cleanHandle
        )
        dataStore.edit { prefs ->
            val current = prefs[Keys.SAVED_ACCOUNTS_JSON]?.let { raw ->
                runCatching { accountListAdapter.fromJson(raw) }.getOrNull()
            } ?: defaultAccounts
            val updated = (current + newAccount).distinctBy { it.id }
            prefs[Keys.SAVED_ACCOUNTS_JSON] = accountListAdapter.toJson(updated)
            prefs[Keys.ACTIVE_ACCOUNT_ID] = newAccount.id
            prefs[Keys.SIGNED_OUT] = false
        }
    }

    suspend fun signOut() {
        dataStore.edit { it[Keys.SIGNED_OUT] = true }
    }

    suspend fun setBaseApiUrl(url: String) {
        val normalized = StreamApiService.normalizeBaseUrl(url)
        dataStore.edit { it[Keys.BASE_API_URL] = normalized }
    }

    suspend fun restoreFromSettings(
        languageCode: String?,
        themeAccentName: String?,
        pureOledBlack: Boolean?,
        defaultQualityName: String?,
        subtitlesDefaultOn: Boolean?,
        autoResumeEnabled: Boolean?,
        wifiOnlyStreaming: Boolean?
    ) {
        dataStore.edit { prefs ->
            languageCode?.let { code ->
                AppLanguage.entries.firstOrNull { it.code == code }?.let { prefs[Keys.LANGUAGE] = it.code }
            }
            themeAccentName?.let { name ->
                ThemeAccent.entries.firstOrNull { it.name == name }?.let { prefs[Keys.ACCENT] = it.name }
            }
            pureOledBlack?.let { prefs[Keys.PURE_OLED] = it }
            defaultQualityName?.let { qName ->
                DefaultStreamQuality.entries.firstOrNull { it.name == qName }?.let { prefs[Keys.QUALITY] = it.name }
            }
            subtitlesDefaultOn?.let { prefs[Keys.SUBTITLES_ON] = it }
            autoResumeEnabled?.let { prefs[Keys.AUTO_RESUME] = it }
            wifiOnlyStreaming?.let { prefs[Keys.WIFI_ONLY] = it }
        }
    }
}
