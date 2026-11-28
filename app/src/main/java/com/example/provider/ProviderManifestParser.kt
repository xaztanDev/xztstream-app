package com.example.provider

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object ProviderManifestParser {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val listType = Types.newParameterizedType(
        List::class.java,
        ProviderManifestEntry::class.java
    )
    private val adapter = moshi.adapter<List<ProviderManifestEntry>>(listType)

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun parseAndValidate(rawJson: String): Result<List<ProviderManifestEntry>> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Manifest JSON is empty"))
        }
        return runCatching {
            val parsed = adapter.fromJson(rawJson)
                ?: throw IllegalArgumentException("Malformed manifest JSON array")
            val valid = parsed.filter { entry ->
                entry.displayName.isNotBlank() &&
                    entry.value.isNotBlank() &&
                    entry.version.isNotBlank() &&
                    entry.value.matches(Regex("^[a-zA-Z0-9_-]+$"))
            }
            if (valid.isEmpty()) {
                throw IllegalStateException("No valid provider entries found in manifest")
            }
            valid
        }
    }

    suspend fun fetchRemoteManifest(manifestUrl: String): Result<List<ProviderManifestEntry>> =
        withContext(Dispatchers.IO) {
            val trimmed = manifestUrl.trim()
            if (!trimmed.startsWith("https://", ignoreCase = true) &&
                !trimmed.startsWith("http://", ignoreCase = true)
            ) {
                return@withContext Result.failure(
                    IllegalArgumentException("Manifest URL must start with http:// or https://")
                )
            }
            runCatching {
                withTimeout(6_000L) {
                    val request = Request.Builder()
                        .url(trimmed)
                        .header("Accept", "application/json")
                        .build()
                    okHttpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("Manifest endpoint returned HTTP ${response.code}")
                        }
                        val body = response.body?.string().orEmpty()
                        parseAndValidate(body).getOrThrow()
                    }
                }
            }
        }
}
