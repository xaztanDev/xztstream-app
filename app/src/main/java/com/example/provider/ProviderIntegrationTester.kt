package com.example.provider

import com.example.data.remote.CatalogSchemaValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class ProviderTestStep(val label: String) {
    CATALOG("Catalog"),
    POSTS("Posts"),
    META("Meta"),
    EPISODES("Episodes"),
    STREAM("Stream")
}

enum class ProviderStepStatus {
    PASSED,
    FAILED,
    SKIPPED
}

data class ProviderStepOutcome(
    val step: ProviderTestStep,
    val status: ProviderStepStatus,
    val detail: String = "",
    val durationMs: Long = 0L
)

data class ProviderTestReport(
    val providerId: String,
    val providerName: String,
    val steps: List<ProviderStepOutcome>,
    val totalDurationMs: Long
) {
    val passedCount: Int get() = steps.count { it.status == ProviderStepStatus.PASSED }
    val failedCount: Int get() = steps.count { it.status == ProviderStepStatus.FAILED }
    val skippedCount: Int get() = steps.count { it.status == ProviderStepStatus.SKIPPED }
    val isOverallPassed: Boolean get() = failedCount == 0
}

data class ProviderSuiteReport(
    val reports: List<ProviderTestReport>,
    val totalDurationMs: Long
) {
    val passedProviders: Int get() = reports.count { it.isOverallPassed }
    val failedProviders: Int get() = reports.count { !it.isOverallPassed }
}

data class ProviderTestContext(
    val commonHeaders: Map<String, String> = mapOf(
        "User-Agent" to "XZTstream/0.0.0.0 (Android)",
        "Accept" to "application/json"
    ),
    val timeoutMs: Long = 10_000L,
    val postsToTest: Int = 2,
    val linksToTest: Int = 2
)

sealed interface SchemaValidationResult {
    data class Valid(val summary: String) : SchemaValidationResult
    data class Invalid(val issues: List<String>) : SchemaValidationResult
}

object ProviderSchemaValidator {
    fun validatePosts(posts: List<ProviderPost>): SchemaValidationResult {
        if (posts.isEmpty()) {
            return SchemaValidationResult.Invalid(listOf("Posts list cannot be empty"))
        }
        val issues = mutableListOf<String>()
        posts.forEachIndexed { idx, post ->
            if (post.title.isBlank()) issues += "Post[$idx]: title cannot be empty"
            if (post.link.isBlank()) issues += "Post[$idx]: link cannot be empty"
            if (post.image.isNotBlank() && !CatalogSchemaValidator.isValidHttpUrl(post.image)) {
                issues += "Post[$idx]: image must be a valid HTTP/HTTPS URL"
            }
        }
        return if (issues.isEmpty()) {
            SchemaValidationResult.Valid("${posts.size} post(s) valid")
        } else {
            SchemaValidationResult.Invalid(issues)
        }
    }

    fun validateMeta(meta: ProviderMetaInfo?): SchemaValidationResult {
        if (meta == null) {
            return SchemaValidationResult.Invalid(listOf("Meta info is null"))
        }
        val issues = mutableListOf<String>()
        if (meta.title.isBlank()) issues += "Meta title cannot be empty"
        if (meta.type.isBlank()) issues += "Meta type cannot be empty"
        if (meta.image.isNotBlank() && !CatalogSchemaValidator.isValidHttpUrl(meta.image)) {
            issues += "Meta image must be a valid HTTP/HTTPS URL"
        }
        if (meta.linkList.isEmpty()) {
            issues += "Meta linkList cannot be empty"
        } else {
            meta.linkList.forEachIndexed { i, group ->
                if (group.title.isBlank()) issues += "LinkList[$i]: title cannot be empty"
                group.directLinks.forEachIndexed { j, direct ->
                    if (direct.title.isBlank()) issues += "DirectLink[$i][$j]: title cannot be empty"
                    if (!CatalogSchemaValidator.isValidHttpUrl(direct.link)) {
                        issues += "DirectLink[$i][$j]: link must be a valid URL"
                    }
                }
            }
        }
        return if (issues.isEmpty()) {
            SchemaValidationResult.Valid("Meta valid (${meta.linkList.size} link group(s))")
        } else {
            SchemaValidationResult.Invalid(issues)
        }
    }

