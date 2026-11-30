package com.scd.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource

@Composable
internal fun ExtendedAccessRow(open: (String) -> Unit) {
    val user = Prefs.userUrn ?: return
    if (Prefs.offline) return
    key(user) {
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf<MobileAccess?>(null) }
        var pending by rememberSaveable { mutableStateOf<String?>(null) }
        var refreshing by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf(false) }
        var desktop by remember { mutableStateOf(false) }
        var unlink by remember { mutableStateOf(false) }
        LaunchedEffect(refreshing) {
            try { status = Api.mobileAccess() }
            catch (e: CancellationException) { throw e }
            catch (e: ApiHttpException) { problem = e.code !in setOf(403, 404) }
            catch (_: Exception) { problem = true }
        }
        LaunchedEffect(pending) {
            val id = pending ?: return@LaunchedEffect
            repeat(100) {
                delay(3000)
                val result = try { Api.mobileLinkStatus(id) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { return@repeat }
                when (result) {
                    "completed" -> { pending = null; refreshing++; return@LaunchedEffect }
                    "failed", "expired", "account_mismatch" -> { pending = null; problem = true; return@LaunchedEffect }
                }
            }
            pending = null
            problem = true
        }
        if (status?.available == true || problem) Column(Modifier.fillMaxWidth().padding(12.dp)) {
            val active = status?.linked == true && status?.status == "active"
            Text(stringResource(R.string.sc_extended), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(when {
                desktop -> R.string.sc_desktop_link
                problem -> R.string.error_network
                pending != null -> R.string.sc_link_wait
                active -> R.string.sc_access_active
                status?.status == "relink_required" && status?.linked == true -> R.string.sc_relink
                else -> R.string.sc_access_inactive
            }), style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !busy && pending == null, onClick = {
                if (problem || desktop) { problem = false; desktop = false; refreshing++ }
                else if (active) unlink = true
                else scope.launch {
                    busy = true
                    try {
                        val link = Api.startMobileAccess()
                        val url = link.browserUrl()
                        if (link.needsDesktopCallback()) desktop = true
                        else if (url != null) { desktop = false; open(url); pending = link.id }
                        else problem = true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { problem = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(if (problem || desktop) R.string.retry_action else if (active) R.string.sc_disconnect else R.string.sc_connect)) }
            if (unlink) AlertDialog(onDismissRequest = { unlink = false }, title = { Text(stringResource(R.string.sc_disconnect_confirm)) },
                confirmButton = { TextButton(onClick = {
                    unlink = false
                    scope.launch {
                        busy = true
                        try { Api.disconnectMobileAccess(); refreshing++ }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { problem = true }
                        finally { busy = false }
                    }
                }) { Text(stringResource(R.string.sc_disconnect)) } },
                dismissButton = { TextButton(onClick = { unlink = false }) { Text(stringResource(R.string.cancel)) } })
        }
    }
}
