package com.scd.android

import kotlinx.serialization.Serializable

@Serializable
data class LyricCommentUser(val username: String? = null, val avatar_url: String? = null)

@Serializable
data class LyricComment(
    val id: Long = 0L,
    val timestamp: Long? = null,
    val body: String = "",
    val user: LyricCommentUser? = null,
    val created_at: String? = null,
)

@Serializable
data class LyricCommentsPage(val collection: List<LyricComment> = emptyList(), val has_more: Boolean = false)

@Serializable
data class LyricCandidate(
    val lrclibId: Long,
    val artist: String = "",
    val title: String = "",
    val album: String? = null,
    val durationSec: Long? = null,
    val syncedLrc: String? = null,
    val plainText: String? = null,
)

@Serializable
data class LyricCandidates(val candidates: List<LyricCandidate> = emptyList())
