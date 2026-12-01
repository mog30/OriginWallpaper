package com.wiggle.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiggle.app.R
import com.wiggle.engine.AxisLock
import com.wiggle.zones.FalloffCurve
import com.wiggle.zones.WiggleZone
import com.wiggle.zones.ZoneBehaviorType
import com.wiggle.zones.ZonePreset
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ZoneParamsSheet(
    zones: List<WiggleZone>,
    selectedZone: WiggleZone?,
    onSelectZone: (String) -> Unit,
    onAddZone: (defaultName: String) -> Unit,
    onFillWholeScreen: (String) -> Unit,
    onClearMask: (String) -> Unit,
    onDeleteZone: (String) -> Unit,
    onMoveZIndex: (String, Int) -> Unit,
    onUpdateZone: (WiggleZone) -> Unit
) {
    val nextZoneDefaultName = tr(R.string.zones_default_name, zones.size + 1)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr(R.string.zones_title, zones.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            FilledTonalIconButton(onClick = { onAddZone(nextZoneDefaultName) }) {
                Icon(Icons.Rounded.Add, contentDescription = tr(R.string.zones_add))
            }
        }

        if (zones.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                zones.sortedBy { it.zIndex }.forEach { z ->
                    val icon = when (z.behavior) {
                        ZoneBehaviorType.JELLY -> Icons.Rounded.BubbleChart
                        ZoneBehaviorType.PENDULUM -> Icons.Rounded.Gesture
                        ZoneBehaviorType.PIN_LOCK -> Icons.Rounded.Lock
                        ZoneBehaviorType.WATER_RIPPLE -> Icons.Rounded.WaterDrop
                    }
                    FilterChip(
                        selected = z.id == selectedZone?.id,
                        onClick = { onSelectZone(z.id) },
                        leadingIcon = {
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(z.name, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        if (selectedZone == null) {
            Text(
                text = tr(R.string.zones_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilledTonalIconButton(onClick = { onFillWholeScreen(selectedZone.id) }) {
                    Icon(Icons.Rounded.FormatColorFill, contentDescription = tr(R.string.zones_action_fill))
                }
                FilledTonalIconButton(onClick = { onClearMask(selectedZone.id) }) {
                    Icon(Icons.Rounded.LayersClear, contentDescription = tr(R.string.zones_action_clear))
                }
                FilledTonalIconButton(onClick = { onMoveZIndex(selectedZone.id, 1) }) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = tr(R.string.zones_action_up))
                }
                FilledTonalIconButton(onClick = { onMoveZIndex(selectedZone.id, -1) }) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = tr(R.string.zones_action_down))
                }
                Spacer(modifier = Modifier.weight(1f))
                Switch(
                    checked = selectedZone.enabled,
                    onCheckedChange = { onUpdateZone(selectedZone.copy(enabled = it)) },
                    thumbContent = if (selectedZone.enabled) {
                        {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize)
                            )
                        }
                    } else {
                        null
                    }
                )
                IconButton(
                    onClick = { onDeleteZone(selectedZone.id) },
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = tr(R.string.zones_action_delete))
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ZoneBehaviorType.entries.forEach { type ->
                val label = when (type) {
                    ZoneBehaviorType.JELLY -> tr(R.string.behavior_jelly)
                    ZoneBehaviorType.PENDULUM -> tr(R.string.behavior_pendulum)
                    ZoneBehaviorType.PIN_LOCK -> tr(R.string.behavior_pin)
                    ZoneBehaviorType.WATER_RIPPLE -> tr(R.string.behavior_water)
                }
                ToggleButton(
                    checked = selectedZone.behavior == type,
                    onCheckedChange = {
                        if (it) onUpdateZone(selectedZone.copy(behavior = type))
                    }
                ) {
                    Text(label, maxLines = 1, softWrap = false)
                }
            }
        }

        if (selectedZone.behavior != ZoneBehaviorType.PIN_LOCK) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZonePreset.entries.forEach { preset ->
                    val presetTitle = when (preset) {
                        ZonePreset.DENSE_RUBBER -> tr(R.string.preset_rubber)
                        ZonePreset.SOFT_JELLY -> tr(R.string.preset_soft_jelly)
                        ZonePreset.SLIME -> tr(R.string.preset_slime)
                        ZonePreset.SPRINGY_HAIR -> tr(R.string.preset_hair)
                        ZonePreset.WATER -> tr(R.string.preset_water)
                    }
                    AssistChip(
                        onClick = {
                            onUpdateZone(
                                selectedZone.copy(
                                    behavior = preset.behavior,
                                    physics = preset.physics.copy(
                                        parentZoneId = selectedZone.physics.parentZoneId,
                                        parentCoupling = selectedZone.physics.parentCoupling,
                                        parentDelayMs = selectedZone.physics.parentDelayMs
                                    )
                                )
                            )
                        },
                        label = { Text(presetTitle, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        HorizontalDivider()

        Text(
            text = tr(R.string.weight_paint_section),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        ZoneSlider(
            label = tr(R.string.param_edge_feather),
            value = selectedZone.edgeFeather,
            range = 0.004f..0.28f,
            display = String.format("%.3f", selectedZone.edgeFeather),
            onValueChange = { onUpdateZone(selectedZone.copy(edgeFeather = it)) }
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FalloffCurve.entries.forEach { curve ->
                ToggleButton(
                    checked = selectedZone.falloffCurve == curve,
                    onCheckedChange = {
                        if (it) onUpdateZone(selectedZone.copy(falloffCurve = curve))
                    }
                ) {
                    Text(curve.label, maxLines = 1, softWrap = false)
                }
            }
        }

        if (selectedZone.falloffCurve == FalloffCurve.CUSTOM_BEZIER) {
            ZoneSlider(
                label = tr(R.string.param_bezier_p1),
                value = selectedZone.bezierP1Y,
                range = 0f..1f,
                display = String.format("%.2f", selectedZone.bezierP1Y),
                onValueChange = { onUpdateZone(selectedZone.copy(bezierP1Y = it)) }
            )
            ZoneSlider(
                label = tr(R.string.param_bezier_p2),
                value = selectedZone.bezierP2Y,
                range = 0f..1f,
                display = String.format("%.2f", selectedZone.bezierP2Y),
                onValueChange = { onUpdateZone(selectedZone.copy(bezierP2Y = it)) }
            )
        }

        if (selectedZone.behavior == ZoneBehaviorType.PIN_LOCK) {
            Text(
                text = tr(R.string.pin_lock_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        HorizontalDivider()

        Text(
            text = tr(R.string.zone_physics_section),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        val p = selectedZone.physics
        ZoneSlider(
            label = tr(R.string.param_mass),
            value = p.mass,
            range = 0.4f..2.5f,
            display = String.format("%.2f", p.mass),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(mass = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_stiffness),
            value = p.stiffness,
            range = 50f..420f,
            display = "${p.stiffness.roundToInt()}",
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(stiffness = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_damping),
            value = p.damping,
            range = 1.5f..18f,
            display = String.format("%.1f", p.damping),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(damping = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_strength),
            value = p.wiggleStrength,
            range = 0.2f..2.5f,
            display = String.format("%.2f", p.wiggleStrength),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(wiggleStrength = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_touch_sens),
            value = p.touchSensitivity,
            range = 0.2f..2.2f,
            display = String.format("%.2f", p.touchSensitivity),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(touchSensitivity = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_response_curve),
            value = p.touchResponsePower,
            range = 0.4f..2.5f,
            display = String.format("%.2f", p.touchResponsePower),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(touchResponsePower = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_squash),
            value = p.squashStretch,
            range = 0f..1.0f,
            display = String.format("%.2f", p.squashStretch),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(squashStretch = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_max_disp),
            value = p.maxDisplacement,
            range = 0.08f..0.75f,
            display = String.format("%.2f", p.maxDisplacement),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(maxDisplacement = it))) }
        )
        ZoneSlider(
            label = tr(R.string.param_gyro),
            value = p.gyroSensitivity,
            range = 0f..2.5f,
            display = String.format("%.2f", p.gyroSensitivity),
            onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(gyroSensitivity = it))) }
        )

        Text(
            text = tr(R.string.param_axis_lock),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AxisLock.entries.forEach { axis ->
                val axisLabel = when (axis) {
                    AxisLock.FREE -> tr(R.string.axis_free)
                    AxisLock.HORIZONTAL -> tr(R.string.axis_horizontal)
                    AxisLock.VERTICAL -> tr(R.string.axis_vertical)
                    AxisLock.RADIAL -> tr(R.string.axis_radial)
                }
                ToggleButton(
                    checked = p.resolvedAxisLock() == axis,
                    onCheckedChange = {
                        if (it) onUpdateZone(selectedZone.copy(physics = p.copy(axisLockName = axis.name)))
                    }
                ) {
                    Text(axisLabel, maxLines = 1, softWrap = false)
                }
            }
        }

        val possibleParents = zones.filter { it.id != selectedZone.id && it.behavior != ZoneBehaviorType.PIN_LOCK }
        if (possibleParents.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = tr(R.string.secondary_motion_section),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = p.parentZoneId == null,
                    onClick = { onUpdateZone(selectedZone.copy(physics = p.copy(parentZoneId = null))) },
                    label = { Text(tr(R.string.parent_none), maxLines = 1, softWrap = false) }
                )
                possibleParents.forEach { parent ->
                    FilterChip(
                        selected = p.parentZoneId == parent.id,
                        onClick = { onUpdateZone(selectedZone.copy(physics = p.copy(parentZoneId = parent.id))) },
                        label = { Text(parent.name, maxLines = 1, softWrap = false) }
                    )
                }
            }
            if (p.parentZoneId != null) {
                ZoneSlider(
                    label = tr(R.string.param_coupling),
                    value = p.parentCoupling,
                    range = 0.1f..1.5f,
                    display = String.format("%.2f", p.parentCoupling),
                    onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(parentCoupling = it))) }
                )
                ZoneSlider(
                    label = tr(R.string.param_delay),
                    value = p.parentDelayMs.toFloat(),
                    range = 0f..250f,
                    display = tr(R.string.unit_ms, p.parentDelayMs),
                    onValueChange = { onUpdateZone(selectedZone.copy(physics = p.copy(parentDelayMs = it.roundToInt()))) }
                )
            }
        }
    }
}

@Composable
private fun ZoneSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = display,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
