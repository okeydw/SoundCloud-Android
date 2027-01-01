package com.scd.android

import com.scd.android.ui.R

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
fun LocalTrackEditDialog(track: Track, onDismiss: () -> Unit, onSaved: (Track) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var title by remember(track.urn) { mutableStateOf(track.title) }
    var artist by remember(track.urn) { mutableStateOf(track.displayArtist) }
    var coverUri by remember(track.urn) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) coverUri = uri
    }

    AppDialog(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.local_audio_edit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(scheme.surfaceVariant)
                        .clickable { runCatching { pickCover.launch("image/*") } },
                    contentAlignment = Alignment.Center,
                ) {
                    val model: Any? = coverUri ?: track.artModel("t250x250")
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(painterResource(R.drawable.ic_image), null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                    }
                }
                OutlinedButton(onClick = { runCatching { pickCover.launch("image/*") } }, shape = RoundedCornerShape(12.dp)) {
                    Text(stringResource(R.string.local_audio_pick_cover))
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.local_audio_title)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = artist,
                onValueChange = { artist = it },
                label = { Text(stringResource(R.string.local_audio_artist)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(
                    enabled = !busy && title.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        busy = true
                        scope.launch {
                            val updated = LocalAudio.updateTrack(context, track.urn, title, artist, coverUri)
                            busy = false
                            if (updated != null) {
                                Toast.makeText(context, context.getString(R.string.local_audio_saved), Toast.LENGTH_SHORT).show()
                                onSaved(updated)
                                onDismiss()
                            } else {
                                Toast.makeText(context, context.getString(R.string.local_audio_failed), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
