package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ecu.IranianEcuCatalog
import com.example.model.ConnectionStatus
import com.example.model.EcuProfile
import com.example.model.LiveSamplePoint
import com.example.model.TelemetryParam
import com.example.model.VehicleCategory
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.FaultRed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.MonoLarge
import com.example.ui.theme.MonoMedium
import com.example.ui.theme.MonoSmall
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.MotoAmberContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.SubtleGrid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun formatTelemetryValue(param: TelemetryParam, value: Float?): String {
    if (value == null) return "--"
    return when (param.decimals) {
        0 -> String.format(Locale.US, "%.0f", value)
        1 -> String.format(Locale.US, "%.1f", value)
        else -> String.format(Locale.US, "%.2f", value)
    }
}

@Composable
fun DemoModeBanner(
    modifier: Modifier = Modifier,
    onExitDemo: () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("demo_mode_banner"),
        shape = RoundedCornerShape(14.dp),
        color = MotoAmberContainer,
        border = BorderStroke(1.dp, MotoAmber.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = "هشدار حالت نمایشی",
                tint = MotoAmber,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "حالت نمایشی فعال است (داده شبیه‌سازی‌شده)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MotoAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "برای اطلاعات واقعی، به آداپتور بلوتوث ELM327 متصل شوید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MotoAmber.copy(alpha = 0.2f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onExitDemo),
            ) {
                Text(
                    text = "خروج",
                    style = MaterialTheme.typography.labelMedium,
                    color = MotoAmber,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
fun ConnectionStatusPill(
    status: ConnectionStatus,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (status) {
        ConnectionStatus.CONNECTED -> HealthyGreen
        ConnectionStatus.DEMO, ConnectionStatus.ADAPTER_ONLY -> MotoAmber
        ConnectionStatus.CONNECTING, ConnectionStatus.INITIALIZING -> DiagCyan
        ConnectionStatus.ERROR -> FaultRed
        ConnectionStatus.DISCONNECTED -> TextMuted
    }
    val infinite = rememberInfiniteTransition(label = "status_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )
    val shouldPulse = status == ConnectionStatus.CONNECTED ||
        status == ConnectionStatus.DEMO ||
        status == ConnectionStatus.CONNECTING ||
        status == ConnectionStatus.INITIALIZING

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = dotColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = if (shouldPulse) pulseAlpha else 1f)),
            )
            Text(
                text = status.labelFa,
                style = MaterialTheme.typography.labelMedium,
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RpmArcGauge(
    rpm: Float?,
    maxRpm: Float = 7000f,
    redlineRpm: Float = 5500f,
    ecuLabel: String,
    modifier: Modifier = Modifier,
) {
    val value = (rpm ?: 0f).coerceIn(0f, maxRpm)
    val fraction = value / maxRpm
    val arcColor = when {
        value >= 6300f -> FaultRed
        value >= redlineRpm -> MotoAmber
        else -> DiagCyan
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = size.minDimension * 0.085f
            val diameter = size.minDimension - strokePx * 1.4f
            val topLeft = Offset(
                x = (size.width - diameter) / 2f,
                y = (size.height - diameter) / 2f + size.height * 0.05f,
            )
            val arcSize = Size(diameter, diameter)
            val startAngle = 145f
            val sweepTotal = 250f

            // Track arc
            drawArc(
                color = HairlineBorder.copy(alpha = 0.7f),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Redline zone indicator
            val redlineStart = startAngle + sweepTotal * (redlineRpm / maxRpm)
            val redlineSweep = sweepTotal * (1f - redlineRpm / maxRpm)
            drawArc(
                color = FaultRed.copy(alpha = 0.28f),
                startAngle = redlineStart,
                sweepAngle = redlineSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Active progress glow
            if (fraction > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to DiagCyan,
                        0.55f to arcColor,
                        1.0f to arcColor,
                    ),
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }

            // Major tick marks (0..7)
            val center = Offset(topLeft.x + diameter / 2f, topLeft.y + diameter / 2f)
            val tickRadiusOuter = diameter / 2f - strokePx * 0.85f
            val tickRadiusInner = tickRadiusOuter - strokePx * 0.55f
            val totalTicks = 14
            for (i in 0..totalTicks) {
                val angleDeg = startAngle + (sweepTotal / totalTicks) * i
                val rad = angleDeg * (PI / 180.0)
                val isMajor = i % 2 == 0
                val inner = if (isMajor) tickRadiusInner else tickRadiusInner + strokePx * 0.25f
                val start = Offset(
                    x = center.x + (cos(rad) * inner).toFloat(),
                    y = center.y + (sin(rad) * inner).toFloat(),
                )
                val end = Offset(
                    x = center.x + (cos(rad) * tickRadiusOuter).toFloat(),
                    y = center.y + (sin(rad) * tickRadiusOuter).toFloat(),
                )
                val tickColor = if (i >= 11) FaultRed.copy(alpha = 0.85f) else TextMuted.copy(alpha = if (isMajor) 0.9f else 0.45f)
                drawLine(
                    color = tickColor,
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) 3.5f else 2f,
                    cap = StrokeCap.Round,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(
                text = "دور موتور",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = if (rpm == null) "--" else String.format(Locale.US, "%.0f", value),
                    style = MonoLarge.copy(fontSize = 40.sp, lineHeight = 44.sp),
                    color = if (rpm == null) TextMuted else TextPrimary,
                )
            }
            Text(
                text = "RPM",
                style = MonoSmall,
                color = arcColor,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = SlateSurfaceVariant,
                border = BorderStroke(1.dp, HairlineBorder),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = ecuLabel,
                        style = MonoSmall.copy(fontSize = 11.sp),
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun LiveOscilloscopeChart(
    samples: List<LiveSamplePoint>,
    params: List<TelemetryParam>,
    stackedMode: Boolean,
    modifier: Modifier = Modifier,
) {
    if (params.isEmpty()) return

    if (stackedMode) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            params.forEach { param ->
                SingleTrackChartCard(
                    param = param,
                    samples = samples,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(142.dp),
                )
            }
        }
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .height(290.dp),
            shape = RoundedCornerShape(18.dp),
            color = ObsidianBg,
            border = BorderStroke(1.dp, HairlineBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "نمودار ترکیبی (نرمال‌شده ۰ تا ۱۰۰٪)",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary,
                    )
                    Text(
                        text = "${samples.size} نمونه",
                        style = MonoSmall,
                        color = TextMuted,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawEngineeringGrid(rows = 4, cols = 6)
                        if (samples.size < 2) return@Canvas

                        params.forEach { param ->
                            val vals = samples.mapNotNull { it.values[param] }
                            if (vals.size < 2) return@forEach
                            val span = (param.maxRange - param.minRange).coerceAtLeast(1f)
                            val path = Path()
                            vals.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (vals.size - 1).coerceAtLeast(1)) * size.width
                                val norm = ((v - param.minRange) / span).coerceIn(0f, 1f)
                                val y = size.height - (norm * (size.height - 12f) + 6f)
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path = path,
                                color = param.accentColor,
                                style = Stroke(width = 4.2f, cap = StrokeCap.Round),
                            )
                        }
                    }
                    if (samples.size < 2) {
                        EmptyChartHint(modifier = Modifier.align(Alignment.Center))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    params.forEach { p ->
                        val latest = samples.lastOrNull()?.values?.get(p)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(p.accentColor),
                            )
                            Text(
                                text = p.shortTitleFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = formatTelemetryValue(p, latest),
                                    style = MonoSmall.copy(fontWeight = FontWeight.Bold),
                                    color = p.accentColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleTrackChartCard(
    param: TelemetryParam,
    samples: List<LiveSamplePoint>,
    modifier: Modifier = Modifier,
) {
    val values = remember(samples, param) { samples.mapNotNull { it.values[param] } }
    val latest = values.lastOrNull()
    val minV = values.minOrNull()
    val maxV = values.maxOrNull()
    val avgV = if (values.isNotEmpty()) values.average().toFloat() else null

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ElevatedCard,
        border = BorderStroke(1.dp, HairlineBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(param.accentColor),
                    )
                    Text(
                        text = param.titleFa,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = formatTelemetryValue(param, latest),
                            style = MonoMedium,
                            color = param.accentColor,
                        )
                        Text(
                            text = param.unit,
                            style = MonoSmall.copy(fontSize = 11.sp),
                            color = TextMuted,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBg),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawEngineeringGrid(rows = 3, cols = 6)
                    if (values.size < 2) return@Canvas

                    val dataMin = (minOf(minV ?: param.minRange, param.minRange * 0.2f + (minV ?: 0f) * 0.8f))
                    val dataMax = (maxOf(maxV ?: param.maxRange, dataMin + (param.maxRange - param.minRange) * 0.15f))
                    val span = (dataMax - dataMin).coerceAtLeast(0.1f)

                    val linePath = Path()
                    val fillPath = Path()
                    values.forEachIndexed { idx, v ->
                        val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * size.width
                        val norm = ((v - dataMin) / span).coerceIn(0f, 1f)
                        val y = size.height - (norm * (size.height - 14f) + 7f)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, size.height)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(size.width, size.height)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                param.accentColor.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = param.accentColor,
                        style = Stroke(width = 3.8f, cap = StrokeCap.Round),
                    )

                    // Highlight last sample dot
                    val lastNorm = ((values.last() - dataMin) / span).coerceIn(0f, 1f)
                    val lastY = size.height - (lastNorm * (size.height - 14f) + 7f)
                    drawCircle(
                        color = param.accentColor.copy(alpha = 0.35f),
                        radius = 11f,
                        center = Offset(size.width - 3f, lastY),
                    )
                    drawCircle(
                        color = param.accentColor,
                        radius = 5.5f,
                        center = Offset(size.width - 3f, lastY),
                    )
                }
                if (values.size < 2) {
                    EmptyChartHint(modifier = Modifier.align(Alignment.Center))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "MIN ${formatTelemetryValue(param, minV)}",
                        style = MonoSmall.copy(fontSize = 10.sp),
                        color = TextMuted,
                    )
                    Text(
                        text = "AVG ${formatTelemetryValue(param, avgV)}",
                        style = MonoSmall.copy(fontSize = 10.sp),
                        color = TextSecondary,
                    )
                    Text(
                        text = "MAX ${formatTelemetryValue(param, maxV)}",
                        style = MonoSmall.copy(fontSize = 10.sp),
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEngineeringGrid(rows: Int, cols: Int) {
    for (r in 1 until rows) {
        val y = size.height * (r.toFloat() / rows)
        drawLine(
            color = SubtleGrid,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.2f,
        )
    }
    for (c in 1 until cols) {
        val x = size.width * (c.toFloat() / cols)
        drawLine(
            color = SubtleGrid,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 1.2f,
        )
    }
}

@Composable
private fun EmptyChartHint(modifier: Modifier = Modifier) {
    Text(
        text = "در انتظار دریافت داده زنده...",
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EcuPickerSheet(
    selectedEcu: EcuProfile,
    initialCategory: VehicleCategory,
    onSelect: (EcuProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var category by remember { mutableStateOf(initialCategory) }
    var searchQuery by remember { mutableStateOf("") }

    val filtered = remember(category, searchQuery) {
        val base = IranianEcuCatalog.ecusForCategory(category)
        if (searchQuery.isBlank()) base else {
            val q = searchQuery.trim().lowercase()
            base.filter {
                it.name.lowercase().contains(q) ||
                    it.modelsFa.lowercase().contains(q) ||
                    it.manufacturer.lowercase().contains(q) ||
                    it.brandGroup.lowercase().contains(q) ||
                    it.protocol.shortCode.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "انتخاب ایسیو ایرانیزه",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "پروتکل و هدر مناسب به شکل خودکار اعمال می‌شود",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "بستن لیست ایسیو",
                            tint = TextSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = category == VehicleCategory.CAR,
                        onClick = { category = VehicleCategory.CAR },
                        label = { Text("خودروهای ایرانی") },
                        leadingIcon = {
                            Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DiagCyan.copy(alpha = 0.2f),
                            selectedLabelColor = DiagCyan,
                            selectedLeadingIconColor = DiagCyan,
                        ),
                    )
                    FilterChip(
                        selected = category == VehicleCategory.MOTORCYCLE,
                        onClick = { category = VehicleCategory.MOTORCYCLE },
                        label = { Text("موتورسیکلت‌ها") },
                        leadingIcon = {
                            Icon(Icons.Rounded.TwoWheeler, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MotoAmber.copy(alpha = 0.2f),
                            selectedLabelColor = MotoAmber,
                            selectedLeadingIconColor = MotoAmber,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("جستجو: پژو، تیبا، دلفی، ساژم، EasyU، بنلی...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DiagCyan,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = ObsidianBg,
                        unfocusedContainerColor = ObsidianBg,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ecu_search_input"),
                )

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { ecu ->
                        val isSelected = ecu.id == selectedEcu.id
                        val accent = if (ecu.category == VehicleCategory.MOTORCYCLE) MotoAmber else DiagCyan
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onSelect(ecu)
                                    onDismiss()
                                }
                                .testTag("ecu_option_${ecu.id}"),
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) accent.copy(alpha = 0.12f) else ElevatedCard,
                            border = BorderStroke(1.dp, if (isSelected) accent else HairlineBorder),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = ecu.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "انتخاب شده",
                                                tint = accent,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianBg,
                                        border = BorderStroke(1.dp, HairlineBorder),
                                    ) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            val protoText = if (ecu.fallbackProtocols.isNotEmpty() && ecu.id != "auto_obd") {
                                                "${ecu.protocol.shortCode}+${ecu.fallbackProtocols.first().shortCode}"
                                            } else {
                                                ecu.protocol.shortCode
                                            }
                                            Text(
                                                text = protoText,
                                                style = MonoSmall.copy(fontSize = 10.sp),
                                                color = accent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = ecu.modelsFa,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = ecu.connectorTypeFa,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                    )
                                    Text(
                                        text = ecu.brandGroup,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent.copy(alpha = 0.9f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
