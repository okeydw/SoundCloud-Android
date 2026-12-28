package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class EnabledProvidersResponse(
    val providers: List<String> = emptyList(),
)

@Serializable
data class LinkedProvider(
    val provider: String = "",
    val displayName: String? = null,
    val username: String? = null,
    val linkedAt: String = "",
)

@Serializable
data class NativeAccountInfo(
    val ownerUserId: String = "",
    val urn: String = "",
    val isNative: Boolean = false,
    val username: String = "",
    val handle: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val scConnected: Boolean = false,
    val scUserId: String? = null,
    val scUsername: String? = null,
    val hasMobileAccess: Boolean = false,
    val providers: List<LinkedProvider> = emptyList(),
    val enabledProviders: List<String> = emptyList(),
)

@Serializable
data class ProfileEditResult(
    val username: String? = null,
    val handle: String? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val syncedToSoundcloud: Boolean = false,
)

@Serializable
data class ProviderStartResult(
    val url: String = "",
    val loginRequestId: String = "",
)

@Serializable
data class MergePreview(
    val scUserId: String = "",
    val scUsername: String = "",
    val scAvatarUrl: String? = null,
    val localLikes: Long = 0,
    val localPlaylists: Long = 0,
    val localFollowings: Long = 0,
    val localComments: Long = 0,
)

@Serializable
data class ConflictPreview(
    val provider: String = "",
    val existingOwnerUserId: String = "",
    val existingUsername: String? = null,
    val existingAvatarUrl: String? = null,
)

@Serializable
data class ProviderStatusResult(
    val status: String = "",
    val sessionId: String? = null,
    val error: String? = null,
    val merge: MergePreview? = null,
    val conflict: ConflictPreview? = null,
)

@Serializable
data class CompleteMergeResult(
    val connected: Boolean = false,
    val scUserId: String = "",
    val enqueuedLikes: Long = 0,
    val enqueuedPlaylists: Long = 0,
    val enqueuedFollowings: Long = 0,
    val enqueuedComments: Long = 0,
)

enum class ProviderAuthPhase { Idle, Starting, Waiting, MergePending, Conflict, Failed, Done }

object NativeAccountState {
    val DEFAULT_FREE_PROVIDERS = listOf("google", "discord", "vk", "yandex")

    var account by mutableStateOf<NativeAccountInfo?>(null)
        private set
    var enabledProviders by mutableStateOf(DEFAULT_FREE_PROVIDERS)
        private set
    var loading by mutableStateOf(false)
        private set
    var authPhase by mutableStateOf(ProviderAuthPhase.Idle)
        private set
    var authProvider by mutableStateOf<String?>(null)
        private set
    var authUrl by mutableStateOf<String?>(null)
        private set
    var loginRequestId by mutableStateOf<String?>(null)
        private set
    var mergePreview by mutableStateOf<MergePreview?>(null)
        private set
    var conflictPreview by mutableStateOf<ConflictPreview?>(null)
        private set
    var authError by mutableStateOf<String?>(null)
        private set

    private var pollJob: Job? = null

    suspend fun refreshProviders() {
        val loaded = runCatching { Api.enabledAuthProviders() }.getOrNull()
        if (!loaded.isNullOrEmpty()) enabledProviders = loaded
    }

    suspend fun refresh() {
        if (Prefs.offline || Api.sessionId.isNullOrBlank()) return
        loading = true
        try {
            val info = runCatching { Api.meAccount() }.getOrNull()
            if (info != null) {
                account = info
                if (info.enabledProviders.isNotEmpty()) enabledProviders = info.enabledProviders
                info.username.takeIf { it.isNotBlank() }?.let(Prefs::saveUsername)
                info.avatarUrl?.let(Prefs::saveAvatar)
                info.urn.takeIf { it.isNotBlank() }?.let(Prefs::saveUserUrn)
            }
        } finally {
            loading = false
        }
    }

    fun startProvider(
        scope: CoroutineScope,
        provider: String,
        mode: String,
        openUrl: (String) -> Unit,
        onSignedIn: (String) -> Unit,
    ) {
        cancelAuth()
        authProvider = provider
        authPhase = ProviderAuthPhase.Starting
        authError = null
        pollJob = scope.launch {
            val started = runCatching { Api.startProviderAuth(provider, mode) }.getOrElse { err ->
                authPhase = ProviderAuthPhase.Failed
                authError = err.message
                return@launch
            }
            if (started.url.isBlank() || started.loginRequestId.isBlank()) {
                authPhase = ProviderAuthPhase.Failed
                return@launch
            }
            authUrl = started.url
            loginRequestId = started.loginRequestId
            authPhase = ProviderAuthPhase.Waiting
            openUrl(started.url)

            val reqId = started.loginRequestId
            var attempts = 0
            while (isActive && attempts < 240) {
                delay(1_200L)
                attempts++
                val status = runCatching { Api.providerAuthStatus(reqId) }.getOrNull() ?: continue
                when (status.status) {
                    "pending", "processing" -> continue
                    "completed" -> {
                        if (mode == "login" && !status.sessionId.isNullOrBlank()) {
                            onSignedIn(status.sessionId)
                        }
                        withContext(Dispatchers.Main) {
                            authPhase = ProviderAuthPhase.Done
                            authError = null
                        }
                        refresh()
                        return@launch
                    }
                    "merge_pending" -> {
                        mergePreview = status.merge
                        authPhase = ProviderAuthPhase.MergePending
                        return@launch
                    }
                    "conflict" -> {
                        conflictPreview = status.conflict
                        authError = status.error
                        authPhase = ProviderAuthPhase.Conflict
                        return@launch
                    }
                    else -> {
                        authError = status.error
                        authPhase = ProviderAuthPhase.Failed
                        return@launch
                    }
                }
            }
            authPhase = ProviderAuthPhase.Failed
        }
    }

    suspend fun completeMerge(mode: String): CompleteMergeResult? {
        val id = loginRequestId ?: return null
        val result = runCatching { Api.completeSoundCloudMerge(id, mode) }.getOrNull() ?: return null
        cancelAuth()
        refresh()
        return result
    }

    suspend fun unlink(provider: String): Boolean {
        val ok = runCatching { Api.unlinkAuthProvider(provider) }.isSuccess
        if (ok) refresh()
        return ok
    }

    fun cancelAuth() {
        pollJob?.cancel()
        pollJob = null
        authPhase = ProviderAuthPhase.Idle
        authProvider = null
        authUrl = null
        loginRequestId = null
        mergePreview = null
        conflictPreview = null
        authError = null
    }
}
