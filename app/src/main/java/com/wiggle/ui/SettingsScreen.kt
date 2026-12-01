package com.wiggle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiggle.app.R
import com.wiggle.data.ActiveSceneConfig
import com.wiggle.engine.FpsLimitMode
import com.wiggle.ui.theme.AppLanguage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    config: ActiveSceneConfig,
    bottomBarPadding: PaddingValues,
    onConfigChange: (ActiveSceneConfig) -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val triggers = config.triggers

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(tr(R.string.settings_title)) },
                subtitle = { Text(tr(R.string.settings_subtitle)) },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = bottomBarPadding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Language Group
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel(
                        icon = Icons.Rounded.Language,
                        text = tr(R.string.settings_language)
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToggleButton(
                            checked = config.appLanguage == AppLanguage.SYSTEM,
                            onCheckedChange = {
                                if (it) onConfigChange(config.copy(appLanguage = AppLanguage.SYSTEM))
                            }
                        ) {
                            Text(tr(R.string.lang_system), maxLines = 1, softWrap = false)
                        }
                        ToggleButton(
                            checked = config.appLanguage == AppLanguage.RU,
                            onCheckedChange = {
                                if (it) onConfigChange(config.copy(appLanguage = AppLanguage.RU))
                            }
                        ) {
                            Text(tr(R.string.lang_ru), maxLines = 1, softWrap = false)
                        }
                        ToggleButton(
                            checked = config.appLanguage == AppLanguage.EN,
                            onCheckedChange = {
                                if (it) onConfigChange(config.copy(appLanguage = AppLanguage.EN))
                            }
                        ) {
                            Text(tr(R.string.lang_en), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // 2. FPS Limiter Group
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionLabel(
                        icon = Icons.Rounded.Speed,
                        text = tr(R.string.settings_fps_limit)
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FpsLimitMode.entries.forEach { mode ->
                            ToggleButton(
                                checked = config.fpsMode == mode,
                                onCheckedChange = {
                                    if (it) onConfigChange(config.copy(fpsMode = mode))
                                }
                            ) {
                                Text(mode.label, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // 3. Triggers & Haptics SegmentedListItem Group
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(R.string.settings_triggers),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
                    ) {
                        SegmentedSwitchItem(
                            index = 0,
                            count = 3,
                            icon = Icons.Rounded.Vibration,
                            title = tr(R.string.trigger_haptics),
                            checked = triggers.hapticsEnabled,
                            onCheckedChange = { v ->
                                onConfigChange(config.copy(triggers = triggers.copy(hapticsEnabled = v)))
                            }
                        )
                        SegmentedSwitchItem(
                            index = 1,
                            count = 3,
                            icon = Icons.Rounded.LockOpen,
                            title = tr(R.string.trigger_unlock),
                            checked = triggers.unlockBounceEnabled,
                            onCheckedChange = { v ->
                                onConfigChange(config.copy(triggers = triggers.copy(unlockBounceEnabled = v)))
                            }
                        )
                        SegmentedSwitchItem(
                            index = 2,
                            count = 3,
                            icon = Icons.Rounded.Bolt,
                            title = tr(R.string.trigger_charger),
                            checked = triggers.chargerWaveEnabled,
                            onCheckedChange = { v ->
                                onConfigChange(config.copy(triggers = triggers.copy(chargerWaveEnabled = v)))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(
    icon: ImageVector,
    text: String
) {
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SegmentedSwitchItem(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                thumbContent = if (checked) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize)
                        )
                    }
                } else {
                    null
                }
            )
        },
        content = {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
        }
    )
}
