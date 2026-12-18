package dev.phantom.app.ui.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.phantom.app.R

@Composable
internal fun VaultShell(
    tab: Int,
    onTab: (Int) -> Unit,
    onLock: (() -> Unit)? = null,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    val labels = listOf(R.string.ph_tab_dashboard, R.string.ph_tab_apps, R.string.ph_tab_privacy, R.string.ph_tab_settings)
    val icons = listOf(Icons.Outlined.Shield, Icons.Outlined.Apps, Icons.Outlined.Tune, Icons.Outlined.Settings)
    BackHandler(enabled = tab != 0) { onTab(0) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = snackbarHost,
            topBar = {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.statusBarsPadding()) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Image(painterResource(R.drawable.phantom_logo_original), null, Modifier.size(36.dp))
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f))
                            if (onLock != null) {
                                IconButton(onClick = onLock) {
                                    Icon(Icons.Outlined.Lock, stringResource(R.string.ph_lock_vault))
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                    }
                }
            },
            bottomBar = {
                if (!expanded) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                            labels.forEachIndexed { index, label ->
                                NavigationBarItem(selected = tab == index, onClick = { onTab(index) },
                                    icon = { Icon(icons[index], null) },
                                    label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                        }
                    }
                }
            }
        ) { insets ->
            Row(Modifier.fillMaxSize().padding(insets)) {
                if (expanded) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.background) {
                        labels.forEachIndexed { index, label ->
                            NavigationRailItem(selected = tab == index, onClick = { onTab(index) },
                                icon = { Icon(icons[index], null) }, label = { Text(stringResource(label)) },
                                modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 760.dp).fillMaxSize()) { content() }
                }
            }
        }
    }
}
