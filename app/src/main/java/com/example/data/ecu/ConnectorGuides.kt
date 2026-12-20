package com.example.data.ecu

import com.example.model.ConnectorGuide
import com.example.model.PinoutItem
import com.example.model.VehicleCategory
import com.example.ui.theme.DiagCyan
import com.example.ui.theme.FaultRed
import com.example.ui.theme.HealthyGreen
import com.example.ui.theme.MotoAmber
import com.example.ui.theme.SkyTelemetry
import com.example.ui.theme.TextMuted

object ConnectorGuides {
    val allGuides: List<ConnectorGuide> = listOf(
        ConnectorGuide(
            id = "obd2_16",
            titleFa = "پورت استاندارد OBD-II (۱۶ پین)",
            category = VehicleCategory.CAR,
            subtitleFa = "ایران‌خودرو، سایپا، پارس‌خودرو و تمامی خودروهای انژکتوری",
            pins = listOf(
                PinoutItem("Pin 4", "Chassis GND", "منفی بدنه / شاسی خودرو", TextMuted),
                PinoutItem("Pin 5", "Signal GND", "منفی سیگنال دیجیتال", TextMuted),
                PinoutItem("Pin 6", "CAN-High", "خط CAN پرسرعت (بوش ME17، کروز، EasyU، SIM2K جدید)", DiagCyan),
                PinoutItem("Pin 7", "K-Line", "خط دیاگ قدیمی (ساژم S2000، والئو J34، بوش M7.9.7)", MotoAmber),
                PinoutItem("Pin 14", "CAN-Low", "خط CAN-Low زوج پین ۶ (۵۰۰kbps)", SkyTelemetry),
                PinoutItem("Pin 15", "L-Line", "خط بیدارباش قدیمی (ISO 9141 / KWP 5-baud)", HealthyGreen),
                PinoutItem("Pin 16", "+12V Battery", "برق دائم مثبت ۱۲ ولت باتری خودرو", FaultRed),
            ),
            warningFa = "در خودروهای ایران‌خودرو و سایپا با ایسیو ساژم/والئو/M7.9.7، از آداپتور ELM327 نسخه v1.5 اصلی استفاده کنید تا پروتکل KWP2000 پایدار کار کند.",
        ),
        ConnectorGuide(
            id = "moto_delphi_3",
            titleFa = "سوکت ۳ پین دلفی (موتورهای ایرانی)",
            category = VehicleCategory.MOTORCYCLE,
            subtitleFa = "کویر، تکتاز، نیکتاز، نامی، پرواز، رهرو، پیشرو، بنلی قدیمی (MT05)",
            pins = listOf(
                PinoutItem("Pin A / 1", "GND (-)", "منفی باتری → اتصال به پین ۴ و ۵ OBD-II", TextMuted),
                PinoutItem("Pin B / 2", "K-Line", "خط دیتا K-Line → اتصال به پین ۷ OBD-II", MotoAmber),
                PinoutItem("Pin C / 3", "+12V IGN", "مثبت ۱۲ ولت سوئیچ → اتصال به پین ۱۶ OBD-II", FaultRed),
            ),
            warningFa = "حتماً پیش از وصل کردن مثبت و منفی، پلاریته را با مولتی‌متر روی سوکت موتور چک کنید؛ در برخی برندهای طرح هوندا جای پین B و C برعکس است!",
        ),
        ConnectorGuide(
            id = "moto_euro5_6",
            titleFa = "سوکت ۶ پین قرمز یورو ۵ (Euro-5)",
            category = VehicleCategory.MOTORCYCLE,
            subtitleFa = "بنلی یورو ۵، سی‌اف موتو، TVS، زونتس، لاکی و موتورهای جدید ایرانی",
            pins = listOf(
                PinoutItem("Pin 1", "CAN-High", "اتصال به پین ۶ OBD-II", DiagCyan),
                PinoutItem("Pin 2", "Reserved", "رزرو / سیگنال کمکی کارخانه", TextMuted),
                PinoutItem("Pin 3", "CAN-Low", "اتصال به پین ۱۴ OBD-II", SkyTelemetry),
                PinoutItem("Pin 4", "GND (-)", "منفی شاسی → پین ۴ و ۵ OBD-II", TextMuted),
                PinoutItem("Pin 5", "+12V Bat", "برق ۱۲ ولت → پین ۱۶ OBD-II", FaultRed),
                PinoutItem("Pin 6", "K-Line", "خط K-Line کمکی → پین ۷ OBD-II", MotoAmber),
            ),
            warningFa = "این استاندارد از سال ۱۴۰۰ به بعد روی بسیاری از موتورسیکلت‌های انژکتوری یورو ۴ و ۵ جایگزین سوکت ۳ پین شده است.",
        ),
        ConnectorGuide(
            id = "moto_honda_4",
            titleFa = "سوکت ۴ پین قرمز هوندا / اسکوتر",
            category = VehicleCategory.MOTORCYCLE,
            subtitleFa = "هوندا کلیک، واریو، ADV، PCX و اسکوترهای انژکتوری",
            pins = listOf(
                PinoutItem("Pin 1", "K-Line", "دیتای دیاگ → پین ۷ OBD-II", MotoAmber),
                PinoutItem("Pin 2", "GND (-)", "منفی (سیم سبز) → پین ۴ و ۵ OBD-II", TextMuted),
                PinoutItem("Pin 3", "+12V IGN", "مثبت بعد سوئیچ → پین ۱۶ OBD-II", FaultRed),
                PinoutItem("Pin 4", "SCS", "خط کدخوانی چشمک‌زن / سرویس (وصل نکنید)", HealthyGreen),
            ),
            warningFa = "خط SCS را به ELM327 متصل نکنید؛ فقط سه سیم K-Line، منفی و مثبت برای ارتباط نیاز است.",
        ),
        ConnectorGuide(
            id = "moto_bajaj_6",
            titleFa = "سوکت ۶ پین باجاج / KTM",
            category = VehicleCategory.MOTORCYCLE,
            subtitleFa = "پالس NS200، RS200، دومینار ۲۵۰/۴۰۰، کی‌تی‌ام دوک",
            pins = listOf(
                PinoutItem("Pin 1", "CAN-High", "دیتای CAN-High → پین ۶ OBD-II", DiagCyan),
                PinoutItem("Pin 2", "CAN-Low", "دیتای CAN-Low → پین ۱۴ OBD-II", SkyTelemetry),
                PinoutItem("Pin 3", "K-Line", "خط K-Line در مدل‌های قدیمی → پین ۷", MotoAmber),
                PinoutItem("Pin 4", "GND (-)", "منفی → پین ۴ و ۵ OBD-II", TextMuted),
                PinoutItem("Pin 6", "+12V", "برق مثبت ۱۲ ولت → پین ۱۶ OBD-II", FaultRed),
            ),
            warningFa = "در اکثر مدل‌های پالس NS/RS سوکت دیاگ زیر زین عقب در یک کاور لاستیکی قرار دارد.",
        ),
    )
}