    fun validateEpisodes(episodes: List<ProviderEpisodeLink>): SchemaValidationResult {
        if (episodes.isEmpty()) {
            return SchemaValidationResult.Invalid(listOf("Episodes list cannot be empty"))
        }
        val issues = mutableListOf<String>()
        episodes.forEachIndexed { idx, ep ->
            if (ep.title.isBlank()) issues += "Episode[$idx]: title cannot be empty"
            if (ep.link.isBlank()) issues += "Episode[$idx]: link cannot be empty"
        }
        return if (issues.isEmpty()) {
            SchemaValidationResult.Valid("${episodes.size} episode(s) valid")
        } else {
            SchemaValidationResult.Invalid(issues)
        }
    }

    fun validateStreams(streams: List<ProviderStream>): SchemaValidationResult {
        if (streams.isEmpty()) {
            return SchemaValidationResult.Invalid(listOf("Streams list cannot be empty"))
        }
        val issues = mutableListOf<String>()
        streams.forEachIndexed { idx, stream ->
            if (stream.server.isBlank()) issues += "Stream[$idx]: server cannot be empty"
            if (stream.type.isBlank()) issues += "Stream[$idx]: type cannot be empty"
            if (!CatalogSchemaValidator.isValidHttpUrl(stream.link)) {
                issues += "Stream[$idx]: link must be a valid HTTP/HTTPS URL"
            }
        }
        return if (issues.isEmpty()) {
            SchemaValidationResult.Valid("${streams.size} stream(s) valid")
        } else {
            SchemaValidationResult.Invalid(issues)
        }
    }
}

/**
 * Native Kotlin provider integration tester verifying catalog, posts, meta,
 * episodes, and streams end-to-end with schema validation.
 */
