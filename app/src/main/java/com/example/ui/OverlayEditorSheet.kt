package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.CoordFormat
import com.example.model.MapStyle
import com.example.model.OverlayConfig
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OverlayEditorSheet(
    config: OverlayConfig,
    initialTab: Int,
    onDismiss: () -> Unit,
    onUpdateConfig: (Boolean, (OverlayConfig) -> OverlayConfig) -> Unit,
    onStepSpeed: (Int) -> Unit,
    onStepDistance: (Double) -> Unit,
    onApplyGpsAddress: () -> Unit,
    onRefreshMap: () -> Unit,
    onResetHud: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // Sheet Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Chỉnh sửa thông số ảnh",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_editor_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng"
                    )
                }
            }

            // 3 Focused Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Tốc độ & KC", maxLines = 1) },
                    icon = { Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("editor_tab_telemetry")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Thông tin & GPS", maxLines = 1) },
                    icon = { Icon(Icons.Rounded.GpsFixed, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("editor_tab_info")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Bản đồ & HUD", maxLines = 1) },
                    icon = { Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("editor_tab_display")
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    0 -> TelemetryEditorTab(
                        config = config,
                        onUpdateConfig = onUpdateConfig,
                        onStepSpeed = onStepSpeed,
                        onStepDistance = onStepDistance
                    )
                    1 -> InfoAndGpsEditorTab(
                        config = config,
                        onUpdateConfig = onUpdateConfig,
                        onApplyGpsAddress = onApplyGpsAddress
                    )
                    2 -> MapAndHudEditorTab(
                        config = config,
                        onUpdateConfig = onUpdateConfig,
                        onRefreshMap = onRefreshMap,
                        onResetHud = onResetHud
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelemetryEditorTab(
    config: OverlayConfig,
    onUpdateConfig: (Boolean, (OverlayConfig) -> OverlayConfig) -> Unit,
    onStepSpeed: (Int) -> Unit,
    onStepDistance: (Double) -> Unit
) {
    // Speed section
    SectionCard(title = "Tốc độ (km/h)") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Tự động lấy tốc độ GPS", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = if (config.hasGpsFix) "GPS hiện tại: ${config.liveGpsSpeedKmh} km/h" else "Tắt để nhập tốc độ thủ công",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = config.useGpsSpeed,
                onCheckedChange = { enabled ->
                    onUpdateConfig(false) { it.copy(useGpsSpeed = enabled) }
                },
                colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier.testTag("switch_gps_speed")
            )
        }

        if (!config.useGpsSpeed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onStepSpeed(-5) },
                    modifier = Modifier.testTag("speed_minus_5")
                ) { Text("-5") }

                OutlinedTextField(
                    value = config.manualSpeed,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(5)
                        onUpdateConfig(false) { it.copy(manualSpeed = filtered) }
                    },
                    label = { Text("Tốc độ (km/h)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("speed_input")
                )

                OutlinedButton(
                    onClick = { onStepSpeed(5) },
                    modifier = Modifier.testTag("speed_plus_5")
                ) { Text("+5") }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("50", "55", "60", "63", "72", "85", "95").forEach { preset ->
                    FilterChip(
                        selected = config.manualSpeed == preset,
                        onClick = {
                            onUpdateConfig(false) { it.copy(useGpsSpeed = false, manualSpeed = preset) }
                        },
                        label = { Text("$preset km/h") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }
    }

    // Distance section
    SectionCard(title = "Khoảng cách (m)") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onStepDistance(-10.0) },
                modifier = Modifier.testTag("distance_minus_10")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("10")
            }

            OutlinedTextField(
                value = config.distanceText,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }.take(7)
                    onUpdateConfig(false) { it.copy(distanceText = filtered) }
                },
                label = { Text("Khoảng cách (VD: 7,4 hoặc 103.2)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("distance_input")
            )

            OutlinedButton(
                onClick = { onStepDistance(10.0) },
                modifier = Modifier.testTag("distance_plus_10")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text("10")
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("7,4", "35,2", "68,5", "103.2", "145.6", "210.0").forEach { preset ->
                FilterChip(
                    selected = config.distanceText == preset,
                    onClick = {
                        onUpdateConfig(false) { it.copy(distanceText = preset) }
                    },
                    label = { Text("$preset m") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoAndGpsEditorTab(
    config: OverlayConfig,
    onUpdateConfig: (Boolean, (OverlayConfig) -> OverlayConfig) -> Unit,
    onApplyGpsAddress: () -> Unit
) {
    var latInput by remember(config.manualLatitude) { mutableStateOf(config.manualLatitude.toString()) }
    var lonInput by remember(config.manualLongitude) { mutableStateOf(config.manualLongitude.toString()) }

    LaunchedEffect(config.manualLatitude, config.manualLongitude) {
        latInput = config.manualLatitude.toString()
        lonInput = config.manualLongitude.toString()
    }

    // Line 1: Date & Time
    SectionCard(title = "Dòng 1: Ngày giờ") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Giờ thực tế tự động", style = MaterialTheme.typography.bodyLarge)
            Switch(
                checked = config.useAutoTime,
                onCheckedChange = { auto ->
                    onUpdateConfig(false) {
                        it.copy(
                            useAutoTime = auto,
                            manualTimeText = if (!auto && it.manualTimeText.isBlank()) it.currentTimeText else it.manualTimeText
                        )
                    }
                },
                modifier = Modifier.testTag("switch_auto_time")
            )
        }
        if (!config.useAutoTime) {
            OutlinedTextField(
                value = config.manualTimeText,
                onValueChange = { txt -> onUpdateConfig(false) { it.copy(manualTimeText = txt) } },
                label = { Text("Ngày giờ (yyyy/MM/dd HH:mm:ss)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("manual_time_input")
            )
        }
    }

    // Line 2: GPS Coordinates & Map location
    SectionCard(title = "Dòng 2: Tọa độ GPS & Vị trí bản đồ") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Lấy tọa độ tự động từ GPS", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = if (config.liveLatitude != null && config.liveLongitude != null) {
                        "GPS: ${String.format(java.util.Locale.US, "%.5f, %.5f", config.liveLatitude, config.liveLongitude)}"
                    } else {
                        "Đang chờ tín hiệu GPS (tạm dùng tọa độ mẫu)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = config.useAutoGps,
                onCheckedChange = { auto ->
                    onUpdateConfig(true) { it.copy(useAutoGps = auto) }
                },
                modifier = Modifier.testTag("switch_auto_gps")
            )
        }

        if (!config.useAutoGps) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = latInput,
                    onValueChange = { v ->
                        latInput = v
                        v.replace(',', '.').toDoubleOrNull()?.let { parsed ->
                            if (parsed in -90.0..90.0) {
                                onUpdateConfig(true) { it.copy(manualLatitude = parsed) }
                            }
                        }
                    },
                    label = { Text("Vĩ độ (Lat)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_lat_input")
                )
                OutlinedTextField(
                    value = lonInput,
                    onValueChange = { v ->
                        lonInput = v
                        v.replace(',', '.').toDoubleOrNull()?.let { parsed ->
                            if (parsed in -180.0..180.0) {
                                onUpdateConfig(true) { it.copy(manualLongitude = parsed) }
                            }
                        }
                    },
                    label = { Text("Kinh độ (Lng)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_lon_input")
                )
            }
            if (config.liveLatitude != null && config.liveLongitude != null) {
                OutlinedButton(
                    onClick = {
                        onUpdateConfig(true) {
                            it.copy(
                                manualLatitude = config.liveLatitude,
                                manualLongitude = config.liveLongitude
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sao chép tọa độ GPS hiện tại")
                }
            }
        }

        Text(
            text = "Định dạng hiển thị tọa độ:",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CoordFormat.entries.forEach { fmt ->
                FilterChip(
                    selected = !config.useCustomCoordText && config.coordFormat == fmt,
                    onClick = {
                        onUpdateConfig(false) {
                            it.copy(useCustomCoordText = false, coordFormat = fmt)
                        }
                    },
                    label = { Text(fmt.label) }
                )
            }
            FilterChip(
                selected = config.useCustomCoordText,
                onClick = {
                    onUpdateConfig(false) {
                        it.copy(
                            useCustomCoordText = true,
                            customCoordText = it.customCoordText.ifBlank { it.effectiveCoordText }
                        )
                    }
                },
                label = { Text("Nhập chuỗi tự do") }
            )
        }

        if (config.useCustomCoordText) {
            OutlinedTextField(
                value = config.customCoordText,
                onValueChange = { txt -> onUpdateConfig(false) { it.copy(customCoordText = txt) } },
                label = { Text("Chuỗi tọa độ tùy chỉnh") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_coord_input")
            )
        }
    }

    // Line 3: Route / Location description
    SectionCard(title = "Dòng 3: Tuyến đường / Địa điểm") {
        OutlinedTextField(
            value = config.locationLine,
            onValueChange = { txt -> onUpdateConfig(false) { it.copy(locationLine = txt) } },
            label = { Text("Địa điểm, Km, biển báo tốc độ...") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("location_line_input")
        )
        OutlinedButton(
            onClick = onApplyGpsAddress,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fill_gps_address_button")
        ) {
            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Điền nhanh địa chỉ từ tọa độ GPS")
        }
    }

    // Line 4: Officer / Note
    SectionCard(title = "Dòng 4: Cán bộ / Ghi chú") {
        OutlinedTextField(
            value = config.officerLine,
            onValueChange = { txt -> onUpdateConfig(false) { it.copy(officerLine = txt) } },
            label = { Text("Họ tên cán bộ hoặc ghi chú") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("officer_line_input")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapAndHudEditorTab(
    config: OverlayConfig,
    onUpdateConfig: (Boolean, (OverlayConfig) -> OverlayConfig) -> Unit,
    onRefreshMap: () -> Unit,
    onResetHud: () -> Unit
) {
    // Map Controls
    SectionCard(title = "Bản đồ góc trên phải") {
        ToggleRow(
            label = "Hiển thị bản đồ GPS",
            checked = config.showMap,
            onCheckedChange = { v -> onUpdateConfig(true) { it.copy(showMap = v) } }
        )

        if (config.showMap) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MapStyle.entries.forEach { style ->
                    FilterChip(
                        selected = config.mapStyle == style,
                        onClick = { onUpdateConfig(true) { it.copy(mapStyle = style) } },
                        label = { Text(style.label) }
                    )
                }
            }

            SliderRow(
                label = "Mức thu phóng bản đồ (Zoom: ${config.mapZoom})",
                value = config.mapZoom.toFloat(),
                valueRange = 12f..18f,
                steps = 5,
                onValueChange = { z -> onUpdateConfig(true) { it.copy(mapZoom = z.roundToInt()) } }
            )

            Button(
                onClick = onRefreshMap,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("refresh_map_sheet_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Tải lại bản đồ ngay", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    // HUD Controls
    SectionCard(title = "Tâm ngắm & LED Tốc độ / Khoảng cách") {
        ToggleRow(
            label = "Hiển thị vòng tâm ngắm đỏ",
            checked = config.showReticle,
            onCheckedChange = { v -> onUpdateConfig(false) { it.copy(showReticle = v) } }
        )
        ToggleRow(
            label = "Hiển thị số tốc độ (km/h)",
            checked = config.showSpeedHud,
            onCheckedChange = { v -> onUpdateConfig(false) { it.copy(showSpeedHud = v) } }
        )
        ToggleRow(
            label = "Hiển thị khoảng cách (m)",
            checked = config.showDistanceHud,
            onCheckedChange = { v -> onUpdateConfig(false) { it.copy(showDistanceHud = v) } }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        SliderRow(
            label = "Kích thước LED & Tâm ngắm (${(config.hudScale * 100).roundToInt()}%)",
            value = config.hudScale,
            valueRange = 0.65f..1.45f,
            onValueChange = { v -> onUpdateConfig(false) { it.copy(hudScale = v) } }
        )
        SliderRow(
            label = "Độ phát sáng LED đỏ (${(config.hudGlowIntensity * 100).roundToInt()}%)",
            value = config.hudGlowIntensity,
            valueRange = 0.35f..1.50f,
            onValueChange = { v -> onUpdateConfig(false) { it.copy(hudGlowIntensity = v) } }
        )
        SliderRow(
            label = "Cỡ chữ thông tin góc trái (${(config.textScale * 100).roundToInt()}%)",
            value = config.textScale,
            valueRange = 0.75f..1.35f,
            onValueChange = { v -> onUpdateConfig(false) { it.copy(textScale = v) } }
        )

        ToggleRow(
            label = "Đổ bóng nhẹ chữ đỏ (dễ đọc ngoài nắng)",
            checked = config.textShadowEnabled,
            onCheckedChange = { v -> onUpdateConfig(false) { it.copy(textShadowEnabled = v) } }
        )

        OutlinedButton(
            onClick = onResetHud,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reset_hud_button")
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Đặt lại vị trí & tỷ lệ theo ảnh mẫu")
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}
