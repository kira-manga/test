package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.*

/** Restoring this original Client never creates replacement keys or journals. */
@Composable
internal fun LocalSetupRetainedReadmissionScreen(controller: LocalSetupController, view: LocalSetupView,
    language: AppLanguage, onLanguageChange: (AppLanguage) -> Unit, modifier: Modifier = Modifier) {
    val selected = view.retainedReadmission ?: return
    val enabled = !view.locked && view.work == null && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            LazyColumn(modifier.fillMaxSize().widthIn(max = 960.dp).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    SectionHeading(t("Restore this Client's access", "إعادة قبول هذا العميل"))
                    Notice(t("The previous connection has been closed. Keep this application's existing data. On the Master, explicitly request reinstatement of this device and obtain a new company-head approval. A new connection and employee login are required afterward.",
                        "أُغلق الاتصال السابق. احتفظ ببيانات هذا التطبيق. اطلب من الرئيسي إعادة قبول هذا الجهاز صراحةً باعتماد جديد من رئيس الشركة. يلزم اتصال جديد وتسجيل دخول الموظف بعد ذلك."))
                    ReviewField(t("Device", "الجهاز"), selected.deviceId.value)
                    ReviewField(t("Original company fingerprint", "بصمة الشركة الأصلية"), selected.rootFingerprint)
                    view.work?.let { CircularProgressIndicator(); Text(workText(it)) }
                    view.problem?.let { Notice(problemText(it), caution = true) }
                    view.nativeProblem?.let { Notice(problemText(it), caution = true) }
                    selected.challenge?.let { challenge ->
                        ReviewField(t("Company", "الشركة"), challenge.companyName, code = false)
                        ReviewField(t("Named company head", "رئيس الشركة المسمّى"), challenge.headName, code = false)
                        ReviewField(t("Readmission revision", "مراجعة إعادة القبول"), challenge.requested.admission.revision.value.toString())
                    }
                    Notice(when (selected.stage) {
                        LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE -> t("Import the new reinstatement challenge from the original Master.", "استورد تحدي إعادة القبول الجديد من الرئيسي الأصلي.")
                        LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW -> t("Review this request before proving possession with this device's existing key.", "راجع الطلب قبل إثبات الحيازة بمفتاح هذا الجهاز الموجود.")
                        LocalSetupRetainedReadmissionStage.RESPONSE_UNRESOLVED -> t("The response outcome is unresolved. Recover this exact original; do not create another identity.", "نتيجة الاستجابة غير محسومة. استعد الأصل نفسه ولا تنشئ هوية أخرى.")
                        LocalSetupRetainedReadmissionStage.POSSESSION_READY -> t("Return the response to the Master, complete its head approval and admission, then import the approval here.", "أعد الاستجابة إلى الرئيسي وأكمل اعتماده والقبول ثم استورد الاعتماد هنا.")
                        LocalSetupRetainedReadmissionStage.MASTER_REVIEW -> t("Verify the imported approval against this device and original company.", "تحقق من الاعتماد المستورد لهذا الجهاز والشركة الأصلية.")
                        LocalSetupRetainedReadmissionStage.APPROVAL_UNRESOLVED -> t("Approval import is unresolved. Read the same original again.", "استيراد الاعتماد غير محسوم. اقرأ الأصل نفسه مجددًا.")
                        LocalSetupRetainedReadmissionStage.VERIFIED -> t("The new approval is retained. After the Master completes admission, reconnect and sign in again. Pending operations keep their original identities.", "حُفظ الاعتماد الجديد. أعد الاتصال وسجل الدخول بعد إكمال القبول على الرئيسي. تحتفظ العمليات المعلقة بهوياتها الأصلية.")
                        LocalSetupRetainedReadmissionStage.RECOVERY_REQUIRED -> t("Native recovery is required. Existing evidence is retained; no replacement will be created.", "تلزم الاستعادة الأصلية. تُحفظ الأدلة الموجودة ولن يُنشأ بديل.")
                    }, caution = selected.stage in setOf(LocalSetupRetainedReadmissionStage.RESPONSE_UNRESOLVED,
                        LocalSetupRetainedReadmissionStage.APPROVAL_UNRESOLVED, LocalSetupRetainedReadmissionStage.RECOVERY_REQUIRED))
                    if (selected.stage in setOf(LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE,
                            LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW, LocalSetupRetainedReadmissionStage.VERIFIED))
                        OutlinedButton(onClick = { controller.importRetainedReadmissionDocument(selected.reviewId, LocalSetupPairingDocumentKind.CHALLENGE) },
                            enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Import reinstatement challenge", "استيراد تحدي إعادة القبول")) }
                    if (selected.stage == LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW)
                        Button(onClick = { controller.respondRetainedReadmission(selected.reviewId) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Confirm and prove this device", "تأكيد وإثبات هذا الجهاز")) }
                    if (selected.stage in setOf(LocalSetupRetainedReadmissionStage.POSSESSION_READY,
                            LocalSetupRetainedReadmissionStage.MASTER_REVIEW, LocalSetupRetainedReadmissionStage.VERIFIED))
                        OutlinedButton(onClick = { controller.exportRetainedReadmissionPossession(selected.reviewId) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Export response to Master", "تصدير الاستجابة للرئيسي")) }
                    if (selected.stage == LocalSetupRetainedReadmissionStage.POSSESSION_READY)
                        OutlinedButton(onClick = { controller.importRetainedReadmissionDocument(selected.reviewId, LocalSetupPairingDocumentKind.APPROVED_MASTER) },
                            enabled = enabled, modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Import new approval", "استيراد الاعتماد الجديد")) }
                    if (selected.stage == LocalSetupRetainedReadmissionStage.MASTER_REVIEW)
                        Button(onClick = { controller.verifyRetainedReadmission(selected.reviewId) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Verify and retain approval", "التحقق وحفظ الاعتماد")) }
                    OutlinedButton(onClick = { controller.recoverRetainedReadmission(selected.reviewId) }, enabled = enabled,
                        modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Read this original again", "قراءة هذا الأصل مجددًا")) }
                    if (selected.stage == LocalSetupRetainedReadmissionStage.VERIFIED)
                        Button(onClick = { controller.finishRetainedReadmission(selected.reviewId) }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("Return to connection and login", "العودة للاتصال وتسجيل الدخول")) }
                    OutlinedButton(onClick = controller::lockPresentation, modifier = Modifier.fillMaxWidth().touchTarget()) {
                        Text(t("Lock", "قفل"))
                    }
                    OutlinedButton(onClick = { onLanguageChange(language.toggle()) },
                        modifier = Modifier.fillMaxWidth().touchTarget()) { Text(t("العربية", "English")) }
                }
            }
        }
    }
}
