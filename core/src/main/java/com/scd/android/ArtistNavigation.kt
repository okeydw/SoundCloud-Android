package com.scd.android

import java.util.Locale

fun soundCloudUserId(value: String?): String? {
    val id = value?.trim()?.removePrefix("soundcloud:users:") ?: return null
    return id.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } && it.any { c -> c != '0' } }
}

sealed interface ArtistDestination {
    data class Catalog(val id: String) : ArtistDestination
    data class Profile(val urn: String) : ArtistDestination
}

data class TrackArtistLink(
    val name: String,
    val destination: ArtistDestination?,
    val avatarUrl: String? = null,
)

internal fun Track.creditedArtists(): List<EnrichmentArtist> = buildList {
    enrichment?.primary_artist?.let { add(it) }
    enrichment?.participants.orEmpty()
        .filter { it.role in setOf("primary", "co_primary", "co-primary", "featured") }
        .forEach { add(it.artist) }
}.filter { it.name.isNotBlank() }

fun Track.artistLinks(): List<TrackArtistLink> {
    val artists = creditedArtists().ifEmpty { Downloads.savedTrack(urn)?.creditedArtists().orEmpty() }
    if (artists.isEmpty()) {
        val publisher = (publisher_metadata?.artist ?: Downloads.savedTrack(urn)?.publisher_metadata?.artist)?.trim()
        if (!publisher.isNullOrEmpty() && !publisher.equals(user?.username?.trim(), ignoreCase = true)) {
            return listOf(TrackArtistLink(publisher, null))
        }
        val uploader = user ?: return emptyList()
        if (uploader.username.isBlank()) return emptyList()
        return listOf(
            TrackArtistLink(
                uploader.username,
                CatalogRepo.scUserUrn(uploader.urn.orEmpty())?.let(ArtistDestination::Profile),
                uploader.avatar_url?.takeIf(String::isNotBlank),
            ),
        )
    }
    return artists.distinctBy { it.id.takeIf(String::isNotBlank) ?: it.name.trim().lowercase(Locale.ROOT) }.map { artist ->
        val destination = artist.id.takeIf(String::isNotBlank)?.let(ArtistDestination::Catalog)
            ?: CatalogRepo.scUserUrn(artist.sc_user_id.orEmpty())?.let(ArtistDestination::Profile)
            ?: user?.takeIf { it.username.trim().equals(artist.name.trim(), ignoreCase = true) }
                ?.urn?.let(CatalogRepo::scUserUrn)?.let(ArtistDestination::Profile)
        val avatar = artist.avatar_url?.takeIf(String::isNotBlank)
            ?: user?.takeIf { it.username.trim().equals(artist.name.trim(), ignoreCase = true) }
                ?.avatar_url?.takeIf(String::isNotBlank)
        TrackArtistLink(artist.name, destination, avatar)
    }
}

fun List<TrackArtistLink>.navigable(): List<TrackArtistLink> = filter { it.destination != null }

val Track.displayArtist: String
    get() = artistLinks().joinToString(", ") { it.name }

fun ArtistDestination.open() {
    when (this) {
        is ArtistDestination.Catalog -> NavEvents.openCatalog(id)
        is ArtistDestination.Profile -> NavEvents.openUser(urn)
    }
}
