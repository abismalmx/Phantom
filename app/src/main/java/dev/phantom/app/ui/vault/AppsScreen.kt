package dev.phantom.app.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.phantom.app.R
import dev.phantom.app.clone.CloneUpdateInfo
import dev.phantom.app.clone.CloneUpdateState
import dev.phantom.app.privilege.ShizukuPrivilegeBridge

@Composable
fun AppsScreen(vm: VaultViewModel, decoy: Boolean) {
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AppItem?>(null) }
    var tempPermsTarget by remember { mutableStateOf<AppItem?>(null) }
    val appsMain by vm.appsMain.collectAsState()
    val appsWork by vm.appsWork.collectAsState()
    val shizuku by vm.shizukuState.collectAsState()
    val ready by vm.servicesReady.collectAsState()
    val cloneUpdates by vm.cloneUpdates.collectAsState()
    val updatingAll by vm.updatingAll.collectAsState()
    val updateProgress by vm.updateProgress.collectAsState()
    val updateMap = cloneUpdates.associateBy { it.packageName }

    val apps = if (tab == 0) appsMain else if (decoy) emptyList() else appsWork
    val filtered = if (query.isBlank()) apps else apps.filter {
        it.wrapper.label.contains(query, ignoreCase = true) ||
            it.wrapper.packageName.contains(query, ignoreCase = true)
    }
    val workDown = tab == 1 && !decoy && !ready
    val paused = remember(tab, ready) { workDown && vm.isWorkProfilePaused() }

    Column(modifier = Modifier.fillMaxSize()) {
        PageIntro(stringResource(R.string.ph_ui_apps_title), stringResource(R.string.ph_ui_apps_desc))
        TabRow(selectedTabIndex = tab,
            modifier = Modifier.padding(horizontal = 20.dp).clip(MaterialTheme.shapes.small),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.ph_apps_personal)) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.ph_apps_work)) })
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            label = { Text(stringResource(R.string.ph_search_apps)) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = if (query.isNotEmpty()) ({
                IconButton(onClick = { query = "" }) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.ph_ui_clear_search))
                }
            }) else null,
            shape = MaterialTheme.shapes.small,
            singleLine = true
        )
        if (workDown) {
            // Do not render a stale work list: while paused/offline the icons
            // cannot load and every app would look gray/disabled.
            Text(
                stringResource(
                    if (paused) R.string.ph_work_paused_desc else R.string.ph_work_found_desc
                ),
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            if (tab == 1 && !decoy) {
                CloneUpdateSummary(vm, cloneUpdates, updatingAll, updateProgress)
            }
            if (filtered.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 32.dp)) {
                    Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp))
                    Text(stringResource(if (query.isBlank()) R.string.ph_no_apps else R.string.ph_ui_empty_search),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(stringResource(if (query.isBlank()) R.string.ph_ui_empty_apps_desc else R.string.ph_ui_empty_search_desc),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.wrapper.packageName }) { item ->
                    val info = if (tab == 1 && !decoy) updateMap[item.wrapper.packageName] else null
                    AppRow(item, updateInfo = info, onClick = { selected = item })
                }
            }
        }
    }

    selected?.let { item ->
        AppActionDialog(
            vm = vm,
            item = item,
            isWork = tab == 1,
            shizukuBound = shizuku == ShizukuPrivilegeBridge.State.BOUND,
            updateInfo = if (tab == 1 && !decoy) updateMap[item.wrapper.packageName] else null,
            onDismiss = { selected = null },
            onTempPerms = { vm.refreshTempPerms(); tempPermsTarget = item; selected = null }
        )
    }

    tempPermsTarget?.let { item ->
        TempPermissionsDialog(vm = vm, item = item, onDismiss = { tempPermsTarget = null })
    }
}

