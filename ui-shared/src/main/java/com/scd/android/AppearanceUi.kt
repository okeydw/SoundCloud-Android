package com.scd.android

import com.scd.android.ui.R

import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.core.graphics.drawable.toBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object Motion {
    const val duration = 320

}

private val launcherArtwork = mapOf(
    "aurora" to R.drawable.launcher_aurora,
    "cassette" to R.drawable.launcher_cassette,
    "cat" to R.drawable.launcher_cat,
    "classic" to R.drawable.launcher_classic,
    "dusk" to R.drawable.launcher_dusk,
    "ember" to R.drawable.launcher_ember,
    "frost" to R.drawable.launcher_frost,
    "glass" to R.drawable.launcher_glass,
    "gold" to R.drawable.launcher_gold,
    "holo" to R.drawable.launcher_holo,
    "jelly" to R.drawable.launcher_jelly,
    "mono" to R.drawable.launcher_mono,
    "moon" to R.drawable.launcher_moon,
    "neon" to R.drawable.launcher_neon,
    "paper" to R.drawable.launcher_paper,
    "phones" to R.drawable.launcher_phones,
    "pixel" to R.drawable.launcher_pixel,
    "polar_night" to R.drawable.launcher_polar_night,
    "porcelain" to R.drawable.launcher_porcelain,
    "sakura" to R.drawable.launcher_sakura,
    "synthwave" to R.drawable.launcher_synthwave,
    "vinyl" to R.drawable.launcher_vinyl,
    "wave" to R.drawable.launcher_wave,
)

@Composable
internal fun LauncherIconGallery() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(LauncherIcons.current(context)) }
    var source by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) source = uri }
    val label = stringResource(R.string.app_name)
    source?.let { uri ->
        CropDialog(
            source = uri,
            onDismiss = { source = null },
            aspect = 1f,
            save = { bmp -> LauncherIcons.pinCustom(context, bmp, label) },
        ) { ok ->
            source = null
            android.widget.Toast.makeText(
                context,
                context.getString(if (ok) R.string.icon_pinned else R.string.icon_pin_failed),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }
    Text(stringResource(R.string.icon_title), modifier = Modifier.settingsAnchor(stringResource(R.string.icon_title)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Text(
        stringResource(R.string.icon_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(14.dp))
    Text(stringResource(LauncherIcons.labels.getValue(current)), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    AppIconGrid {
        LauncherIcons.labels.forEach { (id, title) ->
            val image = launcherArtwork[id]
            val preview = if (image != null) androidx.compose.ui.res.painterResource(image) else remember(context, id) {
                BitmapPainter(LauncherIcons.preview(context, id).toBitmap(144, 144).asImageBitmap())
            }
            AppIconTile(preview, stringResource(title), current == id, adaptiveBackground = image != null) {
                if (LauncherIcons.apply(context, id)) {
                    current = id
                    android.widget.Toast.makeText(context, context.getString(R.string.icon_changed), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    if (LauncherIcons.canPin(context)) {
        AppAccentButton(
            text = stringResource(R.string.icon_custom),
            icon = R.drawable.ic_image,
            modifier = Modifier.fillMaxWidth(),
            onClick = { runCatching { picker.launch("image/*") } },
        )
        Text(
            stringResource(R.string.icon_custom_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
