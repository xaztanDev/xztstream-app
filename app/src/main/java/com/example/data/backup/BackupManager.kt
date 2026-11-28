package com.example.data.backup

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@JsonClass(generateAdapter = true)
data class BackupProgressDto(
    val titleId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
data class BackupProviderDto(
    val value: String,
    val displayName: String,
    val version: String,
    val type: String,
    val disabled: Boolean,
    val isActive: Boolean
)

@JsonClass(generateAdapter = true)
data class BackupSettingsDto(
    val languageCode: String,
    val themeAccent: String,
    val pureOledBlack: Boolean,
    val defaultQuality: String,
    val subtitlesDefaultOn: Boolean,
    val autoResumeEnabled: Boolean,
    val wifiOnlyStreaming: Boolean
)

@JsonClass(generateAdapter = true)
data class XztBackupPayload(
    val app: String = "XZTstream",
    val version: String = "0.0.0.0",
    val exportedAt: Long,
    val watchlistTitleIds: List<String> = emptyList(),
    val playbackProgress: List<BackupProgressDto> = emptyList(),
    val providers: List<BackupProviderDto> = emptyList(),
    val settings: BackupSettingsDto? = null
)

object XztBackupSerializer {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(XztBackupPayload::class.java).indent("  ")

    fun encode(payload: XztBackupPayload): String = adapter.toJson(payload)

    fun decodeAndValidate(rawJson: String): Result<XztBackupPayload> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Backup file is empty"))
        }
        return runCatching {
            val payload = adapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Malformed backup JSON")
            if (!payload.app.equals("XZTstream", ignoreCase = true)) {
                throw IllegalArgumentException("File is not an XZTstream backup")
            }
            payload
        }
    }
}
