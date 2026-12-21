package com.ukkera.pos.app.setup

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import com.ukkera.pos.app.ui.touchTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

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
    val a11yLabel = posText(Res.string.pos_setup_branch_lan_pairing_qr_code_verificat_en, Res.string.pos_setup_branch_lan_pairing_qr_code_verificat_ar, invite.shortVerificationCode)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.size(qrSize).semantics { contentDescription = a11yLabel }) {
            val quiet = 4
            val modules = matrix.size + quiet * 2
            val cell = (minOf(size.width, size.height) / modules).toInt().coerceAtLeast(1).toFloat()
            val left = ((size.width - modules * cell) / 2).toInt()
            val top = ((size.height - modules * cell) / 2).toInt()
            drawRect(Color.White)
            for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) drawRect(
                    color = Color.Black,
                    topLeft = Offset(left + (x + quiet) * cell, top + (y + quiet) * cell),
                    size = Size(cell, cell),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(copyableCode, modifier = Modifier.weight(1f), fontFamily = FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = {
                clipboardManager.setText(AnnotatedString(copyableCode))
                copied = true
            }, modifier = Modifier.touchTarget()) {
                Text(if (copied) posText(Res.string.pos_setup_copied_en, Res.string.pos_setup_copied_ar) else posText(Res.string.pos_setup_copy_en, Res.string.pos_setup_copy_ar))
            }
        }
    }
}
