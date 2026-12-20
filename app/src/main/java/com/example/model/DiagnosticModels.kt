package com.example.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CoralTelemetry
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.LimeTelemetry
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.SkyTelemetry
import com.example.ui.theme.VioletTelemetry

enum class VehicleCategory(val titleFa: String) {
    CAR("خودرو"),
    MOTORCYCLE("موتورسیکلت"),
}

enum class MainDestination(val titleFa: String) {
    CONNECT("اتصال"),
    LIVE("پارامترها"),
    CHARTS("نمودارها"),
    FAULTS("خطاها"),
    TOOLS("ابزارها"),
}

enum class EcuProtocol(
    val elmCommand: String,
    val labelFa: String,
    val shortCode: String,
    val descriptionFa: String,
) {
    AUTO("ATSP0", "تشخیص خودکار (Auto)", "AUTO", "مناسب برای تست اولیه و آداپتورهای استاندارد ELM327"),
    ISO_9141("ATSP3", "ISO 9141-2 (5-baud)", "ISO9141", "رایج در برخی خودروهای قدیمی‌تر، پژو، پراید و موتورهای اولیه"),
    KWP_5BAUD("ATSP4", "KWP2000 (5-baud init)", "KWP-5B", "ساژم، زیمنس و خودروهای ایرانی دهه ۸۰"),
    KWP_FAST("ATSP5", "KWP2000 Fast Init", "KWP-FAST", "زیمنس، والئو J34، بوش M7.9.7 / ME7.4.4 و دلفی موتور"),
    CAN_11_500("ATSP6", "CAN 11-bit / 500 kbps", "CAN-11", "بوش ME17، کروز، MAW، EasyU، LZNF، SSAT، تارا، دنا پلاس و شاهین"),
    CAN_29_500("ATSP7", "CAN 29-bit / 500 kbps", "CAN-29", "برخی ایسیوهای جدید، موتورهای یورو ۵ و گیربکس اتومات"),
}

data class EcuProfile(
    val id: String,
    val name: String,
    val shortLabel: String,
    val manufacturer: String,
    val brandGroup: String,
    val category: VehicleCategory,
    val modelsFa: String,
    val protocol: EcuProtocol,
    val fallbackProtocols: List<EcuProtocol> = emptyList(),
    val customHeader: String? = null,
    val headerCandidates: List<String> = emptyList(),
    val wakeupCommand: String? = null,
    val useKwpDtcFallback: Boolean = false,
    val initCommands: List<String> = emptyList(),
    val connectorTypeFa: String,
    val pinoutSummaryFa: String,
    val notesFa: String,
    val commonFaults: List<String> = emptyList(),
)

data class BluetoothDeviceUi(
    val name: String,
    val address: String,
    val isLikelyObd: Boolean,
    val bondState: Int = 12,
)

enum class EcuDataMode(val labelFa: String) {
    NONE("بدون پاسخ ایسیو"),
    OBD_MODE_01("OBD-II استاندارد (Mode 01)"),
    KWP_SESSION("نشست تخصصی KWP2000 (10/21/18)"),
}

enum class ConnectionStatus(val labelFa: String) {
    DISCONNECTED("قطع"),
    CONNECTING("در حال اتصال..."),
    INITIALIZING("در حال بررسی ایسیو..."),
    CONNECTED("متصل به ایسیو"),
    ADAPTER_ONLY("آداپتور متصل — بدون داده"),
    DEMO("حالت نمایشی (شبیه‌سازی)"),
    ERROR("خطا در اتصال"),
}

enum class TelemetryParam(
    val id: String,
    val pidCommand: String,
    val titleFa: String,
    val shortTitleFa: String,
    val unit: String,
    val minRange: Float,
    val maxRange: Float,
    val warnThreshold: Float? = null,
    val dangerThreshold: Float? = null,
    val accentColor: Color,
    val decimals: Int = 0,
) {
    RPM("rpm", "010C", "دور موتور", "RPM", "rpm", 0f, 7000f, 5500f, 6300f, DiagCyan, 0),
    SPEED("speed", "010D", "سرعت خودرو", "سرعت", "km/h", 0f, 200f, 130f, 170f, SkyTelemetry, 0),
    COOLANT("coolant", "0105", "دمای آب موتور", "دمای آب", "°C", 0f, 125f, 98f, 106f, CoralTelemetry, 0),
    THROTTLE("throttle", "0111", "موقعیت دریچه گاز", "دریچه گاز", "%", 0f, 100f, null, null, MotoAmber, 1),
    MAP("map", "010B", "فشار منیفولد (MAP)", "فشار مپ", "kPa", 10f, 120f, null, null, VioletTelemetry, 0),
    INTAKE_TEMP("intake", "010F", "دمای هوای ورودی", "دمای هوا", "°C", -10f, 80f, 55f, 68f, LimeTelemetry, 0),
    LOAD("load", "0104", "بار محاسبه‌شده موتور", "بار موتور", "%", 0f, 100f, 85f, 95f, SkyTelemetry, 1),
    TIMING("timing", "010E", "آوانس جرقه", "آوانس", "°", -10f, 50f, null, null, MotoAmber, 1),
    STFT("stft", "0106", "تصحیح سوخت کوتاه‌مدت", "STFT", "%", -25f, 25f, 15f, 20f, HealthyGreen, 1),
    LTFT("ltft", "0107", "تصحیح سوخت بلندمدت", "LTFT", "%", -25f, 25f, 12f, 18f, VioletTelemetry, 1),
    O2_B1S1("o2", "0114", "ولتاژ سنسور اکسیژن", "اکسیژن", "V", 0f, 1.0f, null, null, DiagCyan, 2),
    VOLTAGE("voltage", "ATRV", "ولتاژ باتری / سیستم", "ولتاژ", "V", 10.5f, 15.5f, 12.1f, 11.7f, HealthyGreen, 1),
}

data class LiveSamplePoint(
    val timestampMs: Long,
    val values: Map<TelemetryParam, Float>,
)

enum class DtcSeverity(val labelFa: String) {
    CRITICAL("حیاتی"),
    WARNING("هشدار"),
    INFO("اطلاع"),
}

enum class DtcBucket(val titleFa: String, val modeCommand: String) {
    STORED("فعال / ذخیره (03)", "03"),
    PENDING("در انتظار (07)", "07"),
    PERMANENT("دائمی (0A)", "0A"),
}

data class DtcInfo(
    val code: String,
    val titleFa: String,
    val descriptionFa: String,
    val causesFa: String,
    val checkStepsFa: String,
    val severity: DtcSeverity,
    val bucket: DtcBucket = DtcBucket.STORED,
)

data class TerminalEntry(
    val id: Long,
    val timestamp: String,
    val isOutgoing: Boolean,
    val text: String,
    val isError: Boolean = false,
)

data class PinoutItem(
    val pinNumber: String,
    val signal: String,
    val descriptionFa: String,
    val colorHint: Color,
)

data class ConnectorGuide(
    val id: String,
    val titleFa: String,
    val category: VehicleCategory,
    val subtitleFa: String,
    val pins: List<PinoutItem>,
    val warningFa: String,
)
