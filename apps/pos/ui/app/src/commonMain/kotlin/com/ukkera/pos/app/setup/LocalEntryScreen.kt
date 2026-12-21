package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosActionCardGroup
import com.ukkera.pos.app.ui.PosActionRow
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PosTopAppBar
import com.ukkera.pos.app.ui.PosTopBarPillButton
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.touchTarget

/** Connection presentation only, never a native-owner, employee or master admission. */
public enum class LocalSetupConnectionPhase { DETACHED, CONNECTING, ATTACHED, UNAVAILABLE }

/** Both real entry journeys remain available; selecting a route creates no company/account. */
@Composable
public fun LocalEntryScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onSetup: () -> Unit,
    onEmployee: () -> Unit,
    onTrainingEmployee: (() -> Unit)? = null,
    onMasterService: (() -> Unit)? = null,
    clientOnlyMode: Boolean = false,
    onDemo: (() -> Unit)? = null,
) {
    EntryLayout(language, onLanguageChange) {
        PosCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(Glyph.PERSON, tint = PrimaryEmerald, modifier = Modifier.padding(10.dp).size(20.dp))
                }
                CardHeading(
                    title = entryText(language, "Employee Sign-In", "دخول الموظف"),
                    subtitle = entryText(
                        language,
                        "Open your register, orders, cash drawer, and shift.",
                        "افتح نقطة البيع والطلبات ودرج النقدية والوردية.",
                    ),
                )
            }
            PosPrimaryButton(
                text = entryText(language, "Employee Sign-In", "دخول الموظف"),
                onClick = onEmployee,
                glyph = Glyph.PERSON,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        PosActionCardGroup(
            headerTitle = entryText(language, "Station Setup", "إعداد المحطة"),
        ) {
            onMasterService?.let { masterAction ->
                PosActionRow(
                    title = entryText(language, "Set up or manage this PC as Master", "إعداد هذا الحاسوب كجهاز رئيسي أو إدارته"),
                    subtitle = entryText(
                        language,
                        "Create your store, manage staff, and pair registers.",
                        "أنشئ متجرك وأدر الموظفين واربط نقاط البيع.",
                    ),
                    glyph = Glyph.SHIELD,
                    accent = true,
                    onClick = masterAction,
                )
                HorizontalDivider(color = Outline, modifier = Modifier.padding(start = 66.dp))
            }
            PosActionRow(
                title = if (clientOnlyMode) {
                    entryText(language, "Pair this PC as a Client", "ربط هذا الحاسوب بالفرع")
                } else {
                    entryText(language, "Branch Setup", "إعداد الفرع")
                },
                subtitle = if (clientOnlyMode) {
                    entryText(
                        language,
                        "Connect this station to an existing Master PC over LAN.",
                        "اربط هذه المحطة بجهاز رئيسي قائم عبر الشبكة المحلية.",
                    )
                } else {
                    entryText(
                        language,
                        "Set up a new store on this device or pair with a Master.",
                        "أنشئ متجرًا جديدًا على هذا الجهاز أو اربطه بجهاز رئيسي.",
                    )
                },
                glyph = Glyph.SETTINGS,
                onClick = onSetup,
            )
        }

        (onTrainingEmployee ?: onDemo)?.let { demoAction ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(onClick = demoAction, modifier = Modifier.touchTarget()) {
                    Text(
                        entryText(language, "Try Demo Mode", "تجربة الوضع التجريبي"),
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                    )
                }
            }
        }
    }
}

/** An unavailable binding cannot become an empty/new installation or a restart-success claim. */
@Composable
public fun LocalSetupConnectionScreen(
    phase: LocalSetupConnectionPhase,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onRetry: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    EntryLayout(language, onLanguageChange) {
        PosCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(
                        if (phase == LocalSetupConnectionPhase.CONNECTING) Glyph.REFRESH else Glyph.WARNING,
                        tint = PrimaryEmerald,
                        modifier = Modifier.padding(10.dp).size(22.dp),
                    )
                }
                CardHeading(
                    title = entryText(language, "Local setup connection", "الاتصال بالإعداد المحلي"),
                    subtitle = entryText(
                        language,
                        if (phase == LocalSetupConnectionPhase.CONNECTING) "Checking this device's setup controller"
                        else "Setup service unavailable on this station",
                        if (phase == LocalSetupConnectionPhase.CONNECTING) "التحقق من منسق الإعداد على هذا الجهاز"
                        else "خدمة الإعداد غير متاحة على هذه المحطة",
                    ),
                )
            }
            if (phase == LocalSetupConnectionPhase.CONNECTING) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = PrimaryEmerald,
                    )
                    Text(
                        entryText(language, "Connecting to this device's setup service…", "جارٍ الاتصال بخدمة الإعداد على هذا الجهاز…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            } else {
                Notice(
                    entryText(
                        language,
                        "The original setup controller is not available. No new owner, files or credentials were substituted; any retiring owner must finish closing before replacement.",
                        "منسق الإعداد الأصلي غير متاح. لم يُستبدل بمالك أو ملفات أو بيانات اعتماد جديدة؛ ويجب أن يُتم المالك الجاري إغلاقه الفعلي قبل السماح باستبداله.",
                    ),
                    caution = true,
                )
                if (onRetry != null) {
                    PosPrimaryButton(
                        text = entryText(language, "Reconnect to setup", "إعادة الاتصال بالإعداد"),
                        onClick = onRetry,
                        glyph = Glyph.REFRESH,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        entryText(
                            language,
                            "This process does not have an installed native setup service to reconnect to. Return to device choices to use another available route.",
                            "لا تتوفر في هذه العملية خدمة إعداد أصلية مثبتة لإعادة الاتصال بها. عُد إلى خيارات الجهاز لاستخدام مسار متاح آخر.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
            PosSecondaryButton(
                text = entryText(language, "Back to device choices", "العودة إلى خيارات الجهاز"),
                onClick = onBack,
                glyph = Glyph.BACK,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EntryLayout(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    PosTopAppBar(
                        title = entryText(language, "Ukkera POS", "عُكّرة · نقاط البيع"),
                        subtitle = entryText(language, "Local branch station", "محطة الفرع المحلية"),
                        showBrandMark = true,
                        actions = {
                            PosTopBarPillButton(
                                text = if (language == AppLanguage.ENGLISH) "العربية" else "English",
                                onClick = { onLanguageChange(language.toggle()) },
                            )
                        },
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

private fun entryText(language: AppLanguage, english: String, arabic: String): String =
    if (language == AppLanguage.ARABIC) arabic else english
