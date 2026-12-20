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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Mint
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.StatusPill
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
) {
    EntryLayout(language, onLanguageChange) {
        PosCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(
                        Glyph.PERSON,
                        tint = PrimaryEmerald,
                        modifier = Modifier.padding(10.dp).size(22.dp),
                    )
                }
                CardHeading(
                    title = entryText(language, "Employee sign-in", "دخول الموظف"),
                    subtitle = entryText(
                        language,
                        "Open the register, orders, cash drawer, and stock.",
                        "افتح الكاشير والطلبات وصندوق النقد والمخزون.",
                    ),
                )
            }
            PosPrimaryButton(
                text = entryText(language, "Sign in", "تسجيل الدخول"),
                onClick = onEmployee,
                glyph = Glyph.PERSON,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = entryText(language, "Employee sign-in / existing branch", "دخول الموظف / فرع قائم")
                },
            )
        }

        PosCard {
            CardHeading(
                title = entryText(language, "Branch setup", "إعداد الفرع"),
                subtitle = entryText(
                    language,
                    "Set up a new local branch, pair stations, or inspect this device.",
                    "أعد فرعًا محليًا جديدًا أو اقرن المحطات أو افحص هذا الجهاز.",
                ),
            )
            OutlinedButton(
                onClick = onSetup,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget().semantics {
                    contentDescription = entryText(
                        language,
                        "Set up or inspect the original local branch",
                        "إعداد الفرع المحلي أو فحص حالته الأصلية",
                    )
                },
            ) {
                Text(
                    entryText(language, "Set up this branch", "إعداد هذا الفرع"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onMasterService != null) {
                HorizontalDivider(color = Outline)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onMasterService,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget().semantics {
                            contentDescription = entryText(
                                language,
                                "Administer this computer's Master service",
                                "إدارة خدمة الخادم الرئيسي على هذا الحاسوب",
                            )
                        },
                    ) {
                        Text(
                            entryText(language, "Manage this device", "إدارة هذا الجهاز"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        entryText(
                            language,
                            "Manage this device's branch service.",
                            "إدارة خدمة الفرع على هذا الجهاز.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
        }

        if (onTrainingEmployee != null) {
            PosCard {
                StatusPill(entryText(language, "Training", "تدريب"), caution = true)
                Text(
                    entryText(
                        language,
                        "Practice POS operations in an isolated training slot with no effect on live data.",
                        "تدرّب على عمليات نقطة البيع في بيئة تدريب معزولة دون التأثير على البيانات المباشرة.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                OutlinedButton(
                    onClick = onTrainingEmployee,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget().semantics {
                        contentDescription = entryText(language, "Training composition sign-in", "دخول تكوين التدريب")
                    },
                ) {
                    Text(
                        entryText(language, "Start training", "بدء التدريب"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        ExpandableDetailsSection(
            title = entryText(language, "About local setup", "حول الإعداد المحلي"),
            subtitle = entryText(
                language,
                "Separate local authority, branch setup, and employee access",
                "فصل السلطة المحلية وإعداد الفرع ودخول الموظفين",
            ),
        ) {
            Notice(
                entryText(
                    language,
                    "Branch installation and employee sign-in use separate authority. Setup opens the real local authority coordinator; no keys, company, branch or employee are created until you explicitly request the step.",
                    "يستخدم تثبيت الفرع وتسجيل دخول الموظف صلاحيات منفصلة. يفتح الإعداد منسق السلطة المحلية الفعلي؛ ولن تُنشأ مفاتيح أو شركة أو فرع أو موظف إلا بعد طلبك الصريح للخطوة المقابلة.",
                ),
            )
            Notice(
                entryText(
                    language,
                    "An enrolled device and a connected local branch service are required for employee work. This build never substitutes a demonstration for an unavailable service.",
                    "يتطلب عمل الموظف جهازًا مسجلًا وخدمة فرع محلية متصلة. لا يستبدل هذا الإصدار الخدمة غير المتاحة بعرض تجريبي.",
                ),
            )
            if (onMasterService != null) {
                Notice(
                    entryText(
                        language,
                        "The separately supervised Master service still requires named company-head approval for every administrative effect.",
                        "تظل خدمة الخادم الرئيسي المُشرف عليها بشكل منفصل تتطلب موافقة رئيس الشركة المسمّى لكل أثر إداري.",
                    ),
                )
            }
            if (onTrainingEmployee != null) {
                Notice(
                    entryText(
                        language,
                        "Training opens a separate SYNTHETIC TRAINING composition with its own native root, session and journals. It is not live and cannot publish into live.",
                        "يفتح التدريب تكوينًا اصطناعيًا منفصلًا بجذره وجلسته ويومياته الخاصة. وهو ليس مباشرًا ولا يمكن نشره في المباشر.",
                    ),
                    caution = true,
                )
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
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(entryText(language, "Back to device choices", "العودة إلى خيارات الجهاز"))
            }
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
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(color = PrimaryEmerald, shape = RoundedCornerShape(12.dp)) {
                                    PosIcon(
                                        Glyph.BAG,
                                        tint = Color.White,
                                        modifier = Modifier.padding(10.dp).size(20.dp),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        entryText(language, "Ukkera POS", "عُكّرة · نقاط البيع"),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary,
                                        modifier = Modifier.semantics { heading() },
                                    )
                                    Text(
                                        entryText(language, "Local branch station", "محطة الفرع المحلية"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onLanguageChange(language.toggle()) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(if (language == AppLanguage.ENGLISH) "العربية" else "English")
                            }
                        }
                        content()
                    }
                }
            }
        }
    }
}

private fun entryText(language: AppLanguage, english: String, arabic: String): String =
    if (language == AppLanguage.ARABIC) arabic else english
