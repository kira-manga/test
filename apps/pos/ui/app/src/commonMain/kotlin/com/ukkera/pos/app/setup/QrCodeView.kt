package com.ukkera.pos.app.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Outline

@Composable
internal fun QrCodeCard(
    invite: LocalLanPairingInviteV1,
    qrSize: Dp = 220.dp,
    modifier: Modifier = Modifier,
) {
    val qrUri = remember(invite) { invite.toQrUri() }
    val copyableCode = remember(invite) { invite.toCopyableCode() }
    val matrix = remember(qrUri) { QrCodeMatrixV1.encodeUtf8(qrUri) }
    val a11yLabel = t(
        "Branch LAN pairing QR code, verification ${invite.shortVerificationCode}",
        "رمز QR للاقتران عبر الشبكة المحلية للفرع، التحقق ${invite.shortVerificationCode}",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                t("Scan on the new device or copy the pairing code", "امسح الرمز على الجهاز الجديد أو انسخ رمز الاقتران"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Box(
                modifier = Modifier
                    .background(Color.White, RoundedCornerShape(12.dp))
                    .padding(12.dp),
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
            Text(
                t("Verification code: ${invite.shortVerificationCode}", "رمز التحقق: \u2066${invite.shortVerificationCode}\u2069"),
                style = MaterialTheme.typography.titleSmall,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                t(
                    "LAN endpoint: ${invite.hostAddress}:${invite.hostPort}",
                    "عنوان الشبكة المحلية: \u2066${invite.hostAddress}:${invite.hostPort}\u2069",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                SelectionContainer {
                    Text(
                        copyableCode,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Text(
                t(
                    "On Desktop/tablet without a camera, copy the UKK1-... code above and paste it into the new device's Fast LAN Pairing field. Company Head approval is still required before the device is admitted.",
                    "على أجهزة سطح المكتب أو الأجهزة اللوحية دون كاميرا، انسخ رمز UKK1-... أعلاه والصقه في حقل الاقتران السريع بالجهاز الجديد. يظل اعتماد رئيس الشركة مطلوبًا قبل قبول الجهاز.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
    }
}
