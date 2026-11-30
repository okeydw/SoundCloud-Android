package com.scd.android

import kotlinx.serialization.Serializable

@Serializable
data class AccountSyncStatus(
    val delayedCount: Int = 0,
    val retryInSec: Long? = null,
    val deadCount: Int = 0,
    val needsRelogin: Boolean = false,
) {
    val retryMinutes: Long? get() = retryInSec?.takeIf { it > 0 }?.let { (it - 1) / 60 + 1 }
    companion object {
        const val GUIDE = "https://docs.getsoundcloud.app/fix/sync"
    }
}