class ProviderIntegrationTester(
    private val context: ProviderTestContext = ProviderTestContext()
) {
    suspend fun testProvider(provider: XztMediaProvider): ProviderTestReport =
        withContext(Dispatchers.Default) {
            val suiteStart = System.currentTimeMillis()
            val outcomes = mutableListOf<ProviderStepOutcome>()

            // Step 1: Catalog
            val tCatalog = System.currentTimeMillis()
            val catalog = runCatching { provider.getCatalog() }.getOrDefault(emptyList())
            if (catalog.isEmpty()) {
                outcomes += ProviderStepOutcome(
                    step = ProviderTestStep.CATALOG,
                    status = ProviderStepStatus.FAILED,
                    detail = "No catalog sections defined",
                    durationMs = System.currentTimeMillis() - tCatalog
                )
                return@withContext ProviderTestReport(
                    providerId = provider.manifest.value,
                    providerName = provider.manifest.displayName,
                    steps = outcomes + remainingFailed(ProviderTestStep.CATALOG),
                    totalDurationMs = System.currentTimeMillis() - suiteStart
                )
            }
            outcomes += ProviderStepOutcome(
                step = ProviderTestStep.CATALOG,
                status = ProviderStepStatus.PASSED,
                detail = "${catalog.size} section(s)",
                durationMs = System.currentTimeMillis() - tCatalog
            )

            // Step 2: Posts
            val tPosts = System.currentTimeMillis()
            val chosenSection = catalog.first()
            val postsResult = runCatching {
                withTimeout(context.timeoutMs) {
                    provider.getPosts(filter = chosenSection.filter, page = 1)
                }
            }
            val posts = postsResult.getOrNull().orEmpty()
            val postsValidation = ProviderSchemaValidator.validatePosts(posts)
            if (postsResult.isFailure || postsValidation is SchemaValidationResult.Invalid) {
                val msg = postsResult.exceptionOrNull()?.message
                    ?: (postsValidation as? SchemaValidationResult.Invalid)?.issues?.firstOrNull()
                    ?: "Posts validation failed"
                outcomes += ProviderStepOutcome(
                    step = ProviderTestStep.POSTS,
                    status = ProviderStepStatus.FAILED,
                    detail = msg,
                    durationMs = System.currentTimeMillis() - tPosts
                )
                return@withContext ProviderTestReport(
                    providerId = provider.manifest.value,
                    providerName = provider.manifest.displayName,
                    steps = outcomes + remainingFailed(ProviderTestStep.POSTS),
                    totalDurationMs = System.currentTimeMillis() - suiteStart
                )
            }
            outcomes += ProviderStepOutcome(
                step = ProviderTestStep.POSTS,
                status = ProviderStepStatus.PASSED,
                detail = "${posts.size} title(s)",
                durationMs = System.currentTimeMillis() - tPosts
            )

            // Step 3: Meta
            val tMeta = System.currentTimeMillis()
            val samplePosts = posts.take(context.postsToTest.coerceAtLeast(1))
            val validMetas = mutableListOf<ProviderMetaInfo>()
            var lastMetaError: String? = null
            for (post in samplePosts) {
                val metaAttempt = runCatching {
                    withTimeout(context.timeoutMs) { provider.getMeta(post.link) }
                }
                val meta = metaAttempt.getOrNull()
                when (val metaValidation = ProviderSchemaValidator.validateMeta(meta)) {
                    is SchemaValidationResult.Valid -> if (meta != null) validMetas += meta
                    is SchemaValidationResult.Invalid -> {
                        lastMetaError = metaAttempt.exceptionOrNull()?.message
                            ?: metaValidation.issues.firstOrNull()
                    }
                }
            }
            if (validMetas.isEmpty()) {
                outcomes += ProviderStepOutcome(
                    step = ProviderTestStep.META,
                    status = ProviderStepStatus.FAILED,
                    detail = lastMetaError ?: "No valid meta retrieved",
                    durationMs = System.currentTimeMillis() - tMeta
                )
                return@withContext ProviderTestReport(
                    providerId = provider.manifest.value,
                    providerName = provider.manifest.displayName,
                    steps = outcomes + remainingFailed(ProviderTestStep.META),
                    totalDurationMs = System.currentTimeMillis() - suiteStart
                )
            }
            outcomes += ProviderStepOutcome(
                step = ProviderTestStep.META,
                status = ProviderStepStatus.PASSED,
                detail = "${validMetas.size} meta valid",
                durationMs = System.currentTimeMillis() - tMeta
            )

            // Step 4 & 5: Episodes + Stream
            val episodeGroups = validMetas.flatMap { it.linkList }.filter { it.episodesLink.isNotBlank() }
            val directLinks = validMetas.flatMap { it.linkList }.flatMap { it.directLinks }

            var streamTested = false
            if (episodeGroups.isNotEmpty()) {
                val tEp = System.currentTimeMillis()
                val epResult = runCatching {
                    withTimeout(context.timeoutMs) {
                        provider.getEpisodes(episodeGroups.first().episodesLink)
                    }
                }
                val episodes = epResult.getOrNull().orEmpty()
                val epValidation = ProviderSchemaValidator.validateEpisodes(episodes)
                if (epResult.isSuccess && epValidation is SchemaValidationResult.Valid) {
                    outcomes += ProviderStepOutcome(
                        step = ProviderTestStep.EPISODES,
                        status = ProviderStepStatus.PASSED,
                        detail = "${episodes.size} episode(s)",
                        durationMs = System.currentTimeMillis() - tEp
                    )
                    val tStream = System.currentTimeMillis()
                    val streamOutcome = verifyStream(provider, episodes.first().link, "series", tStream)
                    outcomes += streamOutcome
                    streamTested = streamOutcome.status == ProviderStepStatus.PASSED
                } else {
                    outcomes += ProviderStepOutcome(
                        step = ProviderTestStep.EPISODES,
                        status = ProviderStepStatus.FAILED,
                        detail = epResult.exceptionOrNull()?.message
                            ?: (epValidation as? SchemaValidationResult.Invalid)?.issues?.firstOrNull()
                            ?: "No episodes returned",
                        durationMs = System.currentTimeMillis() - tEp
                    )
                }
            } else {
                outcomes += ProviderStepOutcome(
                    step = ProviderTestStep.EPISODES,
                    status = ProviderStepStatus.SKIPPED,
                    detail = if (directLinks.isNotEmpty()) "Direct stream links used" else "No episodes link"
                )
            }

            if (!streamTested && directLinks.isNotEmpty()) {
                val tStream = System.currentTimeMillis()
                var lastStreamOutcome: ProviderStepOutcome? = null
                for (direct in directLinks.take(context.linksToTest.coerceAtLeast(1))) {
                    val outcome = verifyStream(provider, direct.link, direct.type, tStream)
                    lastStreamOutcome = outcome
                    if (outcome.status == ProviderStepStatus.PASSED) {
                        break
                    }
                }
                if (lastStreamOutcome != null) {
                    outcomes += lastStreamOutcome
                    streamTested = lastStreamOutcome.status == ProviderStepStatus.PASSED
                }
            } else if (outcomes.none { it.step == ProviderTestStep.STREAM }) {
                outcomes += ProviderStepOutcome(
                    step = ProviderTestStep.STREAM,
                    status = ProviderStepStatus.FAILED,
                    detail = "No stream links available to verify"
                )
            }

            ProviderTestReport(
                providerId = provider.manifest.value,
                providerName = provider.manifest.displayName,
                steps = outcomes,
                totalDurationMs = System.currentTimeMillis() - suiteStart
            )
        }

    suspend fun testAllProviders(
        providers: List<XztMediaProvider> = BuiltInProviders.all.filter { !it.manifest.disabled }
    ): ProviderSuiteReport = withContext(Dispatchers.Default) {
        val suiteStart = System.currentTimeMillis()
        val reports = providers.map { provider -> testProvider(provider) }
        ProviderSuiteReport(
            reports = reports,
            totalDurationMs = System.currentTimeMillis() - suiteStart
        )
    }

    private suspend fun verifyStream(
        provider: XztMediaProvider,
        link: String,
        type: String,
        startTimeMs: Long
    ): ProviderStepOutcome {
        val streamResult = runCatching {
            withTimeout(context.timeoutMs) {
                provider.getStream(link = link, type = type)
            }
        }
        val streams = streamResult.getOrNull().orEmpty()
        val validation = ProviderSchemaValidator.validateStreams(streams)
        val elapsed = System.currentTimeMillis() - startTimeMs
        return if (streamResult.isSuccess && validation is SchemaValidationResult.Valid) {
            ProviderStepOutcome(
                step = ProviderTestStep.STREAM,
                status = ProviderStepStatus.PASSED,
                detail = "${streams.size} stream(s) • ${streams.first().quality}",
                durationMs = elapsed
            )
        } else {
            ProviderStepOutcome(
                step = ProviderTestStep.STREAM,
                status = ProviderStepStatus.FAILED,
                detail = streamResult.exceptionOrNull()?.message
                    ?: (validation as? SchemaValidationResult.Invalid)?.issues?.firstOrNull()
                    ?: "Stream check failed",
                durationMs = elapsed
            )
        }
    }

    private fun remainingFailed(failedAt: ProviderTestStep): List<ProviderStepOutcome> {
        val order = ProviderTestStep.entries
        val startIndex = order.indexOf(failedAt) + 1
        return order.drop(startIndex).map { step ->
            ProviderStepOutcome(
                step = step,
                status = ProviderStepStatus.SKIPPED,
                detail = "Skipped after ${failedAt.label} failure"
            )
        }
    }
}
