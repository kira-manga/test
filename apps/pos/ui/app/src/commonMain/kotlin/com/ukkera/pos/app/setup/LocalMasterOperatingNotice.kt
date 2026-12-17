package com.ukkera.pos.app.setup

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.touchTarget

/** Shown for actual master publication, never client-only use or a saved startup hint. */
@Composable
public fun LocalMasterOperatingNotice(
    hosting: Boolean,
    language: AppLanguage,
    iosForegroundOnly: Boolean = false,
) {
    if (!hosting) return
    var acknowledged by remember { mutableStateOf(false) }
    if (acknowledged) return
    fun text(english: String, arabic: String): String = if (language == AppLanguage.ARABIC) arabic else english
    val body = if (iosForegroundOnly) {
        val iphone = BilingualRtlFormatting.isolateCode("iPhone")
        val ipad = BilingualRtlFormatting.isolateCode("iPad")
        val app = BilingualRtlFormatting.isolateCode("Ukkera POS")
        val win = BilingualRtlFormatting.isolateCode("Windows")
        val mac = BilingualRtlFormatting.isolateCode("macOS")
        val linux = BilingualRtlFormatting.isolateCode("Linux")
        val android = BilingualRtlFormatting.isolateCode("Android")
        text(
            "iPhone and iPad run the local Master strictly while Ukkera POS stays open in the foreground. Employee logout does not stop foreground hosting while the app remains open. Keep this device plugged in with auto-lock disabled during branch hours; switching apps or locking the screen pauses Master hosting until you return. For dedicated or background-service Master hosting (subject to OS power management), use a Windows, macOS, Linux, or Android Master device.",
            "يعمل الخادم الرئيسي المحلي على $iphone و$ipad فقط طالما بقي تطبيق $app مفتوحًا في الواجهة الأمامية. خروج الموظف لا يوقف الاستضافة طالما بقي التطبيق مفتوحًا. أبقِ الجهاز متصلًا بالشاحن مع إيقاف القفل التلقائي أثناء ساعات العمل؛ فالتبديل لتطبيق آخر أو قفل الشاشة يوقف استضافة الخادم الرئيسي مؤقتًا حتى العودة للتطبيق. للاستضافة المخصّصة أو عبر خدمة خلفية (وفق إدارة الطاقة في نظام التشغيل)، استخدم جهاز $win أو $mac أو $linux أو $android.",
        )
    } else {
        text(
            "Keep this device powered and the app open while the branch is operating. Employee logout does not stop the master. The operating system can still suspend or stop the service; this notice is not a guarantee of background availability.",
            "أبقِ الجهاز متصلًا بالطاقة والتطبيق مفتوحًا أثناء عمل الفرع. خروج الموظف لا يوقف الجهاز الرئيسي. قد يعلّق نظام التشغيل الخدمة أو يوقفها؛ هذا التنبيه لا يضمن استمرارها في الخلفية.",
        )
    }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            AlertDialog(
                onDismissRequest = { acknowledged = true },
                title = {
                    Text(
                        if (iosForegroundOnly) {
                            val ios = BilingualRtlFormatting.isolateCode("iOS")
                            text("Foreground-only local Master (iOS)", "خادم رئيسي محلي في الواجهة الأمامية فقط ($ios)")
                        } else {
                            text("This device is the local master", "هذا الجهاز هو الجهاز الرئيسي المحلي")
                        },
                    )
                },
                text = { Text(body) },
                confirmButton = {
                    TextButton(onClick = { acknowledged = true }, modifier = Modifier.touchTarget()) {
                        Text(text("Understood", "فهمت"))
                    }
                },
            )
        }
    }
}
