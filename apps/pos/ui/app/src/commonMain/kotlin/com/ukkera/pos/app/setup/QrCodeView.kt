package com.ukkera.pos.app.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.OnMint
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.SurfaceSubtle
import com.ukkera.pos.app.ui.TextPrimary

@Composable
internal fun QrCodeCard(
    invite: LocalLanPairingInviteV1,
    qrSize: Dp = 220.dp,
    modifier: Modifier = Modifier,
) {
    val qrUri = remember(invite) { invite.toQrUri() }
    val copyableCode = remember(invite) { invite.toCopyableCode() }
    val matrix = remember(qrUri) { QrCodeMatrixV1.encodeUtf8(qrUri) }
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    var copied by remember(copyableCode) { mutableStateOf(false) }
    val a11yLabel = t(
        "Branch LAN pairing QR code, verification ${invite.shortVerificationCode}",
        "رمز QR للاقتران عبر الشبكة المحلية للفرع، التحقق ${invite.shortVerificationCode}",
    )

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        PosCard(
            modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth(),
            padding = PaddingValues(24.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        t("Pair a new station", "اقتران محطة جديدة"),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        t("Scan on the new device or copy the pairing code", "امسح الرمز على الجهاز الجديد أو انسخ رمز الاقتران"),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        textAlign = TextAlign.Center,
                    )
                }

                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Outline),
                ) {
                    Box(
                        modifier = Modifier.padding(14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(
                            modifier = Modifier.size(qrSize).semantics { contentDescription = a11yLabel },
                        ) {
                            val quiet = 4
                            val totalModules = matrix.size + quiet * 2
                            val cell = minOf(size.width, size.height) / totalModules.toFloat()
                            drawRect(Color.White)
                            for (y in 0 until matrix.size) {
                                for (x in 0 until matrix.size) {
                                    if (matrix.isDark(x, y)) {
                                        drawRect(
                                            color = Color.Black,
                                            topLeft = Offset((x + quiet) * cell, (y + quiet) * cell),
                                            size = Size(cell + 0.5f, cell + 0.5f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = Color(0xFFECFDF5),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            t("Verification code", "رمز التحقق"),
                            style = MaterialTheme.typography.labelMedium,
                            color = OnMint,
                        )
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                invite.shortVerificationCode,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 3.sp,
                                ),
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = SurfaceSubtle,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            SelectionContainer {
                                Text(
                                    copyableCode,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = TextPrimary,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                    PosPrimaryButton(
                        text = if (copied) t("Copied!", "تم النسخ") else t("Copy pairing code", "نسخ رمز الاقتران"),
                        onClick = {
                            clipboardManager.setText(AnnotatedString(copyableCode))
                            copied = true
                        },
                        glyph = if (copied) Glyph.CHECK else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val isolatedPrefix = BilingualRtlFormatting.isolateCode("UKK1-…")
                Text(
                    t(
                        "On devices without a camera, paste the UKK1-… code into the new device's Fast LAN Pairing field. Company Head approval is still required before admission.",
                        "على الأجهزة التي لا تحتوي على كاميرا، الصق رمز $isolatedPrefix في حقل الاقتران السريع بالجهاز الجديد. يظل اعتماد رئيس الشركة مطلوبًا قبل قبول الجهاز.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    textAlign = TextAlign.Center,
                )

                ExpandableDetailsSection(
                    title = t("Network details", "تفاصيل الشبكة"),
                    initiallyExpanded = false,
                ) {
                    ReviewField(
                        t("LAN endpoint", "عنوان الشبكة المحلية"),
                        "${invite.hostAddress}:${invite.hostPort}",
                    )
                }
            }
        }
    }
}
