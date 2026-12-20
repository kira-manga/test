package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.LocalTrainingCompositionSlot

/**
 * Explicit original setup-mode selection. LIVE continues to the existing production setup
 * service. TRAINING creates or reopens one separately rooted, separately keyed, separately
 * identified synthetic training composition. This selection never changes an existing
 * composition's mode and never promotes training into live.
 */
@Composable
public fun LocalSetupModeSelectionScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onLive: () -> Unit,
    onTraining: (LocalTrainingCompositionSlot) -> Unit,
    onBack: () -> Unit,
) {
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onBack,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                PosIcon(Glyph.BACK, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(text(language, "Back to device choices", "العودة إلى خيارات الجهاز"))
                            }
                            OutlinedButton(
                                onClick = { onLanguageChange(language.toggle()) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(if (language == AppLanguage.ENGLISH) "العربية" else "English")
                            }
                        }

                        SectionHeading(
                            text(language, "Choose environment", "اختر بيئة التشغيل"),
                            text(
                                language,
                                "Open your live branch setup or launch an isolated synthetic training slot.",
                                "افتح إعداد فرعك المباشر أو شغّل فتحة تدريب اصطناعي معزولة.",
                            ),
                        )

                        PosCard {
                            StatusPill(text(language, "Live branch", "الفرع المباشر"))
                            CardHeading(
                                title = text(language, "Production setup", "إعداد الإنتاج"),
                                subtitle = text(
                                    language,
                                    "Uses your real branch storage, protected keys, and setup service.",
                                    "يستخدم تخزين الفرع الفعلي والمفاتيح المحمية وخدمة الإعداد.",
                                ),
                            )
                            PosPrimaryButton(
                                text = text(language, "LIVE production setup", "إعداد الإنتاج المباشر"),
                                onClick = onLive,
                                glyph = Glyph.SHIELD,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        PosCard {
                            StatusPill(
                                text(
                                    language,
                                    "Isolated training data — never syncs to live",
                                    "بيانات تدريب معزولة — لا تتزامن مع المباشر أبدًا",
                                ),
                                caution = true,
                            )
                            CardHeading(
                                title = text(language, "Synthetic training slots", "فتحات التدريب الاصطناعي"),
                                subtitle = text(
                                    language,
                                    "Each slot runs with separate keys, journals, and practice records.",
                                    "تعمل كل فتحة بمفاتيح ويوميات وسجلات تدريبية منفصلة تمامًا.",
                                ),
                            )
                            LocalTrainingCompositionSlot.entries.forEachIndexed { index, slot ->
                                val slotNumber = index + 1
                                val label = text(
                                    language,
                                    "SYNTHETIC TRAINING $slotNumber - NOT LIVE",
                                    "تدريب اصطناعي $slotNumber — غير مباشر (SYNTHETIC TRAINING $slotNumber - NOT LIVE)",
                                )
                                OutlinedButton(
                                    onClick = { onTraining(slot) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().touchTarget(),
                                ) {
                                    Text(label)
                                }
                            }
                        }

                        ExpandableDetailsSection(
                            title = text(language, "Environment isolation details", "تفاصيل عزل البيئات"),
                            subtitle = text(
                                language,
                                "How live and training compositions stay separated",
                                "كيف تبقى بيئتا المباشر والتدريب معزولتين",
                            ),
                        ) {
                            Notice(
                                text(
                                    language,
                                    "LIVE uses the existing production root, keys, SDK identity and setup service without migration or replacement.",
                                    "يستخدم المباشر الجذر والمفاتيح وهوية SDK وخدمة الإعداد الإنتاجية القائمة دون ترحيل أو استبدال.",
                                ),
                            )
                            Notice(
                                text(
                                    language,
                                    "Training uses separate native storage, protected OS keys, official SDK identity, setup receipts, Room history, journals, numbering and outbox routes. Synthetic data stays in the selected training slot.",
                                    "يستخدم التدريب تخزينًا أصليًا ومفاتيح نظام محمية وهوية SDK رسمية وإيصالات إعداد وسجل Room ويوميات وترقيمًا ومسارات صادرة منفصلة. تبقى البيانات الاصطناعية في فتحة التدريب المختارة.",
                                ),
                                caution = true,
                            )
                            Notice(
                                text(
                                    language,
                                    "Training compositions are not production evidence, fiscal records or a substitute for the genuine live fixture.",
                                    "تكوينات التدريب ليست دليلًا إنتاجيًا أو سجلات ضريبية أو بديلًا عن تكوين مباشر حقيقي.",
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun text(language: AppLanguage, english: String, arabic: String): String =
    if (language == AppLanguage.ARABIC) arabic else english
