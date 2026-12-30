package com.ukkera.pos.app.setup

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Process-level holder so the master operating notice does not re-popup across navigation transitions in the same run. */
private object MasterOperatingNoticeSessionState {
    var acknowledgedStandard by mutableStateOf(false)
    var acknowledgedIosForeground by mutableStateOf(false)

    fun isAcknowledged(iosForegroundOnly: Boolean): Boolean =
        if (iosForegroundOnly) acknowledgedIosForeground else acknowledgedStandard

    fun acknowledge(iosForegroundOnly: Boolean) {
        if (iosForegroundOnly) {
            acknowledgedIosForeground = true
        } else {
            acknowledgedStandard = true
        }
    }
}

/** Shown for actual master publication, never client-only use or a saved startup hint. */
@Composable
public fun LocalMasterOperatingNotice(
    hosting: Boolean,
    language: AppLanguage,
    iosForegroundOnly: Boolean = false,
) {
    if (!hosting) return
    if (MasterOperatingNoticeSessionState.isAcknowledged(iosForegroundOnly)) return
    val dismiss = { MasterOperatingNoticeSessionState.acknowledge(iosForegroundOnly) }
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            val body = if (iosForegroundOnly) {
                val iphone = BilingualRtlFormatting.isolateCode("iPhone")
                val ipad = BilingualRtlFormatting.isolateCode("iPad")
                val app = BilingualRtlFormatting.isolateCode("Ukkera POS")
                val win = BilingualRtlFormatting.isolateCode("Windows")
                val mac = BilingualRtlFormatting.isolateCode("macOS")
                val linux = BilingualRtlFormatting.isolateCode("Linux")
                val android = BilingualRtlFormatting.isolateCode("Android")
                posText(Res.string.pos_setup_iphone_and_ipad_run_the_local_master_en, Res.string.pos_setup_iphone_and_ipad_run_the_local_master_ar, iphone, ipad, app, win, mac, linux, android)
            } else {
                posText(Res.string.pos_setup_keep_this_device_powered_and_the_app_en, Res.string.pos_setup_keep_this_device_powered_and_the_app_ar)
            }
            AlertDialog(
                onDismissRequest = dismiss,
                title = {
                    Text(
                        if (iosForegroundOnly) {
                            val ios = BilingualRtlFormatting.isolateCode("iOS")
                            posText(Res.string.pos_setup_foreground_only_local_master_ios_en, Res.string.pos_setup_foreground_only_local_master_ios_ar, ios)
                        } else {
                            posText(Res.string.pos_setup_this_device_is_the_local_master_en, Res.string.pos_setup_this_device_is_the_local_master_ar)
                        },
                    )
                },
                text = { Text(body) },
                confirmButton = {
                    TextButton(onClick = dismiss, modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_setup_understood_en, Res.string.pos_setup_understood_ar))
                    }
                },
            )
        }
    }
}
