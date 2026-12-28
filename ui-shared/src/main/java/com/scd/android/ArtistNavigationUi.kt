package com.scd.android

import com.scd.android.ui.R

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtistActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, androidx.compose.ui.Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun artistAccountLabel(account: ArtistScAccount, accounts: List<ArtistScAccount>): String {
    fun kind(role: String) = when (role) {
        "main" -> R.string.catalog_account_main
        "demo" -> R.string.catalog_account_demo
        else -> R.string.catalog_sc_profile
    }
    val label = stringResource(kind(account.role))
    val siblings = accounts.filter { kind(it.role) == kind(account.role) }
    return if (siblings.size > 1) "$label ${siblings.indexOf(account) + 1}" else label
}

@Composable
fun TrackArtistNames(
    track: Track,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = !Prefs.offline,
    fallbackName: String = "",
    onOpen: (ArtistDestination) -> Unit = { it.open() },
    onPickMultiple: ((List<TrackArtistLink>) -> Unit)? = null,
) {
    val artists = remember(track) { track.artistLinks() }
    val navigable = remember(artists) { artists.navigable() }
    val label = remember(artists, fallbackName) {
        if (artists.isEmpty()) fallbackName else artists.joinToString(", ") { it.name }
    }
    val canClick = enabled && navigable.isNotEmpty()
    val clickModifier = if (canClick) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) {
            if (navigable.size > 1 && onPickMultiple != null) {
                onPickMultiple(navigable)
            } else {
                navigable.first().destination?.let(onOpen)
            }
        }
    } else Modifier
    Text(
        label,
        modifier = modifier.then(clickModifier),
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