@Composable
private fun AppRow(item: AppItem, updateInfo: CloneUpdateInfo? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (item.icon != null) {
                    Image(bitmap = item.icon, contentDescription = null, modifier = Modifier.size(36.dp))
                } else {
                    Icon(Icons.Filled.Android, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.wrapper.label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(item.wrapper.packageName, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.wrapper.isHidden) {
                    StatusBadge(stringResource(R.string.ph_frozen_badge), MaterialTheme.colorScheme.secondary,
                        Modifier.padding(top = 6.dp))
                }
                if (updateInfo != null) {
                    Text(cloneStateText(updateInfo), style = MaterialTheme.typography.labelMedium,
                        color = when (updateInfo.state) {
                            CloneUpdateState.UPDATE_AVAILABLE -> MaterialTheme.colorScheme.primary
                            CloneUpdateState.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowForward, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
    }
}

@Composable
private fun AppActionDialog(
    vm: VaultViewModel,
    item: AppItem,
    isWork: Boolean,
    shizukuBound: Boolean,
    updateInfo: CloneUpdateInfo?,
    onDismiss: () -> Unit,
    onTempPerms: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.wrapper.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ActionButton(stringResource(R.string.ph_action_launch)) {
                    vm.launchApp(item.wrapper.packageName); onDismiss()
                }
                ActionButton(
                    stringResource(
                        if (isWork) R.string.ph_action_clone_to_personal else R.string.ph_action_clone_to_work
                    )
                ) {
                    vm.cloneApp(item, fromWork = isWork); onDismiss()
                }
                if (isWork) {
                    if (item.wrapper.isHidden) {
                        ActionButton(stringResource(R.string.ph_action_unfreeze)) {
                            vm.unfreezeApp(item); onDismiss()
                        }
                    } else {
                        ActionButton(stringResource(R.string.ph_action_freeze)) {
                            vm.freezeApp(item); onDismiss()
                        }
                    }
                    ActionButton(
                        stringResource(R.string.ph_action_auto_freeze) +
                            if (vm.isAutoFreeze(item.wrapper.packageName)) " ✓" else ""
                    ) {
                        vm.toggleAutoFreeze(item.wrapper.packageName); onDismiss()
                    }
                    ActionButton(
                        stringResource(R.string.ph_action_decoy_visible) +
                            if (vm.isDecoyVisible(item.wrapper.packageName)) " ✓" else ""
                    ) {
                        vm.toggleDecoyVisible(item.wrapper.packageName); onDismiss()
                    }
                    ActionButton(stringResource(R.string.ph_action_shortcut)) {
                        vm.createUnfreezeShortcut(item); onDismiss()
                    }
                    if (shizukuBound) {
                        ActionButton(stringResource(R.string.ph_action_harden)) {
                            vm.hardenApp(item.wrapper.packageName); onDismiss()
                        }
                    }
                    ActionButton(stringResource(R.string.ph_temp_perms_action)) { onTempPerms() }
                    if (updateInfo != null && updateInfo.state == CloneUpdateState.UPDATE_AVAILABLE) {
                        ActionButton(stringResource(R.string.ph_clone_update_action)) {
                            vm.updateClone(item.wrapper.packageName); onDismiss()
                        }
                    }
                }
                if (!item.wrapper.isSystem || isWork) {
                    ActionButton(stringResource(R.string.ph_action_uninstall)) {
                        vm.uninstallApp(item, work = isWork); onDismiss()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ph_cancel)) }
        }
    )
}

@Composable
private fun ActionButton(label: String, onClick: () -> Unit) {
    ActionRow(label, onClick)
}

@Composable
private fun TempPermissionsDialog(vm: VaultViewModel, item: AppItem, onDismiss: () -> Unit) {
    val config by vm.tempPermsConfig.collectAsState()
    val snapshot by vm.tempPermsSnapshot.collectAsState()
    val entries = snapshot[item.wrapper.packageName].orEmpty()
    val now = System.currentTimeMillis()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ph_temp_perms_title, item.wrapper.label)) },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (!config.enabled) {
                    Text(
                        stringResource(R.string.ph_temp_perms_disabled_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (entries.isEmpty()) {
                    Text(
                        stringResource(R.string.ph_temp_perms_none),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                for (entry in entries) {
                    TempPermRow(vm, item.wrapper.packageName, entry, config.durationMinutes, now)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ph_close)) }
        }
    )
}

@Composable
private fun TempPermRow(
    vm: VaultViewModel,
    pkg: String,
    entry: TempPermEntry,
    defaultDuration: Int,
    now: Long
) {
    val stateText = when {
        entry.permanent -> stringResource(R.string.ph_temp_perms_state_permanent)
        entry.expireAt > now -> {
            val left = ((entry.expireAt - now + 59_999L) / 60_000L).toInt()
            stringResource(R.string.ph_temp_perms_state_temporary, left)
        }
        entry.granted -> stringResource(R.string.ph_temp_perms_state_granted)
        else -> stringResource(R.string.ph_temp_perms_state_denied)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(entry.label, style = MaterialTheme.typography.bodyMedium)
        Text(
            stateText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(
            onClick = { vm.markPermissionPermanent(pkg, entry.permission, !entry.permanent) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(
                    if (entry.permanent) R.string.ph_temp_perms_make_temporary
                    else R.string.ph_temp_perms_make_permanent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        TextButton(
            onClick = { vm.grantPermissionTemporarily(pkg, entry.permission, defaultDuration) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.ph_temp_perms_grant_temp, defaultDuration),
                modifier = Modifier.fillMaxWidth()
            )
        }
        TextButton(
            onClick = { vm.revokePermissionNow(pkg, entry.permission) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.ph_temp_perms_revoke), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun CloneUpdateSummary(
    vm: VaultViewModel,
    infos: List<CloneUpdateInfo>,
    updatingAll: Boolean,
    progress: CloneUpdateProgress?
) {
    val updatable = infos.count { it.state == CloneUpdateState.UPDATE_AVAILABLE }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            stringResource(R.string.ph_clone_updates_summary, updatable),
            style = MaterialTheme.typography.bodyMedium
        )
        Row(modifier = Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = { vm.checkCloneUpdates(clearFailures = true, notify = true) }) {
                Text(stringResource(R.string.ph_clone_check_updates))
            }
            if (updatable > 0) {
                Button(
                    onClick = { vm.updateAllClones() },
                    enabled = !updatingAll,
                    modifier = Modifier.padding(start = 8.dp)
                ) { Text(stringResource(R.string.ph_clone_update_all)) }
            }
        }
        if (updatingAll && progress != null) {
            Text(
                stringResource(
                    R.string.ph_clone_update_progress,
                    progress.done, progress.total, progress.currentPackage
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun cloneStateText(info: CloneUpdateInfo): String = when (info.state) {
    CloneUpdateState.UP_TO_DATE -> stringResource(R.string.ph_clone_state_uptodate)
    CloneUpdateState.UPDATE_AVAILABLE ->
        stringResource(R.string.ph_clone_state_updatable, info.originVersion ?: 0L, info.workVersion ?: 0L)
    CloneUpdateState.NO_ORIGIN -> stringResource(R.string.ph_clone_state_no_origin)
    CloneUpdateState.FAILED -> stringResource(R.string.ph_clone_state_failed, info.error ?: "")
}
