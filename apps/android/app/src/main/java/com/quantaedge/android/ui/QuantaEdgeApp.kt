package com.quantaedge.android.ui

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quantaedge.android.BuildConfig
import com.quantaedge.android.R
import com.quantaedge.android.ui.LocalInstitutionBrandIdentity
import com.quantaedge.android.RazorpayCourseCheckoutHost
import com.quantaedge.android.data.InstitutionBrandingRepository
import com.quantaedge.android.data.InstitutionBrandIdentity
import com.quantaedge.android.data.ApiClient
import com.quantaedge.android.data.NotificationPushRegistration
import com.quantaedge.android.data.GoogleCredentialFlow
import com.quantaedge.android.data.GoogleSignInConfigurationException
import com.quantaedge.android.data.GoogleSignInReauthException
import com.quantaedge.android.data.GoogleSignInUnavailableException
import com.quantaedge.android.data.ApiFailure
import com.quantaedge.android.data.ProtectedResourceStore
import com.quantaedge.android.data.OfflineAssessmentStore
import com.quantaedge.android.data.OfflineAssessmentSyncWorker
import com.quantaedge.android.data.OfflineLearningVideoStore
import com.quantaedge.android.data.OfflineLearningVideoDownloadWorker
import androidx.work.WorkManager
import com.quantaedge.android.data.optLongAny
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import java.io.IOException
import java.time.LocalTime

private data class ResourceDownloadUiState(
    val label: String,
    val progress: Float? = null,
    val active: Boolean = false
)

private fun parseCourseTimestamp(value: String): Long? {
    if (value.isBlank()) return null
    return runCatching { java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(value).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli() }.getOrNull()
}

private fun courseSessionTimestamp(item: JSONObject): Long? = parseCourseTimestamp(item.textAny(
    "start_at", "starts_at", "start_time", "scheduled_start_at", "scheduledAt", "startAt",
    "recorded_at", "recordedAt", "started_at", "startedAt", "created_at"
).trim())

private fun courseSessionEndTimestamp(item: JSONObject): Long? = parseCourseTimestamp(item.textAny(
    "ends_at", "endsAt", "end_at", "endAt", "scheduled_end_at", "scheduledEndAt"
).trim())

private fun courseReadableTimestamp(item: JSONObject, language: String): String {
    val instant = courseSessionTimestamp(item) ?: return ""
    val locale = if (language == "hi") java.util.Locale("hi", "IN") else java.util.Locale.ENGLISH
    val formatter = java.time.format.DateTimeFormatter.ofPattern("EEE dd MMM yyyy, h:mm a", locale)
        .withZone(java.time.ZoneId.of("Asia/Kolkata"))
    return formatter.format(java.time.Instant.ofEpochMilli(instant))
}

private fun offlineVideoDownloadLabel(work: androidx.work.WorkInfo, language: String): String {
    val bytes = if (work.state == androidx.work.WorkInfo.State.SUCCEEDED) {
        work.outputData.getLong("bytesDownloaded", work.progress.getLong("bytesDownloaded", 0L))
    } else work.progress.getLong("bytesDownloaded", 0L)
    val total = if (work.state == androidx.work.WorkInfo.State.SUCCEEDED) {
        work.outputData.getLong("totalBytes", work.progress.getLong("totalBytes", 0L))
    } else work.progress.getLong("totalBytes", 0L)
    fun size(value: Long): String = if (value >= 1_048_576L) {
        "%.1f MB".format(java.util.Locale.ROOT, value / 1_048_576.0)
    } else (value / 1024L).coerceAtLeast(1L).toString() + " KB"
    val hindi = language == "hi"
    return when (work.state) {
        androidx.work.WorkInfo.State.ENQUEUED,
        androidx.work.WorkInfo.State.BLOCKED -> if (hindi) "डाउनलोड कतार में है" else "Queued for offline download"
        androidx.work.WorkInfo.State.RUNNING -> if (total > 0L) {
            if (hindi) "डाउनलोड: " + size(bytes) + " / " + size(total)
            else "Downloading: " + size(bytes) + " / " + size(total)
        } else if (hindi) "डाउनलोड चल रहा है" else "Downloading video"
        androidx.work.WorkInfo.State.SUCCEEDED -> if (hindi) "Offline डाउनलोड पूरा" else "Offline download complete"
        androidx.work.WorkInfo.State.FAILED -> if (hindi) "डाउनलोड विफल — फिर प्रयास करें" else "Download failed — tap to retry"
        androidx.work.WorkInfo.State.CANCELLED -> if (hindi) "डाउनलोड रद्द" else "Download cancelled"
    }
}

private data class AppNavItem(val key: String, val label: String, val glyph: String)

private fun resourceDownloadUiState(work: androidx.work.WorkInfo, language: String): ResourceDownloadUiState {
    val done = if (work.state == androidx.work.WorkInfo.State.SUCCEEDED) {
        work.outputData.getInt("pagesDone", work.progress.getInt("pagesDone", 0))
    } else work.progress.getInt("pagesDone", 0)
    val total = if (work.state == androidx.work.WorkInfo.State.SUCCEEDED) {
        work.outputData.getInt("pageCount", work.progress.getInt("pageCount", 0))
    } else work.progress.getInt("pageCount", 0)
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
    val hindi = language == "hi"
    return when (work.state) {
        androidx.work.WorkInfo.State.ENQUEUED,
        androidx.work.WorkInfo.State.BLOCKED -> ResourceDownloadUiState(
            if (hindi) "डाउनलोड कतार में है" else "Download queued", fraction, true
        )
        androidx.work.WorkInfo.State.RUNNING -> ResourceDownloadUiState(
            if (hindi) {
                if (total > 0) "डाउनलोड: $done / $total पृष्ठ" else "डाउनलोड चल रहा है"
            } else {
                if (total > 0) "Downloading: $done / $total pages" else "Downloading"
            },
            fraction, true
        )
        androidx.work.WorkInfo.State.SUCCEEDED -> ResourceDownloadUiState(
            if (hindi) "डाउनलोड पूरा" else "Download complete", 1f, false
        )
        androidx.work.WorkInfo.State.FAILED -> ResourceDownloadUiState(
            if (hindi) "डाउनलोड विफल — फिर प्रयास करें" else "Download failed — retry", null, false
        )
        androidx.work.WorkInfo.State.CANCELLED -> ResourceDownloadUiState(
            if (hindi) "डाउनलोड रद्द" else "Download cancelled", null, false
        )
    }
}

@Composable
fun QuantaEdgeApp(launchIntent: Intent? = null) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val themeController = LocalQuantaEdgeThemeController.current
    val preferences = remember { context.getSharedPreferences("qe_preferences", 0) }
    val scope = rememberCoroutineScope()
    var auth by remember { mutableStateOf(JSONObject()) }
    var language by rememberSaveable { mutableStateOf(initialInterfaceLanguage(preferences.getString("language", null), null)) }
    val configuredTenantCode = remember { InstitutionBrandingRepository.normalizeCode(BuildConfig.INSTITUTION_CODE) }
    val launchTenantCode = remember(launchIntent, configuredTenantCode) {
        val linkedCode = InstitutionBrandingRepository.tenantCodeFromIntent(launchIntent)
        configuredTenantCode ?: linkedCode
    }
    var activeTenantCode by rememberSaveable {
        mutableStateOf(launchTenantCode ?: preferences.getString("institutionCode", null).orEmpty())
    }
    LaunchedEffect(activeTenantCode) {
        // Keep login and all subsequent API calls aligned with the current school/deep-link context.
        ApiClient.setInstitutionCode(activeTenantCode)
    }
    var pendingInstitutionJoinCode by rememberSaveable {
        mutableStateOf(InstitutionBrandingRepository.joinCodeFromIntent(launchIntent).orEmpty())
    }
    var institutionJoinFailure by rememberSaveable { mutableStateOf(false) }
    var institutionEnrollmentMessage by rememberSaveable { mutableStateOf("") }
    var institutionEnrollmentRetryable by rememberSaveable { mutableStateOf(false) }
    var institutionJoinRetryVersion by remember { mutableStateOf(0) }
    val packagedTenantLogo = remember(configuredTenantCode) {
        if (BuildConfig.IS_TENANT_BRANDED && configuredTenantCode != null)
            runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.qe_launcher_icon) }.getOrNull()
        else null
    }
    fun fallbackInstitutionIdentity(code: String): InstitutionBrandIdentity {
        val packagedForSchool = BuildConfig.IS_TENANT_BRANDED && code == configuredTenantCode
        return InstitutionBrandIdentity(
            code,
            if (packagedForSchool) BuildConfig.INSTITUTION_DISPLAY_NAME else "Your school",
            "",
            if (packagedForSchool) packagedTenantLogo else null,
            null,
            0L,
            "{}"
        )
    }
    var institutionBrandIdentity by remember(launchTenantCode, configuredTenantCode) {
        mutableStateOf(launchTenantCode?.let(::fallbackInstitutionIdentity))
    }
    val displayedInstitutionBrandIdentity =
        if (launchTenantCode != null && institutionBrandIdentity?.institutionCode != launchTenantCode)
            fallbackInstitutionIdentity(launchTenantCode)
        else institutionBrandIdentity
    var institutionBrandResolutionPending by remember {
        mutableStateOf(launchTenantCode != null ||
            !preferences.getString("institutionCode", null).isNullOrBlank() ||
            pendingInstitutionJoinCode.isNotBlank())
    }
    LaunchedEffect(launchIntent) {
        val linkedCode = InstitutionBrandingRepository.tenantCodeFromIntent(launchIntent)
        val incomingJoinCode = InstitutionBrandingRepository.joinCodeFromIntent(launchIntent)
        if (configuredTenantCode != null && linkedCode != null && linkedCode != configuredTenantCode) {
            // A per-school install must never switch into another institution from a copied link.
            pendingInstitutionJoinCode = ""
            return@LaunchedEffect
        }
        val incomingCode = linkedCode ?: configuredTenantCode
        if (incomingCode != null || incomingJoinCode != null) {
            institutionJoinFailure = false
            institutionEnrollmentMessage = ""
            institutionEnrollmentRetryable = false
        }
        if (incomingCode != null) {
            val previousCode = InstitutionBrandingRepository.normalizeCode(activeTenantCode)
            if (previousCode != incomingCode) {
                institutionBrandIdentity = null
                themeController.clearInstitutionTheme()
                institutionBrandResolutionPending = true
                preferences.edit().remove("institutionDisplayName").remove("institutionBrandingVersion").apply()
            }
            activeTenantCode = incomingCode
            preferences.edit().putString("institutionCode", incomingCode).apply()
            if (previousCode != incomingCode && incomingJoinCode == null) {
                pendingInstitutionJoinCode = ""
            }
        } else if (incomingJoinCode != null) {
            // A code-only invitation determines its tenant on the server; do not bind it
            // to a different school remembered from a previous learner/session.
            institutionBrandIdentity = null
            themeController.clearInstitutionTheme()
            institutionBrandResolutionPending = true
            activeTenantCode = ""
            preferences.edit().remove("institutionCode").remove("institutionDisplayName").remove("institutionBrandingVersion").apply()
        }
        if (incomingJoinCode != null) pendingInstitutionJoinCode = incomingJoinCode
    }
    val saveableStateHolder = rememberSaveableStateHolder()
    val stateOwnerKey = auth.textAny("user_id", "userId", "id", "account_id", "mobile_e164")
        .ifBlank { auth.textAny("role", "displayName", "display_name").ifBlank { "anonymous" } }
    val resourceOwner = remember(auth) { com.quantaedge.android.data.ResourceOwnerKey.fromAuth(auth) }
    LaunchedEffect(activeTenantCode, pendingInstitutionJoinCode, stateOwnerKey, institutionJoinRetryVersion) {
        val role = auth.optString("role").uppercase()
        var joinFailedThisRun = false
        if (institutionJoinFailure && launchTenantCode == null && pendingInstitutionJoinCode.isBlank()) {
            institutionBrandIdentity = null
            themeController.clearInstitutionTheme()
            activeTenantCode = ""
            preferences.edit().remove("institutionCode").remove("institutionDisplayName").remove("institutionBrandingVersion").apply()
            institutionBrandResolutionPending = false
            return@LaunchedEffect
        }
        // Do not revive a previous signed-in user's persisted tenant palette on an unqualified launch.
        // An explicit institution deep link may still brand the pre-login entry screen.
        if (stateOwnerKey == "anonymous" && launchTenantCode == null) {
            institutionBrandIdentity = null
            themeController.clearInstitutionTheme()
            activeTenantCode = ""
            preferences.edit().remove("institutionCode").remove("institutionDisplayName").remove("institutionBrandingVersion").apply()
            institutionBrandResolutionPending = pendingInstitutionJoinCode.isNotBlank()
            return@LaunchedEffect
        }
        institutionBrandResolutionPending = true
        var code = InstitutionBrandingRepository.normalizeCode(launchTenantCode)
            ?: InstitutionBrandingRepository.normalizeCode(activeTenantCode)
            ?: configuredTenantCode
        try {
            if (pendingInstitutionJoinCode.isNotBlank() && role == "STUDENT" && stateOwnerKey != "anonymous") {
                try {
                    val joined = InstitutionBrandingRepository.join(pendingInstitutionJoinCode, code)
                    pendingInstitutionJoinCode = ""
                    code = InstitutionBrandingRepository.normalizeCode(joined.optString("institutionCode")) ?: code
                    institutionJoinFailure = false
                    institutionEnrollmentMessage = ""
                    institutionEnrollmentRetryable = false
                    if (code != null) {
                        activeTenantCode = code
                        preferences.edit().putString("institutionCode", code).apply()
                    }
                } catch (problem: Exception) {
                    joinFailedThisRun = true
                    institutionJoinFailure = true
                    val httpStatus = (problem as? com.quantaedge.android.data.ApiFailure)?.statusCode ?: 0
                    when (httpStatus) {
                        400, 404, 410, 422 -> {
                            pendingInstitutionJoinCode = ""
                            institutionEnrollmentRetryable = false
                            institutionEnrollmentMessage = if (language == "hi")
                                "विद्यालय का आमंत्रण अमान्य या समाप्त हो गया है। अपने विद्यालय से नया learning link लें। नामांकन की पुष्टि नहीं हुई।"
                            else
                                "This school invitation is invalid or expired. Ask your school for a new learning link. Enrollment is not confirmed."
                        }
                        429 -> {
                            institutionEnrollmentRetryable = true
                            institutionEnrollmentMessage = if (language == "hi")
                                "इस आमंत्रण पर बहुत अधिक प्रयास हुए हैं। कुछ देर रुककर फिर कोशिश करें।"
                            else
                                "There have been too many attempts. Wait a little before retrying this school invitation."
                        }
                        401, 403 -> {
                            institutionEnrollmentRetryable = false
                            institutionEnrollmentMessage = if (language == "hi")
                                "आपका साइन-इन सत्यापित नहीं हो सका। फिर से साइन इन करके विद्यालय का लिंक खोलें।"
                            else
                                "Your sign-in could not be verified. Sign in again, then reopen your school link."
                        }
                        else -> {
                            institutionEnrollmentRetryable = true
                            institutionEnrollmentMessage = if (language == "hi")
                                "विद्यालय में नामांकन की पुष्टि नहीं हो सकी। नेटवर्क जाँचें और फिर कोशिश करें; विद्यालय का लिंक सुरक्षित है।"
                            else
                                "School enrollment could not be confirmed. Check your connection and retry; your school link is retained."
                        }
                    }
                }
            }
            if (role == "STUDENT" && stateOwnerKey != "anonymous" && launchTenantCode == null && !joinFailedThisRun && !institutionJoinFailure) {
                val rememberedSchoolIsCurrent = code != null &&
                    InstitutionBrandingRepository.hasActiveMembership(code)
                if (!rememberedSchoolIsCurrent) {
                    code = InstitutionBrandingRepository.soleActiveMembershipCode()
                }
                if (code != null) {
                    activeTenantCode = code
                    preferences.edit().putString("institutionCode", code).apply()
                } else {
                    activeTenantCode = ""
                    preferences.edit().remove("institutionCode").remove("institutionDisplayName").remove("institutionBrandingVersion").apply()
                }
            }
            // For existing accounts, show a neutral/current-school mark only after membership resolution.
            if (code != null && institutionBrandIdentity?.institutionCode != code) {
                institutionBrandIdentity = fallbackInstitutionIdentity(code)
            }
            if (code == null) {
                institutionBrandIdentity = null
                themeController.clearInstitutionTheme()
            } else {
                // A tenant cache is activated only after the existing resolver has validated the code.
                themeController.activateCachedInstitutionTheme(code)
                val identity = InstitutionBrandingRepository.fetch(code)
                themeController.applyInstitutionTheme(code, identity.themeTokensJson)
                preferences.edit()
                    .putString("institutionCode", identity.institutionCode)
                    .putString("institutionDisplayName", identity.displayName)
                    .putLong("institutionBrandingVersion", identity.brandingVersion)
                    .apply()
                institutionBrandIdentity = identity
            }
        } catch (_: Exception) {
            // Even offline, never display the platform wordmark in a school-branded context.
            institutionBrandIdentity = if (code != null) {
                val packagedLogo = if (BuildConfig.IS_TENANT_BRANDED && code == configuredTenantCode) {
                    runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.qe_launcher_icon) }.getOrNull()
                } else null
                val fallbackName = if (BuildConfig.IS_TENANT_BRANDED && code == configuredTenantCode) {
                    BuildConfig.INSTITUTION_DISPLAY_NAME
                } else "Your school"
                InstitutionBrandIdentity(code, fallbackName, "", packagedLogo, null, 0L, "{}")
            } else null
            themeController.clearInstitutionTheme()
        } finally {
            institutionBrandResolutionPending = false
        }
    }
    val resourceStore = remember(resourceOwner) { ProtectedResourceStore(context, resourceOwner) }
    val offlineVideoStore = remember(resourceOwner) { OfflineLearningVideoStore(context, resourceOwner) }
    val offlineAssessmentStore = remember(resourceOwner) { OfflineAssessmentStore(context, resourceOwner) }

    var route by rememberSaveable { mutableStateOf(AppRoute.WELCOME) }
    var loginMode by rememberSaveable { mutableStateOf("STUDENT") }
    var lessonReturnRoute by rememberSaveable { mutableStateOf(AppRoute.STUDENT_HOME) }
    var resultsReturnRoute by rememberSaveable { mutableStateOf(AppRoute.STUDENT_HOME) }
    var learningLanguage by rememberSaveable {
        mutableStateOf(preferences.getString("contentLanguage", "hi")?.takeIf { it == "hi" || it == "en" } ?: "hi")
    }
    var accountMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var headerPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var certificateLanguage by rememberSaveable {
        mutableStateOf(preferences.getString("certificateLanguage", "hi")?.takeIf { it in setOf("hi", "en") } ?: "hi")
    }
    var currentSubject by rememberSaveable { mutableStateOf("") }
    var resourceSubjectFilter by rememberSaveable { mutableStateOf("ALL") }
    var currentCourseId by rememberSaveable { mutableStateOf(preferences.getLong("activeCourseId", 0L)) }
    var lastStudentNavGroup by rememberSaveable { mutableStateOf("today") }
    var parentSection by rememberSaveable { mutableStateOf("family") }
    var studentProfile by remember { mutableStateOf(JSONObject()) }
    var studentPrograms by remember { mutableStateOf(emptyList<JSONObject>()) }
    // The list begins empty in memory; that alone is not proof of no enrolments.
    var studentProgramsLoaded by remember { mutableStateOf(false) }
    var studentProgramsLoadFailed by remember { mutableStateOf(false) }
    var courseProgress by remember { mutableStateOf<Map<Long, JSONObject>>(emptyMap()) }
    var marketplaceOffers by remember { mutableStateOf(emptyList<JSONObject>()) }
    var marketplaceLoading by remember { mutableStateOf(false) }
    var marketplaceLoadFailed by remember { mutableStateOf(false) }
    var marketplaceBusyCourseId by rememberSaveable { mutableStateOf(0L) }
    var courseInvoiceRows by remember { mutableStateOf(emptyList<JSONObject>()) }
    var courseInvoiceLoading by remember { mutableStateOf(false) }
    var courseInvoiceLoadFailed by remember { mutableStateOf(false) }
    var courseInvoiceWorkspace by rememberSaveable { mutableStateOf("STUDENT") }
    var courseInvoiceReturnRoute by rememberSaveable { mutableStateOf(AppRoute.MARKETPLACE) }
    var courseInvoiceBusyDocumentId by rememberSaveable { mutableStateOf(0L) }
    var pendingCourseInvoicePdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingCourseInvoiceFileName by rememberSaveable { mutableStateOf("course-invoice.pdf") }
    var studentBillingAddresses by remember { mutableStateOf(emptyList<JSONObject>()) }
    var studentBillingAddressesLoading by remember { mutableStateOf(false) }
    var studentBillingAddressesError by remember { mutableStateOf("") }
    var studentBillingAddressesStatus by remember { mutableStateOf("") }
    var pendingStudentPaymentVerification by remember { mutableStateOf<JSONObject?>(null) }
    var pendingParentPaymentVerification by remember { mutableStateOf<JSONObject?>(null) }
    var studentTextbookDocuments by remember { mutableStateOf(emptyList<JSONObject>()) }
    var studentTextbookDocumentsLoadFailed by remember { mutableStateOf(false) }
    var accountLifecycle by remember { mutableStateOf(JSONObject()) }
    var recommendation by remember { mutableStateOf(JSONObject()) }
    var parentAccount by remember { mutableStateOf(JSONObject()) }
    var parentChildren by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentMarketplaceOffers by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentCourseRequests by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentCourseEntitlements by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentMarketplaceLoading by remember { mutableStateOf(false) }
    var parentMarketplaceLoadFailed by remember { mutableStateOf(false) }
    var parentMarketplaceBusyCourseId by rememberSaveable { mutableStateOf(0L) }
    var parentBillingAddresses by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentBillingAddressesLoading by remember { mutableStateOf(false) }
    var parentBillingAddressesError by remember { mutableStateOf("") }
    var parentBillingAddressesStatus by remember { mutableStateOf("") }
    var archivedChildren by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentReport by remember { mutableStateOf(JSONObject()) }
    var parentCertificates by remember { mutableStateOf(emptyList<JSONObject>()) }
    var parentProfile by remember { mutableStateOf(JSONObject()) }
    var accountIdentityProfile by remember { mutableStateOf(JSONObject()) }
    var accountDeletionRequest by remember { mutableStateOf(JSONObject()) }
    var accountDeletionVerificationId by remember { mutableStateOf("") }
    var accountDeletionOtpDevCode by remember { mutableStateOf("") }
    var selectedChild by remember { mutableStateOf(JSONObject()) }
    var selectedChildCourses by remember { mutableStateOf(emptyList<JSONObject>()) }

    var lessons by remember { mutableStateOf(emptyList<JSONObject>()) }
    var structuredLessons by remember { mutableStateOf(emptyList<JSONObject>()) }
    var structuredLessonMode by rememberSaveable { mutableStateOf(false) }
    var structuredSubjectFilter by rememberSaveable { mutableStateOf("") }
    var structuredLessonArtifactId by rememberSaveable { mutableStateOf("") }
    var structuredLessonSavedResponses by remember { mutableStateOf(JSONObject()) }
    var structuredLessonPendingQuestionIds by remember { mutableStateOf(emptySet<String>()) }
    var structuredLessonPendingActivityIds by remember { mutableStateOf(emptySet<String>()) }
    var lesson by remember { mutableStateOf(JSONObject()) }
    var practice by remember { mutableStateOf(JSONObject()) }
    var diagnostic by remember { mutableStateOf(JSONObject()) }
    var assessments by remember { mutableStateOf(emptyList<JSONObject>()) }
    var assessmentAttempt by remember { mutableStateOf(JSONObject()) }
    var offlineAssessments by remember { mutableStateOf(emptyList<JSONObject>()) }
    var assessmentsPageSize by rememberSaveable { mutableStateOf(10) }
    var assessmentsPageOffset by rememberSaveable { mutableStateOf(0) }
    var assessmentSubjectFilter by rememberSaveable { mutableStateOf("ALL") }
    var assessmentsTotal by remember { mutableStateOf(0) }
    var assessmentResults by remember { mutableStateOf(emptyList<JSONObject>()) }
    var resultsPageSize by rememberSaveable { mutableStateOf(10) }
    var resultsPageOffset by rememberSaveable { mutableStateOf(0) }
    var resultsTotal by remember { mutableStateOf(0) }
    var assessmentCertificateEligibility by remember { mutableStateOf<Map<Long, JSONObject>>(emptyMap()) }
    var pendingCertificateBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingCertificateFilename by remember { mutableStateOf("certificate.pdf") }
    var certificatePreviewOpen by rememberSaveable { mutableStateOf(false) }
    var certificatePreviewFile by remember { mutableStateOf<java.io.File?>(null) }
    var certificatePreviewBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var certificatePreviewPage by rememberSaveable { mutableStateOf(0) }
    var certificatePreviewPageCount by rememberSaveable { mutableStateOf(0) }
    var certificatePreviewLoading by remember { mutableStateOf(false) }
    var progressData by remember { mutableStateOf(JSONObject()) }
    var documents by remember { mutableStateOf(emptyList<JSONObject>()) }
    var selectedDocument by remember { mutableStateOf(JSONObject()) }
    var documentPage by remember { mutableStateOf(1) }
    var documentImage by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var documentFullscreen by rememberSaveable { mutableStateOf(false) }
    var documentThumbnailImages by remember { mutableStateOf(emptyMap<Int, androidx.compose.ui.graphics.ImageBitmap>()) }
    var documentThumbnailRequests by remember { mutableStateOf(emptySet<String>()) }
    var tutorSession by remember { mutableStateOf(JSONObject()) }
    var tutorMessages by remember { mutableStateOf(emptyList<JSONObject>()) }
    var tutorQuestionId by remember { mutableStateOf(0L) }
    var tutorAvailable by remember { mutableStateOf(false) }
    var tutorSendInFlight by remember { mutableStateOf(false) }
    var tutorConnecting by remember { mutableStateOf(false) }
    var tutorOpen by rememberSaveable { mutableStateOf(false) }
    var tutorScopeLessonId by rememberSaveable { mutableStateOf(0L) }
    var tutorScopeArtifactId by rememberSaveable { mutableStateOf("") }
    var tutorMinimized by rememberSaveable { mutableStateOf(false) }
    var tutorHasOlderMessages by remember { mutableStateOf(false) }
    var tutorOlderBeforeId by remember { mutableStateOf<Long?>(null) }
    var tutorLoadingOlderMessages by remember { mutableStateOf(false) }
    var liveClasses by remember { mutableStateOf(emptyList<JSONObject>()) }
    var recordedClasses by remember { mutableStateOf(emptyList<JSONObject>()) }
    var dashboardClasses by remember { mutableStateOf(emptyList<JSONObject>()) }
    var dashboardClassesLoaded by rememberSaveable { mutableStateOf(false) }
    var dashboardClassesCourseId by remember { mutableStateOf(0L) }
    var dashboardClassesFailed by remember { mutableStateOf(false) }
    var offlineRecordingIds by remember { mutableStateOf(offlineVideoStore.downloadedRecordingIds()) }
    val videoDownloadStates = remember { mutableStateMapOf<Long, String>() }
    var selectedRecording by remember { mutableStateOf(JSONObject()) }
    var liveBroadcastVideoId by rememberSaveable { mutableStateOf("") }
    var liveBroadcastTitle by rememberSaveable { mutableStateOf("") }
    var liveBroadcastSessionId by rememberSaveable { mutableStateOf(0L) }

    // Each route owns its own snapshot counter. Updating a background route's counter
    // won't invalidate the currently visible route, unlike one shared SnapshotStateMap.
    val pendingTaskCounts = remember {
        mutableMapOf<AppRoute, androidx.compose.runtime.MutableState<Int>>()
    }
    fun pendingTasksFor(targetRoute: AppRoute): androidx.compose.runtime.MutableState<Int> =
        pendingTaskCounts.getOrPut(targetRoute) { mutableStateOf(0) }
    val busy = pendingTasksFor(route).value > 0

    LaunchedEffect(route, lesson.longAny("id", "lesson_id"), tutorScopeLessonId,
        structuredLessonMode, structuredLessonArtifactId, tutorScopeArtifactId) {
        val activeLessonId = lesson.longAny("id", "lesson_id")
        val hasActiveTutorContext = activeLessonId > 0L ||
            (structuredLessonMode && structuredLessonArtifactId.isNotBlank())
        if (route == AppRoute.TUTOR) {
            // Recover old saved navigation state into the current lesson/artifact overlay.
            route = if (hasActiveTutorContext) AppRoute.LESSON else AppRoute.SUBJECT_LESSONS
            tutorOpen = hasActiveTutorContext
            tutorMinimized = false
            tutorScopeLessonId = activeLessonId.takeIf { it > 0L } ?: 0L
            tutorScopeArtifactId = if (structuredLessonMode) structuredLessonArtifactId else ""
        } else if (route != AppRoute.LESSON ||
            (structuredLessonMode && tutorScopeArtifactId != structuredLessonArtifactId) ||
            (!structuredLessonMode && tutorScopeArtifactId.isNotBlank()) ||
            (tutorScopeLessonId > 0L && activeLessonId > 0L && tutorScopeLessonId != activeLessonId)) {
            // A conversation is bound to one canonical lesson or one structured artifact.
            // Clear both visible state and cached history before another context opens.
            tutorOpen = false
            tutorMinimized = false
            tutorScopeLessonId = 0L
            tutorScopeArtifactId = ""
            tutorSession = JSONObject()
            tutorMessages = emptyList()
            tutorQuestionId = 0L
            tutorAvailable = false
            tutorConnecting = false
            tutorSendInFlight = false
            tutorHasOlderMessages = false
            tutorOlderBeforeId = null
            tutorLoadingOlderMessages = false
        }
    }
    var error by remember { mutableStateOf("") }
    var errorStatusCode by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }

    // API information is shown near the top and dismissed automatically after eight seconds.
    LaunchedEffect(error) {
        if (error.isNotBlank()) {
            val shown = error
            delay(8_000)
            if (error == shown) { error = ""; errorStatusCode = 0 }
        }
    }
    LaunchedEffect(status) {
        if (status.isNotBlank()) {
            val shown = status
            delay(8_000)
            if (status == shown) status = ""
        }
    }
    val answers = remember { mutableStateMapOf<String, String>() }
    val feedbacks = remember { mutableStateMapOf<String, String>() }
    val lessonAnswerLocks = remember { mutableStateMapOf<String, Boolean>() }
    val resourceDownloadStates = remember { mutableStateMapOf<Long, ResourceDownloadUiState>() }
    // Keep the app interface locale separate from the learner's actual content language.
    val learningContentLanguage = learningLanguage

    fun persistPendingCertificate(uri: android.net.Uri?) {
        val bytes = pendingCertificateBytes
        if (uri == null || bytes == null) {
            pendingCertificateBytes = null
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IOException("Certificate could not be saved to the selected location.")
                }
                status = "Certificate saved successfully."
            } catch (exception: Exception) {
                error = exception.message ?: "Certificate could not be saved."
            } finally {
                pendingCertificateBytes = null
            }
        }
    }

    fun persistPendingCourseInvoicePdf(uri: android.net.Uri?) {
        val bytes = pendingCourseInvoicePdfBytes
        if (uri == null || bytes == null) {
            pendingCourseInvoicePdfBytes = null
            return
        }
        val fileName = pendingCourseInvoiceFileName
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IOException("Invoice PDF could not be saved to the selected location.")
                }
                status = if (language == "hi") "इनवॉइस PDF सेव हो गया।" else "Invoice PDF saved successfully."
            } catch (exception: Exception) {
                error = exception.message ?: if (language == "hi") "इनवॉइस PDF सेव नहीं हो सका।" else "Invoice PDF could not be saved."
            } finally {
                pendingCourseInvoicePdfBytes = null
                pendingCourseInvoiceFileName = fileName
            }
        }
    }

    val courseInvoicePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> persistPendingCourseInvoicePdf(uri) }

    val resultCertificatePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> persistPendingCertificate(uri) }
    val resultCertificatePngLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri -> persistPendingCertificate(uri) }

    LaunchedEffect(resourceOwner, auth.toString()) {
        if (resourceOwner.isNotBlank() && resourceOwner != "guest") {
            val queued = withContext(Dispatchers.IO) { offlineAssessmentStore.pendingRecords().isNotEmpty() }
            if (queued) OfflineAssessmentSyncWorker.enqueue(context.applicationContext, resourceOwner)
        }
    }

    // SnapshotFlow observes answer changes without rebuilding the effect for every keystroke.
    // collectLatest cancels the pending debounce when another answer arrives.
    LaunchedEffect(route, assessmentAttempt.toString()) {
        if (route == AppRoute.ASSESSMENT_ATTEMPT &&
            assessmentAttempt.optBoolean("offlineMode") &&
            !assessmentAttempt.optBoolean("offlinePendingSync") &&
            assessmentAttempt.textAny("status") == "IN_PROGRESS") {
            snapshotFlow { answers.toMap() }
                .distinctUntilChanged()
                .collectLatest { draft ->
                    delay(300)
                    withContext(Dispatchers.IO) {
                        offlineAssessmentStore.saveAttempt(assessmentAttempt, draft, "DRAFT")
                    }
                }
        }
    }

    // Observe WorkManager events instead of polling every 1.2 seconds. Each update writes only
    // the changed document; the library screen owns reads from this state map.
    LaunchedEffect(route, resourceOwner, documents, language) {
        if (route == AppRoute.RESOURCES) {
            val documentIds = documents.map { it.optLongAny("document_id", "id") }
                .filter { it > 0L }.distinct()
            coroutineScope {
                documentIds.forEach { documentId ->
                    launch {
                        val uniqueName = "qe-resource-" + resourceOwner.take(16) + "-" + documentId
                        WorkManager.getInstance(context.applicationContext)
                            .getWorkInfosForUniqueWorkFlow(uniqueName)
                            .collectLatest { workInfos ->
                                val work = workInfos.lastOrNull()
                                if (work == null) {
                                    resourceDownloadStates.remove(documentId)
                                } else {
                                    val next = resourceDownloadUiState(work, language)
                                    if (resourceDownloadStates[documentId] != next) {
                                        resourceDownloadStates[documentId] = next
                                    }
                                }
                            }
                    }
                }
                awaitCancellation()
            }
        } else {
            // Don't retain document-specific progress after leaving the library or switching accounts.
            if (resourceDownloadStates.isNotEmpty()) resourceDownloadStates.clear()
        }
    }

    LaunchedEffect(route, resourceOwner, recordedClasses, language) {
        if (route == AppRoute.CLASSES) {
            val ids = recordedClasses.filter { it.optBoolean("download_allowed") }
                .map { it.longAny("recorded_class_id", "recordingId", "id") }
                .filter { it > 0L }.distinct()
            coroutineScope {
                ids.forEach { recordingId ->
                    launch {
                        val name = OfflineLearningVideoDownloadWorker.uniqueWorkName(resourceOwner, recordingId)
                        WorkManager.getInstance(context.applicationContext)
                            .getWorkInfosForUniqueWorkFlow(name)
                            .collectLatest { workInfos ->
                                val work = workInfos.lastOrNull()
                                if (work == null) {
                                    val manifest = offlineVideoStore.recording(recordingId)
                                    if (manifest?.optString("download_state") == "FAILED") {
                                        videoDownloadStates[recordingId] =
                                            if (language == "hi") "डाउनलोड विफल — फिर प्रयास करें" else "Download failed — tap to retry"
                                    } else {
                                        videoDownloadStates.remove(recordingId)
                                    }
                                } else {
                                    videoDownloadStates[recordingId] = offlineVideoDownloadLabel(work, language)
                                    if (work.state == androidx.work.WorkInfo.State.SUCCEEDED) {
                                        offlineRecordingIds = offlineVideoStore.downloadedRecordingIds()
                                    }
                                }
                            }
                    }
                }
                awaitCancellation()
            }
        } else {
            videoDownloadStates.clear()
        }
    }

    fun reportError(exception: Exception) {
        errorStatusCode = (exception as? ApiFailure)?.statusCode ?: 0
        error = when (exception) {
            is ApiFailure -> when (exception.statusCode) {
                401 -> if (language == "hi") "आपका सत्र समाप्त हो गया है। जारी रखने के लिए फिर से साइन इन करें।"
                    else "Your session has expired. Sign in again to continue."
                403 -> if (language == "hi") "इस खाते को इस काम की अनुमति नहीं है।"
                    else "This account does not have permission to access this item."
                else -> exception.message
            }
            is GoogleSignInConfigurationException -> if (language == "hi")
                "सर्वर पर Google साइन-इन कॉन्फ़िगर नहीं है। कृपया सहायता से संपर्क करें।"
                else "Google sign-in isn't configured on the server. Please contact support."
            is GoogleSignInReauthException -> if (language == "hi")
                "Google इस Android app में account को verify नहीं कर सका। दोबारा प्रयास करें। समस्या बनी रहे तो app का package name और signing certificate का SHA-1 Google Cloud Android OAuth client से मिलाएँ।"
                else "Google could not re-authenticate this Android app. Retry once. If it persists, verify this build's package name and signing-certificate SHA-1 in the Google Cloud Android OAuth client."
            is GoogleSignInUnavailableException -> if (language == "hi")
                "इस डिवाइस पर Google खाता उपलब्ध नहीं है। Settings में Google खाता जोड़ें, Google Play services अपडेट करें और Google Account में Sign in with Google चालू करें।"
                else "No Google account is available. Add a Google account in device Settings, update Google Play services, and enable Sign in with Google in Google Account settings."
            is IOException -> if (language == "hi") "सर्वर से संपर्क नहीं हो पाया। नेटवर्क और कनेक्शन जाँचें।"
                else "Couldn't reach the learning service. Check your network connection."
            else -> exception.message?.takeIf { it.isNotBlank() }
                ?: if (language == "hi") "कुछ गलत हो गया। दोबारा प्रयास करें।"
                else "Something went wrong. Please try again."
        }
    }

    fun runTask(action: suspend () -> Unit) {
        val ownerRoute = route
        val routeTaskCount = pendingTasksFor(ownerRoute)
        routeTaskCount.value += 1
        scope.launch {
            error = ""
            errorStatusCode = 0
            status = ""
            try {
                action()
            } catch (exception: Exception) {
                reportError(exception)
            } finally {
                routeTaskCount.value = (routeTaskCount.value - 1).coerceAtLeast(0)
            }
        }
    }

    fun billingAddressEndpoint(workspace: String) =
        if (workspace == "PARENT") "/api/v1/marketplace/family/billing-addresses"
        else "/api/v1/marketplace/billing-addresses"

    suspend fun fetchBillingAddresses(workspace: String): List<JSONObject> {
        ApiClient.setWorkspace(workspace)
        return ApiClient.getArray(billingAddressEndpoint(workspace)).objectItems()
    }

    fun setBillingAddresses(workspace: String, addresses: List<JSONObject>) {
        if (workspace == "PARENT") {
            parentBillingAddresses = addresses
            parentBillingAddressesError = ""
        } else {
            studentBillingAddresses = addresses
            studentBillingAddressesError = ""
        }
    }

    fun setBillingAddressError(workspace: String, message: String) {
        if (workspace == "PARENT") parentBillingAddressesError = message
        else studentBillingAddressesError = message
    }

    fun setBillingAddressStatus(workspace: String, message: String) {
        if (workspace == "PARENT") parentBillingAddressesStatus = message
        else studentBillingAddressesStatus = message
    }

    fun setBillingAddressLoading(workspace: String, value: Boolean) {
        if (workspace == "PARENT") parentBillingAddressesLoading = value
        else studentBillingAddressesLoading = value
    }

    fun refreshBillingAddresses(workspace: String) {
        setBillingAddressLoading(workspace, true)
        runTask {
            try {
                setBillingAddresses(workspace, fetchBillingAddresses(workspace))
            } catch (exception: Exception) {
                setBillingAddressError(workspace, exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing addresses load नहीं हो सके।" else "Billing addresses could not be loaded.")
            } finally {
                setBillingAddressLoading(workspace, false)
            }
        }
    }

    fun saveBillingAddress(workspace: String, addressId: Long?, body: JSONObject, onComplete: (Boolean) -> Unit) {
        setBillingAddressError(workspace, "")
        setBillingAddressStatus(workspace, "")
        runTask {
            try {
                ApiClient.setWorkspace(workspace)
                val endpoint = billingAddressEndpoint(workspace)
                val response = if (addressId == null) {
                    ApiClient.postArray(endpoint, body)
                } else {
                    ApiClient.putArray(endpoint + "/" + addressId, body)
                }
                setBillingAddresses(workspace, response.objectItems())
                setBillingAddressStatus(workspace, if (language == "hi") "Billing address save हो गया।" else "Billing address saved.")
                onComplete(true)
            } catch (exception: Exception) {
                setBillingAddressError(workspace, exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing address save नहीं हो सका।" else "Billing address could not be saved.")
                onComplete(false)
            }
        }
    }

    fun makeDefaultBillingAddress(workspace: String, addressId: Long) {
        if (addressId <= 0L || busy) return
        setBillingAddressError(workspace, "")
        setBillingAddressStatus(workspace, "")
        runTask {
            try {
                ApiClient.setWorkspace(workspace)
                val response = ApiClient.putArray(billingAddressEndpoint(workspace) + "/" + addressId + "/default", JSONObject())
                setBillingAddresses(workspace, response.objectItems())
                setBillingAddressStatus(workspace, if (language == "hi") "Default billing address update हो गया।" else "Default billing address updated.")
            } catch (exception: Exception) {
                setBillingAddressError(workspace, exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Default address update नहीं हो सका।" else "Default address could not be updated.")
            }
        }
    }

    fun deleteBillingAddress(workspace: String, addressId: Long) {
        if (addressId <= 0L || busy) return
        setBillingAddressError(workspace, "")
        setBillingAddressStatus(workspace, "")
        runTask {
            try {
                ApiClient.setWorkspace(workspace)
                val response = ApiClient.deleteArray(billingAddressEndpoint(workspace) + "/" + addressId)
                setBillingAddresses(workspace, response.objectItems())
                setBillingAddressStatus(workspace, if (language == "hi") "Billing address हटा दिया गया।" else "Billing address deleted.")
            } catch (exception: Exception) {
                setBillingAddressError(workspace, exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing address delete नहीं हो सका।" else "Billing address could not be deleted.")
            }
        }
    }

    fun saveStudentBillingAddress(addressId: Long?, body: JSONObject, onComplete: (Boolean) -> Unit) =
        saveBillingAddress("STUDENT", addressId, body, onComplete)
    fun saveParentBillingAddress(addressId: Long?, body: JSONObject, onComplete: (Boolean) -> Unit) =
        saveBillingAddress("PARENT", addressId, body, onComplete)
    fun makeDefaultStudentBillingAddress(addressId: Long) = makeDefaultBillingAddress("STUDENT", addressId)
    fun makeDefaultParentBillingAddress(addressId: Long) = makeDefaultBillingAddress("PARENT", addressId)
    fun deleteStudentBillingAddress(addressId: Long) = deleteBillingAddress("STUDENT", addressId)
    fun deleteParentBillingAddress(addressId: Long) = deleteBillingAddress("PARENT", addressId)

    suspend fun refreshStudentPrograms() {
        val response = runCatching {
            ApiClient.getArray("/api/v1/students/me/programs").objectItems()
        }
        studentProgramsLoadFailed = response.isFailure
        // A network/server error is not an empty catalogue. Keep the persisted focused course
        // and last known course cards so a temporary outage cannot erase the learner's context.
        if (response.isFailure) return

        var programs = response.getOrThrow()
        fun isActive(course: JSONObject): Boolean =
            course.optBoolean("is_enrolled") || course.optBoolean("enrolled")
        fun isAvailable(course: JSONObject): Boolean = isActive(course) || course.optBoolean("paused")
        var ownedPrograms = programs.filter {
            isAvailable(it) && it.longAny("id", "course_id") > 0L
        }

        if (currentCourseId <= 0L || ownedPrograms.none {
                it.longAny("id", "course_id") == currentCourseId
            }) {
            currentCourseId = ownedPrograms.firstOrNull { isActive(it) }?.longAny("id", "course_id")
                ?: ownedPrograms.firstOrNull()?.longAny("id", "course_id") ?: 0L
        }

        // Pre-migration paused rows are legacy state, not a primary-course feature. Re-activate
        // only the focused row, using the same audited course-enrolment endpoint as the web picker.
        val focused = ownedPrograms.firstOrNull { it.longAny("id", "course_id") == currentCourseId }
        if (focused != null && !isActive(focused) && focused.optBoolean("paused")) {
            val normalized = runCatching {
                ApiClient.postObject("/api/v1/students/me/programs/id/" + currentCourseId + "/enroll", JSONObject())
                ApiClient.getArray("/api/v1/students/me/programs").objectItems()
            }
            if (normalized.isFailure) {
                studentPrograms = programs
                studentProgramsLoadFailed = true
                return
            }
            programs = normalized.getOrThrow()
            ownedPrograms = programs.filter { isAvailable(it) && it.longAny("id", "course_id") > 0L }
            studentProgramsLoadFailed = false
        }

        studentPrograms = programs
        studentProgramsLoaded = true
        if (currentCourseId > 0L && ownedPrograms.any { it.longAny("id", "course_id") == currentCourseId }) {
            preferences.edit().putLong("activeCourseId", currentCourseId).apply()
        } else {
            currentCourseId = 0L
            preferences.edit().remove("activeCourseId").apply()
        }

        val progress = linkedMapOf<Long, JSONObject>()
        // The course-metrics API intentionally rejects paused rows; report only active courses.
        ownedPrograms.filter { isActive(it) }.forEach { program ->
            val id = program.longAny("id", "course_id")
            runCatching { ApiClient.getObject("/api/v1/students/me?courseId=" + id) }
                .getOrNull()?.let { progress[id] = it }
        }
        courseProgress = progress
    }

    fun structuredPublicCourseId(courseId: Long): String {
        val publicId = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == courseId
        }?.optString("public_id", "")?.trim()?.uppercase().orEmpty()
        if (!Regex("^[A-Z]{3}[A-Z0-9]{5}$").matches(publicId)) {
            throw IOException("The selected course has no valid public course ID. Refresh your course list.")
        }
        return publicId
    }

    suspend fun refreshStudentTextbookDocuments() {
        if (currentCourseId <= 0L) {
            studentTextbookDocuments = emptyList()
            studentTextbookDocumentsLoadFailed = false
            return
        }
        val loaded = mutableListOf<JSONObject>()
        var requestFailed = false
        listOf("maths", "science").forEach { subjectCode ->
            val response = runCatching {
                ApiClient.getArray("/api/v1/learning/documents?subjectCode=" +
                    ApiClient.encodeQuery(subjectCode) + "&language=" + learningContentLanguage + "&courseId=" + currentCourseId).objectItems()
            }
            if (response.isFailure) requestFailed = true
            loaded.addAll(response.getOrDefault(emptyList()))
        }
        studentTextbookDocuments = loaded.distinctBy { it.optLongAny("document_id", "id") }
        studentTextbookDocumentsLoadFailed = requestFailed && studentTextbookDocuments.isEmpty()
    }

    suspend fun refreshDashboardClasses() {
        if (currentCourseId <= 0L) {
            dashboardClasses = emptyList()
            dashboardClassesFailed = false
            dashboardClassesLoaded = true
            dashboardClassesCourseId = currentCourseId
            return
        }
        val enrolledCourse = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == currentCourseId
        }
        val courseSubjects = enrolledCourse?.optJSONArray("subjects")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.textAny("subject_code", "code")?.takeIf { it.isNotBlank() }
            }
        }.orEmpty()
        val subjects = courseSubjects.ifEmpty { listOf("maths", "science") }.distinct()
        val gathered = mutableListOf<JSONObject>()
        var anyRequestFailed = false
        for (subjectCode in subjects) {
            val liveResponse = runCatching {
                ApiClient.getObject("/api/v1/learning/live-classes?subjectCode=" + ApiClient.encodeQuery(subjectCode) + "&courseId=" + currentCourseId + "&includeFuture=true")
                    .optJSONArray("items").objectItems()
            }
            if (liveResponse.isFailure) anyRequestFailed = true
            gathered.addAll(liveResponse.getOrDefault(emptyList()))
        }
        dashboardClasses = gathered.distinctBy {
            val recordedId = it.longAny("recorded_class_id", "recordingId")
            val sessionId = it.longAny("session_id", "sessionId")
            if (recordedId > 0L) "recording:$recordedId" else if (sessionId > 0L) "session:$sessionId"
            else it.textAny("title", "name") + "|" + it.textAny("start_at", "starts_at", "start_time")
        }
        dashboardClassesFailed = anyRequestFailed && dashboardClasses.isEmpty()
        dashboardClassesCourseId = currentCourseId
        dashboardClassesLoaded = true
    }

    fun paymentWorkspaceIdentity(): String =
        auth.textAny("user_id", "userId", "id", "account_id", "mobile_e164").trim()

    fun pendingPaymentPreferenceKey(workspace: String): String {
        val tenantKey = activeTenantCode.trim().uppercase().ifBlank { "ROOT" }
            .replace(Regex("[^A-Z0-9_-]"), "_")
        val identityKey = paymentWorkspaceIdentity().ifBlank { "UNKNOWN" }
            .replace(Regex("[^A-Za-z0-9_@.+-]"), "_")
        return "qe.pendingCoursePayment.v1.$tenantKey.${workspace.uppercase()}.$identityKey"
    }

    fun setPendingCoursePayment(workspace: String, draft: JSONObject?) {
        val normalizedWorkspace = workspace.uppercase()
        val key = pendingPaymentPreferenceKey(normalizedWorkspace)
        if (draft == null) {
            preferences.edit().remove(key).apply()
            if (normalizedWorkspace == "PARENT") pendingParentPaymentVerification = null
            else pendingStudentPaymentVerification = null
            return
        }
        val saved = JSONObject(draft.toString())
            .put("_qe_workspace", normalizedWorkspace)
            .put("_qe_tenant_code", activeTenantCode.trim().uppercase())
            .put("_qe_identity", paymentWorkspaceIdentity())
        preferences.edit().putString(key, saved.toString()).apply()
        if (normalizedWorkspace == "PARENT") pendingParentPaymentVerification = saved
        else pendingStudentPaymentVerification = saved
    }

    fun restorePendingCoursePayment() {
        pendingStudentPaymentVerification = null
        pendingParentPaymentVerification = null
        val role = auth.textAny("role").uppercase()
        val workspace = when {
            role.contains("PARENT") || role.contains("GUARDIAN") -> "PARENT"
            role.contains("STUDENT") || role.contains("LEARNER") -> "STUDENT"
            else -> return
        }
        val identity = paymentWorkspaceIdentity()
        if (identity.isBlank()) return
        val stored = preferences.getString(pendingPaymentPreferenceKey(workspace), null) ?: return
        val parsed = runCatching { JSONObject(stored) }.getOrNull() ?: return
        val valid = parsed.optString("_qe_workspace") == workspace &&
            parsed.optString("_qe_tenant_code") == activeTenantCode.trim().uppercase() &&
            parsed.optString("_qe_identity") == identity &&
            parsed.optLong("courseId", 0L) > 0L &&
            parsed.optLong("localOrderId", 0L) > 0L &&
            parsed.optString("orderId").matches(Regex("order_[A-Za-z0-9]+"))
        if (valid) {
            if (workspace == "PARENT") pendingParentPaymentVerification = parsed
            else pendingStudentPaymentVerification = parsed
        }
    }

    fun studentHasCourseAccess(): Boolean = studentPrograms.any {
        it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused")
    }

    fun studentHasNoCourses(): Boolean = hasConfirmedNoEnrolledCourses(
        courseListLoaded = studentProgramsLoaded,
        courseListLoadFailed = studentProgramsLoadFailed,
        hasCourseAccess = studentHasCourseAccess()
    )

    suspend fun enterSignedInHome(user: JSONObject) {
        auth = user
        val role = user.textAny("role").uppercase()
        if (role.contains("PARENT") || role.contains("GUARDIAN")) {
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            route = AppRoute.PARENT_HOME
        } else if (role.contains("STUDENT") || role.contains("LEARNER")) {
            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
            // Keep content language independent from the app interface language.
            val savedLearningLanguage = studentProfile.textAny("language", "learningLanguage", "learning_language")
                .trim().lowercase().takeIf { it == "hi" || it == "en" }
            if (savedLearningLanguage != null) {
                learningLanguage = savedLearningLanguage
                preferences.edit().putString("contentLanguage", savedLearningLanguage).apply()
            }
            refreshStudentPrograms()
            if (studentProgramsLoadFailed) {
                // Do not clear the saved course or route the learner to Marketplace during an outage.
                recommendation = JSONObject()
                status = if (language == "hi")
                    "कोर्स की जानकारी अभी अपडेट नहीं हो सकी। आपका चुना हुआ कोर्स सुरक्षित है; फिर प्रयास करें।"
                else "Course data could not be refreshed. Your selected course is preserved; please retry."
                route = AppRoute.STUDENT_HOME
                return
            }
            val hasCourseAccess = studentHasCourseAccess()
            if (!studentProgramsLoadFailed && !hasCourseAccess) {
                // Empty enrolment is a dashboard state. Marketplace opens only after the
                // learner explicitly taps its dashboard action.
                currentCourseId = 0L
                courseProgress = emptyMap()
                studentTextbookDocuments = emptyList()
                recommendation = JSONObject()
                route = AppRoute.STUDENT_HOME
            } else {
                if (currentCourseId > 0L) {
                    studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + currentCourseId)
                }
                refreshStudentTextbookDocuments()
                recommendation = runCatching { ApiClient.getObject("/api/v1/recommendations/next?courseId=" + currentCourseId) }.getOrDefault(JSONObject())
                route = AppRoute.STUDENT_HOME
            }
        } else {
            runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
            runCatching { ApiClient.postObject("/api/v1/auth/logout") }
            runCatching { GoogleCredentialFlow.clearCredentialState(context.applicationContext) }
            ApiClient.clearSession()
            throw IOException("यह Android ऐप छात्र और अभिभावक खातों के लिए है।")
        }
    }

    suspend fun refreshUser() {
        val user = ApiClient.getObject("/api/v1/auth/me")
        enterSignedInHome(user)
    }

    LaunchedEffect(auth, activeTenantCode) {
        restorePendingCoursePayment()
    }

    LaunchedEffect(Unit) {
        runTask {
            try {
                refreshUser()
            } catch (exception: Exception) {
                route = AppRoute.WELCOME
                if (exception !is ApiFailure || (exception.statusCode != 401 && exception.statusCode != 403)) {
                    reportError(exception)
                }
            }
        }
    }

    fun signIn(mode: String, mobile: String, parentMobile: String, username: String, password: String) {
        runTask {
            ApiClient.setInstitutionCode(activeTenantCode)
            ApiClient.setWorkspace(if (mode == "PARENT") "PARENT" else "STUDENT")
            if (mode == "PARENT") {
                ApiClient.postObject("/api/v1/auth/parent-login", JSONObject()
                    .put("mobile", mobile.trim()).put("password", password))
            } else if (mode == "LEARNER" || mode == "LEARNER_USERNAME") {
                if (mode == "LEARNER_USERNAME") {
                    ApiClient.postObject("/api/v1/auth/account-login", JSONObject()
                        .put("username", username.trim()).put("password", password))
                } else {
                    ApiClient.postObject("/api/v1/auth/learner-login", JSONObject()
                        .put("mobile", mobile.trim()).put("password", password))
                }
            } else {
                ApiClient.postObject("/api/v1/auth/student-login", JSONObject()
                    .put("parentIdentifier", parentMobile.trim())
                    .put("username", username.trim()).put("password", password))
            }
            refreshUser()
            // Remove unauthenticated form state (including saved password/OTP drafts) once login succeeds.
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState("anonymous:${savedRoute.name}")
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        runTask {
            ApiClient.setInstitutionCode(activeTenantCode)
            val idToken = GoogleCredentialFlow.requestIdToken(context)
            val session = ApiClient.postObject("/api/v1/auth/google",
                JSONObject().put("credential", idToken))
            val workspace = session.optString("workspace").uppercase()
            val verifiedMethods = session.optJSONArray("verifiedMethods")
            val gmailMethodVerified = verifiedMethods != null &&
                (0 until verifiedMethods.length()).any { verifiedMethods.optString(it) == "GMAIL" }
            val parentSessionConfirmed = workspace == "PARENT" &&
                session.optString("role") == "PARENT" && session.optLong("userId") > 0L
            val learnerSessionConfirmed = workspace == "STUDENT" &&
                session.optString("role") == "STUDENT" && session.optLong("studentId") > 0L
            if (!session.optBoolean("authenticated") ||
                (!parentSessionConfirmed && !learnerSessionConfirmed) ||
                !session.optBoolean("gmailVerified") || !gmailMethodVerified) {
                // Revoke the device binding before best-effort logout and local session clearing.
                runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
                runCatching { ApiClient.postObject("/api/v1/auth/logout", JSONObject()) }
                runCatching { GoogleCredentialFlow.clearCredentialState(context.applicationContext) }
                ApiClient.clearSession()
                throw IOException("The verified Google account could not be confirmed.")
            }
            ApiClient.setWorkspace(workspace)
            refreshUser()
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState("anonymous:${savedRoute.name}")
            }
        }
    }

    fun openAccountIdentity() {
        error = ""
        status = ""
        accountDeletionVerificationId = ""
        accountDeletionOtpDevCode = ""
        route = AppRoute.ACCOUNT_IDENTITY
        runTask {
            val loadedProfile = ApiClient.getObject("/api/v1/account/me/profile")
            accountIdentityProfile = loadedProfile
            accountDeletionRequest = if (loadedProfile.optString("accountType") == "CHILD") {
                JSONObject().put("hasRequest", false)
            } else {
                try {
                    ApiClient.getObject("/api/v1/account/me/deletion-request")
                } catch (_: Exception) {
                    JSONObject().put("loadFailed", true)
                }
            }
        }
    }

    fun refreshAccountDeletionRequest() {
        runTask {
            accountDeletionRequest = ApiClient.getObject("/api/v1/account/me/deletion-request")
        }
    }

    fun requestAccountDeletionOtp() {
        runTask {
            val response = ApiClient.postObject("/api/v1/account/me/deletion-request/otp", JSONObject())
            accountDeletionOtpDevCode = response.optString("devCode")
            accountDeletionVerificationId = ""
            status = localizedUiTextForLanguage(
                "A verification code was requested for the mobile ending in ", language
            ) + response.optString("mobileLastFour")
        }
    }

    fun verifyAccountDeletionOtp(otp: String) {
        runTask {
            val response = ApiClient.postObject("/api/v1/account/me/deletion-request/verify-otp",
                JSONObject().put("otp", otp.trim()))
            accountDeletionVerificationId = response.optString("verificationId")
                .takeIf { it.isNotBlank() }
                ?: throw IOException("Identity verification could not be confirmed. Request a new code.")
            accountDeletionOtpDevCode = ""
            status = localizedUiTextForLanguage("Identity verification complete.", language)
        }
    }

    fun submitAccountDeletionRequest(
        confirmation: String, reasonCategory: String, reasonDetails: String, manualIdentityReview: Boolean
    ) {
        runTask {
            val payload = JSONObject()
                .put("confirmation", confirmation.trim())
                .put("reasonCategory", reasonCategory)
                .put("reasonDetails", reasonDetails.trim())
                .put("manualIdentityReview", manualIdentityReview)
                .put("source", "ANDROID")
            if (!manualIdentityReview && accountDeletionVerificationId.isNotBlank()) {
                payload.put("verificationId", accountDeletionVerificationId)
            }
            val response = ApiClient.postObject("/api/v1/account/me/deletion-request", payload)
            if (response.optBoolean("requiresChildResolution")) {
                accountDeletionRequest = response
                status = localizedUiTextForLanguage(
                    "Resolve linked child accounts first. The parent account cannot be deleted while a linked child remains unresolved.",
                    language
                )
            } else if (response.optBoolean("accepted")) {
                accountDeletionRequest = ApiClient.getObject("/api/v1/account/me/deletion-request")
                accountDeletionVerificationId = ""
                accountDeletionOtpDevCode = ""
                status = localizedUiTextForLanguage(
                    "Deletion request recorded. This does not mean deletion is complete.",
                    language
                )
            } else {
                throw IOException("The deletion request was not accepted. Refresh and try again.")
            }
        }
    }

    fun submitChildAccountDeletionRequest(
        childPublicUserId: String, confirmation: String, reasonCategory: String,
        reasonDetails: String, manualIdentityReview: Boolean
    ) {
        runTask {
            if (childPublicUserId.isBlank()) throw IOException("The linked child account could not be identified.")
            val payload = JSONObject()
                .put("confirmation", confirmation.trim())
                .put("reasonCategory", reasonCategory)
                .put("reasonDetails", reasonDetails.trim())
                .put("manualIdentityReview", manualIdentityReview)
                .put("source", "ANDROID")
            if (!manualIdentityReview && accountDeletionVerificationId.isNotBlank()) {
                payload.put("verificationId", accountDeletionVerificationId)
            }
            val response = ApiClient.postObject(
                "/api/v1/account/me/deletion-request/children/" + childPublicUserId, payload)
            when {
                response.optBoolean("requiresIndependentAccountConversion") -> status =
                    localizedUiTextForLanguage(
                        "This child must sign in to their own learner session and complete independent-account conversion.",
                        language)
                response.optBoolean("requiresAdultVerificationReview") -> status =
                    localizedUiTextForLanguage(
                        "A reviewer must confirm that this child is under 18 before a guardian-requested deletion can be submitted.",
                        language)
                response.optBoolean("accepted") -> {
                    accountDeletionRequest = ApiClient.getObject("/api/v1/account/me/deletion-request")
                    accountDeletionVerificationId = ""
                    accountDeletionOtpDevCode = ""
                    status = localizedUiTextForLanguage(
                        "The child deletion request was recorded. The parent account remains blocked until the child account is resolved.",
                        language)
                }
                else -> throw IOException("The child deletion request was not accepted. Refresh and try again.")
            }
        }
    }

    fun cancelAccountDeletionRequest() {
        runTask {
            val result = ApiClient.deleteObject("/api/v1/account/me/deletion-request")
            accountDeletionRequest = ApiClient.getObject("/api/v1/account/me/deletion-request")
            status = localizedUiTextForLanguage(
                if (result.optBoolean("cancelled")) "Deletion request cancelled." else "No open deletion request was found.",
                language
            )
        }
    }

    fun saveAccountIdentityProfile(displayName: String, preferredLocale: String) {
        runTask {
            ApiClient.putObject("/api/v1/account/me/profile", JSONObject()
                .put("displayName", displayName.trim())
                .put("preferredLocale", preferredLocale))
            val nextInterfaceLanguage = resolveInterfaceLanguage(preferredLocale)
                ?: throw IllegalArgumentException("Select a supported interface language.")
            language = nextInterfaceLanguage
            preferences.edit().putString("language", nextInterfaceLanguage).apply()
            accountIdentityProfile = ApiClient.getObject("/api/v1/account/me/profile")
            if (auth.textAny("role").contains("PARENT", true)) {
                parentAccount = runCatching { ApiClient.getObject("/api/v1/guardians/account") }.getOrDefault(parentAccount)
            } else {
                studentProfile = runCatching { ApiClient.getObject("/api/v1/students/me/profile") }.getOrDefault(studentProfile)
            }
            status = if (language == "hi") "खाते की प्रोफ़ाइल सुरक्षित हो गई।" else "Account profile saved."
        }
    }

    fun saveAccountUsername(username: String) {
        runTask {
            ApiClient.putObject("/api/v1/account/me/username", JSONObject().put("username", username.trim()))
            accountIdentityProfile = ApiClient.getObject("/api/v1/account/me/profile")
            status = if (language == "hi") "यूज़रनेम सुरक्षित हो गया। अगला बदलाव 15 दिन बाद कर सकते हैं।"
                else "Username saved. You can change it again after 15 days."
        }
    }

    fun saveAccountPassword(currentPassword: String, newPassword: String) {
        runTask {
            ApiClient.putObject("/api/v1/account/me/password", JSONObject()
                .put("currentPassword", currentPassword)
                .put("newPassword", newPassword))
            runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
            runCatching { GoogleCredentialFlow.clearCredentialState(context.applicationContext) }
            ApiClient.clearSession()
            auth = JSONObject()
            accountIdentityProfile = JSONObject()
            route = AppRoute.LOGIN
            accountMenuExpanded = false
            status = if (language == "hi") "पासवर्ड सुरक्षित हो गया। कृपया नए पासवर्ड से दोबारा साइन इन करें।"
                else "Password saved. Please sign in again with your new password."
        }
    }

    fun linkGoogleIdentity(context: Context) {
        runTask {
            val idToken = GoogleCredentialFlow.requestIdToken(context)
            ApiClient.postObject("/api/v1/auth/google/link", JSONObject().put("credential", idToken))
            accountIdentityProfile = ApiClient.getObject("/api/v1/account/me/profile")
            status = if (language == "hi") "Gmail सफलतापूर्वक लिंक हो गया।" else "Gmail linked successfully."
        }
    }

    fun requestParentOtp(purpose: String, mobile: String, onRequested: (String?) -> Unit) {
        runTask {
            ApiClient.setWorkspace("PARENT")
            val response = ApiClient.postObject("/api/v1/auth/request-otp",
                JSONObject().put("mobile", mobile.trim()).put("purpose", purpose))
            val devCode = response.optString("devCode").takeIf { it.isNotBlank() && it != "null" }
            status = if (devCode != null) "विकास वातावरण OTP: " + devCode
                else "OTP भेजने का अनुरोध स्वीकार हुआ। संदेश में आए OTP को भरें।"
            onRequested(devCode)
        }
    }

    fun verifyParentOtp(purpose: String, mobile: String, displayName: String, otp: String, password: String) {
        runTask {
            ApiClient.setWorkspace("PARENT")
            val body = JSONObject().put("mobile", mobile.trim()).put("otp", otp.trim())
                .put("purpose", purpose).put("password", password)
            if (purpose == "SIGNUP") body.put("displayName", displayName.trim())
            val signedIn = ApiClient.postObject("/api/v1/auth/verify-otp", body)
            if (purpose == "LOGIN") {
                val workspace = signedIn.optString("workspace").uppercase()
                if (workspace !in setOf("PARENT", "STUDENT")) throw IOException("The sign-in account could not be confirmed.")
                ApiClient.setWorkspace(workspace)
            } else {
                ApiClient.setWorkspace("PARENT")
            }
            status = when (purpose) {
                "SIGNUP" -> if (language == "hi") "अभिभावक खाता बन गया।" else "Parent account created."
                "PASSWORD_RESET" -> if (language == "hi") "पासवर्ड अपडेट हो गया।" else "Password updated."
                else -> if (language == "hi") "OTP से साइन इन सफल रहा।" else "Signed in with OTP."
            }
            refreshUser()
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState("anonymous:${savedRoute.name}")
            }
        }
    }

    fun requestAccountSignupOtp(mobile: String, onRequested: (String?) -> Unit) {
        runTask {
            ApiClient.setWorkspace("STUDENT")
            val response = ApiClient.postObject("/api/v1/auth/account-signup/request-otp",
                JSONObject().put("mobile", mobile.trim()))
            val devCode = response.optString("devCode").takeIf { it.isNotBlank() && it != "null" }
            status = if (devCode != null) "Development OTP: $devCode"
                else if (language == "hi") "मोबाइल OTP भेजने का अनुरोध स्वीकार हुआ।" else "Mobile OTP request accepted."
            onRequested(devCode)
        }
    }

    fun verifyAccountSignupOtp(mobile: String, displayName: String, otp: String) {
        runTask {
            ApiClient.setWorkspace("STUDENT")
            val session = ApiClient.postObject("/api/v1/auth/account-signup/verify-otp",
                JSONObject().put("mobile", mobile.trim()).put("displayName", displayName.trim()).put("otp", otp.trim()))
            if (session.optString("workspace") != "STUDENT" || session.optLong("studentId") <= 0L) {
                runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
                ApiClient.postObject("/api/v1/auth/logout", JSONObject())
                ApiClient.clearSession()
                throw IOException("The learner account could not be confirmed.")
            }
            refreshUser()
            status = if (language == "hi") "आपका खाता बन गया है।" else "Your account has been created."
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState("anonymous:${savedRoute.name}")
            }
        }
    }

    fun enrollCourse(courseId: Long) {
        runTask {
            if (courseId <= 0L) throw IOException("Choose a valid course.")
            ApiClient.postObject("/api/v1/students/me/programs/id/" + courseId + "/enroll", JSONObject())
            currentCourseId = courseId
            preferences.edit().putLong("activeCourseId", courseId).apply()
            refreshStudentPrograms()
            studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + courseId)
            refreshStudentTextbookDocuments()
            structuredSubjectFilter = ""
            currentSubject = ""
            structuredLessonMode = false
            route = AppRoute.STUDENT_HOME
            status = if (language == "hi") "Course जुड़ गया। पढ़ाई शुरू करने के लिए विषय चुनें।" else "Course added. Choose a subject to start learning."
        }
    }

    fun activateCourse(courseId: Long) {
        if (courseId <= 0L) return
        val course = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == courseId &&
                (it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused"))
        }
        if (course == null) {
            error = if (language == "hi") "यह course आपके खाते में उपलब्ध नहीं है।" else "This course is not available to your account."
            return
        }
        runTask {
            // Focus only selects which course the learner is viewing. It never changes
            // enrollment for other courses and opens this exact course's structured catalogue.
            if (!course.optBoolean("is_enrolled", course.optBoolean("enrolled"))) {
                ApiClient.postObject("/api/v1/students/me/programs/id/" + courseId + "/enroll", JSONObject())
            }
            currentCourseId = courseId
            preferences.edit().putLong("activeCourseId", courseId).apply()
            refreshStudentPrograms()
            studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + courseId)
            refreshStudentTextbookDocuments()
            structuredSubjectFilter = ""
            currentSubject = ""
            structuredLessonMode = false
            route = AppRoute.STUDENT_HOME
            status = if (language == "hi") "Course चुना गया। आगे बढ़ने के लिए विषय चुनें।" else "Course selected. Choose a subject to continue."
        }
    }

    fun openAllCourses() {
        error = ""
        status = ""
        route = AppRoute.ALL_COURSES
        runTask { refreshStudentPrograms() }
    }

    fun refreshMarketplace() {
        marketplaceLoading = true
        marketplaceLoadFailed = false
        studentBillingAddressesLoading = true
        runTask {
            ApiClient.setWorkspace("STUDENT")
            try {
                marketplaceOffers = ApiClient.getArray("/api/v1/marketplace/courses").objectItems()
                marketplaceLoadFailed = false
            } catch (_: Exception) {
                marketplaceOffers = emptyList()
                marketplaceLoadFailed = true
            } finally {
                marketplaceLoading = false
            }
            try {
                setBillingAddresses("STUDENT", fetchBillingAddresses("STUDENT"))
            } catch (exception: Exception) {
                setBillingAddressError("STUDENT", exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing addresses load नहीं हो सके।" else "Billing addresses could not be loaded.")
            } finally {
                studentBillingAddressesLoading = false
            }
        }
    }

    fun openMarketplace() {
        error = ""
        status = ""
        route = AppRoute.MARKETPLACE
        refreshMarketplace()
    }

    fun courseInvoiceListEndpoint(targetWorkspace: String): String =
        if (targetWorkspace == "PARENT") "/api/v1/marketplace/family/invoices"
        else "/api/v1/marketplace/invoices"

    fun courseInvoicePdfEndpoint(targetWorkspace: String, orderId: Long, documentId: Long): String {
        if (orderId <= 0L || documentId <= 0L) throw IOException("Invoice order or document could not be identified.")
        return if (targetWorkspace == "PARENT") {
            "/api/v1/marketplace/family/orders/$orderId/documents/$documentId.pdf"
        } else {
            "/api/v1/marketplace/orders/$orderId/documents/$documentId.pdf"
        }
    }

    fun refreshCourseInvoices(targetWorkspace: String? = null) {
        if (targetWorkspace != null) courseInvoiceWorkspace = targetWorkspace
        courseInvoiceLoading = true
        courseInvoiceLoadFailed = false
        runTask {
            ApiClient.setWorkspace(courseInvoiceWorkspace)
            try {
                courseInvoiceRows = ApiClient.getArray(courseInvoiceListEndpoint(courseInvoiceWorkspace)).objectItems()
            } catch (exception: Exception) {
                courseInvoiceRows = emptyList()
                courseInvoiceLoadFailed = true
                throw exception
            } finally {
                courseInvoiceLoading = false
            }
        }
    }

    fun openCourseInvoices(targetWorkspace: String) {
        error = ""
        status = ""
        courseInvoiceReturnRoute = route
        courseInvoiceWorkspace = targetWorkspace
        route = AppRoute.COURSE_INVOICES
        refreshCourseInvoices(targetWorkspace)
    }

    suspend fun fetchCourseInvoicePdf(orderId: Long, documentId: Long): ByteArray {
        ApiClient.setWorkspace(courseInvoiceWorkspace)
        val bytes = ApiClient.getBytes(courseInvoicePdfEndpoint(courseInvoiceWorkspace, orderId, documentId))
        if (bytes.isEmpty()) throw IOException("The server returned an empty invoice PDF.")
        return bytes
    }

    fun safeCourseInvoiceFileName(documentNumber: String, documentId: Long): String {
        val prefix = documentNumber.trim().replace(Regex("[^A-Za-z0-9_-]"), "-").trim('-')
            .takeIf { it.isNotBlank() } ?: "course-invoice-$documentId"
        return "$prefix.pdf"
    }

    suspend fun cachedCourseInvoiceFile(orderId: Long, documentId: Long, documentNumber: String): java.io.File {
        val bytes = fetchCourseInvoicePdf(orderId, documentId)
        val directory = java.io.File(context.cacheDir, "course-invoices")
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not prepare the invoice PDF.")
        val file = java.io.File(directory, safeCourseInvoiceFileName(documentNumber, documentId))
        withContext(Dispatchers.IO) { file.writeBytes(bytes) }
        return file
    }

    fun openCourseInvoicePdf(orderId: Long, documentId: Long, documentNumber: String) {
        if (courseInvoiceBusyDocumentId > 0L) return
        courseInvoiceBusyDocumentId = documentId
        runTask {
            try {
                val file = cachedCourseInvoiceFile(orderId, documentId, documentNumber)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, context.packageName + ".fileprovider", file
                )
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/pdf")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(
                    intent, if (language == "hi") "इनवॉइस PDF खोलें" else "Open invoice PDF"
                ))
            } finally {
                courseInvoiceBusyDocumentId = 0L
            }
        }
    }

    fun saveCourseInvoicePdf(orderId: Long, documentId: Long, documentNumber: String) {
        if (courseInvoiceBusyDocumentId > 0L) return
        courseInvoiceBusyDocumentId = documentId
        runTask {
            try {
                pendingCourseInvoicePdfBytes = fetchCourseInvoicePdf(orderId, documentId)
                pendingCourseInvoiceFileName = safeCourseInvoiceFileName(documentNumber, documentId)
                courseInvoicePdfLauncher.launch(pendingCourseInvoiceFileName)
            } finally {
                courseInvoiceBusyDocumentId = 0L
            }
        }
    }

    fun shareCourseInvoicePdf(orderId: Long, documentId: Long, documentNumber: String) {
        if (courseInvoiceBusyDocumentId > 0L) return
        courseInvoiceBusyDocumentId = documentId
        runTask {
            try {
                val file = cachedCourseInvoiceFile(orderId, documentId, documentNumber)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, context.packageName + ".fileprovider", file
                )
                val intent = Intent(Intent.ACTION_SEND)
                    .setType("application/pdf")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(
                    intent, if (language == "hi") "इनवॉइस शेयर करें" else "Share invoice"
                ))
            } finally {
                courseInvoiceBusyDocumentId = 0L
            }
        }
    }

    suspend fun loadParentMarketplaceData() {
        parentMarketplaceOffers = ApiClient.getArray("/api/v1/marketplace/family/courses").objectItems()
        parentCourseRequests = ApiClient.getArray("/api/v1/parent/course-requests").objectItems()
        parentCourseEntitlements = ApiClient.getArray("/api/v1/marketplace/family/entitlements").objectItems()
        parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
    }

    fun refreshParentMarketplace() {
        parentMarketplaceLoading = true
        parentMarketplaceLoadFailed = false
        parentBillingAddressesLoading = true
        runTask {
            ApiClient.setWorkspace("PARENT")
            try {
                loadParentMarketplaceData()
            } catch (exception: Exception) {
                parentMarketplaceLoadFailed = true
                throw exception
            } finally {
                parentMarketplaceLoading = false
            }
            try {
                setBillingAddresses("PARENT", fetchBillingAddresses("PARENT"))
            } catch (exception: Exception) {
                setBillingAddressError("PARENT", exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing addresses load नहीं हो सके।" else "Billing addresses could not be loaded.")
            } finally {
                parentBillingAddressesLoading = false
            }
        }
    }

    fun openParentCourses() {
        error = ""
        status = ""
        route = AppRoute.PARENT_COURSES
        refreshParentMarketplace()
    }

    fun requestParentCoursePurchase(courseId: Long) {
        if (courseId <= 0L || parentMarketplaceBusyCourseId > 0L) return
        parentMarketplaceBusyCourseId = courseId
        runTask {
            try {
                ApiClient.postObject("/api/v1/marketplace/courses/" + courseId + "/purchase-request", JSONObject())
                status = if (language == "hi") "कोर्स खरीदने का अनुरोध अभिभावक को भेज दिया गया।"
                    else "Course purchase request sent to your parent."
            } finally {
                parentMarketplaceBusyCourseId = 0L
            }
        }
    }

    fun coursePaymentStatusMessage(response: JSONObject): String {
        if (response.optBoolean("financeReconciliationRequired")) {
            return if (language == "hi")
                "भुगतान की पुष्टि हो गई और कोर्स की पहुँच मिल गई है। इनवॉइस और revenue-share का अंतिम मिलान अभी जारी है; दोबारा भुगतान न करें।"
            else "Payment confirmed and course access granted. Invoice and revenue-share finalization is still being reconciled; do not pay again."
        }
        return response.optString("message").takeIf { it.isNotBlank() }
            ?: if (language == "hi") "भुगतान सत्यापित है। कोर्स की पहुँच अपडेट हो गई।"
            else "Payment verified. Course access has been updated."
    }

    fun retryPendingCoursePayment(workspace: String) {
        val normalizedWorkspace = workspace.uppercase()
        val draft = if (normalizedWorkspace == "PARENT") pendingParentPaymentVerification
            else pendingStudentPaymentVerification
        if (draft == null) return
        val courseId = draft.optLong("courseId", 0L)
        if (courseId <= 0L || busy) return
        error = ""
        if (normalizedWorkspace == "PARENT") parentMarketplaceBusyCourseId = courseId
        else marketplaceBusyCourseId = courseId
        runTask {
            try {
                val localOrderId = draft.optLong("localOrderId", 0L)
                if (localOrderId <= 0L) throw IOException("The saved course order is incomplete. Contact support before paying again.")
                val path = if (normalizedWorkspace == "PARENT")
                    "/api/v1/marketplace/family/orders/" + localOrderId + "/reconcile"
                else "/api/v1/marketplace/orders/" + localOrderId + "/reconcile"
                val result = ApiClient.postObject(path, JSONObject())
                val resultStatus = result.optString("status").uppercase()
                when {
                    resultStatus == "VERIFIED" || result.optBoolean("entitled") -> {
                        if (normalizedWorkspace == "PARENT") {
                            loadParentMarketplaceData()
                            setPendingCoursePayment("PARENT", null)
                            route = AppRoute.PARENT_COURSES
                        } else {
                            currentCourseId = courseId
                            refreshStudentPrograms()
                            studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + courseId)
                            marketplaceOffers = ApiClient.getArray("/api/v1/marketplace/courses").objectItems()
                            setPendingCoursePayment("STUDENT", null)
                            route = AppRoute.STUDENT_HOME
                        }
                        status = coursePaymentStatusMessage(result)
                    }
                    result.optBoolean("canRetryCheckout") -> {
                        setPendingCoursePayment(normalizedWorkspace, null)
                        if (normalizedWorkspace == "PARENT") loadParentMarketplaceData()
                        else marketplaceOffers = ApiClient.getArray("/api/v1/marketplace/courses").objectItems()
                        status = result.optString("message").takeIf { it.isNotBlank() }
                            ?: if (language == "hi") "पिछला भुगतान पूरा नहीं हुआ। अब नया checkout शुरू कर सकते हैं।"
                            else "The previous payment did not complete. You can now start a new checkout."
                    }
                    else -> {
                        status = result.optString("message").takeIf { it.isNotBlank() }
                            ?: if (language == "hi") "भुगतान की पुष्टि अभी बाकी है। दोबारा जाँचें; फिर से भुगतान न करें।"
                            else "Payment verification is still pending. Retry verification; do not pay again."
                    }
                }
            } finally {
                if (normalizedWorkspace == "PARENT") parentMarketplaceBusyCourseId = 0L
                else marketplaceBusyCourseId = 0L
            }
        }
    }

    fun addFreeFamilyCourse(courseId: Long, recipientType: String, studentId: Long = 0L) {
        if (courseId <= 0L || busy) return
        runTask {
            val body = JSONObject().put("recipientType", recipientType)
            if (recipientType == "CHILD" && studentId > 0L) body.put("studentId", studentId)
            ApiClient.postObject("/api/v1/marketplace/family/courses/" + courseId + "/enroll-free", body)
            loadParentMarketplaceData()
            status = if (language == "hi") "निःशुल्क कोर्स चुने गए learning खाते में जोड़ दिया गया।"
                else "Free course added to the selected learning account."
        }
    }

    fun purchaseFamilyMarketplaceCourse(courseId: Long, recipientType: String, studentId: Long = 0L, discountCode: String = "", billingAddressId: Long) {
        if (pendingParentPaymentVerification != null) {
            error = if (language == "hi") "पिछले भुगतान की पुष्टि बाकी है। नया भुगतान शुरू करने से पहले इसे सत्यापित करें।"
                else "A previous payment still needs verification. Retry verification before starting another checkout."
            return
        }
        if (courseId <= 0L || parentMarketplaceBusyCourseId > 0L) return
        if (recipientType == "CHILD" && studentId <= 0L) {
            error = if (language == "hi") "पहले बच्चे का चयन करें।" else "Choose a child first."
            return
        }
        val host = context as? RazorpayCourseCheckoutHost
            ?: run {
                error = "Razorpay checkout is not available on this device."
                return
            }
        parentMarketplaceBusyCourseId = courseId
        runTask {
            try {
                val body = JSONObject().put("recipientType", recipientType).put("billingAddressId", billingAddressId)
                if (recipientType == "CHILD") body.put("studentId", studentId)
                if (discountCode.isNotBlank()) body.put("discountCode", discountCode.trim().uppercase(Locale.ROOT))
                val order = ApiClient.postObject(
                    "/api/v1/marketplace/family/courses/" + courseId + "/orders",
                    body,
                    mapOf("Idempotency-Key" to java.util.UUID.randomUUID().toString())
                )
                val orderStatus = order.optString("status").uppercase(Locale.ROOT)
                if (order.optBoolean("entitled") || orderStatus == "VERIFIED" ||
                    orderStatus == "PAYMENT_VERIFIED_ACCESS_GRANTED") {
                    loadParentMarketplaceData()
                    val recoveredId = order.optLong("localOrderId", order.optLong("orderId", 0L))
                    if (recoveredId > 0L) setPendingCoursePayment("PARENT", null)
                    status = coursePaymentStatusMessage(order)
                    parentMarketplaceBusyCourseId = 0L
                    return@runTask
                }
                if (orderStatus == "RECONCILIATION_REQUIRED") {
                    val recoveredId = order.optLong("localOrderId", 0L)
                    val recoveredProviderId = order.optString("providerOrderId").trim()
                    if (recoveredId > 0L && recoveredProviderId.matches(Regex("order_[A-Za-z0-9]+"))) {
                        setPendingCoursePayment("PARENT", JSONObject()
                            .put("courseId", courseId)
                            .put("localOrderId", recoveredId)
                            .put("orderId", recoveredProviderId)
                            .put("paymentId", "")
                            .put("signature", "")
                            .put("recipientType", recipientType)
                            .put("studentId", studentId))
                    }
                    status = order.optString("message").takeIf { it.isNotBlank() }
                        ?: if (language == "hi") "पुराना order अभी जाँच के अधीन है। इसी order को फिर सत्यापित करें; दोबारा भुगतान न करें।"
                        else "The original order is still being reconciled. Retry verification for that order; do not pay again."
                    parentMarketplaceBusyCourseId = 0L
                    return@runTask
                }
                val localOrderId = order.optLong("localOrderId", 0L)
                val providerOrderId = order.optString("orderId").trim()
                if (localOrderId <= 0L || !providerOrderId.matches(Regex("order_[A-Za-z0-9]+"))) {
                    throw IOException("The course order could not be identified. Retry verification before paying again.")
                }
                val discountPaise = order.optLong("discountPaise", 0L)
                if (discountPaise > 0L) {
                    val saved = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("en", "IN"))
                        .format(discountPaise / 100.0)
                    val appliedCode = order.optString("discountCode").ifBlank { discountCode.trim() }
                    status = if (language == "hi") "Offer code $appliedCode लागू हुआ। आपकी बचत $saved है।"
                        else "Offer code $appliedCode applied. You save $saved."
                }
                val recoverableDraft = JSONObject()
                    .put("courseId", courseId)
                    .put("localOrderId", localOrderId)
                    .put("orderId", providerOrderId)
                    .put("paymentId", "")
                    .put("signature", "")
                    .put("recipientType", recipientType)
                    .put("studentId", studentId)
                setPendingCoursePayment("PARENT", recoverableDraft)
                host.launchCourseCheckout(order) { checkoutResult ->
                    val paymentId = checkoutResult.paymentId.orEmpty()
                    val returnedOrderId = checkoutResult.orderId.orEmpty()
                    val signature = checkoutResult.signature.orEmpty()
                    if (!checkoutResult.userMessage.isNullOrBlank()) {
                        parentMarketplaceBusyCourseId = 0L
                        status = checkoutResult.userMessage.orEmpty()
                        // Keep the exact order for provider-side reconciliation, even if the
                        // checkout was dismissed or its callback did not reach the API.
                    } else if (paymentId.isBlank() || returnedOrderId != providerOrderId ||
                        signature.isBlank()) {
                        parentMarketplaceBusyCourseId = 0L
                        status = if (language == "hi")
                            "भुगतान की पुष्टि अधूरी है। Retry verification दबाकर इसी order की जाँच करें; दोबारा भुगतान न करें।"
                        else "The payment confirmation is incomplete. Retry verification for this same order; do not pay again."
                    } else {
                        val callbackDraft = JSONObject(recoverableDraft.toString())
                            .put("paymentId", paymentId).put("signature", signature)
                        setPendingCoursePayment("PARENT", callbackDraft)
                        runTask {
                            try {
                                val verification = ApiClient.postObject(
                                    "/api/v1/marketplace/family/orders/" + localOrderId + "/verify",
                                    JSONObject().put("paymentId", paymentId)
                                        .put("orderId", returnedOrderId).put("signature", signature)
                                )
                                loadParentMarketplaceData()
                                setPendingCoursePayment("PARENT", null)
                                status = coursePaymentStatusMessage(verification)
                            } finally {
                                parentMarketplaceBusyCourseId = 0L
                            }
                        }
                    }
                }
            } catch (exception: Exception) {
                parentMarketplaceBusyCourseId = 0L
                throw exception
            }
        }
    }

    fun dismissParentCourseRequest(requestId: Long) {
        if (requestId <= 0L || busy) return
        runTask {
            ApiClient.postObject("/api/v1/parent/course-requests/" + requestId + "/dismiss", JSONObject())
            loadParentMarketplaceData()
            status = if (language == "hi") "कोर्स अनुरोध खारिज कर दिया गया।" else "Course request dismissed."
        }
    }

    fun transferParentCourse(entitlementId: Long, studentId: Long) {
        if (entitlementId <= 0L || studentId <= 0L || busy) return
        runTask {
            ApiClient.postObject(
                "/api/v1/marketplace/family/entitlements/" + entitlementId + "/transfer",
                JSONObject().put("studentId", studentId)
            )
            loadParentMarketplaceData()
            status = if (language == "hi") "कोर्स स्थायी रूप से बच्चे को ट्रांसफर हो गया। इसे वापस नहीं लिया जा सकता।"
                else "Course permanently transferred to the child. This transfer cannot be revoked."
        }
    }

    fun purchaseMarketplaceCourse(courseId: Long, discountCode: String = "", billingAddressId: Long) {
        if (pendingStudentPaymentVerification != null) {
            status = if (language == "hi") "पिछले भुगतान की पुष्टि बाकी है। नया भुगतान शुरू करने से पहले इसे सत्यापित करें।"
                else "A previous payment still needs verification. Retry verification before starting another checkout."
            return
        }
        if (courseId <= 0L || marketplaceBusyCourseId > 0L) return
        val host = context as? RazorpayCourseCheckoutHost
            ?: run {
                error = "Razorpay checkout is not available on this device."
                return
            }
        marketplaceBusyCourseId = courseId
        runTask {
            try {
                val checkoutBody = JSONObject().put("billingAddressId", billingAddressId)
                if (discountCode.isNotBlank()) checkoutBody.put("discountCode", discountCode.trim().uppercase(Locale.ROOT))
                val order = ApiClient.postObject(
                    "/api/v1/marketplace/courses/" + courseId + "/orders",
                    checkoutBody,
                    mapOf("Idempotency-Key" to java.util.UUID.randomUUID().toString())
                )
                val orderStatus = order.optString("status").uppercase(Locale.ROOT)
                if (order.optBoolean("entitled") || orderStatus == "VERIFIED" ||
                    orderStatus == "PAYMENT_VERIFIED_ACCESS_GRANTED") {
                    val recoveredCourseId = order.optLong("courseId", courseId).takeIf { it > 0L } ?: courseId
                    currentCourseId = recoveredCourseId
                    refreshStudentPrograms()
                    studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + recoveredCourseId)
                    marketplaceOffers = ApiClient.getArray("/api/v1/marketplace/courses").objectItems()
                    val recoveredId = order.optLong("localOrderId", order.optLong("orderId", 0L))
                    if (recoveredId > 0L) setPendingCoursePayment("STUDENT", null)
                    route = AppRoute.STUDENT_HOME
                    status = coursePaymentStatusMessage(order)
                    marketplaceBusyCourseId = 0L
                    return@runTask
                }
                if (orderStatus == "RECONCILIATION_REQUIRED") {
                    val recoveredId = order.optLong("localOrderId", 0L)
                    val recoveredProviderId = order.optString("providerOrderId").trim()
                    if (recoveredId > 0L && recoveredProviderId.matches(Regex("order_[A-Za-z0-9]+"))) {
                        setPendingCoursePayment("STUDENT", JSONObject()
                            .put("courseId", courseId)
                            .put("localOrderId", recoveredId)
                            .put("orderId", recoveredProviderId)
                            .put("paymentId", "")
                            .put("signature", ""))
                    }
                    status = order.optString("message").takeIf { it.isNotBlank() }
                        ?: if (language == "hi") "पुराना order अभी जाँच के अधीन है। इसी order को फिर सत्यापित करें; दोबारा भुगतान न करें।"
                        else "The original order is still being reconciled. Retry verification for that order; do not pay again."
                    marketplaceBusyCourseId = 0L
                    return@runTask
                }
                val localOrderId = order.optLong("localOrderId", 0L)
                val providerOrderId = order.optString("orderId").trim()
                if (localOrderId <= 0L || !providerOrderId.matches(Regex("order_[A-Za-z0-9]+"))) {
                    throw IOException("The course order could not be identified. Retry verification before paying again.")
                }
                val discountPaise = order.optLong("discountPaise", 0L)
                if (discountPaise > 0L) {
                    val saved = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("en", "IN"))
                        .format(discountPaise / 100.0)
                    val appliedCode = order.optString("discountCode").ifBlank { discountCode.trim() }
                    status = if (language == "hi") "Offer code $appliedCode लागू हुआ। आपकी बचत $saved है।"
                        else "Offer code $appliedCode applied. You save $saved."
                }
                val recoverableDraft = JSONObject()
                    .put("courseId", courseId)
                    .put("localOrderId", localOrderId)
                    .put("orderId", providerOrderId)
                    .put("paymentId", "")
                    .put("signature", "")
                setPendingCoursePayment("STUDENT", recoverableDraft)
                host.launchCourseCheckout(order) { checkoutResult ->
                    val paymentId = checkoutResult.paymentId.orEmpty()
                    val returnedOrderId = checkoutResult.orderId.orEmpty()
                    val signature = checkoutResult.signature.orEmpty()
                    if (!checkoutResult.userMessage.isNullOrBlank()) {
                        marketplaceBusyCourseId = 0L
                        status = checkoutResult.userMessage.orEmpty()
                        // Keep the order details so payment state can be checked with Razorpay.
                    } else if (paymentId.isBlank() || returnedOrderId != providerOrderId ||
                        signature.isBlank()) {
                        marketplaceBusyCourseId = 0L
                        status = if (language == "hi")
                            "भुगतान की पुष्टि अधूरी है। Retry verification दबाकर इसी order की जाँच करें; दोबारा भुगतान न करें।"
                        else "The payment confirmation is incomplete. Retry verification for this same order; do not pay again."
                    } else {
                        val callbackDraft = JSONObject(recoverableDraft.toString())
                            .put("paymentId", paymentId).put("signature", signature)
                        setPendingCoursePayment("STUDENT", callbackDraft)
                        runTask {
                            try {
                                val verification = ApiClient.postObject(
                                    "/api/v1/marketplace/orders/" + localOrderId + "/verify",
                                    JSONObject().put("paymentId", paymentId)
                                        .put("orderId", returnedOrderId).put("signature", signature)
                                )
                                currentCourseId = courseId
                                refreshStudentPrograms()
                                studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + courseId)
                                marketplaceOffers = ApiClient.getArray("/api/v1/marketplace/courses").objectItems()
                                setPendingCoursePayment("STUDENT", null)
                                route = AppRoute.STUDENT_HOME
                                status = coursePaymentStatusMessage(verification)
                            } finally {
                                marketplaceBusyCourseId = 0L
                            }
                        }
                    }
                }
            } catch (exception: Exception) {
                marketplaceBusyCourseId = 0L
                throw exception
            }
        }
    }

    fun joinFreeMarketplaceCourse(courseId: Long) {
        runTask {
            if (courseId <= 0L) throw IOException("Choose a valid course.")
            ApiClient.postObject("/api/v1/students/me/programs/id/" + courseId + "/enroll", JSONObject())
            refreshStudentPrograms()
            currentCourseId = courseId
            studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + courseId)
            route = AppRoute.STUDENT_HOME
            status = if (language == "hi") "Free course आपके Courses में जोड़ दिया गया।" else "Free course added to your Courses."
        }
    }

    fun openSubject(subjectCode: String, courseId: Long = 0L) {
        val targetCourseId = courseId.takeIf { it > 0L } ?: currentCourseId
        if (targetCourseId <= 0L && studentHasNoCourses()) {
            error = ""
            structuredLessonMode = false
            structuredSubjectFilter = subjectCode
            structuredLessons = emptyList()
            lessons = emptyList()
            route = AppRoute.SUBJECT_LESSONS
            return
        }
        if (targetCourseId <= 0L) {
            error = if (language == "hi") "पहले एक उपलब्ध course चुनें।" else "Choose an available course first."
            route = AppRoute.ALL_COURSES
            return
        }
        val targetCourse = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == targetCourseId &&
                (it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused"))
        }
        if (targetCourse == null) {
            error = if (language == "hi") "यह course आपके खाते में नामांकित नहीं है।" else "This course is not enrolled in your account."
            route = AppRoute.ALL_COURSES
            return
        }
        val shouldReactivate = !targetCourse.optBoolean("is_enrolled", targetCourse.optBoolean("enrolled"))
        currentCourseId = targetCourseId
        preferences.edit().putLong("activeCourseId", targetCourseId).apply()
        currentSubject = subjectCode
        structuredSubjectFilter = subjectCode
        structuredLessonMode = false
        structuredLessons = emptyList()
        lessons = emptyList()
        route = AppRoute.SUBJECT_LESSONS
        runTask {
            if (shouldReactivate) {
                ApiClient.postObject("/api/v1/students/me/programs/id/" + targetCourseId + "/enroll", JSONObject())
                refreshStudentPrograms()
            }
            studentProfile = ApiClient.getObject("/api/v1/students/me?courseId=" + targetCourseId)
            val path = "/api/v1/learning/lessons?subjectCode=" + ApiClient.encodeQuery(subjectCode) +
                "&language=" + ApiClient.encodeQuery(learningContentLanguage) +
                "&courseId=" + targetCourseId
            lessons = ApiClient.getArray(path).objectItems()
            route = AppRoute.SUBJECT_LESSONS
        }
    }

    fun openStructuredLessons(subjectCode: String? = null) {
        structuredLessonMode = true
        subjectCode?.let {
            structuredSubjectFilter = it
            if (it.isNotBlank()) currentSubject = it
        }
        structuredLessons = emptyList()
        route = AppRoute.SUBJECT_LESSONS
        runTask {
            if (currentCourseId <= 0L) {
                refreshStudentPrograms()
            }
            if (currentCourseId <= 0L) {
                if (studentHasNoCourses()) {
                    structuredLessons = emptyList()
                    error = ""
                    return@runTask
                }
                throw IOException(
                    if (language == "hi") "पाठ देखने के लिए पहले एक enrolled course चुनें।"
                    else "Choose an enrolled course before opening lessons."
                )
            }
            val course = studentPrograms.firstOrNull {
                it.longAny("id", "course_id") == currentCourseId &&
                    (it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused"))
            } ?: throw IOException("This course is not available to the signed-in institution account.")
            val params = mutableListOf(
                "language=" + ApiClient.encodeQuery(learningLanguage),
                "courseId=" + currentCourseId
            )
            if (structuredSubjectFilter.isNotBlank()) {
                val courseSubjects = course.optJSONArray("subjects")
                val subjectBelongsToCourse = courseSubjects != null && (0 until courseSubjects.length()).any { index ->
                    val subject = courseSubjects.optJSONObject(index) ?: return@any false
                    subject.textAny("subject_code", "code") == structuredSubjectFilter
                }
                if (!subjectBelongsToCourse) structuredSubjectFilter = ""
            }
            if (structuredSubjectFilter.isNotBlank()) {
                params += "subjectCode=" + ApiClient.encodeQuery(structuredSubjectFilter)
            }
            val array = ApiClient.getArray(
                "/api/v1/learning/structured-lessons?" + params.joinToString("&")
            )
            structuredLessons = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }
    }


    fun openStructuredLesson(item: JSONObject) {
        val artifactId = item.optString("artifactId")
        if (artifactId.isBlank()) {
            error = if (language == "hi") "यह structured lesson पहचान में नहीं आया।" else "This structured lesson could not be identified."
            return
        }
        structuredLessonMode = true
        lessonReturnRoute = AppRoute.SUBJECT_LESSONS
        structuredLessonArtifactId = artifactId
        runTask {
            val encodedId = ApiClient.encodeQuery(artifactId)
            if (currentCourseId <= 0L) throw IOException("Select an active course before opening structured lessons.")
            lesson = ApiClient.getObject("/api/v1/learning/structured-lessons/" + encodedId + "?courseId=" + currentCourseId + "&language=" + learningLanguage)
            structuredLessonSavedResponses = ApiClient.getObject(
                "/api/v1/learning/structured-lessons/" + encodedId + "/responses?courseId=" + currentCourseId + "&language=" + learningLanguage
            )
            structuredLessonPendingQuestionIds = emptySet()
            structuredLessonPendingActivityIds = emptySet()
            route = AppRoute.LESSON
        }
    }

    fun submitStructuredQuestionResponse(artifactId: String, questionId: String, responseJson: String) {
        if (artifactId.isBlank() || questionId.isBlank() || questionId in structuredLessonPendingQuestionIds) return
        structuredLessonPendingQuestionIds = structuredLessonPendingQuestionIds + questionId
        runTask {
            try {
                // Keep response encoding and local state updates in one tested helper.
                structuredLessonSavedResponses = postStructuredQuestionResponse(
                    artifactId,
                    questionId,
                    currentCourseId,
                    learningContentLanguage,
                    responseJson,
                    structuredLessonSavedResponses
                )
            } finally {
                structuredLessonPendingQuestionIds = structuredLessonPendingQuestionIds - questionId
            }
        }
    }

    fun saveStructuredActivityResponse(artifactId: String, blockId: String, responseJson: String) {
        if (artifactId.isBlank() || blockId.isBlank() || blockId in structuredLessonPendingActivityIds) return
        structuredLessonPendingActivityIds = structuredLessonPendingActivityIds + blockId
        runTask {
            try {
                structuredLessonSavedResponses = postStructuredActivityResponse(
                    artifactId,
                    blockId,
                    currentCourseId,
                    responseJson,
                    structuredLessonSavedResponses
                )
            } finally {
                structuredLessonPendingActivityIds = structuredLessonPendingActivityIds - blockId
            }
        }
    }

    fun openLesson(lessonRow: JSONObject) {
        // Remember the route before switching back to the legacy screen.
        val openedFromStructuredCatalogue = structuredLessonMode
        structuredLessonMode = false
        lessonReturnRoute = route.takeIf {
            it !in setOf(AppRoute.LESSON, AppRoute.PRACTICE, AppRoute.TUTOR, AppRoute.RECORDING_PLAYER)
        } ?: AppRoute.SUBJECT_LESSONS
        runTask {
            val id = lessonRow.longAny("id", "lesson_id")
            if (id <= 0L) throw IOException("यह पाठ पहचान में नहीं आया।")
            ApiClient.postObject("/api/v1/learning/lessons/" + id + "/start?courseId=" + currentCourseId)
            val loadedLesson = ApiClient.getObject("/api/v1/learning/lessons/" + id + "?courseId=" + currentCourseId + "&language=" + learningContentLanguage)

            val lessonSubjectCode = loadedLesson.textAny("subject_code", "subjectCode")
            val lessonIsInCurrentList = currentSubject == lessonSubjectCode &&
                lessons.any { it.longAny("id", "lesson_id") == id }
            val shouldRefreshLessonList =
                openedFromStructuredCatalogue || !lessonIsInCurrentList
            if (lessonSubjectCode.isNotBlank() && shouldRefreshLessonList) {
                // A structured catalogue can leave a stale course/subject list behind.
                currentSubject = lessonSubjectCode
                val path = "/api/v1/learning/lessons?subjectCode=" +
                    ApiClient.encodeQuery(lessonSubjectCode) +
                    "&language=" + ApiClient.encodeQuery(learningContentLanguage) +
                    "&courseId=" + currentCourseId
                lessons = ApiClient.getArray(path).objectItems()
            }

            lesson = loadedLesson
            answers.clear()
            feedbacks.clear()
            lessonAnswerLocks.clear()
            structuredLessonSavedResponses = loadStructuredResponsesForLegacyLesson(
                loadedLesson,
                currentCourseId,
                learningContentLanguage
            )
            structuredLessonPendingQuestionIds = emptySet()
            structuredLessonPendingActivityIds = emptySet()

            val restoredAnswers = restoreLegacyLessonAnswers(loadedLesson, language)
            answers.putAll(restoredAnswers.answers)
            feedbacks.putAll(restoredAnswers.feedbacks)
            lessonAnswerLocks.putAll(restoredAnswers.answerLocks)
            route = AppRoute.LESSON
        }
    }

    fun navigateLessonByOffset(offset: Int) {
        if (offset == 0) return
        if (structuredLessonMode) {
            val currentIndex = structuredLessons.indexOfFirst { it.optString("artifactId") == structuredLessonArtifactId }
            val targetIndex = currentIndex + offset
            if (currentIndex >= 0 && targetIndex in structuredLessons.indices) {
                openStructuredLesson(structuredLessons[targetIndex])
            }
        } else {
            val currentId = lesson.longAny("id", "lesson_id")
            val currentIndex = lessons.indexOfFirst { it.longAny("id", "lesson_id") == currentId }
            val targetIndex = currentIndex + offset
            if (currentIndex >= 0 && targetIndex in lessons.indices) {
                openLesson(lessons[targetIndex])
            }
        }
    }

    fun startPractice() {
        runTask {
            val lessonId = lesson.longAny("id", "lesson_id")
            if (currentCourseId <= 0L) throw IOException("Choose an enrolled course before starting practice.")
            practice = ApiClient.postObject("/api/v1/learning/practice/sessions/from-lesson",
                JSONObject().put("lessonId", lessonId).put("courseId", currentCourseId)
                    .put("language", learningContentLanguage))
            answers.clear()
            feedbacks.clear()
            route = AppRoute.PRACTICE
        }
    }

    fun openDiagnostic() {
        if (currentCourseId <= 0L || studentPrograms.none { it.longAny("id", "course_id") == currentCourseId && it.optBoolean("is_enrolled", it.optBoolean("enrolled")) }) {
            error = if (language == "hi") "पहले अपना enrolled course चुनें।" else "Choose an enrolled course first."
            route = AppRoute.ALL_COURSES
            return
        }
        diagnostic = JSONObject()
        route = AppRoute.DIAGNOSTIC
        runTask {
            diagnostic = ApiClient.getObject("/api/v1/diagnostic?courseId=" + currentCourseId)
            feedbacks.clear()
            route = AppRoute.DIAGNOSTIC
        }
    }

    fun openAssessments(subjectFilter: String = "ALL") {
        val normalizedFilter = subjectFilter.uppercase().takeIf { it == "ALL" }
            ?: subjectFilter.lowercase().takeIf { it in setOf("maths", "science") }
            ?: "ALL"
        if (assessmentSubjectFilter != normalizedFilter) assessmentsPageOffset = 0
        assessmentSubjectFilter = normalizedFilter
        if (normalizedFilter in setOf("maths", "science")) currentSubject = normalizedFilter
        val subjectCode = if (normalizedFilter == "ALL") "" else normalizedFilter
        route = AppRoute.ASSESSMENTS
        if (studentHasNoCourses()) {
            assessments = emptyList()
            offlineAssessments = emptyList()
            assessmentsTotal = 0
            return
        }
        runTask {
            val local = withContext(Dispatchers.IO) { offlineAssessmentStore.catalogueItems() }
                .filter {
                    subjectCode.isBlank() || it.textAny("subject_code", "subjectCode").isBlank() ||
                        it.textAny("subject_code", "subjectCode") == subjectCode
                }
            offlineAssessments = local
            val localIds = local.map { it.optLongAny("assessment_id", "assessmentId", "id") }.toSet()
            val onlineResponse = runCatching {
                val filterQuery = if (subjectCode.isBlank()) "" else
                    "&subjectCode=" + ApiClient.encodeQuery(subjectCode)
                val path = "/api/v1/learning/assessments?courseId=" + currentCourseId +
                    "&language=" + learningContentLanguage + filterQuery +
                    "&limit=" + assessmentsPageSize + "&offset=" + assessmentsPageOffset
                ApiClient.getObject(path)
            }.getOrNull()
            val onlinePage = onlineResponse?.optJSONArray("items")?.objectItems().orEmpty()
            assessmentsTotal = if (onlineResponse != null) onlineResponse.optInt("total", onlinePage.size) else 0
            assessments = onlinePage.filterNot {
                it.optLongAny("assessment_id", "assessmentId", "id") in localIds
            }
            if (onlineResponse == null) {
                status = if (local.isEmpty()) {
                    "ऑफ़लाइन: पहले से तैयार offline tests उपलब्ध नहीं हैं। नया test डाउनलोड करने के लिए internet चाहिए।"
                } else {
                    "ऑफ़लाइन: पहले से तैयार encrypted test यहीं जारी रखें। उत्तर reconnect होने पर server पर जाँचे जाएँगे।"
                }
            } else if (local.isNotEmpty()) {
                status = "Prepared offline attempts इस device पर उपलब्ध हैं; नए tests के लिए server catalogue sync है।"
            }
            route = AppRoute.ASSESSMENTS
        }
    }

    fun openAssessmentCourse(courseId: Long) {
        if (courseId <= 0L) return
        val course = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == courseId &&
                (it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused"))
        }
        if (course == null) {
            error = if (language == "hi") "यह assessment course आपके खाते में उपलब्ध नहीं है।"
                else "This assessment course is not available to your account."
            return
        }
        val shouldReactivate = !course.optBoolean("is_enrolled", course.optBoolean("enrolled"))
        currentCourseId = courseId
        preferences.edit().putLong("activeCourseId", courseId).apply()
        assessmentSubjectFilter = "ALL"
        if (shouldReactivate) {
            route = AppRoute.ASSESSMENTS
            runTask {
                ApiClient.postObject("/api/v1/students/me/programs/id/" + courseId + "/enroll", JSONObject())
                refreshStudentPrograms()
                openAssessments("ALL")
            }
        } else {
            openAssessments("ALL")
        }
    }

    fun changeAssessmentsPage(pageSize: Int, pageOffset: Int) {
        assessmentsPageSize = pageSize.coerceIn(10, 50)
        assessmentsPageOffset = pageOffset.coerceAtLeast(0)
        openAssessments(assessmentSubjectFilter)
    }

    fun restoreOfflineAssessment(record: JSONObject) {
        val syncedResult = record.optJSONObject("syncResult")
        val storedAttempt = record.optJSONObject("attempt")
            ?: throw IOException("इस offline test का saved snapshot पढ़ा नहीं जा सका।")
        assessmentAttempt = JSONObject((syncedResult ?: storedAttempt).toString())
        assessmentAttempt.put("offlinePendingSync", record.optString("state") == "QUEUED" ||
            record.optString("state") == "SYNC_ERROR")
        answers.clear()
        val storedAnswers = record.optJSONObject("answers") ?: JSONObject()
        val keys = storedAnswers.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!storedAnswers.isNull(key)) answers[key] = storedAnswers.optString(key)
        }
        val syncError = record.optString("lastError")
        status = when (record.optString("state")) {
            "QUEUED" -> "उत्तर इस device पर encrypted हैं और internet पर sync होने की प्रतीक्षा में हैं।"
            "SYNC_ERROR" -> "Offline answer sync में समस्या: " + syncError + " — internet आने पर ‘Sync की कोशिश करें’ दबाएँ।"
            "SYNCED" -> if (assessmentAttempt.optBoolean("resultReleased")) {
                "Server पर परिणाम जारी हो गया है। नीचे final marks और प्रश्न-समीक्षा देखें।"
            } else if (assessmentAttempt.textAny("status") == "AWAITING_REVIEW") {
                "Answers server पर submit हो चुके हैं। Teacher review के बाद final result दिखाई देगा।"
            } else {
                "Offline answers server पर sync हो गए हैं।"
            }
            else -> "यह test इस device पर encrypted है। उत्तर server पर sync होने से पहले result नहीं दिया जाएगा।"
        }
    }


    fun openAssessment(item: JSONObject) {
        runTask {
            val assessmentId = item.longAny("assessment_id", "assessmentId", "id")
            if (assessmentId <= 0L) throw IOException("इस टेस्ट की पहचान नहीं मिली।")
            val attemptCourseId = item.longAny("course_id", "courseId", "program_id")
                .takeIf { it > 0L } ?: currentCourseId
            if (attemptCourseId < 1L) throw IOException("टेस्ट शुरू करने से पहले एक enrolled course चुनें।")
            val localRecord = withContext(Dispatchers.IO) {
                val localId = item.optLongAny("in_progress_attempt_id", "attempt_id")
                if (item.optBoolean("offline_local") && localId > 0L) offlineAssessmentStore.loadRecord(localId)
                else offlineAssessmentStore.recordForAssessment(assessmentId)
            }
            if (localRecord != null) {
                val localAttempt = localRecord.optJSONObject("attempt") ?: JSONObject()
                val localAttemptId = localAttempt.longAny("attempt_id", "attemptId", "id")
                val localCourseId = localAttempt.longAny("course_id", "courseId", "program_id")
                    .takeIf { it > 0L } ?: attemptCourseId
                val localState = localRecord.textAny("state")
                val serverAttempt = if (localAttemptId > 0L &&
                    localState in setOf("QUEUED", "SYNC_ERROR", "SYNCED")) {
                    try {
                        ApiClient.getObject("/api/v1/learning/assessment-attempts/" + localAttemptId +
                            "?courseId=" + localCourseId)
                    } catch (_: Exception) {
                        null
                    }
                } else null
                if (serverAttempt != null && serverAttempt.textAny("status") != "IN_PROGRESS") {
                    withContext(Dispatchers.IO) {
                        offlineAssessmentStore.markSynced(localAttemptId, serverAttempt)
                    }
                    assessmentAttempt = serverAttempt
                    answers.clear()
                    feedbacks.clear()
                    status = if (serverAttempt.optBoolean("resultReleased")) {
                        "Server पर offline test का result जारी हो गया है।"
                    } else {
                        "Answers server पर submit हो चुके हैं। Teacher review के बाद final result दिखाई देगा।"
                    }
                } else {
                    restoreOfflineAssessment(localRecord)
                }
                route = AppRoute.ASSESSMENT_ATTEMPT
                return@runTask
            }
            assessmentAttempt = ApiClient.postObject(
                "/api/v1/learning/assessments/" + assessmentId + "/attempts?courseId=" + attemptCourseId +
                    "&language=" + learningContentLanguage
            )
            answers.clear()
            val attemptId = assessmentAttempt.longAny("attempt_id", "attemptId", "id")
            if (assessmentAttempt.optBoolean("offlineMode")) {
                if (assessmentAttempt.textAny("offlinePackageToken").isBlank()) {
                    val refreshed = ApiClient.postObject(
                        "/api/v1/learning/assessment-attempts/" + attemptId +
                            "/offline-package-token?courseId=" + attemptCourseId
                    )
                    val token = refreshed.textAny("offlinePackageToken")
                    if (token.isBlank()) throw IOException("सुरक्षित offline package token server से नहीं मिला।")
                    assessmentAttempt.put("offlinePackageToken", token)
                }
                withContext(Dispatchers.IO) {
                    offlineAssessmentStore.saveAttempt(assessmentAttempt, emptyMap(), "DRAFT", item)
                }
                OfflineAssessmentSyncWorker.enqueueIfPending(context.applicationContext, resourceOwner, offlineAssessmentStore)
            }
            route = AppRoute.ASSESSMENT_ATTEMPT
        }
    }

    fun prepareOfflineAssessment(item: JSONObject) {
        runTask {
            val assessmentId = item.longAny("assessment_id", "assessmentId", "id")
            if (assessmentId <= 0L) throw IOException("इस टेस्ट की पहचान नहीं मिली।")
            if (!item.optBoolean("offline_enabled")) throw IOException("यह test offline उपयोग के लिए अनुमत नहीं है।")
            val attemptCourseId = item.longAny("course_id", "courseId", "program_id").takeIf { it > 0L } ?: currentCourseId
            if (attemptCourseId < 1L) throw IOException("ऑफलाइन टेस्ट तैयार करने से पहले एक enrolled course चुनें।")
            val attempt = ApiClient.postObject(
                "/api/v1/learning/assessments/" + assessmentId +
                    "/attempts?courseId=" + attemptCourseId + "&language=" + learningContentLanguage + "&offlineMode=true"
            )
            if (!attempt.optBoolean("offlineMode") ||
                attempt.textAny("offlinePackageToken").isBlank()) {
                throw IOException("सुरक्षित offline package server से नहीं मिला।")
            }
            assessmentAttempt = attempt
            answers.clear()
            val restored = withContext(Dispatchers.IO) {
                offlineAssessmentStore.saveAttempt(attempt, emptyMap(), "DRAFT", item)
            }
            route = AppRoute.ASSESSMENT_ATTEMPT
            status = "टेस्ट encrypted storage में तैयार है। Timer server पर शुरू हो चुका है; timer के बाद 72 घंटे के भीतर internet मिलने पर answers sync करें।"
        }
    }


    suspend fun loadProgressCertificateData(data: JSONObject) {
        val recent = data.optJSONArray("recentAssessments")?.objectItems() ?: emptyList()
        val attemptIds = recent.map { it.longAny("attempt_id", "attemptId") }
            .filter { it > 0L }.distinct().take(100)
        val mapped = linkedMapOf<Long, JSONObject>()
        if (attemptIds.isNotEmpty()) {
            runCatching {
                ApiClient.getObject(
                    "/api/v1/students/me/certificates/assessment-eligibility?courseId=" + currentCourseId + "&attemptIds=" +
                        attemptIds.joinToString(",")
                ).optJSONArray("items").objectItems()
            }.getOrDefault(emptyList()).forEach { item ->
                val id = item.longAny("attempt_id", "attemptId")
                if (id > 0L) mapped[id] = JSONObject(item.toString())
            }
        }
        // The issued-certificate catalogue is authoritative for the existing View/PDF/PNG actions.
        runCatching {
            ApiClient.getObject("/api/v1/students/me/certificates?courseId=" + currentCourseId)
                .optJSONArray("items").objectItems()
        }.getOrDefault(emptyList()).forEach { certificate ->
            val attemptId = certificate.longAny("assessment_attempt_id", "assessmentAttemptId", "attempt_id", "attemptId")
            val certificateId = certificate.longAny("id", "certificate_id", "certificateId")
            if (attemptId > 0L && (attemptIds.isEmpty() || attemptId in attemptIds)) {
                val entry = JSONObject((mapped[attemptId] ?: JSONObject()).toString())
                entry.put("attempt_id", attemptId)
                if (certificateId > 0L) entry.put("certificate_id", certificateId)
                entry.put("certificate_status", certificate.textAny("status", "certificate_status").uppercase())
                if (certificate.has("certificate_number")) entry.put("certificate_number", certificate.optString("certificate_number"))
                mapped[attemptId] = entry
            }
        }
        assessmentCertificateEligibility = mapped
    }

    suspend fun loadAssessmentResultsData() {
        if (currentCourseId <= 0L) throw IOException("Choose an enrolled course to view its results.")
        val resultResponse = ApiClient.getObject(
            "/api/v1/learning/assessment-results?language=" + learningContentLanguage +
                "&courseId=" + currentCourseId + "&limit=" + resultsPageSize + "&offset=" + resultsPageOffset
        )
        val loaded = resultResponse.optJSONArray("items").objectItems()
        assessmentResults = loaded
        resultsTotal = resultResponse.optInt("total", loaded.size)
        val attemptIds = loaded.flatMap { result ->
            val attempts = result.optJSONArray("attempts").objectItems()
            if (attempts.isNotEmpty()) attempts else listOf(result)
        }.map { it.optLongAny("attempt_id", "attemptId") }
            .filter { it > 0L }.distinct().take(100)
        assessmentCertificateEligibility = if (attemptIds.isEmpty()) emptyMap() else try {
            ApiClient.getObject(
                "/api/v1/students/me/certificates/assessment-eligibility?courseId=" + currentCourseId + "&attemptIds=" + attemptIds.joinToString(",")
            ).optJSONArray("items").objectItems().mapNotNull { item ->
                val id = item.optLongAny("attempt_id", "attemptId")
                if (id > 0L) id to item else null
            }.toMap()
        } catch (_: Exception) {
            // Keep released result history usable even if the certificate policy endpoint is down.
            emptyMap()
        }
    }

    fun loadAssessmentResults() {
        if (route != AppRoute.ASSESSMENT_RESULTS) {
            resultsReturnRoute = route
            resultsPageOffset = 0
        }
        route = AppRoute.ASSESSMENT_RESULTS
        runTask {
            loadAssessmentResultsData()
            route = AppRoute.ASSESSMENT_RESULTS
        }
    }

    fun changeResultsPage(pageSize: Int, pageOffset: Int) {
        resultsPageSize = pageSize.coerceIn(10, 50)
        resultsPageOffset = pageOffset.coerceAtLeast(0)
        runTask {
            loadAssessmentResultsData()
            route = AppRoute.ASSESSMENT_RESULTS
        }
    }

    suspend fun refreshCertificateEligibilityForAttempt(attemptId: Long) {
        if (attemptId <= 0L) return
        runCatching {
            ApiClient.getObject(
                "/api/v1/students/me/certificates/assessment-eligibility?courseId=" + currentCourseId + "&attemptIds=" + attemptId
            ).optJSONArray("items").objectItems()
                .firstOrNull { it.longAny("attempt_id", "attemptId") == attemptId }
        }.getOrNull()?.let { refreshed ->
            assessmentCertificateEligibility = assessmentCertificateEligibility + (attemptId to refreshed)
        }
    }

    fun issueCertificateForAttempt(attemptId: Long) {
        runTask {
            if (attemptId <= 0L) throw IOException("Assessment attempt could not be identified.")
            ApiClient.postObject(
                "/api/v1/students/me/certificates/issue",
                JSONObject()
                    .put("achievementType", "ASSESSMENT_PASS")
                    .put("assessmentAttemptId", attemptId)
                    .put("courseId", currentCourseId)
                    .put("templateId", "CLASSIC")
                    .put("language", certificateLanguage)
                    .put("institutionCode", institutionBrandIdentity?.institutionCode.orEmpty())
            )
            when (route) {
                AppRoute.PROGRESS -> loadProgressCertificateData(progressData)
                else -> loadAssessmentResultsData()
            }
            // Preserve the exact attempt even when it falls outside the visible results page.
            refreshCertificateEligibilityForAttempt(attemptId)
            status = if (language == "hi") "प्रमाणपत्र जारी हो गया। अब इस परिणाम से PDF या PNG सेव करें।"
                else "Certificate issued. You can now save its PDF or PNG from this result."
        }
    }

    fun showCertificatePreviewPage(pageIndex: Int) {
        val file = certificatePreviewFile ?: return
        if (pageIndex !in 0 until certificatePreviewPageCount) return
        certificatePreviewLoading = true
        runTask {
            try {
                val rendered = withContext(Dispatchers.IO) {
                    renderCertificatePreviewPage(file, pageIndex)
                }
                certificatePreviewBitmap = rendered.first.asImageBitmap()
                certificatePreviewPage = pageIndex
                certificatePreviewPageCount = rendered.second
            } finally {
                certificatePreviewLoading = false
            }
        }
    }

    fun viewResultCertificate(certificateId: Long) {
        runTask {
            if (certificateId <= 0L) throw IOException("Certificate record could not be identified.")
            val bytes = withContext(Dispatchers.IO) {
                ApiClient.getBytes("/api/v1/students/me/certificates/" + certificateId + "/view?courseId=" + currentCourseId + "&format=pdf")
            }
            if (bytes.isEmpty()) throw IOException("The server returned an empty certificate file.")
            val directory = java.io.File(context.cacheDir, "certificates")
            if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not prepare certificate preview.")
            val file = java.io.File(directory, "certificate-" + certificateId + ".pdf")
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            val rendered = withContext(Dispatchers.IO) { renderCertificatePreviewPage(file, 0) }
            certificatePreviewFile = file
            certificatePreviewBitmap = rendered.first.asImageBitmap()
            certificatePreviewPage = 0
            certificatePreviewPageCount = rendered.second
            certificatePreviewOpen = true
        }
    }

    fun downloadResultCertificate(certificateId: Long, format: String) {
        runTask {
            if (certificateId <= 0L) throw IOException("Certificate record could not be identified.")
            if (format != "pdf" && format != "png") throw IOException("Choose PDF or PNG.")
            val bytes = withContext(Dispatchers.IO) {
                ApiClient.getBytes("/api/v1/students/me/certificates/" + certificateId + "/download?courseId=" + currentCourseId + "&format=" + format)
            }
            if (bytes.isEmpty()) throw IOException("The server returned an empty certificate file.")
            val certificateNumber = assessmentCertificateEligibility.values
                .firstOrNull { it.optLongAny("certificate_id", "certificateId") == certificateId }
                ?.optString("certificate_number").orEmpty()
                .replace(Regex("[^A-Za-z0-9_-]"), "_")
                .ifBlank { certificateId.toString() }
            pendingCertificateBytes = bytes
            pendingCertificateFilename = "certificate-$certificateNumber.$format"
            if (format == "pdf") resultCertificatePdfLauncher.launch(pendingCertificateFilename)
            else resultCertificatePngLauncher.launch(pendingCertificateFilename)
        }
    }

    fun openAssessmentReview(attemptId: Long) {
        runTask {
            if (attemptId <= 0L) throw IOException("Result attempt की पहचान नहीं मिली।")
            if (currentCourseId <= 0L) throw IOException("Select an enrolled course before opening this result.")
            assessmentAttempt = ApiClient.getObject("/api/v1/learning/assessment-attempts/" + attemptId + "?courseId=" + currentCourseId)
            answers.clear()
            feedbacks.clear()
            route = AppRoute.ASSESSMENT_REVIEW
        }
    }

    fun openClasses(subjectCode: String = currentSubject) {
        if (currentCourseId <= 0L) {
            // A confirmed no-enrolment state is handled by the classes empty-state UI.
            // Keep genuine course-catalogue failures visible as errors.
            error = if (studentHasNoCourses()) "" else error.ifBlank {
                if (language == "hi") "पहले अपना कोर्स चुनें।" else "Select a primary course first."
            }
            route = AppRoute.CLASSES
            liveClasses = emptyList()
            recordedClasses = emptyList()
            return
        }
        liveBroadcastVideoId = ""
        liveBroadcastTitle = ""
        liveBroadcastSessionId = 0L
        currentSubject = subjectCode
        liveClasses = emptyList()
        recordedClasses = offlineVideoStore.downloadedRecordings()
        offlineRecordingIds = offlineVideoStore.downloadedRecordingIds()
        route = AppRoute.CLASSES
        runTask {
            val selectedCourse = studentPrograms.firstOrNull { it.longAny("id", "course_id") == currentCourseId }
                ?: throw IOException("Select an available course before loading classes.")
            val subjectBelongsToCourse = subjectCode.isBlank() || selectedCourse.optJSONArray("subjects")?.let { array ->
                (0 until array.length()).any { index ->
                    val item = array.optJSONObject(index) ?: return@any false
                    item.textAny("subject_code", "code") == subjectCode
                }
            } == true
            val scopedSubject = subjectCode.takeIf { subjectBelongsToCourse } ?: ""
            currentSubject = scopedSubject
            val courseQuery = "courseId=" + currentCourseId +
                if (scopedSubject.isNotBlank()) "&subjectCode=" + ApiClient.encodeQuery(scopedSubject) else ""
            liveClasses = ApiClient.getObject(
                "/api/v1/learning/live-classes?" + courseQuery
            ).optJSONArray("items").objectItems()
            val onlineRows = ApiClient.getObject(
                "/api/v1/learning/recorded-classes?" + courseQuery
            ).optJSONArray("items").objectItems()
            val localRows = offlineVideoStore.downloadedRecordings()
            val localById = localRows.associateBy { it.longAny("recorded_class_id", "recordingId", "id") }
            recordedClasses = (onlineRows + localRows).distinctBy {
                it.longAny("recorded_class_id", "recordingId", "id")
            }.map { item ->
                val copy = JSONObject(item.toString()).put("course_id", currentCourseId)
                val id = item.longAny("recorded_class_id", "recordingId", "id")
                val local = localById[id]
                if (local != null) {
                    copy.put("offline_downloaded", true)
                    if (local.optLong("last_position_seconds") > copy.optLong("last_position_seconds")) {
                        copy.put("last_position_seconds", local.optLong("last_position_seconds"))
                        copy.put("watched_seconds", local.optLong("watched_seconds"))
                        copy.put("completed", local.optBoolean("completed"))
                    }
                }
                copy
            }
            offlineRecordingIds = offlineVideoStore.downloadedRecordingIds()
            for (pending in offlineVideoStore.pendingProgressUploads()) {
                val id = pending.longAny("recorded_class_id")
                try {
                    ApiClient.putObject("/api/v1/learning/recorded-classes/" + id + "/progress?courseId=" + pending.optLongAny("course_id", "courseId"),
                        JSONObject().put("positionSeconds", pending.optLong("last_position_seconds"))
                            .put("watchedSeconds", pending.optLong("watched_seconds"))
                            .put("completed", pending.optBoolean("completed")))
                    offlineVideoStore.markProgressSynced(id)
                } catch (_: Exception) {
                    break
                }
            }
            route = AppRoute.CLASSES
        }
    }

    fun downloadRecordingOffline(item: JSONObject) {
        runTask {
            if (resourceOwner == "guest") throw IOException("Sign in before downloading a video for offline playback.")
            if (currentCourseId <= 0L) throw IOException("Select an active course before downloading a recording.")
            val scopedItem = JSONObject(item.toString()).put("course_id", currentCourseId)
            OfflineLearningVideoDownloadWorker.enqueue(context.applicationContext, resourceOwner, scopedItem)
            val id = item.longAny("recorded_class_id", "recordingId", "id")
            videoDownloadStates[id] = if (language == "hi") "डाउनलोड कतार में है" else "Queued for offline download"
            status = if (language == "hi") "वीडियो सुरक्षित डाउनलोड के लिए कतार में जुड़ गया।" else "Video queued for a protected offline download."
        }
    }

    fun removeOfflineRecording(item: JSONObject) {
        runTask {
            val id = item.longAny("recorded_class_id", "recordingId", "id")
            if (id <= 0L) throw IOException("Recording ID is missing.")
            WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(OfflineLearningVideoDownloadWorker.uniqueWorkName(resourceOwner, id))
            withContext(Dispatchers.IO) { offlineVideoStore.removeOfflineCopy(id) }
            offlineRecordingIds = offlineVideoStore.downloadedRecordingIds()
            videoDownloadStates.remove(id)
            status = if (language == "hi") "इस डिवाइस की offline copy हटाई गई; server पर recording सुरक्षित है。"
                else "Offline copy removed from this device; the server recording remains unchanged."
        }
    }

    fun joinLiveClass(item: JSONObject) {
        runTask {
            val sessionId = item.longAny("session_id", "sessionId")
            val joined = ApiClient.postObject("/api/v1/learning/live-classes/" + sessionId + "/join?courseId=" + currentCourseId)
            val provider = joined.textAny("provider").ifBlank { item.textAny("provider") }
            val joinUrl = joined.textAny("joinUrl", "join_url")
            val youtubeVideoId = joined.textAny("youtubeVideoId", "youtube_video_id")
            if (provider == "YOUTUBE_LIVE") {
                if (!isValidYouTubeVideoId(youtubeVideoId)) {
                    throw IOException("इस YouTube live class का सुरक्षित video reference उपलब्ध नहीं है।")
                }
                liveBroadcastVideoId = youtubeVideoId
                liveBroadcastTitle = joined.textAny("title").ifBlank { item.textAny("title").ifBlank { "YouTube Live" } }
                liveBroadcastSessionId = sessionId
            } else {
                if (joinUrl.isBlank()) throw IOException("इस live class का सुरक्षित meeting link उपलब्ध नहीं है।")
                val uri = Uri.parse(joinUrl)
                if (uri.scheme != "https" || uri.host.isNullOrBlank()) {
                    throw IOException("इस live class का सुरक्षित meeting link उपलब्ध नहीं है।")
                }
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            liveClasses = liveClasses.map { row ->
                if (row.longAny("session_id", "sessionId") == sessionId)
                    JSONObject(row.toString()).put("currently_joined", true)
                else row
            }
            status = if (provider == "YOUTUBE_LIVE") {
                if (language == "hi") "उपस्थिति दर्ज है। YouTube live प्रसारण खुल गया है।"
                else "Attendance is recorded. The YouTube Live broadcast is open."
            } else {
                if (language == "hi") "Live class में शामिल होने की attendance दर्ज हो गई है।"
                else "Attendance is recorded for the live class."
            }
        }
    }

    fun leaveLiveClassById(sessionId: Long) {
        if (sessionId <= 0L) return
        runTask {
            ApiClient.postObject("/api/v1/learning/live-classes/" + sessionId + "/leave?courseId=" + currentCourseId)
            liveClasses = liveClasses.map { row ->
                if (row.longAny("session_id", "sessionId") == sessionId)
                    JSONObject(row.toString()).put("currently_joined", false)
                else row
            }
            if (liveBroadcastSessionId == sessionId) {
                liveBroadcastVideoId = ""
                liveBroadcastTitle = ""
                liveBroadcastSessionId = 0L
            }
            status = if (language == "hi") "आपकी live class leave और attendance update हो गई।"
                else "You left the live class and attendance was updated."
        }
    }

    fun leaveLiveClass(item: JSONObject) {
        leaveLiveClassById(item.longAny("session_id", "sessionId"))
    }

    fun tutorErrorMessage(exception: Exception): String {
        val english = language != "hi"
        val detail = exception.message.orEmpty().lowercase()
        return when {
            exception is ApiFailure && exception.statusCode == 401 ->
                if (english) "Your session may have expired. Please sign in again."
                else "आपका सत्र समाप्त हो गया हो सकता है। कृपया फिर से लॉग इन करें।"
            exception is ApiFailure && exception.statusCode == 403 ->
                if (english) "You do not have access to this lesson or tutor session."
                else "आपको इस पाठ या ट्यूटर सत्र की अनुमति नहीं है।"
            exception is ApiFailure && exception.statusCode == 429 || "usage limit" in detail || "daily tutor" in detail ->
                if (english) "You have reached the tutor usage limit. Please try again later."
                else "ट्यूटर उपयोग की सीमा पूरी हो गई है। कृपया बाद में फिर प्रयास करें।"
            "too long" in detail ->
                if (english) "Please shorten your message and try again."
                else "कृपया अपना संदेश छोटा करके फिर भेजें।"
            exception is ApiFailure && exception.statusCode == 503 ->
                if (english) "The AI tutor is not enabled right now. Please try again later."
                else "AI ट्यूटर अभी चालू नहीं है। कृपया बाद में फिर प्रयास करें।"
            exception is ApiFailure && exception.statusCode >= 500 ->
                if (english) "The tutor service had a temporary error. Your message is ready to retry."
                else "AI ट्यूटर सेवा में अस्थायी समस्या आई। आपका संदेश फिर भेजने के लिए तैयार है।"
            detail.contains("tutor शुरू करने") ->
                if (english) "Open a lesson before starting the tutor."
                else "ट्यूटर शुरू करने से पहले पाठ खोलें।"
            exception is IOException ->
                if (english) "Could not reach the tutor. Check your connection and retry."
                else "ट्यूटर से संपर्क नहीं हो पाया। कनेक्शन जाँचकर फिर प्रयास करें।"
            else ->
                if (english) "The tutor could not complete this request. Please try again."
                else "ट्यूटर यह अनुरोध पूरा नहीं कर सका। कृपया फिर प्रयास करें।"
        }
    }

    fun isCurrentTutorScope(lessonId: Long, sessionId: Long? = null): Boolean {
        val legacyLessonScope = !structuredLessonMode && lessonId > 0L &&
            route == AppRoute.LESSON &&
            lesson.longAny("id", "lesson_id") == lessonId &&
            tutorScopeLessonId == lessonId
        val structuredArtifactScope = structuredLessonMode && route == AppRoute.LESSON &&
            structuredLessonArtifactId.isNotBlank() &&
            tutorScopeArtifactId == structuredLessonArtifactId
        if (!legacyLessonScope && !structuredArtifactScope) return false
        return sessionId == null || tutorSession.longAny("sessionId", "session_id") == sessionId
    }

    fun openTutorWithQuestion(questionId: Long) {
        val activeLessonId = lesson.longAny("id", "lesson_id")
        val activeArtifactId = if (structuredLessonMode && route == AppRoute.LESSON) {
            structuredLessonArtifactId.takeIf { it.isNotBlank() }
        } else null
        if (route != AppRoute.LESSON || (activeLessonId <= 0L && activeArtifactId == null)) return
        val activeLearningLanguage = learningContentLanguage
        tutorQuestionId = questionId
        tutorScopeLessonId = activeLessonId.takeIf { it > 0L } ?: 0L
        tutorScopeArtifactId = activeArtifactId.orEmpty()
        tutorOpen = true
        tutorMinimized = false
        tutorConnecting = true
        tutorAvailable = false
        tutorSession = JSONObject()
        tutorMessages = emptyList()
        tutorSendInFlight = false
        tutorHasOlderMessages = false
        tutorOlderBeforeId = null
        tutorLoadingOlderMessages = false
        error = ""
        runTask {
            try {
                val sessionRequest = JSONObject()
                    .put("courseId", currentCourseId)
                    .put("language", activeLearningLanguage)
                if (activeArtifactId != null) sessionRequest.put("artifactId", activeArtifactId)
                else sessionRequest.put("lessonId", activeLessonId)
                val createdSession = ApiClient.postObject("/api/v1/tutor/sessions", sessionRequest)
                if (!isCurrentTutorScope(activeLessonId)) return@runTask
                tutorSession = createdSession
                tutorAvailable = createdSession.optBoolean("available")
                if (tutorAvailable) {
                    val sessionId = createdSession.longAny("sessionId", "session_id")
                    val initial = ApiClient.getObject("/api/v1/tutor/sessions/" +
                        sessionId + "/messages?courseId=" + currentCourseId + "&limit=30")
                    if (!isCurrentTutorScope(activeLessonId, sessionId)) return@runTask
                    tutorMessages = initial.optJSONArray("items").objectItems()
                    tutorHasOlderMessages = initial.optBoolean("hasMore")
                    tutorOlderBeforeId = initial.opt("nextBeforeId")?.toString()?.toLongOrNull()
                    if (tutorOlderBeforeId == null) tutorHasOlderMessages = false
                } else {
                    tutorMessages = emptyList()
                    error = if (language == "hi") "इस पाठ के लिए AI Tutor अभी उपलब्ध नहीं है।"
                        else "AI tutor is not enabled for this lesson yet."
                }
            } catch (exception: Exception) {
                if (isCurrentTutorScope(activeLessonId)) {
                    tutorAvailable = false
                    error = tutorErrorMessage(exception)
                }
            } finally {
                if (isCurrentTutorScope(activeLessonId)) tutorConnecting = false
            }
        }
    }

    fun openTutor() = openTutorWithQuestion(0L)

    fun minimizeTutor() {
        tutorMinimized = true
        tutorOpen = true
    }

    fun restoreTutor() {
        tutorOpen = true
        tutorMinimized = false
    }

    fun retryTutorConnection() = openTutorWithQuestion(tutorQuestionId)

    fun startNewTutorChat() {
        if (busy || tutorConnecting || tutorSendInFlight || !tutorAvailable) return
        val activeLessonId = lesson.longAny("id", "lesson_id")
        val activeSessionId = tutorSession.longAny("sessionId", "session_id")
        if (!isCurrentTutorScope(activeLessonId, activeSessionId)) return
        val activeLearningLanguage = learningContentLanguage
        var expectedSessionId = activeSessionId
        tutorConnecting = true
        error = ""
        runTask {
            try {
                val activeArtifactId = if (structuredLessonMode) {
                    structuredLessonArtifactId.takeIf { it.isNotBlank() }
                } else null
                val newChatRequest = JSONObject()
                    .put("courseId", currentCourseId)
                    .put("language", activeLearningLanguage)
                    .put("newChat", true)
                if (activeArtifactId != null) newChatRequest.put("artifactId", activeArtifactId)
                else newChatRequest.put("lessonId", activeLessonId)
                val newSession = ApiClient.postObject("/api/v1/tutor/sessions", newChatRequest)
                if (!isCurrentTutorScope(activeLessonId, activeSessionId)) return@runTask
                tutorSession = newSession
                expectedSessionId = newSession.longAny("sessionId", "session_id")
                tutorAvailable = newSession.optBoolean("available")
                tutorMessages = emptyList()
                tutorHasOlderMessages = false
                tutorOlderBeforeId = null
                if (!tutorAvailable) {
                    error = if (language == "hi") "नई चैट बन गई, लेकिन AI Tutor अभी उपलब्ध नहीं है।"
                        else "A new chat was created, but the AI tutor is currently unavailable."
                }
            } catch (exception: Exception) {
                if (isCurrentTutorScope(activeLessonId, activeSessionId)) {
                    tutorAvailable = false
                    error = tutorErrorMessage(exception)
                }
            } finally {
                if (isCurrentTutorScope(activeLessonId, expectedSessionId)) tutorConnecting = false
            }
        }
    }

    fun loadOlderTutorMessages() {
        val activeLessonId = lesson.longAny("id", "lesson_id")
        val sessionId = tutorSession.longAny("sessionId", "session_id")
        val beforeId = tutorOlderBeforeId
        if (!isCurrentTutorScope(activeLessonId, sessionId) || beforeId == null ||
            !tutorHasOlderMessages || tutorLoadingOlderMessages) return
        error = ""
        tutorLoadingOlderMessages = true
        scope.launch {
            try {
                val olderPage = ApiClient.getObject(
                    "/api/v1/tutor/sessions/" + sessionId + "/messages?courseId=" + currentCourseId + "&limit=30&beforeId=" + beforeId
                )
                if (!isCurrentTutorScope(activeLessonId, sessionId)) return@launch
                val older = olderPage.optJSONArray("items").objectItems()
                tutorMessages = (older + tutorMessages).distinctBy { item ->
                    item.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                        ?: (item.textAny("role") + "|" + item.textAny("message") + "|" + item.optString("created_at"))
                }
                tutorHasOlderMessages = olderPage.optBoolean("hasMore")
                tutorOlderBeforeId = olderPage.opt("nextBeforeId")?.toString()?.toLongOrNull()
                if (tutorOlderBeforeId == null) tutorHasOlderMessages = false
            } catch (exception: Exception) {
                if (isCurrentTutorScope(activeLessonId, sessionId)) error = tutorErrorMessage(exception)
            } finally {
                if (isCurrentTutorScope(activeLessonId, sessionId)) tutorLoadingOlderMessages = false
            }
        }
    }

    suspend fun recoverTutorTurn(sessionId: Long, userMessage: String): JSONObject? {
        // Keep parity with the web client's in-house model recovery: a gateway timeout can
        // arrive before a slow model finishes and saves its reply to the tutor history.
        for (attempt in 0 until 46) {
            if (attempt > 0) delay(2000)
            val page = runCatching {
                ApiClient.getObject("/api/v1/tutor/sessions/" + sessionId + "/messages?courseId=" + currentCourseId + "&limit=30")
            }.getOrNull() ?: continue
            val items = page.optJSONArray("items").objectItems()
            var userIndex = -1
            for (index in items.indices.reversed()) {
                if (items[index].textAny("role").equals("USER", true) &&
                    items[index].textAny("message") == userMessage) {
                    userIndex = index
                    break
                }
            }
            if (userIndex >= 0 && items.drop(userIndex + 1).any {
                    it.textAny("role").equals("ASSISTANT", true)
                }) return page
        }
        return null
    }

    fun applyTutorMessagePage(page: JSONObject) {
        tutorMessages = page.optJSONArray("items").objectItems()
        tutorHasOlderMessages = page.optBoolean("hasMore")
        tutorOlderBeforeId = page.opt("nextBeforeId")?.toString()?.toLongOrNull()
        if (tutorOlderBeforeId == null) tutorHasOlderMessages = false
    }

    fun sendTutorMessage(message: String, mode: String) {
        if (busy || tutorSendInFlight || message.isBlank()) return
        val activeLessonId = lesson.longAny("id", "lesson_id")
        val sessionId = tutorSession.longAny("sessionId", "session_id")
        if (sessionId <= 0L) {
            error = if (language == "hi") "ट्यूटर सत्र तैयार नहीं है। फिर से जोड़ें।"
                else "The tutor session is not ready. Reconnect and try again."
            return
        }
        if (!isCurrentTutorScope(activeLessonId, sessionId)) return
        val activeQuestionId = tutorQuestionId
        val activeLearningLanguage = learningContentLanguage
        // Render the user's turn immediately, as the web tutor does, then reconcile with
        // persisted server history after the model responds.
        val previousMessages = tutorMessages
        val optimisticMessage = JSONObject()
            .put("clientId", "pending-" + System.currentTimeMillis())
            .put("role", "USER")
            .put("mode", mode)
            .put("message", message)
            .put("created_at", System.currentTimeMillis())
        tutorMessages = previousMessages + optimisticMessage
        tutorSendInFlight = true
        error = ""
        scope.launch {
            try {
                try {
                    ApiClient.postObject("/api/v1/tutor/sessions/" + sessionId + "/messages?courseId=" + currentCourseId,
                        JSONObject().put("message", message).put("mode", mode).put("questionId", activeQuestionId)
                            .put("language", activeLearningLanguage))
                    if (!isCurrentTutorScope(activeLessonId, sessionId)) return@launch
                    val latestPage = ApiClient.getObject("/api/v1/tutor/sessions/" + sessionId + "/messages?courseId=" + currentCourseId + "&limit=30")
                    if (!isCurrentTutorScope(activeLessonId, sessionId)) return@launch
                    applyTutorMessagePage(latestPage)
                } catch (exception: Exception) {
                    // Do not wait for a recoverable turn on a definite authorization or
                    // validation error. Network/server failures are reconciled against history.
                    if (!isCurrentTutorScope(activeLessonId, sessionId)) return@launch
                    if (exception is ApiFailure &&
                        exception.statusCode in 400..499 &&
                        exception.statusCode != 408 &&
                        exception.statusCode != 429) {
                        tutorMessages = previousMessages
                        throw exception
                    }
                    val recoveredPage = recoverTutorTurn(sessionId, message)
                    if (!isCurrentTutorScope(activeLessonId, sessionId)) return@launch
                    if (recoveredPage != null) {
                        applyTutorMessagePage(recoveredPage)
                    } else {
                        tutorMessages = previousMessages
                        throw exception
                    }
                }
            } catch (exception: Exception) {
                if (isCurrentTutorScope(activeLessonId, sessionId)) {
                    tutorMessages = previousMessages
                    error = tutorErrorMessage(exception)
                }
            } finally {
                if (isCurrentTutorScope(activeLessonId, sessionId)) tutorSendInFlight = false
            }
        }
    }

    fun openRecording(item: JSONObject) {
        selectedRecording = JSONObject(item.toString())
        route = AppRoute.RECORDING_PLAYER
        runTask {
            val id = item.longAny("recorded_class_id", "recordingId", "id")
            if (id <= 0L) throw IOException("Recording की पहचान नहीं मिली।")
            if (offlineVideoStore.completedFileForRecording(id) != null) {
                selectedRecording = offlineVideoStore.recording(id) ?: JSONObject(item.toString())
                route = AppRoute.RECORDING_PLAYER
                return@runTask
            }
            val details = ApiClient.getObject("/api/v1/learning/recorded-classes/" + id + "?courseId=" + currentCourseId)
            for (key in listOf("download_resource_id", "download_assignment_id", "download_allowed",
                "download_sha256", "media_type", "file_size_bytes")) {
                if (item.has(key) && !item.isNull(key)) details.put(key, item.opt(key))
            }
            selectedRecording = details
            route = AppRoute.RECORDING_PLAYER
        }
    }

    fun saveRecordingProgress(positionSeconds: Long, watchedSeconds: Long, completed: Boolean) {
        val id = selectedRecording.longAny("recorded_class_id", "recordingId", "id")
        if (offlineVideoStore.completedFileForRecording(id) != null) {
            offlineVideoStore.savePlaybackProgress(id, positionSeconds, watchedSeconds, completed)
            recordedClasses = recordedClasses.map { row ->
                if (row.longAny("recorded_class_id", "recordingId", "id") == id) JSONObject(row.toString())
                    .put("last_position_seconds", positionSeconds).put("watched_seconds", watchedSeconds).put("completed", completed)
                else row
            }
            scope.launch {
                try {
                    ApiClient.putObject("/api/v1/learning/recorded-classes/" + id + "/progress?courseId=" + currentCourseId,
                        JSONObject().put("positionSeconds", positionSeconds.coerceAtLeast(0))
                            .put("watchedSeconds", watchedSeconds.coerceAtLeast(0)).put("completed", completed))
                    offlineVideoStore.markProgressSynced(id)
                } catch (_: Exception) { /* keep durable local progress for next connectivity */ }
            }
            return
        }
        runTask {
            ApiClient.putObject("/api/v1/learning/recorded-classes/" + id + "/progress?courseId=" + currentCourseId,
                JSONObject().put("positionSeconds", positionSeconds.coerceAtLeast(0))
                    .put("watchedSeconds", watchedSeconds.coerceAtLeast(0)).put("completed", completed))
            recordedClasses = recordedClasses.map { row ->
                if (row.longAny("recorded_class_id", "recordingId", "id") == id) {
                    JSONObject(row.toString()).put("last_position_seconds", positionSeconds)
                        .put("watched_seconds", watchedSeconds).put("completed", completed)
                } else row
            }
        }
    }

    fun saveRecordingProgressAndBack(positionSeconds: Long, watchedSeconds: Long, completed: Boolean) {
        val id = selectedRecording.longAny("recorded_class_id", "recordingId", "id")
        if (offlineVideoStore.completedFileForRecording(id) != null) {
            offlineVideoStore.savePlaybackProgress(id, positionSeconds, watchedSeconds, completed)
            route = AppRoute.CLASSES
            scope.launch {
                try {
                    ApiClient.putObject("/api/v1/learning/recorded-classes/" + id + "/progress?courseId=" + currentCourseId,
                        JSONObject().put("positionSeconds", positionSeconds.coerceAtLeast(0))
                            .put("watchedSeconds", watchedSeconds.coerceAtLeast(0)).put("completed", completed))
                    offlineVideoStore.markProgressSynced(id)
                } catch (_: Exception) { /* sync after connectivity returns */ }
            }
            return
        }
        runTask {
            ApiClient.putObject("/api/v1/learning/recorded-classes/" + id + "/progress?courseId=" + currentCourseId,
                JSONObject().put("positionSeconds", positionSeconds.coerceAtLeast(0))
                    .put("watchedSeconds", watchedSeconds.coerceAtLeast(0)).put("completed", completed))
            recordedClasses = recordedClasses.map { row ->
                if (row.longAny("recorded_class_id", "recordingId", "id") == id) {
                    JSONObject(row.toString()).put("last_position_seconds", positionSeconds)
                        .put("watched_seconds", watchedSeconds).put("completed", completed)
                } else row
            }
            route = AppRoute.CLASSES
        }
    }

    fun openResources(subjectCode: String = "ALL") {
        resourceSubjectFilter = subjectCode.ifBlank { "ALL" }
        documents = emptyList()
        route = AppRoute.RESOURCES
        runTask {
            val local = resourceStore.downloadedDocuments()
            val online = runCatching {
                if (currentCourseId <= 0L) throw IOException("Select a primary course first.")
                val courseQuery = "&courseId=" + currentCourseId
                ApiClient.getArray("/api/v1/learning/documents?language=" + learningContentLanguage + courseQuery).objectItems()
            }.getOrElse {
                status = "ऑफ़लाइन: केवल इस डिवाइस पर पहले डाउनलोड की गई सामग्री दिखाई जा रही है।"
                emptyList()
            }
            val combined = (online + local).distinctBy { it.optLongAny("document_id", "id") }
                .filter { it.textAny("language").isBlank() || it.textAny("language") == learningContentLanguage }
                .filter { currentCourseId <= 0L || it.optLongAny("course_id", "courseId") <= 0L || it.optLongAny("course_id", "courseId") == currentCourseId }
            documents = combined
            route = AppRoute.RESOURCES
        }
    }

    suspend fun loadPage(page: Int, forceRefresh: Boolean = false) {
        val documentId = selectedDocument.optLongAny("document_id", "id")
        val pageCount = selectedDocument.optInt("page_count",
            (selectedDocument.optInt("page_end", 1) - selectedDocument.optInt("page_start", 1) + 1).coerceAtLeast(1))
        if (documentId <= 0L || page < 1 || page > pageCount) throw IOException("यह पृष्ठ उपलब्ध नहीं है।")
        documentPage = page
        documentImage = null
        if (forceRefresh) resourceStore.removePage(documentId, page)
        val cachedPage = if (forceRefresh) null else resourceStore.readPage(documentId, page)
        val bytes = cachedPage ?: ApiClient.getBytes(
            "/api/v1/learning/documents/" + documentId + "/pages/" + page + "?courseId=" + currentCourseId
        ).also { resourceStore.savePage(documentId, page, it) }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("पृष्ठ की छवि पढ़ी नहीं जा सकी।")
        documentImage = bitmap.asImageBitmap()
        runCatching {
            ApiClient.putObject("/api/v1/learning/documents/" + documentId + "/progress?courseId=" + currentCourseId,
                JSONObject().put("lastPage", page))
        }
    }

    fun openDocument(document: JSONObject) {
        documentFullscreen = false
        documentThumbnailImages = emptyMap()
        documentThumbnailRequests = emptySet()
        runTask {
            selectedDocument = JSONObject(document.toString())
            documentPage = document.optInt("last_page", 1).coerceAtLeast(1)
            loadPage(documentPage)
            route = AppRoute.DOCUMENT_READER
        }
    }

    fun openAssignedLearningDocument(documentId: Long) {
        if (documentId <= 0L) {
            error = if (language == "hi") "यह PDF पहचान में नहीं आई।" else "This PDF could not be identified."
            return
        }
        documentFullscreen = false
        documentThumbnailImages = emptyMap()
        documentThumbnailRequests = emptySet()
        runTask {
            selectedDocument = ApiClient.getObject("/api/v1/learning/documents/" + documentId + "?courseId=" + currentCourseId)
            documentPage = selectedDocument.optInt("last_page", 1).coerceAtLeast(1)
            loadPage(documentPage)
            route = AppRoute.DOCUMENT_READER
        }
    }

    fun retryDocumentPage() {
        val page = documentPage
        runTask { loadPage(page, forceRefresh = true) }
    }

    fun loadDocumentThumbnails(pages: List<Int>) {
        val documentId = selectedDocument.optLongAny("document_id", "id")
        val pageCount = selectedDocument.optInt("page_count",
            (selectedDocument.optInt("page_end", 1) - selectedDocument.optInt("page_start", 1) + 1).coerceAtLeast(1))
        if (documentId <= 0L || pageCount <= 0) return
        val requested = pages.distinct().filter { it in 1..pageCount }
        documentThumbnailImages = documentThumbnailImages.filterKeys { it in requested }
        val pendingPages = requested.filter { pageNumber ->
        !documentThumbnailImages.containsKey(pageNumber) &&
            "$documentId:$pageNumber" !in documentThumbnailRequests
    }
    if (pendingPages.isEmpty()) return
    val pendingKeys = pendingPages.map { "$documentId:$it" }.toSet()
    documentThumbnailRequests = documentThumbnailRequests + pendingKeys
    scope.launch {
        try {
            val firstPage = pendingPages.minOrNull() ?: return@launch
            val lastPage = pendingPages.maxOrNull() ?: return@launch
            val batch = ApiClient.getObject(
                "/api/v1/learning/documents/" + documentId + "/pages" +
                    "?startPage=" + firstPage + "&limit=" + (lastPage - firstPage + 1) +
                    "&rendition=thumbnail"
            )
            val returnedPages = batch.optJSONArray("items")?.objectItems().orEmpty()
            returnedPages.forEach { item ->
                val pageNumber = item.optInt("pageNumber", 0)
                if (pageNumber !in pendingPages) return@forEach
                val encoded = item.optString("contentBase64")
                if (encoded.isBlank()) return@forEach
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = 2
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (bitmap != null && selectedDocument.optLongAny("document_id", "id") == documentId &&
                    pageNumber in ((documentPage - 4).coerceAtLeast(1)..(documentPage + 4).coerceAtMost(pageCount))) {
                    documentThumbnailImages = documentThumbnailImages + (pageNumber to bitmap.asImageBitmap())
                }
            }
        } catch (_: Exception) {
            // Keep thumbnail placeholders; main-page navigation stays independently usable.
        } finally {
            documentThumbnailRequests = documentThumbnailRequests - pendingKeys
        }
    }
    }

    fun downloadDocument(document: JSONObject) {
        runTask {
            val doc = JSONObject(document.toString())
            val id = doc.optLongAny("document_id", "id")
            val count = doc.optInt("page_count",
                (doc.optInt("page_end", 1) - doc.optInt("page_start", 1) + 1).coerceAtLeast(1))
            if (id <= 0L || count <= 0) throw IOException("डाउनलोड की जानकारी उपलब्ध नहीं है।")
            resourceStore.saveDocument(doc)
            com.quantaedge.android.data.ProtectedResourceDownloadWorker.enqueue(context, resourceOwner, id)
            status = "सुरक्षित डाउनलोड बैकग्राउंड में शुरू हुआ। प्रगति देखने के लिए लाइब्रेरी रिफ्रेश करें।"
            documents = documents.map { if (it.optLongAny("document_id", "id") == id) doc else it }
        }
    }

    fun removeOfflineDownload(document: JSONObject) {
        runTask {
            val id = document.optLongAny("document_id", "id")
            if (id <= 0L) throw IOException("पुस्तक की पहचान नहीं मिली।")
            val uniqueWorkName = "qe-resource-" + resourceOwner.take(16) + "-" + id
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(uniqueWorkName)
            withContext(Dispatchers.IO) { resourceStore.removeOfflineCopy(id) }
            val courseQuery = if (currentCourseId > 0L) "&courseId=" + currentCourseId else ""
            val online = runCatching {
                ApiClient.getArray("/api/v1/learning/documents?language=" + learningContentLanguage + courseQuery).objectItems()
            }.getOrDefault(emptyList())
            documents = (online + resourceStore.downloadedDocuments())
                .distinctBy { it.optLongAny("document_id", "id") }
                .filter { it.textAny("language").isBlank() || it.textAny("language") == learningContentLanguage }
                .filter { currentCourseId <= 0L || it.optLongAny("course_id", "courseId") <= 0L || it.optLongAny("course_id", "courseId") == currentCourseId }
            resourceDownloadStates.remove(id)
            status = "इस डिवाइस से offline copy हटाई गई। Server पर मूल पुस्तक नहीं बदली गई।"
        }
    }

    fun saveLessonAnswer(question: JSONObject, answer: String) {
        runTask {
            val id = question.longAny("id", "questionId", "question_id")
            if (id <= 0L) throw IOException("प्रश्न की पहचान नहीं मिली।")
            val result = ApiClient.postObject(
                "/api/v1/learning/questions/" + id + "/answer?courseId=" + currentCourseId + "&language=" + learningContentLanguage,
                JSONObject().put("answer", answer)
            )
            val feedback = result.textAny("feedback").ifBlank {
                if (result.isNull("correct")) "उत्तर सुरक्षित हुआ; मूल्यांकन बाकी है।"
                else if (result.optBoolean("correct")) "सही उत्तर।"
                else "उत्तर सुरक्षित हुआ। दोबारा समझकर प्रयास करें।"
            }
            val answerKey = id.toString()
            val hasGrade = result.has("correct") && !result.isNull("correct")
            lessonAnswerLocks[answerKey] = com.quantaedge.android.domain.LessonAnswerPolicy.shouldLock(
                if (hasGrade) result.optBoolean("correct") else null
            )
            val explanation = result.textAny("explanation")
            feedbacks[answerKey] = if (explanation.isNotBlank()) {
                feedback + "\n\n" + (if (language == "hi") "व्याख्या: " else "Explanation: ") + explanation
            } else feedback
            lesson = ApiClient.getObject("/api/v1/learning/lessons/" + lesson.longAny("id") + "?courseId=" + currentCourseId + "&language=" + learningContentLanguage)
        }
    }

    fun savePracticeAnswer(question: JSONObject, answer: String, onSaved: (Boolean) -> Unit = {}) {
        runTask {
            val questionId = question.longAny("id", "questionId", "question_id")
            val sessionId = practice.longAny("sessionId", "session_id")
            if (questionId <= 0L || sessionId <= 0L) throw IOException("Practice session की जानकारी अधूरी है।")
            val response = ApiClient.postObject(
                "/api/v1/learning/questions/" + questionId + "/answer?courseId=" + currentCourseId + "&language=" + learningContentLanguage,
                JSONObject().put("answer", answer).put("practiceSessionId", sessionId)
            )
            val feedback = response.textAny("feedback").ifBlank {
                if (response.isNull("correct")) "उत्तर सुरक्षित हुआ; मूल्यांकन बाकी है।"
                else if (response.optBoolean("correct")) "सही उत्तर।"
                else "उत्तर सही नहीं था। फिर प्रयास करें।"
            }
            val explanation = response.textAny("explanation")
            feedbacks[questionId.toString()] = if (explanation.isNotBlank()) {
                feedback + "\n\n" + (if (language == "hi") "व्याख्या: " else "Explanation: ") + explanation
            } else feedback
            val refreshedPractice = ApiClient.getObject("/api/v1/learning/practice/sessions/" + sessionId +
                "?courseId=" + currentCourseId + "&language=" + learningContentLanguage)
            practice = refreshedPractice
            val refreshedQuestion = refreshedPractice.optJSONArray("questions")?.objectItems()
                ?.firstOrNull { it.longAny("id", "questionId", "question_id") == questionId }
            val isAnswered = refreshedQuestion?.optBoolean("answered") == true
            val hasGrade = refreshedQuestion?.let { it.has("lastCorrect") && !it.isNull("lastCorrect") } == true
            val attempts = refreshedQuestion?.optInt("attemptCount", 0) ?: 0
            onSaved(isAnswered || (!hasGrade && attempts > 0))
        }
    }

    fun saveDiagnosticAnswer(question: JSONObject, answer: String) {
        runTask {
            val attemptId = diagnostic.longAny("attemptId", "attempt_id")
            val questionId = question.longAny("id", "questionId", "question_id")
            val response = ApiClient.postObject(
                "/api/v1/diagnostic/attempts/" + attemptId + "/answers/" + questionId + "?courseId=" + currentCourseId,
                JSONObject().put("answer", answer)
            )
            val feedback = response.textAny("feedback").ifBlank { "उत्तर सुरक्षित हुआ।" }
            val explanation = response.textAny("explanation")
            feedbacks[questionId.toString()] = if (explanation.isNotBlank()) {
                feedback + "\n\n" + (if (language == "hi") "व्याख्या: " else "Explanation: ") + explanation
            } else feedback
            diagnostic = ApiClient.getObject("/api/v1/diagnostic?courseId=" + currentCourseId)
        }
    }

    fun submitDiagnostic() {
        runTask {
            val id = diagnostic.longAny("attemptId", "attempt_id")
            ApiClient.postObject("/api/v1/diagnostic/attempts/" + id + "/submit?courseId=" + currentCourseId)
            diagnostic = ApiClient.getObject("/api/v1/diagnostic")
            recommendation = runCatching { ApiClient.getObject("/api/v1/recommendations/next?courseId=" + currentCourseId) }.getOrDefault(JSONObject())
            status = "Diagnostic पूरा हुआ। आपकी अगली सीख सर्वर के डेटा के आधार पर दिखाई जाएगी।"
        }
    }

    suspend fun persistPendingAssessmentAnswers(
        attemptSnapshot: JSONObject,
        pendingAnswersByQuestion: Map<String, String>
    ) {
        val deletedQuestionIds = attemptSnapshot.optJSONArray("questions")?.objectItems()
            ?.filter { it.optBoolean("isDeletedQuestion") }
            ?.map { it.longAny("attemptQuestionId", "attempt_question_id").toString() }
            ?.toSet().orEmpty()
        val safePendingAnswers = pendingAnswersByQuestion.filterKeys { it !in deletedQuestionIds }
        if (attemptSnapshot.optBoolean("offlineMode")) {
            withContext(Dispatchers.IO) {
                offlineAssessmentStore.saveAttempt(attemptSnapshot, safePendingAnswers, "DRAFT")
            }
            return
        }
        if (safePendingAnswers.isEmpty()) return
        val attemptId = attemptSnapshot.longAny("attempt_id", "attemptId", "id")
        val courseId = attemptSnapshot.longAny("course_id", "courseId", "program_id")
            .takeIf { it > 0L } ?: currentCourseId
        if (attemptId <= 0L || courseId <= 0L) {
            throw IOException("The active test could not be saved because its course or attempt identity is missing.")
        }
        val payload = JSONArray()
        safePendingAnswers.forEach { (rawQuestionId, answer) ->
            val questionId = rawQuestionId.toLongOrNull()
                ?: throw IOException("One of the pending test answers has an invalid question ID.")
            payload.put(JSONObject().put("attemptQuestionId", questionId).put("answer", answer))
        }
        ApiClient.putObject(
            "/api/v1/learning/assessment-attempts/" + attemptId + "/answers?courseId=" + courseId,
            JSONObject().put("answers", payload)
        )
    }

    fun saveAssessmentAnswer(question: JSONObject, answer: String, onSaved: () -> Unit = {}) {
        runTask {
            val attemptId = assessmentAttempt.longAny("attempt_id", "attemptId", "id")
            val questionId = question.longAny("attemptQuestionId", "attempt_question_id")
            if (assessmentAttempt.optBoolean("offlineMode")) {
                val copy = answers.toMutableMap().apply { put(questionId.toString(), answer) }
                withContext(Dispatchers.IO) {
                    offlineAssessmentStore.saveAttempt(assessmentAttempt, copy, "DRAFT")
                }
                feedbacks[questionId.toString()] = "उत्तर इस device पर encrypted सुरक्षित है।"
                onSaved()
                return@runTask
            }
            val attemptCourseId = assessmentAttempt.longAny("course_id", "courseId", "program_id")
                .takeIf { it > 0L } ?: currentCourseId
            if (attemptCourseId < 1L) throw IOException("इस test का enrolled course नहीं मिला।")
            ApiClient.putObject(
                "/api/v1/learning/assessment-attempts/" + attemptId + "/answers/" + questionId +
                    "?courseId=" + attemptCourseId,
                JSONObject().put("answer", answer)
            )
            feedbacks[questionId.toString()] = "उत्तर सर्वर पर सुरक्षित है।"
            onSaved()
        }
    }

    fun submitAssessment() {
        runTask {
            val id = assessmentAttempt.longAny("attempt_id", "attemptId", "id")
            val attemptCourseId = assessmentAttempt.longAny("course_id", "courseId", "program_id")
                .takeIf { it > 0L } ?: currentCourseId
            if (attemptCourseId < 1L) throw IOException("इस test का enrolled course नहीं मिला।")
            // Purge any stale local response for a now-deleted item before offline queueing or submission.
            val deletedQuestionIds = assessmentAttempt.optJSONArray("questions")?.objectItems()
                ?.filter { it.optBoolean("isDeletedQuestion") }
                ?.map { it.longAny("attemptQuestionId", "attempt_question_id").toString() }
                ?.toSet().orEmpty()
            deletedQuestionIds.forEach { answers.remove(it) }
            val safeAnswers = answers.toMap()
            if (assessmentAttempt.optBoolean("offlinePendingSync")) {
                val localRecord = withContext(Dispatchers.IO) { offlineAssessmentStore.recordForAttempt(id) }
                val state = localRecord?.optString("state")
                val catalog = localRecord?.optJSONObject("catalogueItem") ?: JSONObject()
                if (state == "SYNC_ERROR") {
                    val refreshed = ApiClient.postObject(
                        "/api/v1/learning/assessment-attempts/" + id +
                            "/offline-package-token?courseId=" + attemptCourseId
                    )
                    val token = refreshed.textAny("offlinePackageToken")
                    if (token.isBlank()) throw IOException("Server ने protected offline token refresh नहीं किया।")
                    assessmentAttempt.put("offlinePackageToken", token)
                }
                withContext(Dispatchers.IO) {
                    offlineAssessmentStore.saveAttempt(
                        assessmentAttempt,
                        safeAnswers,
                        "QUEUED",
                        catalog
                    )
                }
                OfflineAssessmentSyncWorker.enqueue(context.applicationContext, resourceOwner)
                status = "Offline answers sync queue में हैं। Result server grading के बाद मिलेगा।"
                return@runTask
            }
            if (assessmentAttempt.optBoolean("offlineMode")) {
                val queued = JSONObject(assessmentAttempt.toString()).put("offlinePendingSync", true)
                withContext(Dispatchers.IO) {
                    offlineAssessmentStore.saveAttempt(queued, safeAnswers, "QUEUED")
                }
                assessmentAttempt = queued
                OfflineAssessmentSyncWorker.enqueue(context.applicationContext, resourceOwner)
                status = "उत्तर इस device पर encrypted सुरक्षित हैं। Internet उपलब्ध होने पर server पर sync होंगे; अभी कोई स्थानीय score नहीं दिखाया जाएगा।"
                return@runTask
            }
            // Save every in-session edit, including the final question, in one transaction
            // before the server locks and grades the attempt. The same helper protects Back navigation.
            persistPendingAssessmentAnswers(assessmentAttempt, safeAnswers)
            assessmentAttempt = ApiClient.postObject(
                "/api/v1/learning/assessment-attempts/" + id + "/submit?courseId=" + attemptCourseId
            )
            route = AppRoute.ASSESSMENT_ATTEMPT
            if (assessmentAttempt.optBoolean("resultReleased")) {
                runCatching { loadAssessmentResultsData() }
            }
            status = if (assessmentAttempt.optBoolean("resultReleased")) {
                "टेस्ट जमा हुआ और परिणाम जारी है।"
            } else {
                "टेस्ट जमा हुआ। लिखित उत्तरों के मूल्यांकन के बाद परिणाम उपलब्ध होगा।"
            }
        }
    }

    fun refreshParentData() {
        runTask {
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
        }
    }

    fun openStudentProfile() {
        route = AppRoute.PROFILE
        studentBillingAddressesLoading = true
        runTask {
            ApiClient.setWorkspace("STUDENT")
            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
            studentProfile.textAny("language", "learningLanguage", "learning_language")
                .trim().lowercase().takeIf { it == "hi" || it == "en" }?.let { savedLanguage ->
                    learningLanguage = savedLanguage
                    preferences.edit().putString("contentLanguage", savedLanguage).apply()
                }
            try {
                setBillingAddresses("STUDENT", fetchBillingAddresses("STUDENT"))
            } catch (exception: Exception) {
                setBillingAddressError("STUDENT", exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing addresses load नहीं हो सके।" else "Billing addresses could not be loaded.")
            } finally {
                studentBillingAddressesLoading = false
            }
            route = AppRoute.PROFILE
        }
    }

    fun openAccountLifecycle() {
        route = AppRoute.ACCOUNT_LIFECYCLE
        runTask {
            ApiClient.setWorkspace("STUDENT")
            accountLifecycle = ApiClient.getObject("/api/v1/account/me/lifecycle")
            route = AppRoute.ACCOUNT_LIFECYCLE
        }
    }

    fun refreshAccountLifecycle() {
        runTask {
            accountLifecycle = ApiClient.getObject("/api/v1/account/me/lifecycle")
        }
    }

    fun requestAdultVerificationReview() {
        runTask {
            ApiClient.postObject("/api/v1/account/me/adult-verification-request",
                JSONObject().put("consentAccepted", true))
            accountLifecycle = ApiClient.getObject("/api/v1/account/me/lifecycle")
            status = if (language == "hi") "सत्यापन अनुरोध भेज दिया गया।" else "Verification request sent."
        }
    }

    fun requestLearnerConversionOtp(mobile: String, onRequested: (String?) -> Unit) {
        runTask {
            val response = ApiClient.postObject("/api/v1/auth/learner-transition/request-otp",
                JSONObject().put("mobile", mobile.trim()).put("consentAccepted", true))
            val devCode = response.optString("devCode").takeIf { it.isNotBlank() && it != "null" }
            onRequested(devCode)
            status = if (language == "hi") "OTP भेज दिया गया।" else "OTP requested."
        }
    }

    fun completeLearnerConversion(mobile: String, otp: String, password: String) {
        runTask {
            ApiClient.postObject("/api/v1/auth/verify-otp",
                JSONObject().put("mobile", mobile.trim()).put("otp", otp.trim())
                    .put("purpose", "LEARNER_TRANSITION").put("password", password))
            refreshUser()
            status = if (language == "hi") "Independent learner account तैयार है।" else "Independent learner account is ready."
        }
    }

    fun requestParentEligibilityReview() {
        runTask {
            ApiClient.postObject("/api/v1/account/me/parent-eligibility-request",
                JSONObject().put("consentAccepted", true))
            accountLifecycle = ApiClient.getObject("/api/v1/account/me/lifecycle")
            status = if (language == "hi") "Parent eligibility अनुरोध भेज दिया गया।" else "Parent eligibility request sent."
        }
    }

    fun transitionToParentAccount() {
        runTask {
            ApiClient.postObject("/api/v1/account/me/transition-to-parent",
                JSONObject().put("confirmParentTransition", true))
            runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
            ApiClient.clearSession()
            preferences.edit().remove("institutionCode")
                .remove("institutionDisplayName")
                .remove("institutionBrandingVersion")
                .apply()
            institutionBrandIdentity = null
            themeController.clearInstitutionTheme()
            institutionBrandResolutionPending = launchTenantCode != null
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState(stateOwnerKey + ":" + savedRoute.name)
                saveableStateHolder.removeState("anonymous:" + savedRoute.name)
            }
            auth = JSONObject()
            studentProfile = JSONObject()
            studentPrograms = emptyList()
            studentProgramsLoadFailed = false
            courseProgress = emptyMap()
            studentTextbookDocuments = emptyList()
            studentTextbookDocumentsLoadFailed = false
            accountLifecycle = JSONObject()
            route = AppRoute.WELCOME
            loginMode = "PARENT"
            status = if (language == "hi") "अब अपने parent account से sign in करें।" else "Sign in to your parent account."
        }
    }

    fun saveStudentProfile(body: JSONObject) {
        runTask {
            val profile = ApiClient.putObject("/api/v1/students/me/profile", body)
            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
            studentProfile.textAny("language", "learningLanguage", "learning_language")
                .trim().lowercase().takeIf { it == "hi" || it == "en" }?.let { savedLanguage ->
                    learningLanguage = savedLanguage
                    preferences.edit().putString("contentLanguage", savedLanguage).apply()
                }
            auth = JSONObject(auth.toString()).put("displayName", profile.textAny("display_name", "displayName"))
            status = "छात्र प्रोफ़ाइल सुरक्षित हो गई।"
            route = AppRoute.PROFILE
        }
    }

    fun saveStudentPhoto(dataUrl: String) {
        runTask {
            ApiClient.putObject("/api/v1/students/me/profile-photo",
                JSONObject().put("profileImageDataUrl", dataUrl))
            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
            status = "प्रोफ़ाइल फोटो सुरक्षित हो गई।"
        }
    }

    fun removeStudentPhoto() {
        runTask {
            ApiClient.deleteObject("/api/v1/students/me/profile-photo")
            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
            status = if (language == "hi") "प्रोफ़ाइल फ़ोटो हटा दी गई।" else "Profile photo removed."
        }
    }

    fun openProgress() {
        route = AppRoute.PROGRESS
        runTask {
            if (currentCourseId <= 0L) refreshStudentPrograms()
            if (currentCourseId <= 0L) {
                if (studentHasNoCourses()) {
                    progressData = JSONObject()
                    route = AppRoute.PROGRESS
                    return@runTask
                }
                throw IOException("Choose an enrolled course to view its report.")
            }
            progressData = ApiClient.getObject("/api/v1/students/me?courseId=" + currentCourseId)
            loadProgressCertificateData(progressData)
            route = AppRoute.PROGRESS
        }
    }

        fun openParentProfile() {
        route = AppRoute.PARENT_PROFILE
        parentBillingAddressesLoading = true
        runTask {
            ApiClient.setWorkspace("PARENT")
            parentProfile = ApiClient.getObject("/api/v1/guardians/profile")
            try {
                setBillingAddresses("PARENT", fetchBillingAddresses("PARENT"))
            } catch (exception: Exception) {
                setBillingAddressError("PARENT", exception.message?.takeIf { it.isNotBlank() }
                    ?: if (language == "hi") "Billing addresses load नहीं हो सके।" else "Billing addresses could not be loaded.")
            } finally {
                parentBillingAddressesLoading = false
            }
            route = AppRoute.PARENT_PROFILE
        }
    }

    fun saveParentProfile(body: JSONObject) {
        runTask {
            parentProfile = ApiClient.putObject("/api/v1/guardians/profile", body)
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            status = "अभिभावक प्रोफ़ाइल सुरक्षित हो गई।"
            route = AppRoute.PARENT_HOME
        }
    }

    fun saveParentPhoto(dataUrl: String) {
        runTask {
            ApiClient.putObject("/api/v1/guardians/profile-photo",
                JSONObject().put("profileImageDataUrl", dataUrl))
            parentProfile = ApiClient.getObject("/api/v1/guardians/profile")
            status = "अभिभावक की प्रोफ़ाइल फोटो सुरक्षित हो गई।"
        }
    }

    fun removeParentPhoto() {
        runTask {
            ApiClient.deleteObject("/api/v1/guardians/profile-photo")
            parentProfile = ApiClient.getObject("/api/v1/guardians/profile")
            status = if (language == "hi") "अभिभावक की प्रोफ़ाइल फ़ोटो हटा दी गई।" else "Parent profile photo removed."
        }
    }

    fun viewParentCertificate(childId: Long, courseId: Long, certificateId: Long) {
        runTask {
            if (childId <= 0L || courseId <= 0L || certificateId <= 0L) throw IOException("Choose the child's course before opening a certificate.")
            val bytes = withContext(Dispatchers.IO) {
                ApiClient.getBytes("/api/v1/guardians/children/" + childId + "/certificates/" +
                    certificateId + "/view?courseId=" + courseId + "&format=pdf")
            }
            if (bytes.isEmpty()) throw IOException("The server returned an empty certificate file.")
            val directory = java.io.File(context.cacheDir, "certificates")
            if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not prepare certificate preview.")
            val file = java.io.File(directory, "child-certificate-" + childId + "-certificate-" + certificateId + ".pdf")
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", file
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/pdf")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(android.content.Intent.createChooser(
                intent, if (language == "hi") "प्रमाणपत्र देखें" else "View certificate"
            ))
        }
    }

    fun downloadParentCertificate(childId: Long, courseId: Long, certificateId: Long, format: String) {
        runTask {
            if (childId <= 0L || courseId <= 0L || certificateId <= 0L) throw IOException("Choose the child's course before downloading a certificate.")
            if (format != "pdf" && format != "png") throw IOException("Choose PDF or PNG.")
            val bytes = withContext(Dispatchers.IO) {
                ApiClient.getBytes("/api/v1/guardians/children/" + childId + "/certificates/" +
                    certificateId + "/download?courseId=" + courseId + "&format=" + format)
            }
            if (bytes.isEmpty()) throw IOException("The server returned an empty certificate file.")
            pendingCertificateBytes = bytes
            pendingCertificateFilename = "child-$childId-certificate-$certificateId.$format"
            if (format == "pdf") resultCertificatePdfLauncher.launch(pendingCertificateFilename)
            else resultCertificatePngLauncher.launch(pendingCertificateFilename)
        }
    }

    fun openCreateChild() {
        route = AppRoute.PARENT_CHILD_CREATE
        error = ""
    }

    fun createChild(name: String, classCode: String, childLanguage: String, username: String, password: String, consent: Boolean) {
        runTask {
            ApiClient.postObject("/api/v1/guardians/children",
                JSONObject()
                    .put("displayName", name.trim())
                    .put("classCode", classCode)
                    .put("language", childLanguage)
                    .put("username", username.trim())
                    .put("password", password)
                    .put("consentAccepted", consent))
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            status = "छात्र प्रोफ़ाइल बन गई। उसके login credentials सुरक्षित रखें।"
            route = AppRoute.PARENT_HOME
        }
    }

    fun openArchivedChildren() {
        parentSection = "children"
        archivedChildren = emptyList()
        route = AppRoute.PARENT_CHILD_ARCHIVED
        runTask {
            archivedChildren = ApiClient.getArray("/api/v1/guardians/children/archived").objectItems()
            parentSection = "children"
            route = AppRoute.PARENT_CHILD_ARCHIVED
        }
    }

    fun restoreArchivedChild(child: JSONObject) {
        runTask {
            val id = child.longAny("id")
            if (id <= 0L) throw IOException("Archived profile ID is missing.")
            ApiClient.postObject("/api/v1/guardians/children/" + id + "/restore",
                JSONObject().put("consentAccepted", true))
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            archivedChildren = ApiClient.getArray("/api/v1/guardians/children/archived").objectItems()
            parentSection = "children"
            status = if (language == "hi") "प्रोफ़ाइल restore हो गई। नया student login सेट करें।"
                else "Profile restored. Set new student login credentials."
            route = AppRoute.PARENT_HOME
        }
    }

    fun openManageChild(child: JSONObject) {
        selectedChild = JSONObject(child.toString())
        selectedChildCourses = emptyList()
        route = AppRoute.PARENT_CHILD_MANAGE
        error = ""
        runTask {
            val childId = child.longAny("id")
            if (childId <= 0L) throw IOException("Student profile ID is missing.")
            selectedChildCourses = ApiClient.getArray(
                "/api/v1/guardians/children/" + childId + "/programs"
            ).objectItems()
        }
    }

    fun saveChildProfile(displayName: String, classCode: String, childLanguage: String) {
        runTask {
            val id = selectedChild.longAny("id")
            if (id <= 0L) throw IOException("Student profile ID is missing.")
            if (displayName.trim().length !in 2..120) throw IOException("Enter a valid student name.")
            if (childLanguage !in setOf("hi", "en")) throw IOException("Choose Hindi or English.")
            ApiClient.putObject("/api/v1/guardians/children/" + id + "/profile",
                JSONObject().put("displayName", displayName.trim())
                    .put("classCode", classCode).put("language", childLanguage))
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            selectedChild = parentChildren.firstOrNull { it.longAny("id") == id } ?: selectedChild
            status = if (language == "hi") "छात्र प्रोफ़ाइल सुरक्षित हो गई।" else "Student profile saved."
        }
    }

    fun saveChildCredentials(username: String, password: String) {
        runTask {
            val id = selectedChild.longAny("id")
            if (username.trim().isBlank() || password.length < 8) throw IOException("यूज़रनेम और कम-से-कम 8 अक्षरों का नया पासवर्ड भरें।")
            ApiClient.putObject("/api/v1/guardians/children/" + id + "/credentials",
                JSONObject().put("username", username.trim()).put("password", password))
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            selectedChild = parentChildren.firstOrNull { it.longAny("id") == id } ?: selectedChild
            status = "छात्र के login credentials अपडेट हो गए।"
        }
    }

    fun assignCourseToChild(courseId: Long) {
        runTask {
            val studentId = selectedChild.longAny("id")
            if (studentId <= 0L || courseId <= 0L) throw IOException("Choose a valid child and institution course.")
            val course = selectedChildCourses.firstOrNull { it.longAny("id", "course_id") == courseId }
                ?: throw IOException("This course is not available to this child in the selected institution.")
            if (course.optBoolean("enrolled") || course.optBoolean("paused")) {
                status = if (language == "hi") "यह course पहले से assigned है।" else "This course is already assigned."
                return@runTask
            }
            if (!course.optBoolean("free_offer")) {
                throw IOException(if (language == "hi")
                    "इस paid course को Family Marketplace से खरीदें या बच्चे को entitlement transfer करें।"
                    else "Use Family Marketplace to purchase this course for the child or transfer an eligible entitlement.")
            }
            ApiClient.postObject(
                "/api/v1/guardians/children/" + studentId + "/programs/" + courseId + "/enroll",
                JSONObject()
            )
            selectedChildCourses = ApiClient.getArray(
                "/api/v1/guardians/children/" + studentId + "/programs"
            ).objectItems()
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            selectedChild = parentChildren.firstOrNull { it.longAny("id") == studentId } ?: selectedChild
            status = if (language == "hi") "Institution course बच्चे को assign हो गया।" else "Institution course assigned to the child."
        }
    }

    fun archiveSelectedChild() {
        runTask {
            val id = selectedChild.longAny("id")
            if (id <= 0L) throw IOException("छात्र प्रोफ़ाइल की पहचान नहीं मिली।")
            ApiClient.deleteObject("/api/v1/guardians/children/" + id)
            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
            selectedChild = JSONObject()
            selectedChildCourses = emptyList()
            status = "छात्र प्रोफ़ाइल archive हो गई।"
            route = AppRoute.PARENT_HOME
        }
    }

    fun openParentReport(child: JSONObject, requestedCourseId: Long? = null) {
        val childId = child.longAny("id")
        selectedChild = JSONObject(child.toString())
        parentReport = JSONObject().put("_childId", childId)
            .put("_childName", child.textAny("display_name", "displayName"))
        parentCertificates = emptyList()
        route = AppRoute.PARENT_REPORT
        runTask {
            val programs = ApiClient.getArray("/api/v1/guardians/children/" + childId + "/programs").objectItems()
            val enrolledCourses = programs.filter {
                it.optBoolean("enrolled") || it.optBoolean("paused")
            }
            val selectedCourse = when {
                requestedCourseId != null -> enrolledCourses.firstOrNull {
                    it.longAny("id", "course_id") == requestedCourseId
                } ?: throw IOException("That course is not enrolled for this child in the selected institution.")
                enrolledCourses.size == 1 -> enrolledCourses.first()
                else -> null
            }
            if (enrolledCourses.isEmpty() || selectedCourse == null) {
                val options = org.json.JSONArray()
                enrolledCourses.forEach { options.put(JSONObject(it.toString())) }
                parentReport = JSONObject()
                    .put("_childId", childId)
                    .put("_childName", child.textAny("display_name", "displayName"))
                    .put("_requiresCourseSelection", enrolledCourses.size > 1)
                    .put("_noEnrolledCourse", enrolledCourses.isEmpty())
                    .put("_courses", options)
                parentCertificates = emptyList()
                route = AppRoute.PARENT_REPORT
                return@runTask
            }
            val courseId = selectedCourse.longAny("id", "course_id")
            val courseName = selectedCourse.textAny("display_name", "course_name", "code")
            parentReport = ApiClient.getObject(
                "/api/v1/guardians/children/" + childId + "/report?courseId=" + courseId
            )
            parentReport.put("_childName", child.textAny("display_name", "displayName"))
            parentReport.put("_childId", childId)
            parentReport.put("_courseId", courseId)
            parentReport.put("_courseName", courseName)
            parentReport.put("_requiresCourseSelection", false)
            parentCertificates = runCatching {
                ApiClient.getObject("/api/v1/guardians/children/" + childId + "/certificates?courseId=" + courseId)
                    .optJSONArray("items").objectItems()
            }.getOrDefault(emptyList())
            route = AppRoute.PARENT_REPORT
        }
    }

    fun logout() {
        runTask {
            runCatching { NotificationPushRegistration.revokeCurrent(context.applicationContext) }
            runCatching { ApiClient.postObject("/api/v1/auth/logout") }
            runCatching { GoogleCredentialFlow.clearCredentialState(context.applicationContext) }
            WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag("quantaedge-resource-download")
            ApiClient.clearSession()
            AppRoute.values().forEach { savedRoute ->
                saveableStateHolder.removeState("$stateOwnerKey:${savedRoute.name}")
                saveableStateHolder.removeState("anonymous:${savedRoute.name}")
            }
            auth = JSONObject()
            studentProfile = JSONObject()
            studentPrograms = emptyList()
            courseProgress = emptyMap()
            studentTextbookDocuments = emptyList()
            accountLifecycle = JSONObject()
            recommendation = JSONObject()
            parentAccount = JSONObject()
            parentChildren = emptyList()
            archivedChildren = emptyList()
            parentReport = JSONObject()
            parentCertificates = emptyList()
            parentProfile = JSONObject()
            selectedChild = JSONObject()
            lessons = emptyList()
            lesson = JSONObject()
            practice = JSONObject()
            diagnostic = JSONObject()
            assessments = emptyList()
            offlineAssessments = emptyList()
            assessmentsPageOffset = 0
            assessmentsTotal = 0
            assessmentAttempt = JSONObject()
            assessmentResults = emptyList()
            resultsPageOffset = 0
            resultsTotal = 0
            assessmentCertificateEligibility = emptyMap()
            pendingCertificateBytes = null
            progressData = JSONObject()
            documents = emptyList()
            selectedDocument = JSONObject()
            documentPage = 1
            documentImage = null
            tutorSession = JSONObject()
            tutorMessages = emptyList()
            tutorAvailable = false
            liveClasses = emptyList()
            recordedClasses = emptyList()
            selectedRecording = JSONObject()
            answers.clear()
            feedbacks.clear()
            lessonAnswerLocks.clear()
            resourceDownloadStates.clear()
            currentSubject = "maths"
            currentCourseId = 0L
            route = AppRoute.WELCOME
            loginMode = "STUDENT"
            error = ""
            status = "आप सुरक्षित रूप से साइन आउट हो गए।"
        }
    }

    fun openPublicPage(path: String) {
        val safePath = if (path == "/privacy" || path == "/terms") path else "/"
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://qe.thinkwithsujeet.in" + safePath)))
        }.onFailure {
            error = if (language == "hi") "पेज नहीं खुल सका।" else "Page could not be opened."
        }
    }

    fun setLanguage(nextLanguage: String) {
        val next = if (nextLanguage == "en") "en" else "hi"
        language = next
        preferences.edit().putString("language", next).apply()
        error = ""
        status = ""
    }

    fun toggleLanguage() {
        // Interface locale switches immediately; learning content preference is saved separately.
        setLanguage(if (language == "hi") "en" else "hi")
    }

    fun setLearningContentLanguage(nextLanguage: String) {
        val next = if (nextLanguage == "en") "en" else "hi"
        if (learningLanguage == next) {
            accountMenuExpanded = false
            return
        }
        val previous = learningLanguage
        learningLanguage = next
        preferences.edit().putString("contentLanguage", next).apply()
        studentProfile = JSONObject(studentProfile.toString()).put("language", next)
        accountMenuExpanded = false
        runTask {
            try {
                ApiClient.patchObject("/api/v1/students/me/language", JSONObject().put("language", next))
                refreshStudentTextbookDocuments()
                status = if (language == "hi") "पढ़ाई की भाषा अपडेट हो गई।" else "Learning content language updated."
            } catch (exception: Exception) {
                learningLanguage = previous
                preferences.edit().putString("contentLanguage", previous).apply()
                studentProfile = JSONObject(studentProfile.toString()).put("language", previous)
                throw exception
            }
        }
    }

    fun retryCurrentRead() {
        error = ""
        errorStatusCode = 0
        when (route) {
            AppRoute.STUDENT_HOME -> runTask {
                studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
                refreshStudentPrograms()
                if (currentCourseId <= 0L) throw IOException("Choose an enrolled course before opening learning reports.")
                recommendation = ApiClient.getObject("/api/v1/recommendations/next?courseId=" + currentCourseId)
                refreshStudentTextbookDocuments()
            }
            AppRoute.PARENT_HOME -> refreshParentData()
            AppRoute.COURSE_INVOICES -> refreshCourseInvoices()
            AppRoute.PARENT_REPORT -> {
                val childId = parentReport.optLong("_childId")
                val child = parentChildren.firstOrNull { it.longAny("id") == childId }
                    ?: selectedChild.takeIf { it.longAny("id") == childId }
                if (child != null) openParentReport(child) else refreshParentData()
            }
            AppRoute.PARENT_PROFILE -> openParentProfile()
            AppRoute.PARENT_CHILD_ARCHIVED -> openArchivedChildren()
            AppRoute.PROFILE -> openStudentProfile()
            AppRoute.ACCOUNT_LIFECYCLE -> refreshAccountLifecycle()
            AppRoute.PROGRESS -> openProgress()
            AppRoute.SUBJECT_LESSONS -> if (structuredLessonMode) openStructuredLessons(structuredSubjectFilter) else openSubject(currentSubject, currentCourseId)
            AppRoute.DIAGNOSTIC -> openDiagnostic()
            AppRoute.ASSESSMENTS -> openAssessments(assessmentSubjectFilter)
            AppRoute.ASSESSMENT_RESULTS -> loadAssessmentResults()
            AppRoute.RESOURCES -> openResources(resourceSubjectFilter)
            AppRoute.DOCUMENT_READER -> retryDocumentPage()
            AppRoute.CLASSES -> openClasses(currentSubject)
            AppRoute.RECORDING_PLAYER -> openRecording(selectedRecording)
            else -> Unit
        }
    }

    fun currentRouteHasSafeReadRetry(): Boolean = route in setOf(
        AppRoute.STUDENT_HOME, AppRoute.PARENT_HOME, AppRoute.PARENT_REPORT, AppRoute.COURSE_INVOICES,
        AppRoute.PARENT_PROFILE, AppRoute.PARENT_CHILD_ARCHIVED, AppRoute.PROFILE,
        AppRoute.ACCOUNT_LIFECYCLE, AppRoute.PROGRESS, AppRoute.SUBJECT_LESSONS,
        AppRoute.DIAGNOSTIC, AppRoute.ASSESSMENTS, AppRoute.ASSESSMENT_RESULTS,
        AppRoute.RESOURCES, AppRoute.DOCUMENT_READER, AppRoute.CLASSES,
        AppRoute.RECORDING_PLAYER
    )

    fun goBack() {
        if (route == AppRoute.ASSESSMENT_ATTEMPT &&
            assessmentAttempt.textAny("status") == "IN_PROGRESS" &&
            !assessmentAttempt.optBoolean("offlinePendingSync")) {
            val attemptSnapshot = JSONObject(assessmentAttempt.toString())
            val pendingAnswerSnapshot = answers.toMap()
            runTask {
                persistPendingAssessmentAnswers(attemptSnapshot, pendingAnswerSnapshot)
                route = AppRoute.ASSESSMENTS
                status = if (language == "hi") {
                    "आपके उत्तर सुरक्षित हैं। टेस्ट बाद में जारी रख सकते हैं।"
                } else {
                    "Your answers are saved. You can resume this test later."
                }
            }
            return
        }
        if (liveBroadcastVideoId.isNotBlank()) {
            liveBroadcastVideoId = ""
            liveBroadcastTitle = ""
            liveBroadcastSessionId = 0L
            error = ""
            return
        }
        route = when (route) {
            AppRoute.STUDENT_HOME, AppRoute.PARENT_HOME -> route
            AppRoute.WELCOME -> AppRoute.WELCOME
            AppRoute.LOGIN -> AppRoute.WELCOME
            AppRoute.PARENT_SIGNUP, AppRoute.PARENT_RESET, AppRoute.ACCOUNT_SIGNUP -> AppRoute.LOGIN
            AppRoute.CERTIFICATES, AppRoute.LEADERBOARD, AppRoute.ALL_COURSES, AppRoute.MARKETPLACE -> AppRoute.STUDENT_HOME
            AppRoute.COURSE_INVOICES -> courseInvoiceReturnRoute.takeIf { it != AppRoute.COURSE_INVOICES }
                ?: if (courseInvoiceWorkspace == "PARENT") AppRoute.PARENT_COURSES else AppRoute.MARKETPLACE
            AppRoute.PARENT_COURSES -> AppRoute.PARENT_HOME
            AppRoute.ACCOUNT_IDENTITY -> if (auth.textAny("role").contains("PARENT", true)) AppRoute.PARENT_PROFILE else AppRoute.PROFILE
            AppRoute.ACCOUNT_LIFECYCLE -> AppRoute.PROFILE
            AppRoute.SUBJECT_LESSONS, AppRoute.DIAGNOSTIC, AppRoute.ASSESSMENTS,
            AppRoute.RESOURCES, AppRoute.PROFILE, AppRoute.PROGRESS -> if (auth.textAny("role").contains("PARENT", true)) AppRoute.PARENT_HOME else AppRoute.STUDENT_HOME
            AppRoute.ASSESSMENT_RESULTS -> when (resultsReturnRoute) {
                AppRoute.ASSESSMENTS, AppRoute.ASSESSMENT_ATTEMPT, AppRoute.ASSESSMENT_REVIEW,
                AppRoute.PROGRESS, AppRoute.PROFILE, AppRoute.SUBJECT_LESSONS, AppRoute.DIAGNOSTIC -> resultsReturnRoute
                else -> AppRoute.STUDENT_HOME
            }
            AppRoute.LESSON -> if (lessonReturnRoute in setOf(AppRoute.SUBJECT_LESSONS, AppRoute.STUDENT_HOME)) lessonReturnRoute else AppRoute.SUBJECT_LESSONS
            AppRoute.PRACTICE -> AppRoute.LESSON
            AppRoute.TUTOR -> AppRoute.LESSON
            AppRoute.CLASSES -> if (auth.textAny("role").contains("PARENT", true)) AppRoute.PARENT_HOME else AppRoute.STUDENT_HOME
            AppRoute.RECORDING_PLAYER -> AppRoute.CLASSES
            AppRoute.ASSESSMENT_ATTEMPT -> AppRoute.ASSESSMENTS
            AppRoute.ASSESSMENT_REVIEW -> AppRoute.ASSESSMENT_RESULTS
            AppRoute.PARENT_REPORT, AppRoute.PARENT_PROFILE, AppRoute.PARENT_CHILD_CREATE,
            AppRoute.PARENT_CHILD_MANAGE, AppRoute.PARENT_CHILD_ARCHIVED -> AppRoute.PARENT_HOME
            AppRoute.DOCUMENT_READER -> AppRoute.RESOURCES
        }
        documentFullscreen = false
        error = ""
    }

    // Orientation controls navigation placement: portrait uses the bottom bar, landscape the left rail.
    val landscapeLayout = StudentNavigationContract.usesLeftRail(
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    )
    val role = auth.textAny("role")
    val parentRole = role.contains("PARENT", true) || role.contains("GUARDIAN", true)
    val signedIn = role.isNotBlank() && route !in setOf(AppRoute.WELCOME, AppRoute.LOGIN, AppRoute.PARENT_SIGNUP, AppRoute.PARENT_RESET)
    LaunchedEffect(signedIn) {
        if (!signedIn || resolveInterfaceLanguage(preferences.getString("language", null).orEmpty()) != null) {
            return@LaunchedEffect
        }
        val accountProfile = runCatching {
            withContext(Dispatchers.IO) { ApiClient.getObject("/api/v1/account/me/profile") }
        }.getOrNull() ?: return@LaunchedEffect
        val preferredLocale = resolveInterfaceLanguage(accountProfile.optString("preferredLocale")) ?: return@LaunchedEffect
        if (resolveInterfaceLanguage(preferences.getString("language", null).orEmpty()) == null) {
            language = preferredLocale
            preferences.edit().putString("language", preferredLocale).apply()
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        NotificationPushRegistration.setPermissionWasRequested(context.applicationContext)
        if (granted && signedIn) {
            scope.launch {
                runCatching { NotificationPushRegistration.sync(context.applicationContext) }
            }
        }
    }
    LaunchedEffect(signedIn, activeTenantCode, stateOwnerKey) {
        if (!signedIn || !NotificationPushRegistration.isFirebaseConfigured()) return@LaunchedEffect
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (permissionGranted) {
            runCatching { NotificationPushRegistration.sync(context.applicationContext) }
        } else if (!NotificationPushRegistration.permissionWasRequested(context.applicationContext)) {
            NotificationPushRegistration.setPermissionWasRequested(context.applicationContext)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(route, currentCourseId, signedIn) {
        if (route == AppRoute.STUDENT_HOME && signedIn &&
            (!dashboardClassesLoaded || dashboardClassesCourseId != currentCourseId)) {
            runTask { refreshDashboardClasses() }
        }
    }
    val headerPhotoUrl = if (parentRole) {
        parentProfile.textAny("profile_image_url", "profileImageUrl")
            .ifBlank { parentAccount.textAny("profile_image_url", "profileImageUrl") }
    } else {
        studentProfile.textAny("profile_image_url", "profileImageUrl")
            .ifBlank { auth.textAny("profile_image_url", "profileImageUrl") }
    }
    val headerDisplayName = if (parentRole) {
        parentProfile.textAny("display_name", "displayName", "name")
            .ifBlank { parentAccount.textAny("parentName", "display_name", "displayName", "name") }
    } else {
        studentProfile.textAny("display_name", "displayName", "name")
            .ifBlank { auth.textAny("display_name", "displayName", "name") }
    }
    LaunchedEffect(headerPhotoUrl) {
        headerPhotoBytes = if (headerPhotoUrl.isBlank()) null
            else runCatching { ApiClient.getBytes(headerPhotoUrl) }.getOrNull()
    }
    val headerPhotoBitmap = remember(headerPhotoBytes) {
        headerPhotoBytes?.let { bytes -> runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull() }
    }

    fun studentGroupForRoute(destination: AppRoute): String =
        StudentNavigationContract.studentGroupForRoute(destination, lastStudentNavGroup)

    // Keep the same five student groups and order as the web workspace.
    // Parent accounts retain their own three web destinations.
    val navItems = if (parentRole) listOf(
        AppNavItem("family", if (language == "hi") "परिवार" else "Family report", "⌂"),
        AppNavItem("children", if (language == "hi") "बच्चे" else "Children", "♧"),
        AppNavItem("profile", if (language == "hi") "प्रोफ़ाइल" else "Profile", "◉")
    ) else listOf(
        AppNavItem("today", if (language == "hi") "आज" else "Today", "⌂"),
        AppNavItem("courses", if (language == "hi") "Courses" else "Courses", "▦"),
        AppNavItem("learn", if (language == "hi") "पढ़ाई" else "Learn", "▤"),
        AppNavItem("practice", if (language == "hi") "अभ्यास" else "Practice", "✦"),
        AppNavItem("progress", if (language == "hi") "प्रगति" else "Progress", "↗"),
        AppNavItem("library", if (language == "hi") "किताबें" else "Books", "▣")
    )
    val selectedNavKey = if (parentRole) {
        StudentNavigationContract.parentGroupForRoute(route, parentSection)
    } else studentGroupForRoute(route)

    fun selectPrimaryDestination(key: String) {
        // Re-tapping the current landing destination must not reload its APIs.
        val alreadyAtLanding = when (key) {
            "today" -> route == AppRoute.STUDENT_HOME
            "progress" -> route == AppRoute.PROGRESS
            "family" -> parentRole && route == AppRoute.PARENT_HOME && parentSection == "family"
            "children" -> parentRole && route == AppRoute.PARENT_HOME && parentSection == "children"
            else -> false
        }
        if (alreadyAtLanding) return
        error = ""; status = ""
        when (key) {
            "family" -> { parentSection = "family"; route = AppRoute.PARENT_HOME }
            "children" -> { parentSection = "children"; route = AppRoute.PARENT_HOME }
            "profile" -> if (parentRole) openParentProfile() else {
                lastStudentNavGroup = studentGroupForRoute(route)
                openStudentProfile()
            }
            "today" -> { lastStudentNavGroup = key; route = AppRoute.STUDENT_HOME }
            "courses" -> { lastStudentNavGroup = key; openAllCourses() }
            "learn" -> { lastStudentNavGroup = key; openSubject(currentSubject) }
            "practice" -> { lastStudentNavGroup = key; openAssessments("ALL") }
            "progress" -> { lastStudentNavGroup = key; openProgress() }
            "library" -> { lastStudentNavGroup = key; openResources() }
        }
    }
    BackHandler(enabled = signedIn || route == AppRoute.LOGIN) {
        if (route == AppRoute.DOCUMENT_READER && documentFullscreen) {
            documentFullscreen = false
        } else if (route !in setOf(AppRoute.STUDENT_HOME, AppRoute.PARENT_HOME)) {
            goBack()
        }
    }
    Surface(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        color = MaterialTheme.colorScheme.background
    ) {
        CompositionLocalProvider(LocalQuantaLanguage provides language, LocalInstitutionBrandIdentity provides displayedInstitutionBrandIdentity, LocalInstitutionBrandResolutionPending provides institutionBrandResolutionPending) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (signedIn && landscapeLayout && route != AppRoute.TUTOR && liveBroadcastVideoId.isBlank() && !(route == AppRoute.DOCUMENT_READER && documentFullscreen)) NavigationRail {
                navItems.forEach { item ->
                    NavigationRailItem(selected = item.key == selectedNavKey, onClick = { selectPrimaryDestination(item.key) },
                        icon = { Text(item.glyph) }, label = { Text(item.label) }, alwaysShowLabel = true,
                        colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ))
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            if (route != AppRoute.LOGIN && route != AppRoute.TUTOR && !(route == AppRoute.DOCUMENT_READER && documentFullscreen)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (route !in setOf(AppRoute.STUDENT_HOME, AppRoute.PARENT_HOME, AppRoute.RECORDING_PLAYER)) {
                        TextButton(onClick = { goBack() }) { Text(localizedUiText("←")) }
                    }
                    QuantaEdgeBrand(modifier = Modifier, compact = true)
                    Spacer(modifier = Modifier.weight(1f))
                    if (signedIn) {
                        NotificationBellButton(
                            language = language,
                            requestedRecipientId = launchIntent?.getStringExtra("qe_notification_recipient_id")?.toLongOrNull()
                                ?: launchIntent?.getLongExtra("qe_notification_recipient_id", 0L)?.takeIf { it > 0L },
                            requestKey = launchIntent?.hashCode() ?: 0
                        ) { target ->
                            error = ""
                            if (target.startsWith("https://", ignoreCase = true)) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
                                    .onFailure { error = if (language == "hi") "यह लिंक अभी नहीं खुल सका।" else "This link could not be opened." }
                            } else when (target) {
                                "/student", "/student/courses", "/student/marketplace" -> {
                                    if (parentRole) {
                                        parentSection = "family"
                                        route = AppRoute.PARENT_HOME
                                    } else if (target == "/student") {
                                        route = AppRoute.STUDENT_HOME
                                    } else if (target == "/student/marketplace") {
                                        openMarketplace()
                                    } else {
                                        openAllCourses()
                                    }
                                }
                                "/student/learn", "/student/structured-lessons" -> {
                                    if (parentRole) {
                                        parentSection = "family"
                                        route = AppRoute.PARENT_HOME
                                    } else openSubject(currentSubject)
                                }
                                "/student/classes" -> openClasses(currentSubject)
                                "/student/progress" -> openProgress()
                                "/student/practice", "/student/tests" -> openAssessments("ALL")
                                "/parent", "/parent/courses", "/parent/children" -> {
                                    parentSection = if (target == "/parent/children") "children" else "family"
                                    route = AppRoute.PARENT_HOME
                                }
                                else -> status = if (language == "hi")
                                    "सूचना का लिंक ऐप में उपलब्ध नहीं है। इसे वेब पर खोलें।"
                                else "This notification link is not available in this app. Open it on the web."
                            }
                        }
                        Box {
                            Surface(
                                modifier = Modifier.size(38.dp).clickable(enabled = !busy) {
                                    accountMenuExpanded = true
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                tonalElevation = 1.dp
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (headerPhotoBitmap != null) {
                                        Image(
                                            bitmap = headerPhotoBitmap,
                                            contentDescription = if (language == "hi") "प्रोफ़ाइल खोलें" else "Open profile",
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text(
                                            headerDisplayName.firstOrNull()?.uppercase() ?: "Q",
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = accountMenuExpanded,
                                onDismissRequest = { accountMenuExpanded = false },
                                modifier = Modifier.widthIn(min = 260.dp, max = 320.dp)
                            ) {
                                Text(
                                    if (language == "hi") "ऐप इंटरफ़ेस की भाषा" else "App interface language",
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    if (language == "hi") "केवल मेन्यू, बटन और नेविगेशन बदलता है — पाठों की भाषा नहीं।"
                                    else "Changes menus, buttons and navigation only — not lesson language.",
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 0.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                DropdownMenuItem(
                                    text = { Text((if (language == "hi") "✓ " else "") + "हिन्दी (Hindi)") },
                                    onClick = { setLanguage("hi") },
                                    enabled = !busy
                                )
                                DropdownMenuItem(
                                    text = { Text((if (language == "en") "✓ " else "") + "English") },
                                    onClick = { setLanguage("en") },
                                    enabled = !busy
                                )
                                if (!parentRole) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                    Text(
                                        if (language == "hi") "पढ़ाई की सामग्री की भाषा" else "Learning content language",
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        if (language == "hi") "पाठ, प्रश्न, किताबें और AI Tutor के जवाब बदलता है।"
                                        else "Changes lessons, questions, books and AI Tutor replies.",
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 0.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    DropdownMenuItem(
                                        text = { Text((if (learningLanguage == "hi") "✓ " else "") + "हिन्दी (Hindi)") },
                                        onClick = { setLearningContentLanguage("hi") },
                                        enabled = !busy
                                    )
                                    DropdownMenuItem(
                                        text = { Text((if (learningLanguage == "en") "✓ " else "") + "English") },
                                        onClick = { setLearningContentLanguage("en") },
                                        enabled = !busy
                                    )
                                }
                                if (!parentRole) {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                    DropdownMenuItem(
                                        text = { Text(if (language == "hi") "सभी courses" else "All courses") },
                                        onClick = { accountMenuExpanded = false; openAllCourses() },
                                        enabled = !busy
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (language == "hi") "कोर्स मार्केटप्लेस" else "Marketplace") },
                                        onClick = { accountMenuExpanded = false; openMarketplace() },
                                        enabled = !busy
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                DropdownMenuItem(
                                    text = { Text(if (language == "hi") "प्रोफ़ाइल और सेटिंग" else "Profile & settings") },
                                    onClick = {
                                        accountMenuExpanded = false
                                        if (parentRole) openParentProfile() else {
                                            lastStudentNavGroup = studentGroupForRoute(route)
                                            openStudentProfile()
                                        }
                                    },
                                    enabled = !busy
                                )
                                DropdownMenuItem(
                                    text = { Text(if (language == "hi") "खाते की पहचान" else "Account identity") },
                                    onClick = { accountMenuExpanded = false; openAccountIdentity() },
                                    enabled = !busy
                                )
                                DropdownMenuItem(
                                    text = { Text(if (language == "hi") "साइन आउट" else "Log out") },
                                    onClick = { accountMenuExpanded = false; logout() },
                                    enabled = !busy
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                // Secondary links stay text-first within their group; no feature route becomes a new primary icon.
                if (signedIn && !parentRole) {
                    when (selectedNavKey) {
                        "learn" -> Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(onClick = { openSubject(currentSubject) }, enabled = !busy) {
                                Text(if (language == "hi") "पाठ और विषय" else "Lessons & topics")
                            }
                            TextButton(onClick = { openClasses(currentSubject) }, enabled = !busy) {
                                Text(if (language == "hi") "कक्षाएँ" else "Live classes")
                            }
                        }
                        "practice" -> Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    if (lesson.longAny("id", "lesson_id") > 0L) startPractice()
                                    else openSubject(currentSubject)
                                },
                                enabled = !busy
                            ) {
                                Text(if (lesson.longAny("id", "lesson_id") > 0L) {
                                    if (language == "hi") "विषय अभ्यास" else "Topic practice"
                                } else {
                                    if (language == "hi") "विषय चुनें" else "Choose a topic"
                                })
                            }
                            TextButton(onClick = { openAssessments("ALL") }, enabled = !busy) {
                                Text(if (language == "hi") "टेस्ट" else "Tests")
                            }
                            TextButton(onClick = { loadAssessmentResults() }, enabled = !busy) {
                                Text(if (language == "hi") "परिणाम" else "Results")
                            }
                            if (recommendation.textAny("kind", "type").contains("DIAGNOSTIC", true)) {
                                TextButton(onClick = { openDiagnostic() }, enabled = !busy) {
                                    Text(if (language == "hi") "डायग्नोस्टिक" else "Diagnostic")
                                }
                            }
                            TextButton(onClick = { route = AppRoute.LEADERBOARD }, enabled = !busy) {
                                Text(if (language == "hi") "टॉप 20" else "Top 20")
                            }
                        }
                        "progress" -> Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(onClick = { openProgress() }, enabled = !busy) {
                                Text(if (language == "hi") "प्रगति" else "My progress")
                            }
                            TextButton(onClick = { route = AppRoute.CERTIFICATES }, enabled = !busy) {
                                Text(if (language == "hi") "प्रमाणपत्र" else "Certificates")
                            }
                        }
                    }
                }
            }

            if (busy) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        if (language == "hi") "लोड हो रहा है…" else "Loading…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            if (institutionEnrollmentMessage.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = institutionEnrollmentMessage, style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (institutionEnrollmentRetryable) {
                                TextButton(onClick = {
                                    institutionEnrollmentMessage = ""
                                    institutionJoinRetryVersion += 1
                                }, enabled = !busy) {
                                    Text(if (language == "hi") "फिर प्रयास करें" else "Retry")
                                }
                            }
                            TextButton(onClick = { institutionEnrollmentMessage = "" }, enabled = !busy) {
                                Text(if (language == "hi") "बंद करें" else "Dismiss")
                            }
                        }
                    }
                }
            }
            if (error.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = localizedUiText(error), style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (errorStatusCode == 401) {
                                TextButton(onClick = ::logout, enabled = !busy) {
                                    Text(if (language == "hi") "फिर से साइन इन करें" else "Sign in again")
                                }
                            } else if (errorStatusCode != 403 && currentRouteHasSafeReadRetry()) {
                                TextButton(onClick = ::retryCurrentRead, enabled = !busy) {
                                    Text(if (language == "hi") "फिर प्रयास करें" else "Retry")
                                }
                            }
                            TextButton(
                                onClick = { clipboardManager.setText(AnnotatedString(error)) },
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = if (language == "hi") "सूचना कॉपी करें" else "Copy notification" }
                            ) { Text("⧉") }
                            TextButton(
                                onClick = { error = ""; errorStatusCode = 0 },
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = if (language == "hi") "सूचना बंद करें" else "Dismiss notification" }
                            ) { Text("×") }
                        }
                    }
                }
            }
            if (status.isNotBlank()) {
                Surface(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant) {
                    Row(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(text = localizedUiText(status), modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                            style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = { clipboardManager.setText(AnnotatedString(status)) },
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = if (language == "hi") "सूचना कॉपी करें" else "Copy notification" }
                        ) { Text("⧉") }
                        TextButton(
                            onClick = { status = "" },
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = if (language == "hi") "सूचना बंद करें" else "Dismiss notification" }
                        ) { Text("×") }
                    }
                }
            }

            val studentBillingBindings = BillingAddressBookBindings(
                addresses = studentBillingAddresses,
                loading = studentBillingAddressesLoading,
                error = studentBillingAddressesError,
                status = studentBillingAddressesStatus,
                onSave = ::saveStudentBillingAddress,
                onMakeDefault = ::makeDefaultStudentBillingAddress,
                onDelete = ::deleteStudentBillingAddress,
                onOpenProfile = ::openStudentProfile
            )
            val parentBillingBindings = BillingAddressBookBindings(
                addresses = parentBillingAddresses,
                loading = parentBillingAddressesLoading,
                error = parentBillingAddressesError,
                status = parentBillingAddressesStatus,
                onSave = ::saveParentBillingAddress,
                onMakeDefault = ::makeDefaultParentBillingAddress,
                onDelete = ::deleteParentBillingAddress,
                onOpenProfile = ::openParentProfile
            )

            if (route == AppRoute.WELCOME || route == AppRoute.LOGIN ||
                route == AppRoute.ACCOUNT_SIGNUP || route == AppRoute.PARENT_SIGNUP ||
                route == AppRoute.PARENT_RESET) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreLoginThemeControl()
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(modifier = Modifier.widthIn(max = 1120.dp).fillMaxWidth().fillMaxHeight()) {
                saveableStateHolder.SaveableStateProvider("$stateOwnerKey:${route.name}") {
                    @Composable
                    fun renderWelcomeRoute() {
                        WelcomeScreen(
                        language = language,
                        onToggleLanguage = ::toggleLanguage,
                        onStudentLogin = { loginMode = "STUDENT"; error = ""; status = ""; route = AppRoute.LOGIN },
                        onParentLogin = { loginMode = "PARENT"; error = ""; status = ""; route = AppRoute.LOGIN },
                        onPrivacy = { openPublicPage("/privacy") },
                        onTerms = { openPublicPage("/terms") }
                    )
                    }
                    @Composable
                    fun renderLoginRoute() {
                        LoginScreen(
                        language = language,
                        initialMode = loginMode,
                        onToggleLanguage = ::toggleLanguage,
                        busy = busy,
                        error = error,
                        onSignIn = ::signIn,
                        onGoogleSignIn = ::signInWithGoogle,
                        onRequestOtp = { number, callback -> requestParentOtp("LOGIN", number, callback) },
                        onVerifyOtp = { number, otp -> verifyParentOtp("LOGIN", number, "", otp, "") },
                        onSignup = { route = AppRoute.PARENT_SIGNUP },
                        onAccountSignup = { route = AppRoute.ACCOUNT_SIGNUP },
                        onResetPassword = { route = AppRoute.PARENT_RESET }
                    )
                    }
                    @Composable
                    fun renderAccountSignupRoute() {
                        AccountSignupScreen(
                        language = language,
                        onToggleLanguage = ::toggleLanguage,
                        busy = busy,
                        error = error,
                        status = status,
                        onGoogleSignIn = ::signInWithGoogle,
                        onRequestOtp = ::requestAccountSignupOtp,
                        onVerify = ::verifyAccountSignupOtp,
                        onBackToLogin = { route = AppRoute.LOGIN }
                    )
                    }
                    @Composable
                    fun renderParentSignupRoute() {
                        ParentOtpFlowScreen(
                        language = language,
                        onToggleLanguage = ::toggleLanguage,
                        isSignup = true,
                        busy = busy,
                        status = status,
                        onRequestOtp = { mobile, callback -> requestParentOtp("SIGNUP", mobile, callback) },
                        onVerify = { mobile, name, otp, password -> verifyParentOtp("SIGNUP", mobile, name, otp, password) }
                    )
                    }
                    @Composable
                    fun renderParentResetRoute() {
                        ParentOtpFlowScreen(
                        language = language,
                        onToggleLanguage = ::toggleLanguage,
                        isSignup = false,
                        busy = busy,
                        status = status,
                        onRequestOtp = { mobile, callback -> requestParentOtp("PASSWORD_RESET", mobile, callback) },
                        onVerify = { mobile, name, otp, password -> verifyParentOtp("PASSWORD_RESET", mobile, name, otp, password) }
                    )
                    }
                    @Composable
                    fun renderStudentHomeRoute() {
                        StudentHomeScreen(
                        userName = auth.textAny("displayName", "display_name"),
                        profile = studentProfile,
                        recommendation = recommendation,
                        programs = studentPrograms,
                        programsLoaded = studentProgramsLoaded,
                        dashboardClasses = dashboardClasses,
                        dashboardClassesLoaded = dashboardClassesLoaded,
                        dashboardClassesFailed = dashboardClassesFailed,
                        activeCourseId = currentCourseId,
                        onAllCourses = ::openAllCourses,
                        onMarketplace = ::openMarketplace,
                        programsLoadFailed = studentProgramsLoadFailed,
                        courseProgress = courseProgress,
                        onEnrollCourse = ::enrollCourse,
                        onOpenCourseSubject = { code, courseId -> openSubject(code, courseId) },
                        textbookDocuments = studentTextbookDocuments,
                        textbookDocumentsLoadFailed = studentTextbookDocumentsLoadFailed,
                        onOpenDocument = ::openDocument,
                        language = language,
                        busy = busy,
                        onSubject = { code -> openSubject(code, currentCourseId) },
                        onDiagnostic = ::openDiagnostic,
                        onTests = ::openAssessments,
                        onResources = ::openResources,
                        onResults = ::loadAssessmentResults,
                        onProfile = ::openStudentProfile,
                        onProgress = ::openProgress,
                        onRefresh = { runTask {
                            studentProfile = ApiClient.getObject("/api/v1/students/me/profile")
                            refreshStudentPrograms()
                            if (currentCourseId <= 0L) throw IOException("Choose an enrolled course before opening learning reports.")
                            recommendation = ApiClient.getObject("/api/v1/recommendations/next?courseId=" + currentCourseId)
                            refreshStudentTextbookDocuments()
                        } },
                        onOpenRecommendation = { recommended -> openLesson(recommended) },
                        onClasses = ::openClasses
                    )
                    }
                    @Composable
                    fun renderAllCoursesRoute() {
                        StudentAllCoursesScreen(
                        programs = studentPrograms,
                        programsLoaded = studentProgramsLoaded,
                        programsLoadFailed = studentProgramsLoadFailed,
                        courseProgress = courseProgress,
                        activeCourseId = currentCourseId,
                        language = language,
                        busy = busy,
                        onActivateCourse = ::activateCourse,
                        onOpenSubject = ::openSubject,
                        onOpenAssessments = ::openAssessmentCourse,
                        onMarketplace = ::openMarketplace,
                        onRefresh = { runTask { refreshStudentPrograms() } }
                    )
                    }
                    @Composable
                    fun renderMarketplaceRoute() {
                        StudentMarketplaceScreen(
                        offers = marketplaceOffers,
                        loading = marketplaceLoading,
                        loadFailed = marketplaceLoadFailed,
                        language = language,
                        busyCourseId = marketplaceBusyCourseId.takeIf { it > 0L },
                        busy = busy || marketplaceBusyCourseId > 0L,
                        billing = studentBillingBindings,
                        onBuy = { courseId, code, billingAddressId -> purchaseMarketplaceCourse(courseId, code, billingAddressId) },
                        onJoinFree = ::joinFreeMarketplaceCourse,
                        onAskParent = ::requestParentCoursePurchase,
                        onRefresh = ::refreshMarketplace,
                        onAllCourses = ::openAllCourses,
                        pendingVerification = pendingStudentPaymentVerification != null,
                        onRetryVerification = { retryPendingCoursePayment("STUDENT") },
                        onInvoices = { openCourseInvoices("STUDENT") }
                    )
                    }
                    @Composable
                    fun renderParentHomeRoute() {
                        ParentHomeScreen(
                        parent = parentAccount,
                        children = parentChildren,
                        section = parentSection,
                        language = language,
                        busy = busy,
                        onRefresh = { runTask {
                            parentAccount = ApiClient.getObject("/api/v1/guardians/account")
                            parentChildren = ApiClient.getArray("/api/v1/guardians/children").objectItems()
                        } },
                        onCourses = ::openParentCourses,
                        onReport = ::openParentReport,
                        onManageChild = ::openManageChild,
                        onAddChild = ::openCreateChild,
                        onArchivedProfiles = ::openArchivedChildren,
                        onProfile = ::openParentProfile,
                        onLogout = ::logout,
                        maxChildren = parentAccount.optInt("maxChildren", 3)
                    )
                    }
                    @Composable
                    fun renderAccountIdentityRoute() {
                        AccountIdentitySettingsScreen(
                        profile = accountIdentityProfile,
                        profileImage = headerPhotoBitmap,
                        language = language,
                        busy = busy,
                        error = error,
                        status = status,
                        onRefresh = ::openAccountIdentity,
                        onSaveProfile = ::saveAccountIdentityProfile,
                        onSaveUsername = ::saveAccountUsername,
                        onSavePassword = ::saveAccountPassword,
                        onLinkGmail = ::linkGoogleIdentity,
                        onAccountLifecycle = ::openAccountLifecycle,
                        deletionRequest = accountDeletionRequest,
                        deletionVerificationId = accountDeletionVerificationId,
                        deletionOtpDevCode = accountDeletionOtpDevCode,
                        onRefreshDeletion = ::refreshAccountDeletionRequest,
                        onRequestDeletionOtp = ::requestAccountDeletionOtp,
                        onVerifyDeletionOtp = ::verifyAccountDeletionOtp,
                        onRequestDeletion = ::submitAccountDeletionRequest,
                        onRequestChildDeletion = ::submitChildAccountDeletionRequest,
                        onCancelDeletion = ::cancelAccountDeletionRequest,
                        onBack = ::goBack
                    )
                    }
                    @Composable
                    fun renderParentCoursesRoute() {
                        ParentCourseMarketplaceScreen(
                        offers = parentMarketplaceOffers,
                        requests = parentCourseRequests,
                        entitlements = parentCourseEntitlements,
                        children = parentChildren,
                        language = language,
                        loading = parentMarketplaceLoading,
                        loadFailed = parentMarketplaceLoadFailed,
                        busy = busy || parentMarketplaceBusyCourseId > 0L,
                        busyCourseId = parentMarketplaceBusyCourseId,
                        error = error,
                        status = status,
                        billing = parentBillingBindings,
                        onRefresh = ::refreshParentMarketplace,
                        onBuy = { courseId, recipientType, studentId, code, billingAddressId ->
                            purchaseFamilyMarketplaceCourse(courseId, recipientType, studentId, code, billingAddressId)
                        },
                        onAddFree = ::addFreeFamilyCourse,
                        onDismissRequest = ::dismissParentCourseRequest,
                        onTransfer = ::transferParentCourse,
                        onMyLearning = {
                            runTask {
                                val session = ApiClient.postObject("/api/v1/auth/my-learning-session", JSONObject())
                                if (session.optString("workspace") != "STUDENT" || session.optLong("studentId") <= 0L) {
                                    throw IOException("Your personal learning session could not be confirmed.")
                                }
                                ApiClient.setWorkspace("STUDENT")
                                refreshUser()
                            }
                        },
                        onBack = ::goBack,
                        pendingVerification = pendingParentPaymentVerification != null,
                        onRetryVerification = { retryPendingCoursePayment("PARENT") },
                        onInvoices = { openCourseInvoices("PARENT") }
                    )
                    }
                    @Composable
                    fun renderCourseInvoiceHistoryRoute() {
                        CourseInvoiceHistoryScreen(
                            invoices = courseInvoiceRows,
                            workspace = courseInvoiceWorkspace,
                            language = language,
                            loading = courseInvoiceLoading,
                            loadFailed = courseInvoiceLoadFailed,
                            busyDocumentId = courseInvoiceBusyDocumentId.takeIf { it > 0L },
                            onRefresh = { refreshCourseInvoices() },
                            onOpenPdf = ::openCourseInvoicePdf,
                            onSavePdf = ::saveCourseInvoicePdf,
                            onSharePdf = ::shareCourseInvoicePdf,
                            onBack = {
                                route = courseInvoiceReturnRoute.takeIf { it != AppRoute.COURSE_INVOICES }
                                    ?: if (courseInvoiceWorkspace == "PARENT") AppRoute.PARENT_COURSES else AppRoute.MARKETPLACE
                            }
                        )
                    }

                    @Composable
                    fun renderParentReportRoute() {
                        ParentReportScreen(
                        report = parentReport,
                        children = parentChildren,
                        language = language,
                        busy = busy,
                        certificates = parentCertificates,
                        onSelectChild = { child -> openParentReport(child) },
                        onSelectCourse = { courseId -> openParentReport(selectedChild, courseId) },
                        onViewCertificate = ::viewParentCertificate,
                        onDownloadCertificate = ::downloadParentCertificate
                    )
                    }
                    @Composable
                    fun renderParentProfileRoute() {
                        ParentProfileScreen(
                        profile = parentProfile,
                        language = language,
                        busy = busy,
                        onSave = ::saveParentProfile,
                        onUploadPhoto = ::saveParentPhoto,
                        onRemovePhoto = ::removeParentPhoto,
                        onLogout = ::logout,
                        billing = parentBillingBindings
                    )
                    }
                    @Composable
                    fun renderParentChildCreateRoute() {
                        ParentChildCreateScreen(
                        busy = busy,
                        remainingSlots = parentAccount.optInt("remainingSlots", 1),
                        onCreate = ::createChild
                    )
                    }
                    @Composable
                    fun renderParentChildManageRoute() {
                        ParentChildManageScreen(
                        child = selectedChild,
                        courses = selectedChildCourses,
                        language = language,
                        busy = busy,
                        onSaveProfile = ::saveChildProfile,
                        onSaveCredentials = ::saveChildCredentials,
                        onAssignCourse = ::assignCourseToChild,
                        onOpenMarketplace = ::openParentCourses,
                        onArchive = ::archiveSelectedChild
                    )
                    }
                    @Composable
                    fun renderParentChildArchivedRoute() {
                        ParentArchivedChildrenScreen(
                        children = archivedChildren,
                        busy = busy,
                        error = error,
                        onRefresh = ::openArchivedChildren,
                        onRestore = ::restoreArchivedChild
                    )
                    }
                    @Composable
                    fun renderSubjectLessonsRoute() {
                        StudentCourseLearningScreen(
                        noEnrolledCourses = studentHasNoCourses(),
                        structuredLessonMode = structuredLessonMode,
                        structuredLessons = structuredLessons,
                        studentPrograms = studentPrograms,
                        currentCourseId = currentCourseId,
                        structuredSubjectFilter = structuredSubjectFilter,
                        currentSubject = currentSubject,
                        lessons = lessons,
                        language = language,
                        busy = busy,
                        onOpenMarketplace = ::openMarketplace,
                        onRefreshStructured = { openStructuredLessons(structuredSubjectFilter) },
                        onSelectStructuredSubject = { code -> openStructuredLessons(code) },
                        onOpenStructuredLesson = { item ->
                            val databaseLessonId = databaseLessonIdFromArtifactId(item.optString("artifactId"))
                            if (databaseLessonId != null) {
                                // Keep relational lessons on the familiar lesson screen.
                                currentSubject = item.optString("subjectCode").ifBlank { currentSubject }
                                openLesson(JSONObject().put("id", databaseLessonId))
                            } else {
                                openStructuredLesson(item)
                            }
                        },
                        onRefreshLegacy = { openSubject(currentSubject, currentCourseId) },
                        onOpenLegacyLesson = ::openLesson,
                        onOpenStructuredLessons = ::openStructuredLessons
                    )
                    }
                    @Composable
                    fun renderLessonRoute() {
                        if (studentHasNoCourses()) {
                        StudentEnrollmentEmptyState(
                            icon = "▤",
                            title = localizedUiText("Choose a course to open this lesson"),
                            message = localizedUiText("Enrol in a course first, then return to the lesson from your Learning catalogue."),
                            primaryLabel = localizedUiText("Explore Marketplace"),
                            onPrimary = ::openMarketplace
                        )
                    } else if (structuredLessonMode) {
                        StructuredLessonRouteContent(
                            lesson = lesson,
                            language = language,
                            learningLanguage = learningLanguage,
                            artifactId = structuredLessonArtifactId,
                            savedResponses = structuredLessonSavedResponses,
                            pendingQuestionIds = structuredLessonPendingQuestionIds,
                            pendingActivityIds = structuredLessonPendingActivityIds,
                            courseId = currentCourseId,
                            availableLessons = structuredLessons,
                            onTutor = ::openTutor,
                            onSubmitResponse = ::submitStructuredQuestionResponse,
                            onSaveActivity = ::saveStructuredActivityResponse,
                            onOpenDocument = ::openAssignedLearningDocument,
                            onPrevious = { navigateLessonByOffset(-1) },
                            onNext = { navigateLessonByOffset(1) }
                        )
                    } else LessonScreen(
                        lesson = lesson,
                        language = language,
                        answers = answers,
                        feedbacks = feedbacks,
                        answerLocks = lessonAnswerLocks,
                        busy = busy,
                        onAnswerChange = { id, value ->
                            answers[id] = value
                            feedbacks.remove(id)
                        },
                        onAnswer = ::saveLessonAnswer,
                        onPractice = ::startPractice,
                        onTutor = ::openTutor,
                        onTutorQuestion = { questionId -> openTutorWithQuestion(questionId) },
                        hasPreviousTopic = lessons.indexOfFirst { it.longAny("id", "lesson_id") == lesson.longAny("id", "lesson_id") } > 0,
                        hasNextTopic = lessons.indexOfFirst { it.longAny("id", "lesson_id") == lesson.longAny("id", "lesson_id") } in 0 until lessons.lastIndex,
                        onPreviousTopic = { navigateLessonByOffset(-1) },
                        onNextTopic = { navigateLessonByOffset(1) },
                        structuredLanguage = learningContentLanguage,
                        structuredSavedResponses = structuredLessonSavedResponses,
                        structuredSubmittingQuestionIds = structuredLessonPendingQuestionIds,
                        structuredSavingActivityIds = structuredLessonPendingActivityIds,
                        onStructuredQuestionSubmit = ::submitStructuredQuestionResponse,
                        onStructuredActivitySave = ::saveStructuredActivityResponse
                    )
                    }
                    @Composable
                    fun renderPracticeRoute() {
                        PracticeScreen(
                        practice = practice,
                        answers = answers,
                        feedbacks = feedbacks,
                        busy = busy,
                        onAnswerChange = { id, value ->
                            answers[id] = value
                            if (value.isNotBlank()) feedbacks.remove(id)
                        },
                        onAnswer = { question, answer, afterSaved -> savePracticeAnswer(question, answer, afterSaved) },
                        language = language,
                        onComplete = { route = AppRoute.LESSON },
                        onProgress = ::openProgress
                    )
                    }
                    @Composable
                    fun renderDiagnosticRoute() {
                        if (studentHasNoCourses()) {
                        StudentEnrollmentEmptyState(
                            icon = "◎",
                            title = localizedUiText("Start with an enrolled course"),
                            message = localizedUiText("Your diagnostic will appear here when an enrolled course is available."),
                            primaryLabel = localizedUiText("Explore Marketplace"),
                            onPrimary = ::openMarketplace
                        )
                    } else DiagnosticScreen(
                        diagnostic = diagnostic,
                        answers = answers,
                        feedbacks = feedbacks,
                        busy = busy,
                        language = language,
                        loadFailed = error.isNotBlank(),
                        onAnswerChange = { id, value -> answers[id] = value },
                        onAnswer = ::saveDiagnosticAnswer,
                        onSubmit = ::submitDiagnostic,
                        onRefresh = ::openDiagnostic
                    )
                    }
                    @Composable
                    fun renderAssessmentsRoute() {
                        val focusedCourse = studentPrograms.firstOrNull {
                            it.longAny("id", "course_id") == currentCourseId
                        } ?: JSONObject()
                        val assessmentOnlyCourse = focusedCourse.textAny("course_type_code").uppercase() == "ASSESSMENT" ||
                            focusedCourse.textAny("delivery_mode").uppercase() == "ASSESSMENT_ONLY"
                        AssessmentListScreen(
                        assessmentOnlyCourse = assessmentOnlyCourse,
                        noEnrolledCourses = studentHasNoCourses(),
                        subject = assessmentSubjectFilter,
                        assessmentItems = assessments,
                        offlineItems = offlineAssessments,
                        total = assessmentsTotal,
                        pageSize = assessmentsPageSize,
                        pageOffset = assessmentsPageOffset,
                        language = language,
                        busy = busy,
                        onPageChange = ::changeAssessmentsPage,
                        onSubject = ::openAssessments,
                        onOpen = ::openAssessment,
                        onPrepareOffline = ::prepareOfflineAssessment,
                        onResults = ::loadAssessmentResults,
                        onRefresh = { openAssessments(assessmentSubjectFilter) },
                        onMarketplace = ::openMarketplace
                    )
                    }
                    @Composable
                    fun renderAssessmentAttemptRoute() {
                        AssessmentAttemptScreen(
                        attempt = assessmentAttempt,
                        answers = answers,
                        feedbacks = feedbacks,
                        certificateEligibility = assessmentCertificateEligibility,
                        language = language,
                        busy = busy,
                        onIssueCertificate = ::issueCertificateForAttempt,
                        onDownloadCertificate = ::downloadResultCertificate,
                        onAnswerChange = { id, value -> answers[id] = value },
                        onSave = { question, answer, afterSaved -> saveAssessmentAnswer(question, answer, afterSaved) },
                        onSubmit = ::submitAssessment,
                        onRefresh = {
                            runTask {
                                val id = assessmentAttempt.longAny("attempt_id", "attemptId", "id")
                                if (currentCourseId <= 0L) throw IOException("Select an enrolled course before refreshing this result.")
                                assessmentAttempt = ApiClient.getObject("/api/v1/learning/assessment-attempts/" + id + "?courseId=" + currentCourseId)
                            }
                        }
                    )
                    }
                    @Composable
                    fun renderAssessmentResultsRoute() {
                        if (studentHasNoCourses()) {
                        StudentEnrollmentEmptyState(
                            icon = "▤",
                            title = localizedUiText("Your results will appear here"),
                            message = localizedUiText("Enrol in a course to see released test results and certificate eligibility."),
                            primaryLabel = localizedUiText("Explore Marketplace"),
                            onPrimary = ::openMarketplace
                        )
                    } else ResultsScreen(
                        resultItems = assessmentResults,
                        resultTotal = resultsTotal,
                        pageSize = resultsPageSize,
                        pageOffset = resultsPageOffset,
                        certificateEligibility = assessmentCertificateEligibility,
                        language = language,
                        busy = busy,
                        loadFailed = error.isNotBlank(),
                        onPageChange = ::changeResultsPage,
                        onReview = ::openAssessmentReview,
                        onIssueCertificate = ::issueCertificateForAttempt,
                        onDownloadCertificate = ::downloadResultCertificate,
                        onViewCertificate = ::viewResultCertificate
                    )
                    }
                    @Composable
                    fun renderAssessmentReviewRoute() {
                        AssessmentAttemptScreen(
                        attempt = assessmentAttempt,
                        answers = answers,
                        feedbacks = feedbacks,
                        certificateEligibility = assessmentCertificateEligibility,
                        language = language,
                        busy = busy,
                        onIssueCertificate = ::issueCertificateForAttempt,
                        onDownloadCertificate = ::downloadResultCertificate,
                        onAnswerChange = { id, value -> answers[id] = value },
                        onSave = ::saveAssessmentAnswer,
                        onSubmit = ::submitAssessment,
                        onRefresh = {
                            runTask {
                                val id = assessmentAttempt.longAny("attempt_id", "attemptId", "id")
                                if (currentCourseId <= 0L) throw IOException("Select an enrolled course before refreshing this result.")
                                assessmentAttempt = ApiClient.getObject("/api/v1/learning/assessment-attempts/" + id + "?courseId=" + currentCourseId)
                            }
                        }
                    )
                    }
                    @Composable
                    fun renderResourcesRoute() {
                        ResourcesScreen(
                        noEnrolledCourses = studentHasNoCourses(),
                        documents = documents,
                        subject = resourceSubjectFilter,
                        language = language,
                        store = resourceStore,
                        busy = busy,
                        error = error,
                        downloadStatus = status,
                        downloadStates = resourceDownloadStates,
                        onSubject = { resourceSubjectFilter = it },
                        onOpen = ::openDocument,
                        onDownload = ::downloadDocument,
                        onRemoveOffline = ::removeOfflineDownload,
                        onRefresh = { openResources(resourceSubjectFilter) },
                        onMarketplace = ::openMarketplace
                    )
                    }
                    @Composable
                    fun renderDocumentReaderRoute() {
                        DocumentReaderScreen(
                        document = selectedDocument,
                        page = documentPage,
                        image = documentImage,
                        thumbnailImages = documentThumbnailImages,
                        loadingThumbnailPages = documentThumbnailRequests,
                        pageCount = selectedDocument.optInt("page_count",
                            (selectedDocument.optInt("page_end", 1) - selectedDocument.optInt("page_start", 1) + 1).coerceAtLeast(1)),
                        language = language,
                        fullscreen = documentFullscreen,
                        busy = busy,
                        error = error,
                        cachedCount = resourceStore.cachedPageCount(
                            selectedDocument.optLongAny("document_id", "id"),
                            selectedDocument.optInt("page_count", 1)
                        ),
                        onPage = { page -> runTask { loadPage(page) } },
                        onRequestThumbnails = ::loadDocumentThumbnails,
                        onToggleFullscreen = { documentFullscreen = !documentFullscreen },
                        onRetry = ::retryDocumentPage,
                        onDownload = { downloadDocument(selectedDocument) }
                    )
                    }
                    @Composable
                    fun renderProfileRoute() {
                        StudentProfileScreen(
                        profile = studentProfile,
                        language = language,
                        busy = busy,
                        onSave = ::saveStudentProfile,
                        onUploadPhoto = ::saveStudentPhoto,
                        onRemovePhoto = ::removeStudentPhoto,
                        onAccountLifecycle = ::openAccountLifecycle,
                        onLogout = ::logout,
                        billing = studentBillingBindings
                    )
                    }
                    @Composable
                    fun renderAccountLifecycleRoute() {
                        AccountLifecycleScreen(
                        data = accountLifecycle,
                        language = language,
                        busy = busy,
                        error = error,
                        status = status,
                        onRefresh = ::refreshAccountLifecycle,
                        onRequestAdultReview = ::requestAdultVerificationReview,
                        onRequestConversionOtp = ::requestLearnerConversionOtp,
                        onCompleteConversion = ::completeLearnerConversion,
                        onRequestParentReview = ::requestParentEligibilityReview,
                        onTransitionToParent = ::transitionToParentAccount
                    )
                    }
                    @Composable
                    fun renderProgressRoute() {
                        StudentProgressScreen(
                        noEnrolledCourses = studentHasNoCourses(),
                        data = progressData,
                        language = language,
                        busy = busy,
                        loadFailed = error.isNotBlank(),
                        certificateEligibility = assessmentCertificateEligibility,
                        onRefresh = ::openProgress,
                        onIssueCertificate = ::issueCertificateForAttempt,
                        onViewCertificate = ::viewResultCertificate,
                        onMarketplace = ::openMarketplace
                    )
                    }
                    @Composable
                    fun renderCertificatesRoute() {
                        StudentCertificatesScreen(
                        language = language,
                        courseId = currentCourseId,
                        noEnrolledCourses = studentHasNoCourses(),
                        certificateLanguage = certificateLanguage,
                        onCertificateLanguageChange = { next ->
                            if (next == "hi" || next == "en") {
                                certificateLanguage = next
                                preferences.edit().putString("certificateLanguage", next).apply()
                            }
                        },
                        onMarketplace = ::openMarketplace,
                        onAllCourses = ::openAllCourses,
                        onBack = ::openProgress
                    )
                    }
                    @Composable
                    fun renderLeaderboardRoute() {
                        if (studentHasNoCourses()) {
                        StudentEnrollmentEmptyState(
                            icon = "♛",
                            title = localizedUiText("Leaderboard needs an enrolled course"),
                            message = localizedUiText("Enrol in a course to see rankings for published assessments."),
                            primaryLabel = localizedUiText("Explore Marketplace"),
                            onPrimary = ::openMarketplace
                        )
                    } else AssessmentLeaderboardScreen(
                        language = language,
                        onBack = { route = AppRoute.STUDENT_HOME }
                    )
                    }
                    @Composable
                    fun renderTutorRoute() {
                        TutorScreen(
                        lessonTitle = lesson.textAny("title"),
                        learningLanguage = learningContentLanguage,
                        sessionId = tutorSession.longAny("sessionId", "session_id"),
                        connecting = tutorConnecting,
                        available = tutorAvailable,
                        messages = tutorMessages,
                        hasOlderMessages = tutorHasOlderMessages,
                        loadingOlderMessages = tutorLoadingOlderMessages,
                        busy = tutorSendInFlight,
                        error = error,
                        onSend = ::sendTutorMessage,
                        onLoadOlder = ::loadOlderTutorMessages,
                        onNewChat = ::startNewTutorChat,
                        onMinimize = ::minimizeTutor,
                        onRetry = ::retryTutorConnection,
                        onClose = { tutorOpen = false; tutorMinimized = false; tutorScopeLessonId = 0L }
                    )
                    }
                    @Composable
                    fun renderClassesRoute() {
                        if (liveBroadcastVideoId.isNotBlank()) {
                        LiveBroadcastPlayerScreen(
                            title = liveBroadcastTitle,
                            videoId = liveBroadcastVideoId,
                            onBack = {
                                liveBroadcastVideoId = ""
                                liveBroadcastTitle = ""
                                liveBroadcastSessionId = 0L
                            },
                            onLeave = {
                                val sessionId = liveBroadcastSessionId
                                liveBroadcastVideoId = ""
                                liveBroadcastTitle = ""
                                liveBroadcastSessionId = 0L
                                leaveLiveClassById(sessionId)
                            }
                        )
                    } else LearningClassesScreen(
                        subjects = studentPrograms.firstOrNull { it.longAny("id", "course_id") == currentCourseId }?.optJSONArray("subjects")?.let { array ->
                            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index) }
                        }.orEmpty(),
                        selectedSubjectCode = currentSubject,
                        liveItems = liveClasses,
                        recordedItems = recordedClasses,
                        busy = busy,
                        error = error,
                        onSubject = ::openClasses,
                        onRefresh = { openClasses(currentSubject) },
                        onJoin = ::joinLiveClass,
                        onLeave = ::leaveLiveClass,
                        onRecording = ::openRecording,
                        offlineDownloadedIds = offlineRecordingIds,
                        videoDownloadStates = videoDownloadStates,
                        onDownloadRecording = ::downloadRecordingOffline,
                        onRemoveOfflineRecording = ::removeOfflineRecording,
                        noEnrolledCourses = studentHasNoCourses(),
                        onMarketplace = ::openMarketplace
                    )
                    }
                    @Composable
                    fun renderRecordingPlayerRoute() {
                        RecordedPlayerScreen(
                        recording = selectedRecording,
                        startPositionSeconds = selectedRecording.optLongAny("last_position_seconds", "lastPositionSeconds"),
                        onSaveProgress = ::saveRecordingProgress,
                        onSaveAndBack = ::saveRecordingProgressAndBack,
                        offlineFile = offlineVideoStore.completedFileForRecording(
                            selectedRecording.longAny("recorded_class_id", "recordingId", "id"))
                    )
                    }

                when (route) {
                    AppRoute.WELCOME -> renderWelcomeRoute()
                    AppRoute.LOGIN -> renderLoginRoute()
                    AppRoute.ACCOUNT_SIGNUP -> renderAccountSignupRoute()
                    AppRoute.PARENT_SIGNUP -> renderParentSignupRoute()
                    AppRoute.PARENT_RESET -> renderParentResetRoute()
                    AppRoute.STUDENT_HOME -> renderStudentHomeRoute()
                    AppRoute.ALL_COURSES -> renderAllCoursesRoute()
                    AppRoute.MARKETPLACE -> renderMarketplaceRoute()
                    AppRoute.PARENT_HOME -> renderParentHomeRoute()
                    AppRoute.ACCOUNT_IDENTITY -> renderAccountIdentityRoute()
                    AppRoute.PARENT_COURSES -> renderParentCoursesRoute()
                    AppRoute.COURSE_INVOICES -> renderCourseInvoiceHistoryRoute()
                    AppRoute.PARENT_REPORT -> renderParentReportRoute()
                    AppRoute.PARENT_PROFILE -> renderParentProfileRoute()
                    AppRoute.PARENT_CHILD_CREATE -> renderParentChildCreateRoute()
                    AppRoute.PARENT_CHILD_MANAGE -> renderParentChildManageRoute()
                    AppRoute.PARENT_CHILD_ARCHIVED -> renderParentChildArchivedRoute()
                    AppRoute.SUBJECT_LESSONS -> renderSubjectLessonsRoute()
                    AppRoute.LESSON -> renderLessonRoute()
                    AppRoute.PRACTICE -> renderPracticeRoute()
                    AppRoute.DIAGNOSTIC -> renderDiagnosticRoute()
                    AppRoute.ASSESSMENTS -> renderAssessmentsRoute()
                    AppRoute.ASSESSMENT_ATTEMPT -> renderAssessmentAttemptRoute()
                    AppRoute.ASSESSMENT_RESULTS -> renderAssessmentResultsRoute()
                    AppRoute.ASSESSMENT_REVIEW -> renderAssessmentReviewRoute()
                    AppRoute.RESOURCES -> renderResourcesRoute()
                    AppRoute.DOCUMENT_READER -> renderDocumentReaderRoute()
                    AppRoute.PROFILE -> renderProfileRoute()
                    AppRoute.ACCOUNT_LIFECYCLE -> renderAccountLifecycleRoute()
                    AppRoute.PROGRESS -> renderProgressRoute()
                    AppRoute.CERTIFICATES -> renderCertificatesRoute()
                    AppRoute.LEADERBOARD -> renderLeaderboardRoute()
                    AppRoute.TUTOR -> renderTutorRoute()
                    AppRoute.CLASSES -> renderClassesRoute()
                    AppRoute.RECORDING_PLAYER -> renderRecordingPlayerRoute()
                }
                }
                    if (route == AppRoute.LESSON &&
                        (lesson.longAny("id", "lesson_id") > 0L ||
                            (structuredLessonMode && structuredLessonArtifactId.isNotBlank()))) {
                        FloatingTutorDock(
                            opened = tutorOpen,
                            minimized = tutorMinimized,
                            lessonTitle = lesson.textAny("title").ifBlank {
                                lesson.optJSONObject("topic")?.optJSONObject("title_by_locale")
                                    ?.optString(learningContentLanguage).orEmpty()
                            },
                            learningLanguage = learningContentLanguage,
                            sessionId = tutorSession.longAny("sessionId", "session_id"),
                            connecting = tutorConnecting,
                            available = tutorAvailable,
                            messages = tutorMessages,
                            hasOlderMessages = tutorHasOlderMessages,
                            loadingOlderMessages = tutorLoadingOlderMessages,
                            busy = tutorSendInFlight,
                            error = error,
                            onSend = ::sendTutorMessage,
                            onLoadOlder = ::loadOlderTutorMessages,
                            onNewChat = ::startNewTutorChat,
                            onMinimize = ::minimizeTutor,
                            onOpen = ::openTutor,
                            onRestore = ::restoreTutor,
                            onRetry = ::retryTutorConnection,
                            onClose = {
                                tutorOpen = false
                                tutorMinimized = false
                                tutorScopeLessonId = 0L
                                tutorScopeArtifactId = ""
                            }
                        )
                    }

                }
                if (certificatePreviewOpen) {
                    val availableHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.86f).coerceAtLeast(280.dp)
                    Dialog(onDismissRequest = { certificatePreviewOpen = false }) {
                        Card(
                            modifier = Modifier.fillMaxWidth(0.98f).heightIn(min = 320.dp, max = availableHeight),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(if (language == "hi") "प्रमाणपत्र पूर्वावलोकन" else "Certificate preview",
                                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                        if (certificatePreviewPageCount > 1) {
                                            Text(
                                                (certificatePreviewPage + 1).toString() + " / " + certificatePreviewPageCount,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    TextButton(onClick = { certificatePreviewOpen = false }) {
                                        Text(if (language == "hi") "बंद करें" else "Close")
                                    }
                                }
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val previewBitmap = certificatePreviewBitmap
                                    if (previewBitmap != null) {
                                        Image(
                                            bitmap = previewBitmap,
                                            contentDescription = if (language == "hi") "प्रमाणपत्र" else "Certificate",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().padding(4.dp)
                                        )
                                    }
                                    if (certificatePreviewLoading) CircularProgressIndicator()
                                }
                                if (certificatePreviewPageCount > 1) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { showCertificatePreviewPage(certificatePreviewPage - 1) },
                                            enabled = !certificatePreviewLoading && certificatePreviewPage > 0
                                        ) { Text(if (language == "hi") "पिछला" else "Previous") }
                                        OutlinedButton(
                                            onClick = { showCertificatePreviewPage(certificatePreviewPage + 1) },
                                            enabled = !certificatePreviewLoading && certificatePreviewPage < certificatePreviewPageCount - 1
                                        ) { Text(if (language == "hi") "अगला" else "Next") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (signedIn && !landscapeLayout && route != AppRoute.TUTOR && liveBroadcastVideoId.isBlank() && !(route == AppRoute.DOCUMENT_READER && documentFullscreen)) NavigationBar {
                navItems.forEach { item ->
                    NavigationBarItem(selected = item.key == selectedNavKey, onClick = { selectPrimaryDestination(item.key) },
                        icon = { Text(item.glyph) }, label = { Text(item.label) },
                        colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ))
                }
            }
        }
    }
        }
    }
}

private fun renderCertificatePreviewPage(
    file: java.io.File,
    requestedPageIndex: Int
): Pair<android.graphics.Bitmap, Int> {
    if (!file.isFile || file.length() <= 0L) throw IOException("Certificate preview file is unavailable.")
    val descriptor = android.os.ParcelFileDescriptor.open(
        file, android.os.ParcelFileDescriptor.MODE_READ_ONLY
    )
    var result: Pair<android.graphics.Bitmap, Int>? = null
    descriptor.use { parcel ->
        android.graphics.pdf.PdfRenderer(parcel).use { renderer ->
            if (renderer.pageCount < 1) throw IOException("This certificate has no pages to preview.")
            val pageIndex = requestedPageIndex.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(pageIndex).use { page ->
                val scale = minOf(1600f / page.width, 1100f / page.height, 2f)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = android.graphics.Bitmap.createBitmap(
                    width, height, android.graphics.Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                result = bitmap to renderer.pageCount
            }
        }
    }
    return result ?: throw IOException("Certificate preview could not be rendered.")
}

@Composable
private fun LoginScreen(
    language: String,
    initialMode: String,
    onToggleLanguage: () -> Unit,
    busy: Boolean,
    error: String,
    onSignIn: (String, String, String, String, String) -> Unit,
    onGoogleSignIn: (Context) -> Unit,
    onRequestOtp: (String, (String?) -> Unit) -> Unit,
    onVerifyOtp: (String, String) -> Unit,
    onSignup: () -> Unit,
    onAccountSignup: () -> Unit,
    onResetPassword: () -> Unit
) {
    var mode by rememberSaveable(initialMode) { mutableStateOf(initialMode) }
    var mobile by rememberSaveable { mutableStateOf("") }
    var parentMobile by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var parentLoginMethod by rememberSaveable(initialMode) { mutableStateOf("PASSWORD") }
    var otp by rememberSaveable { mutableStateOf("") }
    var otpRequested by rememberSaveable { mutableStateOf(false) }
    var devCode by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        QuantaEdgeBrand(modifier = Modifier.fillMaxWidth(), compact = false, centered = true)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onToggleLanguage, enabled = !busy) { Text(if (language == "hi") "EN" else "हिंदी") }
        }
        Text(if (language == "hi") "साइन इन करें" else "Sign in",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        OutlinedButton(
            onClick = { onGoogleSignIn(context) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        ) {
            Text(if (language == "hi") "Google से जारी रखें" else "Continue with Google")
        }
        Text(
            if (language == "hi") "सत्यापन केवल Google की पुष्टि किए गए Gmail के लिए होगा।" 
            else "Only a Google-verified Gmail address can receive the Gmail verified status.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(top = 5.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
            if (mode == "STUDENT") Button(onClick = { mode = "STUDENT" }, enabled = !busy) { Text(if (language=="hi") "छात्र" else "Student") }
            else TextButton(onClick = { mode = "STUDENT" }, enabled = !busy) { Text(if (language=="hi") "छात्र" else "Student") }
            if (mode == "LEARNER") Button(onClick = { mode = "LEARNER" }, enabled = !busy) { Text(if(language=="hi") "सामान्य खाता" else "Account") }
            else TextButton(onClick = { mode = "LEARNER"; parentLoginMethod = "OTP"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy) { Text(if(language=="hi") "सामान्य खाता" else "Account") }
            if (mode == "PARENT") Button(onClick = { mode = "PARENT" }, enabled = !busy) { Text(localizedUiText("Parent")) }
            else TextButton(onClick = { mode = "PARENT"; parentLoginMethod = "PASSWORD"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy) { Text(localizedUiText("Parent")) }
        }
        if (mode == "PARENT") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                if (parentLoginMethod == "PASSWORD") Button(onClick = { parentLoginMethod = "PASSWORD"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (language == "hi") "पासवर्ड" else "Password") }
                else OutlinedButton(onClick = { parentLoginMethod = "PASSWORD"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (language == "hi") "पासवर्ड" else "Password") }
                if (parentLoginMethod == "OTP") Button(onClick = { parentLoginMethod = "OTP" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("OTP") }
                else OutlinedButton(onClick = { parentLoginMethod = "OTP"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("OTP") }
            }
            OutlinedTextField(value = mobile, onValueChange = { mobile = it.filter(Char::isDigit).take(10); otpRequested = false; otp = ""; devCode = "" },
                label = { Text(if(language=="hi") "Parent mobile (10 अंक)" else "Parent mobile (10 digits)") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
            if (parentLoginMethod == "PASSWORD") {
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(if(language=="hi") "पासवर्ड" else "Password") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                Button(onClick = { onSignIn(mode, mobile, parentMobile, username, password) },
                    enabled = !busy && mobile.length == 10 && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(if (busy) if (language=="hi") "साइन इन हो रहा है…" else "Signing in…" else if (language=="hi") "साइन इन करें" else "Sign in")
                }
            } else if (otpRequested) {
                OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                    label = { Text(if (language == "hi") "OTP (6 अंक)" else "OTP (6 digits)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                if (devCode.isNotBlank()) Text(localizedUiText("Development OTP: ") + devCode,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                Button(onClick = { onVerifyOtp(mobile, otp) }, enabled = !busy && otp.length == 6,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(if (language == "hi") "OTP से साइन इन करें" else "Sign in with OTP")
                }
                TextButton(onClick = { otpRequested = false; otp = ""; devCode = "" }, enabled = !busy) {
                    Text(if (language == "hi") "दूसरा OTP माँगें" else "Request another OTP")
                }
            } else {
                Button(onClick = { onRequestOtp(mobile) { code -> otpRequested = true; devCode = code.orEmpty() } },
                    enabled = !busy && mobile.length == 10, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(if (language == "hi") "OTP भेजें" else "Send OTP")
                }
            }
        } else if (mode == "LEARNER") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 5.dp)) {
                if (parentLoginMethod == "OTP") Button(onClick = { parentLoginMethod = "OTP"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(language=="hi") "मोबाइल OTP" else "Mobile OTP") }
                else OutlinedButton(onClick = { parentLoginMethod = "OTP"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(language=="hi") "मोबाइल OTP" else "Mobile OTP") }
                if (parentLoginMethod == "PASSWORD") Button(onClick = { parentLoginMethod = "PASSWORD"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(language=="hi") "यूज़रनेम" else "Username") }
                else OutlinedButton(onClick = { parentLoginMethod = "PASSWORD"; otpRequested = false; otp = ""; devCode = "" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(language=="hi") "यूज़रनेम" else "Username") }
            }
            if (parentLoginMethod == "OTP") {
                OutlinedTextField(value = mobile, onValueChange = { mobile = it.filter(Char::isDigit).take(10); otpRequested = false; otp = ""; devCode = "" },
                    label = { Text(if (language == "hi") "मोबाइल नंबर (10 अंक)" else "Mobile number (10 digits)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                if (otpRequested) {
                    OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                        label = { Text(if(language=="hi") "6 अंकों का OTP" else "6-digit OTP") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                    if (devCode.isNotBlank()) Text((if(language=="hi") "विकास OTP: " else "Development OTP: ") + devCode,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    Button(onClick = { onVerifyOtp(mobile, otp) }, enabled = !busy && otp.length == 6,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(if(language=="hi") "सत्यापित करें और साइन इन करें" else "Verify and sign in")
                    }
                    TextButton(onClick = { otpRequested = false; otp = ""; devCode = "" }, enabled = !busy) {
                        Text(if(language=="hi") "मोबाइल बदलें" else "Change mobile")
                    }
                } else {
                    Button(onClick = { onRequestOtp(mobile) { code -> otpRequested = true; devCode = code.orEmpty() } },
                        enabled = !busy && mobile.length == 10, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(if(language=="hi") "OTP भेजें" else "Send OTP")
                    }
                }
            } else {
                OutlinedTextField(value = username, onValueChange = { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch in "._-" }.take(32) },
                    label = { Text(if(language=="hi") "यूज़रनेम" else "Username") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                OutlinedTextField(value = password, onValueChange = { password = it },
                    label = { Text(if(language=="hi") "पासवर्ड" else "Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                Button(onClick = { onSignIn("LEARNER_USERNAME", "", "", username, password) },
                    enabled = !busy && username.trim().length >= 3 && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(if (busy) "Signing in…" else if (language == "hi") "साइन इन करें" else "Sign in")
                }
            }
        } else {
            OutlinedTextField(value = parentMobile, onValueChange = { parentMobile = it.take(320) },
                label = { Text(if(language=="hi") "अभिभावक का सत्यापित Gmail या मोबाइल" else "Parent's verified Gmail or mobile") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
            OutlinedTextField(value = username, onValueChange = { username = it.trim().take(32) },
                label = { Text(localizedUiText("Student username")) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
            OutlinedTextField(value = password, onValueChange = { password = it },
                label = { Text(if(language=="hi") "पासवर्ड" else "Password") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
            Button(onClick = { onSignIn(mode, mobile, parentMobile, username, password) },
                enabled = !busy && parentMobile.trim().length >= 5 && username.trim().length >= 3 && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(if (busy) if (language=="hi") "साइन इन हो रहा है…" else "Signing in…" else if (language=="hi") "साइन इन करें" else "Sign in")
            }
        }
        if (mode == "PARENT") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onSignup, enabled = !busy) { Text(if(language=="hi") "अभिभावक खाता" else "Parent account") }
                TextButton(onClick = onResetPassword, enabled = !busy) { Text(if(language=="hi") "पासवर्ड भूल गए?" else "Forgot password?") }
            }
        } else if (mode == "LEARNER") {
            TextButton(onClick = onAccountSignup, enabled = !busy, modifier = Modifier.padding(top = 4.dp)) {
                Text(if(language=="hi") "नया खाता बनाएँ" else "Create a new account")
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
        Text(if(language=="hi") "Parent और student accounts अलग हैं।" else "Parent and student accounts are separate.",
            modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary)
    }
}
@Composable
private fun AccountSignupScreen(
    language: String,
    onToggleLanguage: () -> Unit,
    busy: Boolean,
    error: String,
    status: String,
    onGoogleSignIn: (Context) -> Unit,
    onRequestOtp: (String, (String?) -> Unit) -> Unit,
    onVerify: (String, String, String) -> Unit,
    onBackToLogin: () -> Unit
) {
    var mobile by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var otp by rememberSaveable { mutableStateOf("") }
    var requested by rememberSaveable { mutableStateOf(false) }
    var devCode by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        QuantaEdgeBrand(modifier = Modifier.fillMaxWidth(), compact = false, centered = true)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onToggleLanguage, enabled = !busy) { Text(if(language=="hi") "EN" else "हिंदी") }
        }
        val institutionDisplayName = LocalInstitutionBrandIdentity.current?.displayName
            ?: if (LocalInstitutionBrandResolutionPending.current) "Your school" else "QuantaEdge"
        Text(if(language=="hi") "अपना " + institutionDisplayName + " खाता बनाएँ" else "Create your " + institutionDisplayName + " account",
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(if(language=="hi")
            "पूरा नाम और मोबाइल नंबर दर्ज करें। सफल OTP सत्यापन के बाद मोबाइल सत्यापित दिखेगा।"
            else "Enter your full name and mobile number. Your mobile is marked verified only after a successful OTP.",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))
        OutlinedButton(
            onClick = { onGoogleSignIn(context) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            Text(if (language == "hi") "Google से साइन अप करें" else "Sign up with Google")
        }
        Text(if(language=="hi") "या मोबाइल OTP से जारी रखें" else "Or continue with mobile OTP",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(bottom = 6.dp))
        if (!requested) {
            OutlinedTextField(value = displayName, onValueChange = { displayName = it.take(120) },
                label = { Text(if(language=="hi") "पूरा नाम" else "Full name") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = mobile, onValueChange = { mobile = it.filter(Char::isDigit).take(10) },
                label = { Text(if(language=="hi") "मोबाइल नंबर" else "Mobile number") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Button(onClick = { onRequestOtp(mobile) { code -> requested = true; devCode = code.orEmpty() } },
                enabled = !busy && displayName.trim().length >= 2 && mobile.length == 10,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(if(language=="hi") "OTP भेजें" else "Send OTP")
            }
        } else {
            Text((if(language=="hi") "मोबाइल: +91 " else "Mobile: +91 ") + mobile,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
            if (devCode.isNotBlank()) Text(
                (if(language=="hi") "विकास OTP: " else "Development OTP: ") + devCode,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                label = { Text(if(language=="hi") "6 अंकों का OTP" else "6-digit OTP") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Button(onClick = { onVerify(mobile, displayName, otp) },
                enabled = !busy && otp.length == 6,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(if(language=="hi") "सत्यापित करें और खाता बनाएँ" else "Verify and create account")
            }
            TextButton(onClick = { requested = false; otp = ""; devCode = "" }, enabled = !busy) {
                Text(if(language=="hi") "मोबाइल नंबर बदलें" else "Change mobile number")
            }
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        if (status.isNotBlank()) Text(localizedUiText(status),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(top = 8.dp))
        TextButton(onClick = onBackToLogin, enabled = !busy) {
            Text(if(language=="hi") "साइन इन पर वापस जाएँ" else "Back to sign in")
        }
    }
}

@Composable
private fun ParentOtpFlowScreen(
    language: String,
    onToggleLanguage: () -> Unit,
    isSignup: Boolean,
    busy: Boolean,
    status: String,
    onRequestOtp: (String, (String?) -> Unit) -> Unit,
    onVerify: (String, String, String, String) -> Unit
) {
    var mobile by rememberSaveable { mutableStateOf("") }
    var displayName by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var otpRequested by rememberSaveable { mutableStateOf(false) }
    var devCode by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onToggleLanguage, enabled = !busy) { Text(if (language=="hi") "EN" else "हिंदी") }
        }
        Text(if(language=="hi") { if(isSignup) "अभिभावक खाता बनाएँ" else "पासवर्ड रीसेट करें" }
            else { if(isSignup) "Create parent account" else "Reset password" },
            style = MaterialTheme.typography.headlineSmall)
        Text(
            if(language=="hi") { if(isSignup) "मोबाइल नंबर सत्यापित करके अपना अभिभावक खाता बनाएँ।" else "अपने पंजीकृत मोबाइल पर OTP प्राप्त करके नया पासवर्ड सेट करें।" }
            else { if(isSignup) "Verify your mobile number to create your parent account." else "Request an OTP on your registered mobile and set a new password." },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
        )
        OutlinedTextField(
            value = mobile,
            onValueChange = { mobile = it.filter { ch -> ch.isDigit() }.take(13) },
            label = { Text(if(language=="hi") "मोबाइल नंबर" else "Mobile number") },
            singleLine = true,
            enabled = !otpRequested && !busy,
            modifier = Modifier.fillMaxWidth()
        )
        if (isSignup) {
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text(if(language=="hi") "पूरा नाम" else "Full name") },
                singleLine = true,
                enabled = !otpRequested && !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(if(language=="hi") "नया पासवर्ड (कम से कम 8 अक्षर)" else "New password (at least 8 characters)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        if (otpRequested) {
            OutlinedTextField(
                value = otp,
                onValueChange = { otp = it.filter { ch -> ch.isDigit() }.take(6) },
                label = { Text(localizedUiText("OTP")) },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            if (devCode.isNotBlank()) {
                Text((if(language=="hi") "स्थानीय विकास OTP: " else "Development OTP: ") + devCode, color = MaterialTheme.colorScheme.secondary,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
            Button(
                onClick = { onVerify(mobile, displayName, otp, password) },
                enabled = !busy && otp.length == 6 && password.length >= 8 &&
                    (!isSignup || displayName.trim().length >= 2),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
            ) {
                Text(if(language=="hi") { if(isSignup) "खाता सत्यापित कर बनाएँ" else "पासवर्ड अपडेट करें" } else { if(isSignup) "Verify and create account" else "Update password" })
            }
            TextButton(onClick = { otpRequested = false; otp = ""; devCode = "" }, enabled = !busy) {
                Text(if(language=="hi") "मोबाइल नंबर बदलें" else "Change mobile number")
            }
        } else {
            Button(
                onClick = { onRequestOtp(mobile) { code -> otpRequested = true; devCode = code.orEmpty() } },
                enabled = !busy && mobile.filter { it.isDigit() }.length >= 10 &&
                    password.length >= 8 && (!isSignup || displayName.trim().length >= 2),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
            ) { Text(if(language=="hi") "OTP भेजें" else "Send OTP") }
        }
        if (status.isNotBlank()) {
            Text(localizedUiText(status), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun StudentHomeScreen(
    userName: String,
    profile: JSONObject,
    recommendation: JSONObject,
    programsLoaded: Boolean,
    language: String,
    busy: Boolean,
    onSubject: (String) -> Unit,
    onDiagnostic: () -> Unit,
    onTests: (String) -> Unit,
    onResources: (String) -> Unit,
    onResults: () -> Unit,
    onProfile: () -> Unit,
    onProgress: () -> Unit,
    onRefresh: () -> Unit,
    onOpenRecommendation: (JSONObject) -> Unit,
    onClasses: (String) -> Unit,
    programs: List<JSONObject>,
    programsLoadFailed: Boolean,
    courseProgress: Map<Long, JSONObject>,
    dashboardClasses: List<JSONObject>,
    dashboardClassesLoaded: Boolean,
    dashboardClassesFailed: Boolean,
    activeCourseId: Long,
    onAllCourses: () -> Unit,
    onMarketplace: () -> Unit,
    onEnrollCourse: (Long) -> Unit,
    onOpenCourseSubject: (String, Long) -> Unit,
    textbookDocuments: List<JSONObject>,
    textbookDocumentsLoadFailed: Boolean,
    onOpenDocument: (JSONObject) -> Unit
) {
    val name = userName.ifBlank { profile.textAny("display_name", "displayName", "name").ifBlank { if (language == "hi") "विद्यार्थी" else "Learner" } }
    val className = profile.textAny("class_name", "className", "class_code", "classCode")
    val lessonStats = profile.optJSONObject("lessonStats") ?: JSONObject()
    val completedLessons = profile.optInt("completedLessons",
        profile.optInt("completed_lessons", lessonStats.optInt("completed_lessons", 0)))
    val totalLessons = profile.optInt("totalLessons",
        profile.optInt("total_lessons", lessonStats.optInt("total_lessons", 0)))
    val questionStats = profile.optJSONObject("questionStats")
    val hasLessonSummary = profile.has("completedLessons") || profile.has("completed_lessons") || profile.has("lessonStats")
    val percent = if (totalLessons > 0) (completedLessons * 100 / totalLessons).coerceIn(0, 100) else 0
    val activeCourse = programs.firstOrNull {
        it.longAny("id", "course_id") == activeCourseId &&
            (it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused"))
    } ?: programs.firstOrNull { it.optBoolean("is_enrolled", it.optBoolean("enrolled")) }
    val activeCourseIdResolved = activeCourse?.longAny("id", "course_id") ?: 0L
    if (activeCourseIdResolved <= 0L && !programsLoaded && !programsLoadFailed) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            Text(
                localizedUiText("Loading your courses…"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    if (programsLoaded && activeCourseIdResolved <= 0L && !programsLoadFailed &&
        programs.none { it.optBoolean("is_enrolled", it.optBoolean("enrolled")) || it.optBoolean("paused") }) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StudentEnrollmentEmptyState(
                icon = "▦",
                title = localizedUiText("Your learning starts here"),
                message = localizedUiText("You haven’t enrolled in any courses yet. Visit the Marketplace to explore and enroll in a course."),
                primaryLabel = localizedUiText("Explore Marketplace"),
                onPrimary = onMarketplace
            )
        }
        return
    }
    val activeCourseSubjects = activeCourse?.optJSONArray("subjects")?.let { array ->
        (0 until array.length()).mapNotNull { index -> array.optJSONObject(index) }
    }.orEmpty()
    val dashboardDefaultSubject = activeCourseSubjects.firstOrNull()
        ?.textAny("subject_code", "code")?.ifBlank { "maths" } ?: "maths"
    val nowMillis = System.currentTimeMillis()
    val recentThreshold = nowMillis - 3L * 24L * 60L * 60L * 1000L
    val upcomingClasses = dashboardClasses.filter {
        val endMillis = courseSessionEndTimestamp(it)
        endMillis != null && endMillis >= nowMillis
    }.sortedBy { courseSessionTimestamp(it) ?: Long.MAX_VALUE }
    val recentClasses = dashboardClasses.filter {
        val endMillis = courseSessionEndTimestamp(it)
        endMillis != null && endMillis < nowMillis && endMillis >= recentThreshold
    }.sortedByDescending { courseSessionEndTimestamp(it) ?: 0L }
    fun groupClassesBySubject(items: List<JSONObject>): Map<String, List<JSONObject>> =
        items.groupBy {
            it.textAny("subject_name", "subjectName", "subject_code", "subjectCode")
                .ifBlank { if (language == "hi") "अन्य विषय" else "Other subjects" }
        }.toSortedMap().entries.take(3).associate { it.key to it.value }
    val greeting = HomeGreeting.text(LocalTime.now().hour, language)

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(greeting, style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Text("$name 👋", style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
            Text(
                if (className.isNotBlank()) {
                    if (language == "hi") "आपकी सीखने की जगह · कक्षा $className" else "Your learning space · Class $className"
                } else if (language == "hi") "आपकी सीखने की जगह" else "Your learning space",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (hasLessonSummary) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (language == "hi") "सीखने की प्रगति" else "Learning progress",
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (language == "hi") "$completedLessons / $totalLessons पाठ पूरे" else "$completedLessons of $totalLessons lessons completed",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("$percent%", style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (questionStats != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Text(
                                (if (language == "hi") "अभ्यास सटीकता " else "Practice accuracy ") +
                                    questionStats.optString("accuracy_percent", "0") + "%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                questionStats.optString("attempts", "0") +
                                    if (language == "hi") " प्रयास" else " attempts",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (language == "hi") "आपका course" else "Your course",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            activeCourse?.optString("display_name").orEmpty().ifBlank {
                                if (language == "hi") "कोई course नहीं चुना गया" else "No course selected"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            activeCourse?.optString("course_tag").orEmpty().ifBlank {
                                activeCourse?.optString("tag").orEmpty().ifBlank {
                                    activeCourse?.optString("curriculum_version").orEmpty().ifBlank {
                                        if (language == "hi") "आपकी सीखने की जगह" else "Your learning space"
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(if (language == "hi") "सक्रिय" else "Active",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                if (activeCourseSubjects.isNotEmpty()) {
                    Text(if (language == "hi") "विषय" else "Subjects",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    activeCourseSubjects.forEach { subject ->
                        val code = subject.textAny("subject_code", "code").lowercase()
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .clickable(enabled = !busy && activeCourseIdResolved > 0L) {
                                    onOpenCourseSubject(code, activeCourseIdResolved)
                                }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(subject.textAny("subject_name", "subject_code").ifBlank { "Subject" },
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(if (language == "hi") "संरचित पाठ खोलें" else "Open structured lessons",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("→", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    Text(
                        if (programsLoadFailed) {
                            if (language == "hi") "Courses लोड नहीं हो पाए।" else "Courses could not be loaded."
                        } else {
                            if (language == "hi") "Course चुनने के लिए All courses खोलें।" else "Choose a course from All courses."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onAllCourses, enabled = !busy) {
                        Text(if (language == "hi") "All courses" else "All courses")
                    }
                    Button(onClick = onMarketplace, enabled = !busy) {
                        Text(if (language == "hi") "Marketplace" else "Marketplace")
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (language == "hi") "आपकी Live Classes" else "Your Live Classes",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(if (language == "hi") "आने वाली कक्षाएँ और पिछले 3 दिनों की recordings"
                        else "Upcoming sessions and recent classes from the last 3 days",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onClasses(dashboardDefaultSubject) }, enabled = !busy) {
                    Text(if (language == "hi") "सभी देखें" else "View all")
                }
            }
            if (!dashboardClassesLoaded) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (dashboardClassesFailed && dashboardClasses.isEmpty()) {
                Text(if (language == "hi") "Live classes अभी लोड नहीं हो पाईं।" else "Live classes could not be loaded yet.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (upcomingClasses.isEmpty() && recentClasses.isEmpty()) {
                Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(if (language == "hi") "अभी कोई upcoming या हाल की class नहीं है।"
                        else "No upcoming or recent classes right now.",
                        modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                if (upcomingClasses.isNotEmpty()) {
                    Text(if (language == "hi") "आने वाली" else "Upcoming",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    groupClassesBySubject(upcomingClasses).forEach { (subjectName, items) ->
                        Text(subjectName, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.secondary)
                        items.take(3).forEach { item ->
                            DashboardLiveClassCard(item = item, language = language, showSubject = false) {
                                onClasses(item.textAny("subject_code", "subjectCode").ifBlank { dashboardDefaultSubject })
                            }
                        }
                    }
                }
                if (recentClasses.isNotEmpty()) {
                    Text(if (language == "hi") "हाल की · पिछले 3 दिन" else "Recent · last 3 days",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    groupClassesBySubject(recentClasses).forEach { (subjectName, items) ->
                        Text(subjectName, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.secondary)
                        items.take(3).forEach { item ->
                            DashboardLiveClassCard(item = item, language = language, showSubject = false) {
                                onClasses(item.textAny("subject_code", "subjectCode").ifBlank { dashboardDefaultSubject })
                            }
                        }
                    }
                }
            }
        }

        Text(if (language == "hi") "त्वरित पहुँच" else "Quick access",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        DashboardActionRow(
            title = if (language == "hi") "पढ़ाई जारी रखें" else "Continue learning",
            subtitle = if (language == "hi") "प्रकाशित पाठ और विषय खोलें" else "Open published lessons and topics",
            action = if (language == "hi") "खोलें" else "Open",
            glyph = "↗", enabled = !busy, onClick = { onSubject("maths") }
        )
        DashboardActionRow(
            title = if (language == "hi") "अभ्यास और टेस्ट" else "Practice & tests",
            subtitle = if (language == "hi") "विषय अभ्यास, टेस्ट और परिणाम" else "Topic practice, assessments and results",
            action = if (language == "hi") "देखें" else "View",
            glyph = "✓", enabled = !busy, onClick = { onTests("ALL") }
        )
        DashboardActionRow(
            title = if (language == "hi") "मेरे परिणाम और समीक्षा" else "My results & review",
            subtitle = if (language == "hi") "जारी टेस्ट परिणाम और उत्तर समीक्षा" else "Released test results and answer review",
            action = if (language == "hi") "परिणाम" else "Results",
            glyph = "✓", enabled = !busy, onClick = onResults
        )
        DashboardActionRow(
            title = if (language == "hi") "प्रारंभिक जाँच" else "Initial diagnostic",
            subtitle = if (language == "hi") "आपकी वर्तमान समझ के अनुसार सीखने की योजना" else "Personalise your learning plan to your current understanding",
            action = if (language == "hi") "शुरू करें" else "Start",
            glyph = "◎", enabled = !busy, onClick = onDiagnostic
        )
        DashboardActionRow(
            title = if (language == "hi") "प्रगति और प्रमाणपत्र" else "Progress & certificates",
            subtitle = if (language == "hi") "सीखे गए पाठ और आपकी उपलब्धियाँ" else "Completed learning and earned achievements",
            action = if (language == "hi") "देखें" else "View",
            glyph = "↗", enabled = !busy, onClick = onProgress
        )

        if (recommendation.optBoolean("available") && recommendation.has("lesson")) {
            val next = recommendation.optJSONObject("lesson") ?: JSONObject()
            DashboardActionRow(
                title = if (language == "hi") "आपके लिए अगला पाठ" else "Next lesson for you",
                subtitle = next.textAny("title", "lesson_title"),
                action = if (language == "hi") "खोलें" else "Open",
                glyph = "→", enabled = !busy, onClick = { onOpenRecommendation(next) }
            )
        } else if (recommendation.textAny("kind") == "DIAGNOSTIC") {
            Text(
                if (language == "hi") "अपनी अगली सीख तय करने के लिए प्रारंभिक जाँच पूरी करें।"
                else "Complete your initial diagnostic to tailor your next learning steps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

    }
}

@Composable
private fun DashboardLiveClassCard(
    item: JSONObject,
    language: String,
    showSubject: Boolean = true,
    onOpen: () -> Unit
) {
    val title = item.textAny("title", "session_title", "name").ifBlank {
        if (language == "hi") "Live class" else "Live class"
    }
    val subject = item.textAny("subject_name", "subjectName", "subject_code", "subjectCode")
    val timeLabel = courseReadableTimestamp(item, language)
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text("▷", modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                if (showSubject && subject.isNotBlank()) Text(subject, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (timeLabel.isNotBlank()) Text(timeLabel, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
                if (item.optBoolean("has_recording", item.optBoolean("hasRecording"))) {
                    Text(if (language == "hi") "रिकॉर्डिंग उपलब्ध" else "Recording available",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
            Text("→", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun DashboardActionRow(
    title: String,
    subtitle: String,
    action: String,
    glyph: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(glyph, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(action, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SubjectCard(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(localizedUiText(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(localizedUiText(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            Text(localizedUiText("पाठ और अभ्यास देखें →"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StudentCourseLearningScreen(
    noEnrolledCourses: Boolean,
    structuredLessonMode: Boolean,
    structuredLessons: List<JSONObject>,
    studentPrograms: List<JSONObject>,
    currentCourseId: Long,
    structuredSubjectFilter: String,
    currentSubject: String,
    lessons: List<JSONObject>,
    language: String,
    busy: Boolean,
    onOpenMarketplace: () -> Unit,
    onRefreshStructured: () -> Unit,
    onSelectStructuredSubject: (String) -> Unit,
    onOpenStructuredLesson: (JSONObject) -> Unit,
    onRefreshLegacy: () -> Unit,
    onOpenLegacyLesson: (JSONObject) -> Unit,
    onOpenStructuredLessons: () -> Unit
) {
    if (noEnrolledCourses) {
        StudentEnrollmentEmptyState(
            icon = "▤",
            title = localizedUiText("Your learning space starts with a course"),
            message = localizedUiText("Your lessons will appear here once you enroll in a course."),
            primaryLabel = localizedUiText("Explore Marketplace"),
            onPrimary = onOpenMarketplace
        )
    } else if (structuredLessonMode) {
        val selectedCourse = studentPrograms.firstOrNull {
            it.longAny("id", "course_id") == currentCourseId
        }
        val subjects = selectedCourse?.optJSONArray("subjects")?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index) }
        }.orEmpty()
        StructuredLessonCatalogueScreen(
            noEnrolledCourses = false,
            items = structuredLessons,
            courseName = selectedCourse?.optString("display_name").orEmpty(),
            subjects = subjects,
            selectedSubjectCode = structuredSubjectFilter,
            language = language,
            busy = busy,
            onRefresh = onRefreshStructured,
            onSelectSubject = onSelectStructuredSubject,
            onOpenLesson = onOpenStructuredLesson,
            onMarketplace = onOpenMarketplace
        )
    } else {
        LessonListScreen(
            subject = currentSubject,
            lessons = lessons,
            language = language,
            busy = busy,
            onRefresh = onRefreshLegacy,
            onOpenLesson = onOpenLegacyLesson,
            onOpenStructuredLessons = onOpenStructuredLessons
        )
    }
}

@Composable
private fun LessonListScreen(
    subject: String,
    lessons: List<JSONObject>,
    language: String,
    busy: Boolean,
    onRefresh: () -> Unit,
    onOpenLesson: (JSONObject) -> Unit,
    onOpenStructuredLessons: () -> Unit
) {
    val initialIndex = lessons.indexOfFirst { it.optInt("progress_percent", 0) < 100 }
        .let { if (it >= 0) it else (lessons.lastIndex).coerceAtLeast(0) }
    var selectedIndex by rememberSaveable(subject, lessons.size) { mutableStateOf(initialIndex) }
    LaunchedEffect(subject, lessons.size) {
        if (lessons.isNotEmpty()) {
            selectedIndex = lessons.indexOfFirst { it.optInt("progress_percent", 0) < 100 }
                .let { if (it >= 0) it else lessons.lastIndex }
        }
    }
    val safeIndex = selectedIndex.coerceIn(0, (lessons.lastIndex).coerceAtLeast(0))
    val activeLesson = lessons.getOrNull(safeIndex)
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(localizedUiText(if (subject == "maths") "गणित" else "विज्ञान"), style = MaterialTheme.typography.headlineSmall)
                Text(if (language == "hi") "एक समय में एक topic · आपकी प्रगति के अनुसार" else "One topic at a time · resumes from your progress",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            TextButton(onClick = onRefresh, enabled = !busy) { Text(localizedUiText("रिफ्रेश")) }
        }
        OutlinedButton(onClick = onOpenStructuredLessons, enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(40.dp)) {
            Text(if (language == "hi") "Structured lessons खोलें" else "Open structured lessons")
        }
        if (lessons.isEmpty() && !busy) {
            EmptyState("अभी कोई पाठ उपलब्ध नहीं", "इस कक्षा और विषय के प्रकाशित पाठ सर्वर पर उपलब्ध होने पर वे यहाँ दिखेंगे।")
        } else if (busy && lessons.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (activeLesson != null) {
            val progress = activeLesson.optInt("progress_percent", 0).coerceIn(0, 100)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()) {
                Text(if (language == "hi") "Topic ${safeIndex + 1} / ${lessons.size}" else "Topic ${safeIndex + 1} of ${lessons.size}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                Text("$progress%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            LinearProgressIndicator(progress = { (safeIndex + 1).toFloat() / lessons.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth())
            Card(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(activeLesson.textAny("chapter_name", "chapterName"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(activeLesson.textAny("title").ifBlank { "पाठ" },
                        style = MaterialTheme.typography.headlineSmall)
                    if (activeLesson.textAny("summary").isNotBlank()) {
                        Text(activeLesson.textAny("summary"), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(localizedUiText("समय: ") + activeLesson.optInt("estimated_minutes", 0) + " मिनट",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Text(if (progress >= 100) {
                        if (language == "hi") "पूरा हुआ · दोहराने के लिए खोलें" else "Completed · open to review"
                    } else {
                        if (language == "hi") "आपकी अगली सीख" else "Your current learning topic"
                    }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Button(onClick = { onOpenLesson(activeLesson) }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(42.dp)) {
                        Text(if (language == "hi") "पाठ जारी रखें" else "Continue lesson")
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (safeIndex > 0) {
                    OutlinedButton(onClick = { selectedIndex = safeIndex - 1 }, enabled = !busy,
                        modifier = Modifier.weight(1f).height(40.dp)) {
                        Text(if (language == "hi") "← पिछला topic" else "← Previous")
                    }
                }
                if (safeIndex < lessons.lastIndex) {
                    OutlinedButton(onClick = { selectedIndex = safeIndex + 1 }, enabled = !busy,
                        modifier = Modifier.weight(1f).height(40.dp)) {
                        Text(if (language == "hi") "अगला topic →" else "Next topic →")
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredLessonCatalogueScreen(
    noEnrolledCourses: Boolean,
    items: List<JSONObject>,
    courseName: String,
    subjects: List<JSONObject>,
    selectedSubjectCode: String,
    language: String,
    busy: Boolean,
    onRefresh: () -> Unit,
    onSelectSubject: (String) -> Unit,
    onOpenLesson: (JSONObject) -> Unit,
    onMarketplace: () -> Unit = {}
 ) {
    if (noEnrolledCourses) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudentEnrollmentEmptyState(
                icon = "▤",
                title = localizedUiText("Your learning space starts with a course"),
                message = localizedUiText("Your lessons will appear here once you enroll in a course."),
                primaryLabel = localizedUiText("Explore Marketplace"),
                onPrimary = onMarketplace
            )
        }
        return
    }
    fun completed(item: JSONObject): Boolean =
        item.optBoolean("completed") || item.optBoolean("isCompleted") ||
            item.optInt("progressPercent", item.optInt("progress_percent", 0)) >= 100
    val initialIndex = items.indexOfFirst { !completed(it) }.let { if (it >= 0) it else (items.lastIndex).coerceAtLeast(0) }
    var selectedIndex by rememberSaveable(items.size) { mutableStateOf(initialIndex) }
    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) selectedIndex = items.indexOfFirst { !completed(it) }.let { if (it >= 0) it else items.lastIndex }
    }
    val safeIndex = selectedIndex.coerceIn(0, (items.lastIndex).coerceAtLeast(0))
    val active = items.getOrNull(safeIndex)
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(if (language == "hi") "संरचित पाठ" else "Structured lessons", style = MaterialTheme.typography.headlineSmall)
                Text((if (language == "hi") "कोर्स: " else "Course: ") + courseName.ifBlank {
                    if (language == "hi") "चुना गया कोर्स" else "Selected course"
                }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(if (language == "hi") "कोर्स चुनें, फिर उसी कोर्स का विषय चुनें" else "Choose a subject within this course",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            TextButton(onClick = onRefresh, enabled = !busy) { Text(if (language == "hi") "रिफ्रेश" else "Refresh") }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedSubjectCode.isBlank()) {
                Button(onClick = { onSelectSubject("") }, enabled = !busy) {
                    Text(if (language == "hi") "सभी विषय" else "All subjects")
                }
            } else {
                TextButton(onClick = { onSelectSubject("") }, enabled = !busy) {
                    Text(if (language == "hi") "सभी विषय" else "All subjects")
                }
            }
            subjects.forEach { subject ->
                val code = subject.textAny("subject_code", "code")
                if (code.isBlank()) return@forEach
                val label = subject.textAny("subject_name", "display_name").ifBlank { code }
                if (code == selectedSubjectCode) {
                    Button(onClick = { onSelectSubject(code) }, enabled = !busy) { Text(label) }
                } else {
                    TextButton(onClick = { onSelectSubject(code) }, enabled = !busy) { Text(label) }
                }
            }
        }
        when {
            busy && items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            items.isEmpty() -> EmptyState(
                if (language == "hi") "अभी कोई approved structured lesson उपलब्ध नहीं है" else "No approved structured lessons yet",
                if (language == "hi") "Content, source, visual और bilingual review पूरा होने के बाद published lessons यहाँ दिखेंगे।"
                else "Published lessons appear here only after content, source, visual and bilingual reviews are approved."
            )
            active != null -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (language == "hi") "Topic ${safeIndex + 1} / ${items.size}" else "Topic ${safeIndex + 1} of ${items.size}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    val code = active.optString("subjectCode")
                    val subjectName = subjects.firstOrNull {
                        it.textAny("subject_code", "code") == code
                    }?.textAny("subject_name", "display_name").orEmpty().ifBlank { code }
                    Text(courseName + " · " + subjectName,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                LinearProgressIndicator(progress = { (safeIndex + 1).toFloat() / items.size.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth())
                Card(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text((if (language == "hi") "अध्याय " else "Chapter ") + active.optInt("chapterNumber") +
                            ": " + active.optString("chapterTitle"),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        Text(active.optString("title").ifBlank { if (language == "hi") "पाठ" else "Lesson" },
                            style = MaterialTheme.typography.headlineSmall)
                        Text((if (language == "hi") "विषय " else "Topic ") + active.optInt("topicNumber"),
                            style = MaterialTheme.typography.bodyMedium)
                        if (active.optInt("estimatedMinutes") > 0) {
                            Text(active.optInt("estimatedMinutes").toString() + (if (language == "hi") " मिनट" else " min"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(onClick = { onOpenLesson(active) }, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().height(42.dp)) {
                            Text(if (language == "hi") "पाठ जारी रखें" else "Continue lesson")
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (safeIndex > 0) OutlinedButton(onClick = { selectedIndex = safeIndex - 1 }, enabled = !busy,
                        modifier = Modifier.weight(1f).height(40.dp)) {
                        Text(if (language == "hi") "← पिछला topic" else "← Previous")
                    }
                    if (safeIndex < items.lastIndex) OutlinedButton(onClick = { selectedIndex = safeIndex + 1 }, enabled = !busy,
                        modifier = Modifier.weight(1f).height(40.dp)) {
                        Text(if (language == "hi") "अगला topic →" else "Next topic →")
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicNavigationBar(
    language: String,
    showPrevious: Boolean,
    showNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    if (!showPrevious && !showNext) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showPrevious) {
            OutlinedButton(onClick = onPrevious, modifier = Modifier.weight(1f).height(40.dp)) {
                Text(if (language == "hi") "← पिछला topic" else "← Previous topic",
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        if (showNext) {
            Button(onClick = onNext, modifier = Modifier.weight(1f).height(40.dp)) {
                Text(if (language == "hi") "अगला topic →" else "Next topic →",
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/**
 * Renders the dedicated structured-lesson route outside the main route switch.
 *
 * Keeping this screen separate limits Compose-generated method size while preserving
 * the same answer-saving callbacks and lesson navigation.
 */
@Composable
private fun StructuredLessonRouteContent(
    lesson: JSONObject,
    language: String,
    learningLanguage: String,
    artifactId: String,
    savedResponses: JSONObject,
    pendingQuestionIds: Set<String>,
    pendingActivityIds: Set<String>,
    courseId: Long,
    availableLessons: List<JSONObject>,
    onTutor: () -> Unit,
    onSubmitResponse: (String, String, String) -> Unit,
    onSaveActivity: (String, String, String) -> Unit,
    onOpenDocument: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Button(
                onClick = onTutor,
                enabled = courseId > 0L,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(localizedUiText("Ask the AI tutor about this topic"))
            }

            StructuredLessonRenderer(
                lesson = lesson,
                language = learningLanguage,
                studentMode = true,
                savedResponses = savedResponses,
                submittingQuestionIds = pendingQuestionIds,
                savingActivityIds = pendingActivityIds,
                onSubmitResponse = { questionId, responseJson ->
                    onSubmitResponse(artifactId, questionId, responseJson)
                },
                onSaveActivity = { blockId, responseJson ->
                    onSaveActivity(artifactId, blockId, responseJson)
                }
            )

            StructuredLessonResourcesPanel(
                artifactId = artifactId,
                language = learningLanguage,
                courseId = courseId,
                onOpenLearningDocument = onOpenDocument
            )
        }

        val currentLessonIndex = availableLessons.indexOfFirst {
            it.optString("artifactId") == artifactId
        }
        TopicNavigationBar(
            language = language,
            showPrevious = currentLessonIndex > 0,
            showNext = currentLessonIndex >= 0 && currentLessonIndex < availableLessons.lastIndex,
            onPrevious = onPrevious,
            onNext = onNext
        )
    }
}

@Composable
private fun LessonScreen(
    lesson: JSONObject,
    language: String,
    answers: MutableMap<String, String>,
    feedbacks: MutableMap<String, String>,
    answerLocks: Map<String, Boolean>,
    busy: Boolean,
    onAnswerChange: (String, String) -> Unit,
    onAnswer: (JSONObject, String) -> Unit,
    onPractice: () -> Unit,
    onTutor: () -> Unit,
    onTutorQuestion: (Long) -> Unit,
    hasPreviousTopic: Boolean,
    hasNextTopic: Boolean,
    onPreviousTopic: () -> Unit,
    onNextTopic: () -> Unit,
    structuredLanguage: String,
    structuredSavedResponses: JSONObject,
    structuredSubmittingQuestionIds: Set<String>,
    structuredSavingActivityIds: Set<String>,
    onStructuredQuestionSubmit: (String, String, String) -> Unit,
    onStructuredActivitySave: (String, String, String) -> Unit
) {
    val lessonId = lesson.longAny("id", "lesson_id")
    // Sort explicitly by the sequence authored in the backend; keep a stable ID tie-breaker.
    val blocks = lesson.optJSONArray("blocks")?.objectItems()?.sortedWith(
        compareBy<JSONObject> { it.optInt("sequence_no", Int.MAX_VALUE) }
            .thenBy { it.optLong("id", Long.MAX_VALUE) }
    ) ?: emptyList()
    val questions = lesson.optJSONArray("questions")?.objectItems() ?: emptyList()
    Box(modifier = Modifier.fillMaxSize().pointerInput(lessonId, hasPreviousTopic, hasNextTopic) {
        var dragX = 0f
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, dragAmount ->
                dragX += dragAmount
                change.consume()
            },
            onDragEnd = {
                val threshold = 72.dp.toPx()
                if (dragX >= threshold && hasPreviousTopic) onPreviousTopic()
                else if (dragX <= -threshold && hasNextTopic) onNextTopic()
                dragX = 0f
            },
            onDragCancel = { dragX = 0f }
        )
    }) {
        Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(lesson.textAny("chapter_name", "chapterName"), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary)
            Text(lesson.textAny("title").ifBlank { localizedUiText("Lesson") }, style = MaterialTheme.typography.headlineSmall)
            Text(lesson.textAny("summary"), style = MaterialTheme.typography.bodyLarge)
            if (blocks.isEmpty()) {
                EmptyState("पाठ की सामग्री उपलब्ध नहीं", "इस प्रकाशित पाठ में अभी कोई पढ़ने योग्य ब्लॉक नहीं मिला।")
            } else {
                blocks.forEach { block ->
                    LessonContentBlock(block = block, language = language, onTutorOpen = onTutor)
                }
            }
            if (questions.isNotEmpty()) {
                Text(if (language == "hi") "अब खुद करें" else "Try it yourself",
                    style = MaterialTheme.typography.headlineSmall)
                questions.forEach { question ->
                    val id = question.longAny("id", "questionId", "question_id").toString()
                    val answer = answers[id] ?: ""
                    QuestionCard(
                        question = question,
                        answer = answer,
                        onAnswerChange = { onAnswerChange(id, it) },
                        onSubmit = { onAnswer(question, answer) },
                        locked = question.optBoolean("saved_correct") || answerLocks[id] == true,
                        saving = busy,
                        feedback = feedbacks[id],
                        status = if (question.optBoolean("attempted") || answerLocks[id] == true)
                            "उत्तर सुरक्षित है।" else null,
                        onTutorHelp = { onTutorQuestion(question.longAny("id", "questionId", "question_id")) }
                    )
                }
            }
            // Keep legacy MCQs in their original cards, while retaining extra structured question types.
            val optionalStructuredLesson = remember(lessonId, lesson) {
                lesson.optJSONObject("structured_lesson")?.let { structuredLesson ->
                    structuredLessonWithoutLegacyMcqDuplicates(structuredLesson, lesson)
                }
            }
            val optionalArtifactId = optionalStructuredLesson?.optString("artifact_id").orEmpty()
            var showOptionalStructured by rememberSaveable(lessonId) { mutableStateOf(false) }
            if (optionalStructuredLesson != null && optionalArtifactId.isNotBlank()) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { showOptionalStructured = !showOptionalStructured },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showOptionalStructured) {
                        if (language == "hi") "संरचित पाठ छिपाएँ" else "Hide optional structured lesson"
                    } else {
                        if (language == "hi") "वैकल्पिक संरचित पाठ खोलें" else "Open optional structured lesson"
                    })
                }
                if (showOptionalStructured) {
                    StructuredLessonRenderer(
                        lesson = optionalStructuredLesson,
                        language = structuredLanguage,
                        studentMode = true,
                        showPractice = false,
                        savedResponses = structuredSavedResponses,
                        submittingQuestionIds = structuredSubmittingQuestionIds,
                        savingActivityIds = structuredSavingActivityIds,
                        onSubmitResponse = { questionId, responseJson ->
                            onStructuredQuestionSubmit(optionalArtifactId, questionId, responseJson)
                        },
                        onSaveActivity = { blockId, responseJson ->
                            onStructuredActivitySave(optionalArtifactId, blockId, responseJson)
                        }
                    )
                }
            }
            Text(if (language == "hi") "Recap" else "Recap", style = MaterialTheme.typography.headlineSmall)
            Text(lesson.textAny("summary").ifBlank {
                if (language == "hi") "मुख्य विचारों को दोहराएँ और अभ्यास से अपनी समझ जाँचें।"
                else "Review the key ideas and check your understanding with practice."
            }, style = MaterialTheme.typography.bodyLarge)
        }
        TopicNavigationBar(
            language = language,
            showPrevious = hasPreviousTopic,
            showNext = hasNextTopic,
            onPrevious = onPreviousTopic,
            onNext = onNextTopic
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPractice, enabled = !busy && lessonId > 0,
                modifier = Modifier.weight(1f).height(40.dp)) {
                Text(if (language == "hi") "अभ्यास शुरू करें" else "Start practice",
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        }
    }
}

@Composable
private fun PracticeScreen(
    practice: JSONObject,
    answers: MutableMap<String, String>,
    feedbacks: MutableMap<String, String>,
    busy: Boolean,
    onAnswerChange: (String, String) -> Unit,
    onAnswer: (JSONObject, String, (Boolean) -> Unit) -> Unit,
    language: String,
    onComplete: () -> Unit,
    onProgress: () -> Unit
) {
    val questions = practice.optJSONArray("questions")?.objectItems() ?: emptyList()
    val sessionId = practice.longAny("sessionId", "session_id")
    val statusText = practice.textAny("status")
    var currentQuestionIndex by rememberSaveable(sessionId) {
        mutableStateOf(questions.indexOfFirst { !it.optBoolean("answered") }
            .let { firstUnanswered -> if (firstUnanswered >= 0) firstUnanswered else questions.size })
    }
    LaunchedEffect(sessionId, questions.size) {
        currentQuestionIndex = currentQuestionIndex.coerceIn(0, questions.size)
    }
    if (questions.isNotEmpty() && currentQuestionIndex >= questions.size) {
        val correctCount = questions.count { it.has("lastCorrect") && !it.isNull("lastCorrect") && it.optBoolean("lastCorrect") }
        val gradedCount = questions.count { it.has("lastCorrect") && !it.isNull("lastCorrect") }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(if (language == "hi") "बहुत अच्छा! अभ्यास पूरा हुआ।" else "Well done! Practice complete.",
                style = MaterialTheme.typography.headlineSmall)
            Text(practice.textAny("message").ifBlank {
                if (language == "hi") "इस अभ्यास सत्र के प्रश्न पूरे हो गए हैं।" else "You have reached the end of this practice session."
            }, style = MaterialTheme.typography.bodyMedium)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (language == "hi") "इस सत्र का परिणाम" else "Session result",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (gradedCount > 0) {
                            if (language == "hi") "$correctCount / $gradedCount प्रश्नों का नवीनतम जाँचा गया उत्तर सही है"
                            else "$correctCount of $gradedCount questions have a correct latest graded answer"
                        } else if (language == "hi") {
                            "आपके उत्तर सुरक्षित हैं।"
                        } else {
                            "Your submitted answers have been saved."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (language == "hi") "प्रगति जाँचे गए उत्तरों के आधार पर सुरक्षित होती है।"
                        else "Learning progress is updated from graded answers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(onClick = onComplete, modifier = Modifier.fillMaxWidth()) {
                Text(if (language == "hi") "पाठ पर लौटें" else "Return to lesson")
            }
            TextButton(onClick = onProgress, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (language == "hi") "मेरी प्रगति देखें" else "View my progress")
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (language == "hi") "अब खुद करके देखें" else "Now, put it into practice",
                style = MaterialTheme.typography.headlineSmall)
            Text(practice.textAny("message").ifBlank {
                if (language == "hi") "पहले खुद सोचें, फिर उत्तर जमा करें और feedback से सीखें।"
                else "Think it through, submit your answer, and learn from the feedback."
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                (if (language == "hi") "सत्र " else "Session ") + sessionId +
                    " · " + (if (language == "hi") "स्थिति " else "Status ") + statusText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (questions.isEmpty()) {
                EmptyState(
                    if (language == "hi") "अभ्यास प्रश्न उपलब्ध नहीं" else "No practice questions available",
                    if (language == "hi") "इस पाठ के लिए स्वीकृत प्रश्न उपलब्ध होने पर अभ्यास शुरू हो सकेगा।"
                    else "Practice will be available when approved questions are published for this lesson."
                )
            } else {
                val safeIndex = currentQuestionIndex.coerceIn(0, questions.lastIndex)
                val question = questions[safeIndex]
                val id = question.longAny("id", "questionId", "question_id").toString()
                val hasLast = question.has("lastCorrect") && !question.isNull("lastCorrect")
                val lastCorrect = if (hasLast) question.optBoolean("lastCorrect") else null
                val attemptCount = question.optInt("attemptCount", 0)
                val existing = answers[id] ?: question.textAny("answer")
                val answered = question.optBoolean("answered")
                val canAdvance = answered || (!hasLast && attemptCount > 0)
                val statusMessage = when {
                    answered && lastCorrect == true -> if (language == "hi") "उत्तर सही है और सुरक्षित है।" else "Correct answer saved."
                    answered && lastCorrect == null -> if (language == "hi") "उत्तर सुरक्षित है; मूल्यांकन बाकी है।" else "Answer saved; review may still be pending."
                    !answered && lastCorrect == false && attemptCount > 0 -> if (language == "hi") "पिछला उत्तर सही नहीं था। फिर प्रयास करें।" else "The previous answer was incorrect. Try again."
                    else -> null
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (language == "hi") "प्रश्न ${safeIndex + 1} / ${questions.size}" else "Question ${safeIndex + 1} of ${questions.size}",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (language == "hi") "${(safeIndex * 100 / questions.size)}% पूरा" else "${(safeIndex * 100 / questions.size)}% complete",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { (safeIndex + 1).toFloat() / questions.size.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuestionCard(
                        question = question,
                        answer = existing,
                        onAnswerChange = { onAnswerChange(id, it) },
                        onSubmit = { onAnswer(question, existing) {} },
                        locked = answered,
                        saving = busy,
                        feedback = feedbacks[id],
                        status = statusMessage,
                        submitLabel = if (language == "hi") "उत्तर जमा करें" else "Submit answer",
                        showSubmitButton = false
                    )
                }
                val canSkipEmpty = existing.isBlank() && lastCorrect != false
                val primaryLabel = when {
                    safeIndex == questions.lastIndex && existing.isNotBlank() && !answered ->
                        if (language == "hi") "सहेजें और पूरा करें" else "Save & Finish"
                    safeIndex == questions.lastIndex ->
                        if (language == "hi") "अभ्यास पूरा करें" else "Finish practice"
                    existing.isNotBlank() && !answered ->
                        if (language == "hi") "सहेजें और आगे" else "Save & Next"
                    else -> if (language == "hi") "अगला" else "Next"
                }
                CompactQuestionActions(
                    language = language,
                    showPrevious = safeIndex > 0,
                    showPrimary = true,
                    actionsEnabled = !busy,
                    canSave = !busy && !answered && existing.isNotBlank(),
                    canClear = !busy && !answered && existing.isNotBlank(),
                    primaryLabel = primaryLabel,
                    primaryEnabled = !busy && (canAdvance || existing.isNotBlank() || canSkipEmpty),
                    onPrevious = { currentQuestionIndex = (safeIndex - 1).coerceAtLeast(0) },
                    onSave = {
                        if (!busy && !answered && existing.isNotBlank()) onAnswer(question, existing) {}
                    },
                    onClear = {
                        if (!busy && !answered && existing.isNotBlank()) onAnswerChange(id, "")
                    },
                    onPrimary = {
                        if (busy) return@CompactQuestionActions
                        when {
                            answered && canAdvance -> currentQuestionIndex = safeIndex + 1
                            existing.isBlank() && canSkipEmpty -> currentQuestionIndex = safeIndex + 1
                            existing.isNotBlank() && !answered -> onAnswer(question, existing) { allowed ->
                                if (allowed) currentQuestionIndex = safeIndex + 1
                            }
                        }
                    }
                )
            }
            Text(
                if (language == "hi") "सिर्फ स्वीकृत प्रश्न · आपके उत्तर सुरक्षित रूप से सहेजे जाते हैं।"
                else "Approved questions only · Your answers are saved securely.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiagnosticScreen(
    diagnostic: JSONObject,
    answers: MutableMap<String, String>,
    feedbacks: MutableMap<String, String>,
    busy: Boolean,
    language: String,
    loadFailed: Boolean,
    onAnswerChange: (String, String) -> Unit,
    onAnswer: (JSONObject, String) -> Unit,
    onSubmit: () -> Unit,
    onRefresh: () -> Unit
) {
    val questions = diagnostic.optJSONArray("questions")?.objectItems() ?: emptyList()
    val attemptId = diagnostic.longAny("attemptId", "attempt_id")
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(localizedUiText("प्रारंभिक जाँच"), style = MaterialTheme.typography.headlineSmall)
        if (busy && diagnostic.length() == 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator()
                Text(if (language == "hi") "जाँच लोड हो रही है…" else "Loading diagnostic…")
            }
        } else if (loadFailed && diagnostic.length() == 0) {
            EmptyState(
                if (language == "hi") "जाँच लोड नहीं हो पाई" else "Diagnostic couldn't be loaded",
                if (language == "hi") "ऊपर दिया गया error जाँचें और फिर प्रयास करें।"
                else "Check the error above and retry."
            )
            Button(onClick = onRefresh, enabled = !busy) {
                Text(if (language == "hi") "फिर प्रयास करें" else "Retry")
            }
        } else if (diagnostic.optBoolean("completed")) {
            EmptyState("जाँच पूरी हो चुकी है", "आपकी आगे की पढ़ाई और अनुशंसाएँ सर्वर पर उपलब्ध प्रगति के अनुसार हैं।")
            Button(onClick = onRefresh, enabled = !busy) { Text(localizedUiText("स्थिति रिफ्रेश करें")) }
        } else if (!diagnostic.optBoolean("available")) {
            EmptyState("जाँच अभी उपलब्ध नहीं", "आपकी कक्षा और विषयों के लिए स्वीकृत प्रश्न उपलब्ध होने पर यहाँ जाँच शुरू हो सकेगी।")
            Button(onClick = onRefresh, enabled = !busy) { Text(localizedUiText("दोबारा जाँचें")) }
        } else {
            Text(localizedUiText("प्रश्न: ") + questions.size + "  •  जवाब सर्वर पर सुरक्षित होंगे।")
            LazyColumn(modifier = Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(questions) { question ->
                    val id = question.longAny("id", "questionId", "question_id").toString()
                    val value = answers[id] ?: question.textAny("selectedAnswer")
                    QuestionCard(
                        question = question,
                        answer = value,
                        onAnswerChange = { onAnswerChange(id, it) },
                        onSubmit = { onAnswer(question, value) },
                        locked = question.optBoolean("answered"),
                        saving = busy,
                        feedback = feedbacks[id],
                        status = if (question.optBoolean("answered")) "उत्तर सुरक्षित है।" else null
                    )
                }
            }
            Button(onClick = onSubmit, enabled = !busy && attemptId > 0, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(localizedUiText("जाँच जमा करें"))
            }
        }
    }
}

@Composable
private fun AssessmentListScreen(
    assessmentOnlyCourse: Boolean = false,
    noEnrolledCourses: Boolean,
    subject: String,
    assessmentItems: List<JSONObject>,
    offlineItems: List<JSONObject>,
    total: Int,
    pageSize: Int,
    pageOffset: Int,
    language: String,
    busy: Boolean,
    onPageChange: (Int, Int) -> Unit,
    onSubject: (String) -> Unit,
    onOpen: (JSONObject) -> Unit,
    onPrepareOffline: (JSONObject) -> Unit,
    onResults: () -> Unit,
    onRefresh: () -> Unit,
    onMarketplace: () -> Unit = {}
) {
    val compact = LocalConfiguration.current.screenWidthDp < 390
    val pageCount = ((total + pageSize - 1) / pageSize).coerceAtLeast(1)
    val pageIndex = (pageOffset / pageSize).coerceIn(0, pageCount - 1)
    var pageSizeMenuExpanded by remember { mutableStateOf(false) }
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    if (noEnrolledCourses) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudentEnrollmentEmptyState(
                icon = "✓",
                title = localizedUiText("Tests and results need a course"),
                message = localizedUiText("Your practice activities will appear here once you enroll in a course."),
                primaryLabel = localizedUiText("Explore Marketplace"),
                onPrimary = onMarketplace
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(localizedUiText("टेस्ट और मूल्यांकन"), style = MaterialTheme.typography.headlineSmall)
        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                if (!assessmentOnlyCourse) {
                    if (subject == "ALL") Button(onClick = { onSubject("ALL") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(t("All", "सभी")) }
                    else TextButton(onClick = { onSubject("ALL") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(t("All", "सभी")) }
                    if (subject == "maths") Button(onClick = { onSubject("maths") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("गणित")) }
                    else TextButton(onClick = { onSubject("maths") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("गणित")) }
                    if (subject == "science") Button(onClick = { onSubject("science") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("विज्ञान")) }
                    else TextButton(onClick = { onSubject("science") }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("विज्ञान")) }
                } else {
                    Text(t("Exam series", "परीक्षा श्रृंखला"), modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onResults, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("मेरे परिणाम")) }
                TextButton(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) { Text(localizedUiText("रिफ्रेश")) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                if (!assessmentOnlyCourse) {
                    if (subject == "ALL") Button(onClick = { onSubject("ALL") }, enabled = !busy) { Text(t("All subjects", "सभी विषय")) }
                    else TextButton(onClick = { onSubject("ALL") }, enabled = !busy) { Text(t("All subjects", "सभी विषय")) }
                    if (subject == "maths") Button(onClick = { onSubject("maths") }, enabled = !busy) { Text(localizedUiText("गणित")) }
                    else TextButton(onClick = { onSubject("maths") }, enabled = !busy) { Text(localizedUiText("गणित")) }
                    if (subject == "science") Button(onClick = { onSubject("science") }, enabled = !busy) { Text(localizedUiText("विज्ञान")) }
                    else TextButton(onClick = { onSubject("science") }, enabled = !busy) { Text(localizedUiText("विज्ञान")) }
                } else {
                    Text(t("Exam series", "परीक्षा श्रृंखला"), style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onResults, enabled = !busy) { Text(localizedUiText("मेरे परिणाम")) }
                TextButton(onClick = onRefresh, enabled = !busy) { Text(localizedUiText("रिफ्रेश")) }
            }
        }
        if (offlineItems.isNotEmpty() || assessmentItems.any { it.optBoolean("offline_enabled") }) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(localizedUiText("संरक्षित offline test"), style = MaterialTheme.typography.titleSmall)
                    Text(localizedUiText("The offline timer starts immediately. Answers remain encrypted on this device; no local score is shown. When online, the server syncs and grades answers. This is only for staff-approved low-stakes tests."),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (offlineItems.isNotEmpty()) {
                item { Text(t("Offline attempts to resume", "जारी रखने के लिए ऑफ़लाइन प्रयास"), style = MaterialTheme.typography.titleMedium) }
                items(offlineItems) { item ->
                    AssessmentRowCard(item, language, busy, onOpen, onPrepareOffline)
                }
            }
            item { Text(t("Available tests", "उपलब्ध टेस्ट"), style = MaterialTheme.typography.titleMedium) }
            if (assessmentItems.isEmpty() && !busy && total <= 0) {
                item { EmptyState("कोई प्रकाशित टेस्ट नहीं", "सिर्फ उपलब्ध और आपके खाते के लिए अनुमत मूल्यांकन यहाँ दिखेंगे।") }
            } else if (total > 0) {
                item {
                    if (compact) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                if (language == "hi") "पृष्ठ " + (pageIndex + 1) + " / " + pageCount + " • कुल " + total
                                else "Page " + (pageIndex + 1) + " of " + pageCount + " • " + total + " tests",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                Box(modifier = Modifier.weight(1f)) {
                                    TextButton(onClick = { pageSizeMenuExpanded = true }) {
                                        Text(t("Rows: ", "पंक्तियाँ: ") + pageSize)
                                    }
                                    DropdownMenu(expanded = pageSizeMenuExpanded, onDismissRequest = { pageSizeMenuExpanded = false }) {
                                        listOf(10, 20, 50).forEach { size ->
                                            DropdownMenuItem(text = { Text(size.toString()) },
                                                onClick = { pageSizeMenuExpanded = false; onPageChange(size, 0) })
                                        }
                                    }
                                }
                                TextButton(onClick = { onPageChange(pageSize, ((pageIndex - 1).coerceAtLeast(0)) * pageSize) },
                                    enabled = pageIndex > 0 && !busy) { Text(t("Previous", "पिछला")) }
                                TextButton(onClick = { onPageChange(pageSize, (pageIndex + 1) * pageSize) },
                                    enabled = pageIndex < pageCount - 1 && !busy) { Text(t("Next", "अगला")) }
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()) {
                            Text(if (language == "hi") "पृष्ठ " + (pageIndex + 1) + " / " + pageCount + " • कुल " + total
                                else "Page " + (pageIndex + 1) + " of " + pageCount + " • " + total + " tests",
                                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Box {
                                TextButton(onClick = { pageSizeMenuExpanded = true }) { Text(t("Rows: ", "पंक्तियाँ: ") + pageSize) }
                                DropdownMenu(expanded = pageSizeMenuExpanded, onDismissRequest = { pageSizeMenuExpanded = false }) {
                                    listOf(10, 20, 50).forEach { size ->
                                        DropdownMenuItem(text = { Text(size.toString()) },
                                            onClick = { pageSizeMenuExpanded = false; onPageChange(size, 0) })
                                    }
                                }
                            }
                            TextButton(onClick = { onPageChange(pageSize, ((pageIndex - 1).coerceAtLeast(0)) * pageSize) },
                                enabled = pageIndex > 0 && !busy) { Text(t("Previous", "← पिछला")) }
                            TextButton(onClick = { onPageChange(pageSize, (pageIndex + 1) * pageSize) },
                                enabled = pageIndex < pageCount - 1 && !busy) { Text(t("Next", "अगला →")) }
                        }
                    }
                }
            }
            items(assessmentItems) { item ->
                AssessmentRowCard(item, language, busy, onOpen, onPrepareOffline)
            }
        }
    }
}

@Composable
private fun AssessmentRowCard(
    item: JSONObject,
    language: String,
    busy: Boolean,
    onOpen: (JSONObject) -> Unit,
    onPrepareOffline: (JSONObject) -> Unit
) {
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    val used = item.optInt("attempts_used", 0)
    val max = item.optInt("max_attempts", 1)
    val offlineLocal = item.optBoolean("offline_local")
    val pendingSync = item.textAny("offline_state") == "QUEUED" || item.textAny("offline_state") == "SYNC_ERROR"
    val isBpscTreMock = item.textAny("scoring_policy_code") == "BPSC_TRE_4_2026"
    val hasInProgressAttempt = item.optLong("in_progress_attempt_id", 0L) > 0L
    var showBpscStartConfirm by remember(item.optLong("assessment_id", 0L)) { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.textAny("title").ifBlank { t("Assessment", "मूल्यांकन") }, style = MaterialTheme.typography.titleMedium)
            Text(item.textAny("description"), style = MaterialTheme.typography.bodyMedium)
            Text(item.textAny("chapter_name", "subject_name") + " • " +
                item.optInt("question_count", 0) + " " + t("questions", "प्रश्न") + " • " +
                item.optInt("duration_minutes", 0) + " " + t("minutes", "मिनट"),
                style = MaterialTheme.typography.bodySmall)
            Text(t("Attempts: ", "प्रयास: ") + used + " / " + max, style = MaterialTheme.typography.bodySmall)
            if (offlineLocal) {
                val stateLabel = when (item.textAny("offline_state")) {
                    "QUEUED" -> t("Offline answers saved · sync pending", "ऑफ़लाइन उत्तर सुरक्षित · sync बाकी")
                    "SYNC_ERROR" -> t("Offline answers saved · sync needs attention", "ऑफ़लाइन उत्तर सुरक्षित · sync में समस्या")
                    "SYNCED" -> when (item.textAny("offline_result_status")) {
                        "RELEASED" -> t("Synced · result released", "Sync हुआ · परिणाम जारी")
                        "AWAITING_REVIEW" -> t("Synced · awaiting teacher review", "Sync हुआ · शिक्षक की समीक्षा बाकी")
                        else -> t("Synced to server", "Server पर sync हुआ")
                    }
                    else -> t("Encrypted offline attempt ready", "Encrypted offline attempt तैयार")
                }
                Text(stateLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Button(onClick = {
                if (isBpscTreMock && !offlineLocal && !hasInProgressAttempt) showBpscStartConfirm = true
                else onOpen(item)
            }, enabled = !busy &&
                (offlineLocal || hasInProgressAttempt || used < max),
                modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    pendingSync -> t("Offline attempt / sync status", "ऑफ़लाइन प्रयास / sync स्थिति")
                    offlineLocal -> t("Continue offline test", "ऑफ़लाइन टेस्ट जारी रखें")
                    item.optLong("in_progress_attempt_id", 0L) > 0L -> t("Resume test", "टेस्ट जारी रखें")
                    else -> t("Start test", "टेस्ट शुरू करें")
                })
            }
            if (!offlineLocal && item.optBoolean("offline_enabled") &&
                item.optLong("in_progress_attempt_id", 0L) <= 0L && used < max) {
                TextButton(onClick = { onPrepareOffline(item) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(localizedUiText("Offline test शुरू करें (timer अभी शुरू होगा)"))
                }
            }
        }
    }
    if (showBpscStartConfirm) {
        AlertDialog(
            onDismissRequest = { if (!busy) showBpscStartConfirm = false },
            title = { Text(t("Before you start · BPSC TRE mock", "शुरू करने से पहले · BPSC TRE मॉक")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("150 questions · 150 minutes", "150 प्रश्न · 150 मिनट"))
                    Text(t("Part I: 30 Language questions. You need at least 9/30 to qualify; these marks do not add to merit.",
                        "भाग I: भाषा के 30 प्रश्न। अर्ह होने के लिए कम-से-कम 9/30 चाहिए; ये अंक मेरिट में नहीं जुड़ते।"))
                    Text(t("Parts II and III: 40 General Studies + 80 Computer Science = 120 merit marks.",
                        "भाग II और III: 40 सामान्य अध्ययन + 80 कंप्यूटर विज्ञान = 120 मेरिट अंक।"))
                    Text(t("Choose A–D to answer. Choose E (Not Attempted) for zero marks with no penalty. Leaving the response blank attracts a one-third deduction.",
                        "उत्तर देने के लिए A–D चुनें। E (प्रयास नहीं किया) चुनने पर शून्य अंक और कोई कटौती नहीं। उत्तर खाली छोड़ने पर एक-तिहाई अंक कटेंगे।"))
                    Text(t("The timer starts only after you confirm. Your answers are saved to this attempt; you cannot change them after submission.",
                        "पुष्टि करने के बाद ही समय शुरू होगा। उत्तर इसी प्रयास में सुरक्षित होंगे; जमा करने के बाद बदले नहीं जा सकेंगे।"))
                }
            },
            confirmButton = {
                TextButton(onClick = { showBpscStartConfirm = false; onOpen(item) }, enabled = !busy) {
                    Text(t("Start 150-minute test", "150 मिनट का टेस्ट शुरू करें"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBpscStartConfirm = false }, enabled = !busy) {
                    Text(t("Not now", "अभी नहीं"))
                }
            }
        )
    }
}


private data class StudentAssessmentTopicMetric(
    val name: String,
    val questions: Int,
    val correct: Int,
    val incorrect: Int,
    val unanswered: Int,
    val notAttempted: Int,
    val unscored: Int,
    val maxMarks: Double,
    val earnedMarks: Double,
    val penaltyMarks: Double
) {
    val accuracyPercent: Double?
        get() = if (correct + incorrect == 0) null else correct.toDouble() * 100.0 / (correct + incorrect)
    val netMarks: Double get() = earnedMarks - penaltyMarks
}

private fun assessmentQuestionLabels(question: JSONObject, vararg keys: String): List<String> {
    for (key in keys) {
        val raw = question.opt(key)
        val values = when (raw) {
            is JSONArray -> (0 until raw.length()).map { raw.optString(it).trim() }
            is String -> listOf(raw.trim())
            else -> emptyList()
        }.filter { it.isNotBlank() }
        if (values.isNotEmpty()) return values.distinct()
    }
    return emptyList()
}

private fun assessmentQuestionTopic(question: JSONObject): String =
    assessmentQuestionLabels(question, "topic").firstOrNull()
        ?: assessmentQuestionLabels(question, "topic_tags").firstOrNull()
        ?: "Uncategorised"

private fun studentAssessmentTopicMetrics(
    questions: List<JSONObject>,
    secondary: Boolean = false
): List<StudentAssessmentTopicMetric> {
    data class Accumulator(
        var questions: Int = 0,
        var correct: Int = 0,
        var incorrect: Int = 0,
        var unanswered: Int = 0,
        var notAttempted: Int = 0,
        var unscored: Int = 0,
        var maxMarks: Double = 0.0,
        var earnedMarks: Double = 0.0,
        var penaltyMarks: Double = 0.0
    )
    val groups = linkedMapOf<String, Accumulator>()
    questions.forEach { question ->
        val policy = question.textAny("section_result_policy").uppercase(Locale.ROOT)
        val section = question.textAny("section_code").uppercase(Locale.ROOT)
        if (policy.isNotBlank() && policy != "SCORED") return@forEach
        if (policy.isBlank() && section == "LANGUAGE_QUALIFYING") return@forEach
        val topics = if (secondary) {
            assessmentQuestionLabels(question, "subtopic") +
                assessmentQuestionLabels(question, "subtopic_tags")
        } else {
            listOf(assessmentQuestionTopic(question))
        }
        topics.distinct().forEach { topic ->
            val metric = groups.getOrPut(topic) { Accumulator() }
            metric.questions++
            when {
                question.optBoolean("isNotAttempted") -> metric.notAttempted++
                question.has("isCorrect") && !question.isNull("isCorrect") && question.optBoolean("isCorrect") ->
                    metric.correct++
                question.has("isCorrect") && !question.isNull("isCorrect") -> metric.incorrect++
                question.optBoolean("isBlank") || question.opt("answer") == null || question.isNull("answer") ||
                    question.opt("answer") == JSONObject.NULL ||
                    question.opt("answer").toString().isBlank() ||
                    question.opt("answer").toString() == "\"\"" ||
                    question.opt("answer").toString() == "[]" ||
                    question.opt("answer").toString() == "{}" -> metric.unanswered++
                else -> metric.unscored++
            }
            metric.maxMarks += question.optDouble("maxMarks", question.optDouble("max_marks", 0.0)).let {
                if (it.isFinite()) it else 0.0
            }
            metric.earnedMarks += question.optDouble("awardedMarks", question.optDouble("awarded_marks", 0.0)).let {
                if (it.isFinite()) it else 0.0
            }
            metric.penaltyMarks += question.optDouble("penaltyMarks", question.optDouble("penalty_marks", 0.0)).let {
                if (it.isFinite()) it else 0.0
            }
        }
    }
    return groups.map { (topic, metric) ->
        StudentAssessmentTopicMetric(topic, metric.questions, metric.correct, metric.incorrect,
            metric.unanswered, metric.notAttempted, metric.unscored, metric.maxMarks, metric.earnedMarks, metric.penaltyMarks)
    }.sortedWith(compareBy<StudentAssessmentTopicMetric> { it.accuracyPercent ?: 101.0 }
        .thenByDescending { it.incorrect }
        .thenBy { it.name.lowercase(Locale.ROOT) })
}

@Composable
internal fun AssessmentAttemptScreen(
    attempt: JSONObject,
    answers: MutableMap<String, String>,
    feedbacks: MutableMap<String, String>,
    certificateEligibility: Map<Long, JSONObject>,
    language: String,
    busy: Boolean,
    onIssueCertificate: (Long) -> Unit,
    onDownloadCertificate: (Long, String) -> Unit,
    onAnswerChange: (String, String) -> Unit,
    onSave: (JSONObject, String, () -> Unit) -> Unit,
    onSubmit: () -> Unit,
    onRefresh: () -> Unit
) {
    val questions = attempt.optJSONArray("questions")?.objectItems() ?: emptyList()
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    val attemptId = attempt.longAny("attempt_id", "attemptId", "id")
    var currentQuestionIndex by rememberSaveable(attemptId) { mutableStateOf(0) }
    LaunchedEffect(attemptId, questions.size) {
        currentQuestionIndex = currentQuestionIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
    }
    val safeQuestionIndex = currentQuestionIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
    val phase = attempt.textAny("status")
    val released = attempt.optBoolean("resultReleased")
    val offlinePendingSync = attempt.optBoolean("offlinePendingSync")
    val inProgress = phase == "IN_PROGRESS" && !offlinePendingSync
    var showSubmitConfirmation by rememberSaveable(attemptId) { mutableStateOf(false) }
    val deadlineText = attempt.textAny("deadline_at", "deadlineAt")
    val deadlineEpochMillis = remember(deadlineText) {
        AssessmentTimer.deadlineEpochMillis(deadlineText)
    }
    var nowEpochMillis by remember(attemptId, deadlineEpochMillis) { mutableStateOf(System.currentTimeMillis()) }
    var autoSubmittedAttemptId by remember { mutableStateOf(0L) }
    val remainingSeconds = deadlineEpochMillis?.let { ((it - nowEpochMillis) / 1000L).coerceAtLeast(0L) }

    val attemptCourseId = attempt.longAny("course_id", "courseId", "program_id")
    var incorrectPracticeProgress by remember(attemptId) { mutableStateOf<Map<Long, JSONObject>>(emptyMap()) }
    var practiceResponses by remember(attemptId) { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var practiceCorrectness by remember(attemptId) { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    var practiceExpanded by rememberSaveable(attemptId) { mutableStateOf(false) }
    var practiceQuestionIndex by rememberSaveable(attemptId) { mutableStateOf(0) }
    var practiceLoading by remember(attemptId) { mutableStateOf(false) }
    var practiceRefreshVersion by remember(attemptId) { mutableStateOf(0) }
    var practiceQuestionSaving by remember(attemptId) { mutableStateOf(0L) }
    var practiceError by remember(attemptId) { mutableStateOf("") }
    val practiceScope = rememberCoroutineScope()
    val incorrectQuestions = if (released) questions.filter {
        it.has("isCorrect") && !it.isNull("isCorrect") && !it.optBoolean("isCorrect")
    } else emptyList()
    val topicMetrics = remember(attemptId, questions, released) {
        if (released) studentAssessmentTopicMetrics(questions) else emptyList()
    }
    val microTopicMetrics = remember(attemptId, questions, released) {
        if (released) studentAssessmentTopicMetrics(questions, secondary = true) else emptyList()
    }
    val practicedCorrectlyCount = incorrectQuestions.count {
        incorrectPracticeProgress[it.longAny("attemptQuestionId", "attempt_question_id")]?.optBoolean("ever_correct") == true
    }

    LaunchedEffect(attemptId, attemptCourseId, released, practiceRefreshVersion) {
        if (!released || attemptId <= 0L || attemptCourseId <= 0L) {
            incorrectPracticeProgress = emptyMap()
            practiceLoading = false
        } else {
            practiceLoading = true
            practiceError = ""
            try {
                val progress = withContext(Dispatchers.IO) {
                    ApiClient.getObject("/api/v1/learning/assessment-attempts/" + attemptId +
                        "/incorrect-practice?courseId=" + attemptCourseId)
                }
                val items = progress.optJSONArray("items")?.objectItems() ?: emptyList()
                incorrectPracticeProgress = items.mapNotNull { item ->
                    val questionId = item.longAny("attempt_question_id", "attemptQuestionId")
                    if (questionId > 0L) questionId to item else null
                }.toMap()
            } catch (failure: Exception) {
                incorrectPracticeProgress = emptyMap()
                practiceError = failure.message ?: if (language == "hi")
                    "गलत प्रश्नों का अभ्यास इतिहास लोड नहीं हो सका।" else "Could not load incorrect-question practice history."
            } finally {
                practiceLoading = false
            }
        }
    }

    val deadlineReached = inProgress && remainingSeconds != null && remainingSeconds <= 0L

    LaunchedEffect(attemptId, deadlineEpochMillis, inProgress) {
        if (inProgress && deadlineEpochMillis != null) {
            while (true) {
                nowEpochMillis = System.currentTimeMillis()
                if (nowEpochMillis >= deadlineEpochMillis) break
                delay(1000)
            }
        }
    }

    LaunchedEffect(attemptId, deadlineReached, inProgress, offlinePendingSync, busy) {
        if (deadlineReached && inProgress && !offlinePendingSync && !busy &&
            attemptId > 0L && autoSubmittedAttemptId != attemptId) {
            autoSubmittedAttemptId = attemptId
            onSubmit()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(attempt.textAny("assessment_title", "title").ifBlank { "टेस्ट" }, style = MaterialTheme.typography.headlineSmall)
        Text(localizedUiText("प्रयास ") + attempt.optInt("attempt_number", 1) + " • स्थिति: " +
            if (offlinePendingSync) "OFFLINE_PENDING_SYNC" else phase, style = MaterialTheme.typography.bodySmall)
        if (inProgress && remainingSeconds != null) {
            val minutes = (remainingSeconds / 60L).toString().padStart(2, '0')
            val seconds = (remainingSeconds % 60L).toString().padStart(2, '0')
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(localizedUiText(if (deadlineReached) "समय पूरा" else "समय शेष"), style = MaterialTheme.typography.titleSmall)
                    Text(localizedUiText("$minutes:$seconds"), style = MaterialTheme.typography.titleLarge,
                        color = if (remainingSeconds <= 60L) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (deadlineReached) {
            Text(
                if (attempt.optBoolean("offlineMode"))
                    t("Time is up. Your encrypted answers are being queued for sync.",
                        "समय पूरा हो गया है। आपके सुरक्षित उत्तर sync queue में भेजे जा रहे हैं।")
                else t("Time is up. Your test is being submitted automatically.",
                    "समय पूरा हो गया है। आपका टेस्ट स्वतः जमा किया जा रहा है।"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (offlinePendingSync) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(localizedUiText("उत्तर इस device पर encrypted सुरक्षित हैं"), style = MaterialTheme.typography.titleSmall)
                    Text(localizedUiText("These answers are not graded here. When internet returns, the authenticated server syncs and grades them. The offline package can sync until 72 hours after the timer expires."),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (released) {
            val bpscTreResult = attempt.textAny("scoring_policy_code") == "BPSC_TRE_4_2026"
            val displayedScore = if (bpscTreResult) attempt.textAny("merit_score").ifBlank { attempt.textAny("final_score") }
                else attempt.textAny("final_score")
            val displayedMaximum = if (bpscTreResult) attempt.textAny("merit_max_score").ifBlank { attempt.textAny("max_score") }
                else attempt.textAny("max_score")
            Text(
                (if (bpscTreResult) t("Merit score: ", "मेरिट अंक: ") else localizedUiText("अंक: ")) +
                    displayedScore + " / " + displayedMaximum,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp)
            )
            if (bpscTreResult) {
                fun mark(value: String): String = value.toBigDecimalOrNull()
                    ?.stripTrailingZeros()?.toPlainString() ?: value.ifBlank { "0" }
                val scoredSections = attempt.optJSONArray("section_results")?.objectItems() ?: emptyList()
                val qualifyingSections = attempt.optJSONArray("qualifying_sections")?.objectItems() ?: emptyList()
                val categories = attempt.optJSONArray("category_minimums")?.objectItems() ?: emptyList()
                val languageScore = mark(attempt.textAny("language_qualifying_score"))
                val languageMaximum = mark(attempt.textAny("language_qualifying_max_score"))
                val languageMinimum = mark(attempt.textAny("language_minimum_score"))
                val languageQualified = attempt.optBoolean("language_qualifies")
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("BPSC TRE score breakdown", "BPSC TRE अंक विवरण"),
                            style = MaterialTheme.typography.titleMedium)
                        Text(t("Merit score", "मेरिट अंक") + ": " +
                            mark(attempt.textAny("merit_score")) + " / " +
                            mark(attempt.textAny("merit_max_score")),
                            style = MaterialTheme.typography.titleSmall)
                        Text(t("Language qualifying score", "भाषा अर्हता अंक") + ": " +
                            languageScore + " / " + languageMaximum + " · " +
                            t("minimum", "न्यूनतम") + " " + languageMinimum + " / " + languageMaximum,
                            style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (languageQualified) t("Language requirement: Qualified", "भाषा अर्हता: उत्तीर्ण")
                            else t("Language requirement: Not qualified", "भाषा अर्हता: उत्तीर्ण नहीं"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (languageQualified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        if (scoredSections.isNotEmpty()) {
                            Text(t("Merit sections", "मेरिट अनुभाग"), style = MaterialTheme.typography.titleSmall)
                            scoredSections.forEach { section ->
                                val name = section.textAny("section_name", "section_code")
                                Text(name + ": " + mark(section.textAny("net_score")) + " / " +
                                    mark(section.textAny("max_score")) +
                                    " · " + t("Correct", "सही") + " " + section.optInt("correct_count") +
                                    " · " + t("Incorrect", "गलत") + " " + section.optInt("incorrect_count") +
                                    " · " + t("Blank", "खाली") + " " + section.optInt("blank_count") +
                                    " · E " + section.optInt("not_attempted_count"),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (qualifyingSections.isNotEmpty()) {
                            Text(t("Qualifying section detail", "अर्हकारी अनुभाग विवरण"),
                                style = MaterialTheme.typography.titleSmall)
                            qualifyingSections.forEach { section ->
                                Text(section.textAny("section_name", "section_code") + ": " +
                                    mark(section.textAny("net_score")) + " / " + mark(section.textAny("max_score")) +
                                    " · " + t("Incorrect", "गलत") + " " + section.optInt("incorrect_count") +
                                    " · " + t("Blank", "खाली") + " " + section.optInt("blank_count") +
                                    " · E " + section.optInt("not_attempted_count"),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (categories.isNotEmpty()) {
                            Text(t("Category minimums (reference only)", "श्रेणीवार न्यूनतम अंक (केवल संदर्भ)"),
                                style = MaterialTheme.typography.titleSmall)
                            categories.forEach { category ->
                                Text(category.textAny("label") + ": " +
                                    mark(category.textAny("minimum_marks")) + " / " +
                                    mark(category.textAny("denominator_marks")) + " (" +
                                    mark(category.textAny("minimum_percent")) + "%)",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Text(attempt.textAny("category_minimums_basis_note"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(t("These are reference thresholds, not a personal pass/fail result. Candidate category and domicile are not inferred.",
                                "ये संदर्भ हेतु सीमाएँ हैं, व्यक्तिगत उत्तीर्ण/अनुत्तीर्ण परिणाम नहीं। अभ्यर्थी की श्रेणी या निवास का अनुमान नहीं लगाया गया है।"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            val certificate = certificateEligibility[attemptId]
            val certificateStatus = certificate?.optString("certificate_status").orEmpty()
            val certificateId = certificate?.optLongAny("certificate_id", "certificateId") ?: 0L
            Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(if (language == "hi") "इस result का certificate" else "Certificate for this result",
                        style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (language == "hi") "Admin-created test, qualifying released score और सभी published lessons पूरे होना ज़रूरी है।"
                        else "Requires an admin-created test, a qualifying released score and completion of all published lessons.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    when {
                        certificateStatus == "ISSUED" && certificateId > 0L -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onDownloadCertificate(certificateId, "pdf") }, enabled = !busy) {
                                Text(if (language == "hi") "PDF सेव करें" else "Save PDF")
                            }
                            OutlinedButton(onClick = { onDownloadCertificate(certificateId, "png") }, enabled = !busy) {
                                Text(if (language == "hi") "PNG सेव करें" else "Save PNG")
                            }
                        }
                        certificateStatus == "REVOKED" -> Text(
                            if (language == "hi") "यह certificate निरस्त है।"
                            else "This certificate has been revoked.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
                        )
                        certificate?.optBoolean("eligible", false) == true -> Button(
                            onClick = { onIssueCertificate(attemptId) }, enabled = !busy && attemptId > 0L,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (language == "hi") "प्रमाणपत्र जारी करें" else "Issue certificate") }
                        else -> {
                            val reason = certificate?.optString("eligibility_reason").orEmpty()
                            val message = when (reason) {
                                "ADMIN_CREATED_TEST_ONLY" -> if (language == "hi") "केवल admin-created tests पात्र हैं; practice और generated tests नहीं।" else "Only admin-created tests qualify; practice and generated tests do not."
                                "SUBJECT_COMPLETION_REQUIRED" -> if (language == "hi") "Test certificate के लिए सभी lessons पूरे करना ज़रूरी नहीं है; सभी published lessons केवल subject-completion certificate के लिए पूरे करें।" else "A test certificate does not require completing every lesson; all published lessons are required only for a subject-completion certificate."
                                "PASS_THRESHOLD_NOT_MET" -> if (language == "hi") "Score certificate threshold से कम है।" else "The score is below the certificate threshold."
                                "SUBJECT_TRACK_NOT_ACTIVE" -> if (language == "hi") "इस subject में active enrollment ज़रूरी है।" else "An active enrollment in this subject is required."
                                "PUBLISHED_LESSONS_NOT_AVAILABLE" -> if (language == "hi") "इस subject के published lessons उपलब्ध नहीं हैं।" else "Published lessons are not available for this subject yet."
                                else -> if (language == "hi") "Certificate eligibility अभी जाँची नहीं जा सकी। Results स्क्रीन खोलकर refresh करें।" else "Certificate eligibility could not be checked. Open the results screen to refresh."
                            }
                            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        } else if (phase == "AWAITING_REVIEW") {
            Text(localizedUiText("टेस्ट जमा है। लिखित उत्तरों का मूल्यांकन होने पर परिणाम जारी होगा।"), modifier = Modifier.padding(vertical = 8.dp))
        }
        if (questions.isEmpty()) {
            EmptyState(
                if (language == "hi") "प्रश्न उपलब्ध नहीं हैं" else "No questions available",
                if (language == "hi") "इस टेस्ट के प्रश्न लोड नहीं हो पाए। रिफ्रेश करके फिर प्रयास करें।" else "The test questions could not be loaded. Refresh and try again."
            )
        } else {
            val answeredCount = questions.count { item ->
                if (item.optBoolean("isDeletedQuestion")) return@count false
                val answerId = item.longAny("attemptQuestionId", "attempt_question_id").toString()
                (answers[answerId] ?: item.textAny("answer")).isNotBlank()
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (language == "hi") "प्रश्न ${safeQuestionIndex + 1} / ${questions.size}" else "Question ${safeQuestionIndex + 1} of ${questions.size}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (language == "hi") "$answeredCount उत्तर दिए" else "$answeredCount answered",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { (safeQuestionIndex + 1).toFloat() / questions.size.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    questions.forEachIndexed { questionIndex, item ->
                        val itemId = item.longAny("attemptQuestionId", "attempt_question_id").toString()
                        val deletedQuestion = item.optBoolean("isDeletedQuestion")
                        val itemAnswer = if (deletedQuestion) "" else answers[itemId] ?: item.textAny("answer")
                        val selected = questionIndex == safeQuestionIndex
                        val label = (questionIndex + 1).toString() + when {
                            deletedQuestion -> " · DEL"
                            itemAnswer.isNotBlank() -> " ✓"
                            else -> ""
                        }
                        val description = if (language == "hi") {
                            "प्रश्न ${questionIndex + 1}" + when {
                                deletedQuestion -> ", हटाया गया, केवल पढ़ने के लिए"
                                itemAnswer.isNotBlank() -> ", उत्तर दिया गया"
                                else -> ", अभी उत्तर नहीं दिया"
                            }
                        } else {
                            "Question ${questionIndex + 1}" + when {
                                deletedQuestion -> ", deleted, read only"
                                itemAnswer.isNotBlank() -> ", answered"
                                else -> ", unanswered"
                            }
                        }
                        val jump: () -> Unit = {
                            val active = questions[safeQuestionIndex]
                            val activeId = active.longAny("attemptQuestionId", "attempt_question_id").toString()
                            val activeDeleted = active.optBoolean("isDeletedQuestion")
                            val activeAnswer = if (activeDeleted) "" else answers[activeId] ?: active.textAny("answer")
                            val shouldSave = !activeDeleted && inProgress && !deadlineReached && !released &&
                                activeAnswer.isNotBlank() && activeAnswer != active.textAny("answer")
                            if (shouldSave) onSave(active, activeAnswer) { currentQuestionIndex = questionIndex }
                            else currentQuestionIndex = questionIndex
                        }
                        if (selected) {
                            Button(
                                onClick = jump,
                                enabled = !busy && !deadlineReached,
                                modifier = Modifier.widthIn(min = 44.dp).height(40.dp)
                                    .semantics { contentDescription = description },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                        } else {
                            OutlinedButton(
                                onClick = jump,
                                enabled = !busy && !deadlineReached,
                                modifier = Modifier.widthIn(min = 44.dp).height(40.dp)
                                    .semantics { contentDescription = description },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {

                    if (released) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(t("Topic-wise analysis", "विषय-वार विश्लेषण"),
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(t("Correct, incorrect, unanswered and not-classified counts are shown separately. Blank answers are not counted as incorrect.",
                                    "हर विषय के सही, गलत, खाली उत्तर और शुद्ध अंक। खाली उत्तरों को गलत नहीं गिना जाता।"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (topicMetrics.isEmpty()) {
                                    Text(t("Topic tags are not available for this result.", "इस परिणाम में विषय टैग उपलब्ध नहीं हैं।"),
                                        style = MaterialTheme.typography.bodySmall)
                                } else {
                                    topicMetrics.forEach { metric ->
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()) {
                                                Text(metric.name, style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                Text(metric.accuracyPercent?.let { "%.1f%%".format(Locale.ROOT, it) } ?: "—",
                                                    style = MaterialTheme.typography.labelLarge)
                                            }
                                            Text(t("Questions: ", "प्रश्न: ") + metric.questions +
                                                " · " + t("Correct: ", "सही: ") + metric.correct +
                                                " · " + t("Incorrect: ", "गलत: ") + metric.incorrect +
                                                " · " + t("Unanswered: ", "खाली: ") + metric.unanswered +
                                                " · " + t("Not Attempted (E): ", "E से छोड़े: ") + metric.notAttempted +
                                                " · " + t("Not classified: ", "वर्गीकृत नहीं: ") + metric.unscored,
                                                style = MaterialTheme.typography.bodySmall)
                                            Text(t("Net marks: ", "शुद्ध अंक: ") +
                                                "%.2f".format(Locale.ROOT, metric.netMarks) + " / " +
                                                "%.2f".format(Locale.ROOT, metric.maxMarks),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        HorizontalDivider()
                                    }
                                }
                                if (microTopicMetrics.isNotEmpty()) {
                                    var showMicroTopics by rememberSaveable(attemptId) { mutableStateOf(false) }
                                    TextButton(onClick = { showMicroTopics = !showMicroTopics }) {
                                        Text(if (showMicroTopics) t("Hide micro-topics", "सूक्ष्म-विषय छिपाएँ")
                                            else t("Show micro-topic breakdown", "सूक्ष्म-विषय विश्लेषण देखें"))
                                    }
                                    if (showMicroTopics) {
                                        microTopicMetrics.forEach { metric ->
                                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(metric.name, fontWeight = FontWeight.SemiBold)
                                                Text(t("Correct ", "सही ") + metric.correct +
                                                    " · " + t("Incorrect ", "गलत ") + metric.incorrect +
                                                    " · " + t("Unanswered ", "खाली ") + metric.unanswered +
                                                    " · " + t("Not Attempted (E) ", "E से छोड़े ") + metric.notAttempted +
                                                    " · " + t("Not classified ", "वर्गीकृत नहीं ") + metric.unscored +
                                                    " · " + t("Accuracy ", "सटीकता ") +
                                                    (metric.accuracyPercent?.let { "%.1f%%".format(Locale.ROOT, it) } ?: "—"),
                                                    style = MaterialTheme.typography.bodySmall)
                                            }
                                            HorizontalDivider()
                                        }
                                    }
                                }
                            }
                        }

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(t("Learn from your mistakes", "अपनी गलतियों से सीखें"),
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(t("Incorrect answers are collected into one practice set. Retry them and track your progress; practice never changes your official score or negative marking.",
                                    "गलत उत्तर एक अभ्यास सेट में साथ रखे गए हैं। दोबारा हल करें और प्रगति देखें; अभ्यास से आधिकारिक अंक या नकारात्मक अंक नहीं बदलते।"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Column {
                                        Text(t("Incorrect questions: ", "गलत प्रश्न: ") + incorrectQuestions.size,
                                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text(t("Corrected in practice: ", "अभ्यास में सुधरे: ") + practicedCorrectlyCount,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (incorrectQuestions.isNotEmpty()) {
                                        OutlinedButton(onClick = { practiceExpanded = !practiceExpanded }) {
                                            Text(if (practiceExpanded) t("Close", "बंद करें") else t("Practice", "अभ्यास"))
                                        }
                                    }
                                }
                                if (incorrectQuestions.isEmpty()) {
                                    Text(t("Great work — no incorrectly answered questions in this test.",
                                        "बहुत अच्छा — इस टेस्ट में कोई गलत उत्तर नहीं है।"),
                                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                                } else if (practiceExpanded) {
                                    Text(t("Separate practice session — the submitted paper is read-only.",
                                        "अलग अभ्यास सत्र — जमा किया गया प्रश्नपत्र केवल पढ़ने के लिए है।"),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    if (practiceLoading) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                    if (practiceError.isNotBlank()) {
                                        Text(practiceError, color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall)
                                        TextButton(onClick = { practiceRefreshVersion++ }) { Text(t("Retry loading", "फिर लोड करें")) }
                                    }
                                    val practiceIndex = practiceQuestionIndex.coerceIn(0, (incorrectQuestions.size - 1).coerceAtLeast(0))
                                    val retryQuestion = incorrectQuestions.getOrNull(practiceIndex)
                                    if (retryQuestion != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            OutlinedButton(
                                                onClick = { practiceQuestionIndex = (practiceIndex - 1).coerceAtLeast(0) },
                                                enabled = practiceIndex > 0 && practiceQuestionSaving == 0L
                                            ) { Text(t("Previous", "पिछला")) }
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(t("Missed question", "गलत प्रश्न") + " ${practiceIndex + 1} / ${incorrectQuestions.size}",
                                                    style = MaterialTheme.typography.titleSmall)
                                                Text(t("One at a time", "एक समय में एक"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            OutlinedButton(
                                                onClick = { practiceQuestionIndex = (practiceIndex + 1).coerceAtMost(incorrectQuestions.lastIndex) },
                                                enabled = practiceIndex < incorrectQuestions.lastIndex && practiceQuestionSaving == 0L
                                            ) { Text(t("Next", "अगला")) }
                                        }
                                        LinearProgressIndicator(
                                            progress = { (practiceIndex + 1).toFloat() / incorrectQuestions.size.toFloat() },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        val questionId = retryQuestion.longAny("attemptQuestionId", "attempt_question_id")
                                        val progress = incorrectPracticeProgress[questionId]
                                        val canPractice = progress?.optBoolean("practiceable", false) == true
                                        val checked = practiceCorrectness.containsKey(questionId)
                                        val questionTopic = assessmentQuestionTopic(retryQuestion)
                                        Card(modifier = Modifier.fillMaxWidth()) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                                Text(t("Topic: ", "विषय: ") + questionTopic, style = MaterialTheme.typography.titleSmall)
                                                Text(retryQuestion.textAny("prompt", "question", "text"),
                                                    style = MaterialTheme.typography.bodyMedium)
                                                Text(t("Practice attempts: ", "अभ्यास प्रयास: ") +
                                                    (progress?.optInt("practice_count", 0) ?: 0) +
                                                    if (progress?.optBoolean("ever_correct") == true)
                                                        t(" · Corrected at least once", " · कम-से-कम एक बार सही") else "",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                if (canPractice && !practiceLoading && practiceError.isBlank()) {
                                                    val answer = practiceResponses[questionId].orEmpty()
                                                    QuestionCard(
                                                        question = retryQuestion,
                                                        answer = answer,
                                                        onAnswerChange = { value -> practiceResponses = practiceResponses + (questionId to value) },
                                                        onSubmit = {},
                                                        locked = checked || practiceQuestionSaving == questionId,
                                                        saving = practiceQuestionSaving == questionId,
                                                        feedback = if (checked) {
                                                            if (practiceCorrectness[questionId] == true)
                                                                t("Correct — mistake corrected.", "सही — गलती सुधर गई।")
                                                            else t("Not correct yet. Review the answer and try again.", "अभी सही नहीं हुआ। उत्तर देखें और फिर कोशिश करें।")
                                                        } else null,
                                                        status = if (checked) t("Practice answer checked", "अभ्यास उत्तर जाँचा गया") else null,
                                                        showSubmitButton = false
                                                    )
                                                    if (checked) {
                                                        val answerPayload = retryQuestion.optJSONObject("correctAnswer")
                                                        val key = answerPayload?.textAny("value", "correctOption", "option_key", "key").orEmpty()
                                                        val options = retryQuestion.optJSONArray("options")?.objectItems() ?: emptyList()
                                                        val correctLabel = options.firstOrNull {
                                                            it.textAny("key", "option_key") == key
                                                        }?.textAny("label", "text").orEmpty()
                                                        if (correctLabel.isNotBlank()) {
                                                            Text(t("Correct answer: ", "सही उत्तर: ") + correctLabel,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                color = MaterialTheme.colorScheme.primary)
                                                        }
                                                        if (retryQuestion.textAny("explanation").isNotBlank()) {
                                                            Text(t("Explanation: ", "व्याख्या: ") + retryQuestion.textAny("explanation"),
                                                                style = MaterialTheme.typography.bodySmall)
                                                        }
                                                        OutlinedButton(onClick = {
                                                            practiceCorrectness = practiceCorrectness - questionId
                                                            practiceResponses = practiceResponses + (questionId to "")
                                                        }, enabled = practiceQuestionSaving == 0L) {
                                                            Text(t("Try again", "फिर प्रयास करें"))
                                                        }
                                                    } else {
                                                        Button(
                                                            onClick = {
                                                                practiceScope.launch {
                                                                    practiceQuestionSaving = questionId
                                                                    practiceError = ""
                                                                    try {
                                                                        val request = JSONObject()
                                                                            .put("attemptQuestionId", questionId)
                                                                            .put("answer", answer)
                                                                        val result = withContext(Dispatchers.IO) {
                                                                            ApiClient.postObject(
                                                                                "/api/v1/learning/assessment-attempts/" + attemptId +
                                                                                    "/incorrect-practice?courseId=" + attemptCourseId,
                                                                                request
                                                                            )
                                                                        }
                                                                        val correct = result.optBoolean("last_correct")
                                                                        practiceCorrectness = practiceCorrectness + (questionId to correct)
                                                                        incorrectPracticeProgress = incorrectPracticeProgress + (questionId to result)
                                                                    } catch (failure: Exception) {
                                                                        practiceError = failure.message ?: t("The practice answer could not be checked.",
                                                                            "अभ्यास उत्तर जाँचा नहीं जा सका।")
                                                                    } finally {
                                                                        practiceQuestionSaving = 0L
                                                                    }
                                                                }
                                                            },
                                                            enabled = !busy && practiceQuestionSaving == 0L && answer.isNotBlank() &&
                                                                !practiceLoading && practiceError.isBlank()
                                                        ) { Text(if (practiceQuestionSaving == questionId) t("Checking…", "जाँच रहे हैं…")
                                                            else t("Check answer", "उत्तर जाँचें")) }
                                                    }
                                                } else if (!practiceLoading) {
                                                    Text(t("This response needs human grading or the practice history is unavailable.",
                                                        "इस उत्तर के लिए मानवीय जाँच चाहिए या अभ्यास इतिहास उपलब्ध नहीं है。"),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val question = questions[safeQuestionIndex]
                    val id = question.longAny("attemptQuestionId", "attempt_question_id").toString()
                    val deletedQuestion = question.optBoolean("isDeletedQuestion")
                    val serverAnswer = question.textAny("answer")
                    val value = if (deletedQuestion) "" else answers[id] ?: serverAnswer
                    QuestionCard(
                        question = question,
                        answer = value,
                        onAnswerChange = { if (!deletedQuestion) onAnswerChange(id, it) },
                        onSubmit = { if (!deletedQuestion) onSave(question, value) {} },
                        locked = !inProgress || deadlineReached || deletedQuestion,
                        saving = busy,
                        language = language,
                        feedback = feedbacks[id],
                        status = if (deletedQuestion) {
                            t("DELETED · Read-only; original question retained for navigation.", "हटाया गया · केवल पढ़ने के लिए; मूल प्रश्न नेविगेशन हेतु सुरक्षित है।")
                        } else if (released) {
                            val bpscTreAssessment = attempt.textAny("scoring_policy_code") == "BPSC_TRE_4_2026"
                            val correctness = when {
                                bpscTreAssessment && question.optBoolean("isNotAttempted") ->
                                    t("E selected · zero marks, no penalty", "E चुना · शून्य अंक, कोई कटौती नहीं")
                                bpscTreAssessment && question.optBoolean("isBlank") ->
                                    t("Blank · one-third penalty", "खाली · एक-तिहाई कटौती")
                                question.has("isCorrect") && !question.isNull("isCorrect") ->
                                    if (question.optBoolean("isCorrect")) t("Correct", "सही") else t("Incorrect", "गलत")
                                else -> t("Reviewed", "जाँच पूरी")
                            }
                            t("Result: ", "परिणाम: ") + correctness + " • " +
                                t("Marks: ", "अंक: ") + question.textAny("awardedMarks", "maxMarks")
                        } else null,
                        submitLabel = "उत्तर सहेजें",
                        showSubmitButton = false
                    )
                    if (released) {
                        val correctAnswer = question.optJSONObject("correctAnswer")
                        val options = question.optJSONArray("options")?.objectItems() ?: emptyList()
                        val key = correctAnswer?.textAny("correctOption", "correct_option", "option_key", "key", "answer", "value").orEmpty()
                        val optionLabel = options.firstOrNull { it.textAny("key", "option_key") == key }?.textAny("label", "text").orEmpty()
                        val displayAnswer = optionLabel.ifBlank { key.ifBlank { correctAnswer?.toString().orEmpty() } }
                        if (displayAnswer.isNotBlank() && displayAnswer != "{}") {
                            LearningMathText(
                                localizedUiText("सही उत्तर: ") + displayAnswer,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (question.textAny("teacherFeedback").isNotBlank()) {
                            LearningMathText(localizedUiText("शिक्षक की टिप्पणी: ") + question.textAny("teacherFeedback"),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (question.textAny("explanation").isNotBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(localizedUiText("व्याख्या"), style = MaterialTheme.typography.titleSmall)
                                    LearningMathText(question.textAny("explanation"), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                val activeQuestion = questions[safeQuestionIndex]
                val activeAnswerId = activeQuestion.longAny("attemptQuestionId", "attempt_question_id").toString()
                val activeAnswer = answers[activeAnswerId] ?: activeQuestion.textAny("answer")
                val answerPresent = activeAnswer.isNotBlank()
                val canEditAnswer = inProgress && !deadlineReached && !released
                CompactQuestionActions(
                    language = language,
                    showPrevious = safeQuestionIndex > 0,
                    showPrimary = safeQuestionIndex < questions.lastIndex,
                    actionsEnabled = !busy && !deadlineReached,
                    canSave = canEditAnswer && answerPresent && !busy,
                    canClear = canEditAnswer && answerPresent && !busy,
                    primaryLabel = if (canEditAnswer && answerPresent) {
                        if (language == "hi") "सहेजें और आगे" else "Save & Next"
                    } else {
                        if (language == "hi") "अगला" else "Next"
                    },
                    primaryEnabled = !busy && !deadlineReached && (canEditAnswer || !inProgress),
                    onPrevious = {
                        val previousIndex = safeQuestionIndex - 1
                        if (canEditAnswer && answerPresent && activeAnswer != activeQuestion.textAny("answer")) {
                            onSave(activeQuestion, activeAnswer) { currentQuestionIndex = previousIndex }
                        } else currentQuestionIndex = previousIndex
                    },
                    onSave = {
                        if (canEditAnswer && answerPresent) onSave(activeQuestion, activeAnswer) {}
                    },
                    onClear = {
                        if (canEditAnswer && answerPresent) {
                            onAnswerChange(activeAnswerId, "")
                            if (activeQuestion.textAny("answer").isNotBlank()) {
                                onSave(activeQuestion, "") { activeQuestion.put("answer", "") }
                            }
                        }
                    },
                    onPrimary = {
                        if (safeQuestionIndex < questions.lastIndex && !busy && !deadlineReached) {
                            if (canEditAnswer && answerPresent) {
                                onSave(activeQuestion, activeAnswer) {
                                    currentQuestionIndex = safeQuestionIndex + 1
                                }
                            } else {
                                currentQuestionIndex = safeQuestionIndex + 1
                            }
                        }
                    }
                )
            }
        }
        if (inProgress) {
            Button(onClick = { showSubmitConfirmation = true }, enabled = !busy && attemptId > 0 && !deadlineReached, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(t("Submit test", "टेस्ट जमा करें"))
            }
        } else if (offlinePendingSync) {
            Button(onClick = onSubmit, enabled = !busy && attemptId > 0,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(localizedUiText(if (busy) "Sync शुरू हो रहा है…" else "Sync की कोशिश करें"))
            }
        } else if (!released) {
            Button(onClick = onRefresh, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(localizedUiText("परिणाम की स्थिति रिफ्रेश करें"))
            }
        }
    }
    if (showSubmitConfirmation && inProgress) {
        AlertDialog(
            onDismissRequest = { if (!busy) showSubmitConfirmation = false },
            title = { Text(t("Submit this test?", "क्या यह टेस्ट जमा करें?")) },
            text = { Text(t(
                "Your saved answers will be graded and this attempt will be final. You cannot change your answers after submission.",
                "आपके सुरक्षित उत्तरों का मूल्यांकन होगा और यह प्रयास अंतिम हो जाएगा। जमा करने के बाद उत्तर नहीं बदले जा सकेंगे।"
            )) },
            confirmButton = {
                TextButton(onClick = {
                    showSubmitConfirmation = false
                    onSubmit()
                }, enabled = !busy) {
                    Text(t("Submit now", "अभी जमा करें"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirmation = false }, enabled = !busy) {
                    Text(t("Continue test", "टेस्ट जारी रखें"))
                }
            }
        )
    }
}

@Composable
private fun CompactActionButton(
    label: String,
    enabled: Boolean,
    primary: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val buttonModifier = modifier.height(40.dp)
    val contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
    if (primary) {
        Button(onClick = onClick, enabled = enabled, modifier = buttonModifier, contentPadding = contentPadding) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = buttonModifier, contentPadding = contentPadding) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun CompactQuestionActions(
    language: String,
    showPrevious: Boolean,
    showPrimary: Boolean,
    actionsEnabled: Boolean,
    canSave: Boolean,
    canClear: Boolean,
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrevious: () -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
    onPrimary: () -> Unit
) {
    val compact = LocalConfiguration.current.screenWidthDp < 420
    val previousLabel = if (language == "hi") "पिछला" else "Previous"
    val saveLabel = if (language == "hi") "सहेजें" else "Save"
    val clearLabel = if (language == "hi") "साफ़ करें" else "Clear"

    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                if (showPrevious) {
                    CompactActionButton(previousLabel, actionsEnabled, false, Modifier.weight(1f), onPrevious)
                    CompactActionButton(saveLabel, canSave, false, Modifier.weight(1f), onSave)
                } else {
                    CompactActionButton(saveLabel, canSave, false, Modifier.weight(1f), onSave)
                    CompactActionButton(clearLabel, canClear, false, Modifier.weight(1f), onClear)
                }
            }
            if (showPrevious || showPrimary) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    if (showPrevious) {
                        CompactActionButton(clearLabel, canClear, false, Modifier.weight(1f), onClear)
                    }
                    if (showPrimary) {
                        CompactActionButton(
                            primaryLabel, primaryEnabled, true,
                            if (showPrevious) Modifier.weight(1f) else Modifier.fillMaxWidth(), onPrimary
                        )
                    } else if (showPrevious) {
                        Spacer(Modifier.weight(1f).height(40.dp))
                    }
                }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            if (showPrevious) CompactActionButton(previousLabel, actionsEnabled, false, Modifier.weight(1f), onPrevious)
            CompactActionButton(saveLabel, canSave, false, Modifier.weight(1f), onSave)
            CompactActionButton(clearLabel, canClear, false, Modifier.weight(1f), onClear)
            if (showPrimary) CompactActionButton(primaryLabel, primaryEnabled, true, Modifier.weight(1.25f), onPrimary)
        }
    }
}

@Composable
private fun ResultsScreen(
    resultItems: List<JSONObject>,
    resultTotal: Int,
    pageSize: Int,
    pageOffset: Int,
    certificateEligibility: Map<Long, JSONObject>,
    language: String,
    busy: Boolean,
    loadFailed: Boolean,
    onPageChange: (Int, Int) -> Unit,
    onReview: (Long) -> Unit,
    onIssueCertificate: (Long) -> Unit,
    onDownloadCertificate: (Long, String) -> Unit,
    onViewCertificate: (Long) -> Unit
) {
    val compact = LocalConfiguration.current.screenWidthDp < 390
    var pageSizeMenuExpanded by remember { mutableStateOf(false) }
    val pageCount = ((resultTotal + pageSize - 1) / pageSize).coerceAtLeast(1)
    val safePageIndex = (pageOffset / pageSize).coerceIn(0, pageCount - 1)
    fun t(en: String, hi: String) = if (language == "hi") hi else en

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(localizedUiText("मेरे परिणाम"), style = MaterialTheme.typography.headlineSmall)
        Text(
            if (language == "hi") "हर result के साथ certificate की पात्रता और उपलब्ध download देखें।"
            else "Check certificate eligibility and access available downloads from each released result.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary
        )
        if (busy && resultItems.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator()
                Text(t("Loading results…", "परिणाम लोड हो रहे हैं…"))
            }
        } else if (loadFailed && resultItems.isEmpty()) {
            EmptyState(
                t("Results couldn't be loaded", "परिणाम लोड नहीं हो पाए"),
                t("Check the error above and retry.", "ऊपर दिया गया error जाँचें और फिर प्रयास करें।")
            )
        } else if (resultItems.isEmpty() && resultTotal <= 0) {
            EmptyState("अभी कोई जारी परिणाम नहीं", "जारी किए गए मूल्यांकन परिणाम उपलब्ध होने पर वे यहाँ दिखेंगे।")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(t("Rows per page", "प्रति पृष्ठ पंक्तियाँ"), modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall)
                Box {
                    TextButton(onClick = { pageSizeMenuExpanded = true }) {
                        Text(pageSize.toString())
                    }
                    DropdownMenu(expanded = pageSizeMenuExpanded, onDismissRequest = { pageSizeMenuExpanded = false }) {
                        listOf(10, 20, 50).forEach { size ->
                            DropdownMenuItem(
                                text = { Text(size.toString()) },
                                onClick = { pageSizeMenuExpanded = false; onPageChange(size, 0) }
                            )
                        }
                    }
                }
            }
            val rangeStart = if (resultTotal == 0) 0 else pageOffset + 1
            val rangeEnd = (pageOffset + resultItems.size).coerceAtMost(resultTotal)
            if (compact) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (language == "hi") "$rangeStart–$rangeEnd / $resultTotal परिणाम"
                        else "Showing $rangeStart–$rangeEnd of $resultTotal results",
                        style = MaterialTheme.typography.bodySmall)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { onPageChange(pageSize, ((safePageIndex - 1).coerceAtLeast(0)) * pageSize) },
                            enabled = safePageIndex > 0 && !busy) { Text(localizedUiText("Previous ←")) }
                        TextButton(onClick = { onPageChange(pageSize, (safePageIndex + 1) * pageSize) },
                            enabled = safePageIndex < pageCount - 1 && !busy) { Text(localizedUiText("Next →")) }
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (language == "hi") "$rangeStart–$rangeEnd / $resultTotal परिणाम"
                        else "Showing $rangeStart–$rangeEnd of $resultTotal results",
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { onPageChange(pageSize, ((safePageIndex - 1).coerceAtLeast(0)) * pageSize) },
                        enabled = safePageIndex > 0 && !busy) { Text(localizedUiText("Previous ←")) }
                    TextButton(onClick = { onPageChange(pageSize, (safePageIndex + 1) * pageSize) },
                        enabled = safePageIndex < pageCount - 1 && !busy) { Text(localizedUiText("Next →")) }
                }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
            items(resultItems) { item ->
                val attempts = item.optJSONArray("attempts")?.objectItems() ?: emptyList()
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text(item.textAny("assessment_title", "title").ifBlank { "मूल्यांकन" },
                            style = MaterialTheme.typography.titleMedium)
                        Text(item.textAny("subject_name", "chapter_name"), style = MaterialTheme.typography.bodySmall)
                        Text(localizedUiText("नवीनतम अंक: ") + item.textAny("final_score", "score") + " / " + item.textAny("max_score"),
                            style = MaterialTheme.typography.bodyLarge)
                        Text(localizedUiText("पिछले तीन में सर्वश्रेष्ठ: ") + item.textAny("best_score") + " / " + item.textAny("max_score"),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text(localizedUiText("कुल जारी attempts: ") + item.optInt("attempt_count", attempts.size) +
                            " • प्रश्न: " + item.optInt("question_count", 0),
                            style = MaterialTheme.typography.bodySmall)
                        val history = if (attempts.isNotEmpty()) attempts else listOf(item)
                        Text(if (language == "hi") "Attempt history और certificate" else "Attempt history & certificate",
                            style = MaterialTheme.typography.titleSmall)
                        history.forEachIndexed { index, attempt ->
                            val attemptId = attempt.optLongAny("attempt_id", "attemptId")
                            val certificate = certificateEligibility[attemptId]
                            val certificateStatus = certificate?.optString("certificate_status").orEmpty()
                            val certificateId = certificate?.optLongAny("certificate_id", "certificateId") ?: 0L
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            (if (language == "hi") "Attempt " else "Attempt ") +
                                                attempt.optInt("attempt_number", index + 1),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            attempt.textAny("released_at", "submitted_at") + " • " +
                                                attempt.textAny("final_score") + " / " + attempt.textAny("max_score"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    TextButton(onClick = { onReview(attemptId) }, enabled = !busy) {
                                        Text(if (language == "hi") "उत्तर समीक्षा" else "Review")
                                    }
                                }
                                when {
                                    certificateStatus == "ISSUED" && certificateId > 0L -> {
                                        if (compact) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                                OutlinedButton(onClick = { onViewCertificate(certificateId) }, enabled = !busy,
                                                    modifier = Modifier.fillMaxWidth()) { Text(if (language == "hi") "प्रमाणपत्र देखें" else "View certificate") }
                                                OutlinedButton(onClick = { onDownloadCertificate(certificateId, "pdf") }, enabled = !busy,
                                                    modifier = Modifier.fillMaxWidth()) { Text(if (language == "hi") "PDF सेव करें" else "Save PDF") }
                                                OutlinedButton(onClick = { onDownloadCertificate(certificateId, "png") }, enabled = !busy,
                                                    modifier = Modifier.fillMaxWidth()) { Text(if (language == "hi") "PNG सेव करें" else "Save PNG") }
                                            }
                                        } else {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                                OutlinedButton(onClick = { onViewCertificate(certificateId) }, enabled = !busy,
                                                    modifier = Modifier.weight(1f)) { Text(if (language == "hi") "देखें" else "View") }
                                                OutlinedButton(onClick = { onDownloadCertificate(certificateId, "pdf") }, enabled = !busy,
                                                    modifier = Modifier.weight(1f)) { Text(if (language == "hi") "PDF सेव करें" else "Save PDF") }
                                                OutlinedButton(onClick = { onDownloadCertificate(certificateId, "png") }, enabled = !busy,
                                                    modifier = Modifier.weight(1f)) { Text(if (language == "hi") "PNG सेव करें" else "Save PNG") }
                                            }
                                        }
                                    }
                                    certificateStatus == "REVOKED" -> Text(
                                        if (language == "hi") "यह certificate निरस्त है।"
                                        else "This certificate has been revoked.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    certificate?.optBoolean("eligible", false) == true -> Button(
                                        onClick = { onIssueCertificate(attemptId) },
                                        enabled = !busy && attemptId > 0L
                                    ) {
                                        Text(if (language == "hi") "प्रमाणपत्र जारी करें" else "Issue certificate")
                                    }
                                    else -> {
                                        val reason = certificate?.optString("eligibility_reason").orEmpty()
                                        val passThreshold = certificate?.optString("pass_threshold_percent", "80") ?: "80"
                                        val hint = when (reason) {
                                            "ADMIN_CREATED_TEST_ONLY" -> if (language == "hi") "केवल admin-created tests पात्र हैं; practice और generated tests नहीं।" else "Only admin-created tests qualify; practice and generated tests do not."
                                            "RESULT_NOT_RELEASED" -> if (language == "hi") "Final result जारी होने के बाद पात्रता जाँची जाएगी।" else "Eligibility is checked after the final result is released."
                                            "SUBJECT_TRACK_NOT_ACTIVE" -> if (language == "hi") "इस subject में active enrollment ज़रूरी है।" else "An active enrollment in this subject is required."
                                            "PUBLISHED_LESSONS_NOT_AVAILABLE" -> if (language == "hi") "इस subject में published lessons अभी उपलब्ध नहीं हैं।" else "Published lessons are not available for this subject yet."
                                            "SUBJECT_COMPLETION_REQUIRED" -> if (language == "hi") "Test certificate के लिए सभी lessons पूरे करना ज़रूरी नहीं है; सभी published lessons केवल subject-completion certificate के लिए पूरे करें।" else "A test certificate does not require completing every lesson; all published lessons are required only for a subject-completion certificate."
                                            "PASS_THRESHOLD_NOT_MET" -> if (language == "hi") "Score certificate threshold " + passThreshold + "% से कम है।" else "The score is below the " + passThreshold + "% certificate threshold."
                                            "INVALID_SCORE" -> if (language == "hi") "इस result का score मान्य नहीं है।" else "This result has an invalid score."
                                            else -> if (language == "hi") "Certificate eligibility अभी जाँची नहीं जा सकी। Results refresh करें।" else "Certificate eligibility could not be checked. Refresh results."
                                        }
                                        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                    }
                                }
                            }
                            if (index < history.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourcesScreen(
    noEnrolledCourses: Boolean,
    documents: List<JSONObject>,
    subject: String,
    language: String,
    store: ProtectedResourceStore,
    busy: Boolean,
    error: String,
    downloadStatus: String,
    downloadStates: SnapshotStateMap<Long, ResourceDownloadUiState>,
    onSubject: (String) -> Unit,
    onOpen: (JSONObject) -> Unit,
    onDownload: (JSONObject) -> Unit,
    onRemoveOffline: (JSONObject) -> Unit,
    onRefresh: () -> Unit,
    onMarketplace: () -> Unit = {}
) {
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    var pendingRemoval by remember { mutableStateOf<JSONObject?>(null) }
    var subjectFilter by rememberSaveable { mutableStateOf(subject.ifBlank { "ALL" }) }
    var expandedSubject by rememberSaveable { mutableStateOf(subject.takeUnless { it.isBlank() || it == "ALL" } ?: "") }
    var chapterPageSize by rememberSaveable { mutableStateOf(10) }
    val chapterPages = remember { mutableStateMapOf<String, Int>() }

    LaunchedEffect(subject, documents) {
        if (subject.isNotBlank() && subject != "ALL" && subjectFilter == "ALL") {
            subjectFilter = subject
            expandedSubject = subject
        } else if (subject == "ALL" && expandedSubject.isBlank() && documents.isNotEmpty()) {
            expandedSubject = documents.firstOrNull()?.textAny("subject_code", "subjectCode").orEmpty()
        }
    }

    val subjectGroups = documents
        .filter { subjectFilter == "ALL" || it.textAny("subject_code", "subjectCode").equals(subjectFilter, true) }
        .groupBy { it.textAny("subject_code", "subjectCode").ifBlank { "other" } }
        .map { (code, rows) ->
            val books = rows.filter { it.textAny("scope").equals("SUBJECT_BOOK", true) }
                .sortedWith(compareBy<JSONObject> { it.optInt("book_part", 0) }.thenBy { it.optLongAny("document_id", "id") })
            val chapters = rows.filter {
                it.textAny("scope").equals("CHAPTER_PDF", true) || it.textAny("chapter_name", "chapterName").isNotBlank()
            }
            val others = rows.filter { doc ->
                !doc.textAny("scope").equals("SUBJECT_BOOK", true) &&
                    !doc.textAny("scope").equals("CHAPTER_PDF", true) &&
                    doc.textAny("chapter_name", "chapterName").isBlank()
            }
            Triple(code, rows, Triple(books, chapters, others))
        }

    val visibleDocumentCount = documents.count {
        subjectFilter == "ALL" || it.textAny("subject_code", "subjectCode").equals(subjectFilter, true)
    }

    if (noEnrolledCourses) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudentEnrollmentEmptyState(
                icon = "▣",
                title = localizedUiText("Books and chapters"),
                message = localizedUiText("Your course books will appear here once you enroll in a course."),
                primaryLabel = localizedUiText("Explore Marketplace"),
                onPrimary = onMarketplace
            )
        }
        return
    }

    if (pendingRemoval != null) {
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(t("Remove offline copy?", "Offline copy हटाएँ?")) },
            text = { Text(t(
                "This only removes encrypted page copies kept on this device. The published resource remains on the server and can be downloaded again later.",
                "इससे केवल इस डिवाइस पर रखी encrypted page copies हटेंगी। प्रकाशित सामग्री server पर बनी रहेगी और बाद में फिर डाउनलोड की जा सकती है।"
            )) },
            confirmButton = {
                Button(onClick = {
                    val selected = pendingRemoval
                    pendingRemoval = null
                    if (selected != null) onRemoveOffline(selected)
                }, enabled = !busy) { Text(t("Remove offline copy", "Offline copy हटाएँ")) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }, enabled = !busy) { Text(t("Cancel", "रद्द करें")) }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("Textbook library", "पाठ्यपुस्तक लाइब्रेरी"), style = MaterialTheme.typography.headlineSmall)
                Text(t("Browse published books and chapter PDFs by subject", "विषय के अनुसार प्रकाशित पुस्तकें और अध्याय PDF देखें"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            TextButton(onClick = onRefresh, enabled = !busy) { Text(t("Refresh", "रिफ्रेश")) }
        }
        Text(
            t("Read protected learning content in this app. Offline copies are encrypted and remain private to this account on this device.",
                "संरक्षित सामग्री इस ऐप में पढ़ें। Offline copies encrypted रहती हैं और इस डिवाइस पर इसी खाते के लिए निजी रहती हैं।"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Text(t("Subject", "विषय"), style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val filters = listOf("ALL" to t("All subjects", "सभी विषय")) +
                documents.map { it.textAny("subject_code", "subjectCode") to it.textAny("subject_name", "subjectName") }
                    .filter { it.first.isNotBlank() }
                    .distinctBy { it.first }
            filters.forEach { (code, label) ->
                if (subjectFilter.equals(code, true)) {
                    Button(onClick = {
                        subjectFilter = code
                        expandedSubject = if (code == "ALL") "" else code
                        chapterPages.clear()
                        onSubject(code)
                    }, enabled = !busy, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                        Text(label.ifBlank { code })
                    }
                } else {
                    OutlinedButton(onClick = {
                        subjectFilter = code
                        expandedSubject = if (code == "ALL") "" else code
                        chapterPages.clear()
                        onSubject(code)
                    }, enabled = !busy, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                        Text(label.ifBlank { code })
                    }
                }
            }
        }
        Text(
            t("$visibleDocumentCount resources · ${subjectGroups.size} subjects", "$visibleDocumentCount संसाधन · ${subjectGroups.size} विषय"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (busy && documents.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator()
                    Text(t("Loading your textbook library…", "आपकी पाठ्यपुस्तक लाइब्रेरी लोड हो रही है…"))
                }
            }
        } else if (documents.isEmpty() && error.isNotBlank()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onRefresh, enabled = !busy) { Text(t("Retry", "फिर प्रयास करें")) }
                }
            }
        } else if (visibleDocumentCount == 0) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(
                    t("No published PDFs available yet", "अभी कोई प्रकाशित PDF उपलब्ध नहीं है"),
                    t("Published books and chapter PDFs for this subject and learning language will appear here.",
                        "इस विषय और चुनी गई पढ़ाई की भाषा के लिए प्रकाशित पुस्तकें और अध्याय PDF यहाँ दिखेंगे।")
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 7.dp)
            ) {
                subjectGroups.forEach { (code, rows, grouped) ->
                    val books = grouped.first
                    val chapters = grouped.second
                    val others = grouped.third
                    val name = rows.firstOrNull()?.textAny("subject_name", "subjectName").orEmpty().ifBlank { code }
                    val expanded = expandedSubject == code
                    val pageCount = ((chapters.size + chapterPageSize - 1) / chapterPageSize).coerceAtLeast(1)
                    val page = (chapterPages[code] ?: 1).coerceIn(1, pageCount)
                    val visibleChapters = chapters.drop((page - 1) * chapterPageSize).take(chapterPageSize)
                    val metadata = books.firstOrNull() ?: rows.firstOrNull()
                    val title = when {
                        books.any { it.optInt("book_part", 0) > 0 } -> t("$name textbook parts", "$name की पाठ्यपुस्तक के भाग")
                        books.isNotEmpty() -> t("$name textbook", "$name की पाठ्यपुस्तक")
                        else -> t("$name chapter collection", "$name के अध्याय")
                    }
                    item(key = "subject-group-$code") {
                        Card(modifier = Modifier.fillMaxWidth(), onClick = {
                            expandedSubject = if (expanded) "" else code
                            if (!expanded) chapterPages[code] = 1
                        }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(t("Subject: $name", "विषय: $name"), style = MaterialTheme.typography.bodySmall)
                                        metadata?.textAny("class_code", "classCode")?.takeIf { it.isNotBlank() }?.let {
                                            Text(t("· Class $it", "· कक्षा $it"), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Text(
                                        t("${books.size} books/parts · ${chapters.size} chapter PDFs", "${books.size} पुस्तक/भाग · ${chapters.size} अध्याय PDF"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(if (expanded) "−" else "+", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    if (expanded) {
                        if (books.isNotEmpty()) {
                            item(key = "books-heading-$code") {
                                Text(t("Complete book and book parts", "पूरी पुस्तक और पुस्तक के भाग"),
                                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            items(books, key = { "book-$code-" + it.optLongAny("document_id", "id") }) { doc ->
                                ResourceDocumentCard(
                                    doc = doc, store = store, busy = busy, language = language,
                                    downloadState = downloadStates[doc.optLongAny("document_id", "id")],
                                    onOpen = onOpen, onDownload = onDownload,
                                    onRemoveOffline = { pendingRemoval = it }
                                )
                            }
                        }
                        if (chapters.isNotEmpty()) {
                            item(key = "chapters-heading-$code") {
                                Text(t("Chapter PDFs", "अध्याय PDF"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            item(key = "chapter-size-$code") {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(t("Rows", "पंक्तियाँ"), style = MaterialTheme.typography.labelMedium)
                                    listOf(10, 20, 30, 50).forEach { size ->
                                        if (chapterPageSize == size) Button(
                                            onClick = { chapterPageSize = size; chapterPages[code] = 1 },
                                            enabled = !busy,
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) { Text(size.toString()) }
                                        else TextButton(
                                            onClick = { chapterPageSize = size; chapterPages[code] = 1 },
                                            enabled = !busy,
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) { Text(size.toString()) }
                                    }
                                }
                            }
                            items(visibleChapters, key = { "chapter-$code-" + it.optLongAny("document_id", "id") }) { doc ->
                                val index = chapters.indexOfFirst { it.optLongAny("document_id", "id") == doc.optLongAny("document_id", "id") } + 1
                                ResourceDocumentCard(
                                    doc = doc, store = store, busy = busy, language = language,
                                    downloadState = downloadStates[doc.optLongAny("document_id", "id")],
                                    onOpen = onOpen, onDownload = onDownload,
                                    onRemoveOffline = { pendingRemoval = it }, chapterIndex = index
                                )
                            }
                            item(key = "chapter-page-footer-$code") {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(t("Page $page of $pageCount", "पृष्ठ $page / $pageCount"),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { chapterPages[code] = (page - 1).coerceAtLeast(1) }, enabled = !busy && page > 1) {
                                        Text(t("Previous", "पिछला"))
                                    }
                                    TextButton(onClick = { chapterPages[code] = (page + 1).coerceAtMost(pageCount) }, enabled = !busy && page < pageCount) {
                                        Text(t("Next", "अगला"))
                                    }
                                }
                            }
                        } else {
                            item(key = "no-chapters-$code") {
                                Text(t("No chapter PDFs published yet", "अभी अध्याय PDF प्रकाशित नहीं हैं"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (others.isNotEmpty()) {
                            item(key = "other-heading-$code") {
                                Text(t("Other learning resources", "अन्य पढ़ाई के संसाधन"),
                                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            items(others, key = { "other-$code-" + it.optLongAny("document_id", "id") }) { doc ->
                                ResourceDocumentCard(
                                    doc = doc, store = store, busy = busy, language = language,
                                    downloadState = downloadStates[doc.optLongAny("document_id", "id")],
                                    onOpen = onOpen, onDownload = onDownload,
                                    onRemoveOffline = { pendingRemoval = it }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (error.isNotBlank() && documents.isNotEmpty()) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
        }
        if (downloadStatus.isNotBlank()) {
            Text(downloadStatus, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.secondary, maxLines = 3)
        }
    }
}

@Composable
private fun ResourceDocumentCard(
    doc: JSONObject,
    store: ProtectedResourceStore,
    busy: Boolean,
    language: String,
    downloadState: ResourceDownloadUiState?,
    onOpen: (JSONObject) -> Unit,
    onDownload: (JSONObject) -> Unit,
    onRemoveOffline: (JSONObject) -> Unit,
    chapterIndex: Int? = null
) {
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    val id = doc.optLongAny("document_id", "id")
    val count = doc.optInt("page_count",
        (doc.optInt("page_end", 1) - doc.optInt("page_start", 1) + 1).coerceAtLeast(1))
    val cached = store.cachedPageCount(id, count)
    val scope = doc.textAny("scope").uppercase()
    val part = doc.optInt("book_part", 0)
    val title = when {
        scope == "SUBJECT_BOOK" && part > 0 -> t("Part $part", "भाग $part") + " · " + doc.textAny("title")
        scope == "SUBJECT_BOOK" -> doc.textAny("title").ifBlank { t("Complete subject book", "पूरी विषय-पुस्तक") }
        else -> doc.textAny("chapter_name", "chapterName").ifBlank { doc.textAny("title").ifBlank { t("Learning resource", "पढ़ाई का संसाधन") } }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text((chapterIndex?.let { "$it. " } ?: "") + title,
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    val meta = listOfNotNull(
                        doc.textAny("edition").takeIf { it.isNotBlank() },
                        doc.textAny("class_code", "classCode").takeIf { it.isNotBlank() }?.let { t("Class $it", "कक्षा $it") },
                        doc.textAny("language").takeIf { it.isNotBlank() }?.let {
                            if (it.equals("en", true)) t("English", "अंग्रेज़ी") else t("Hindi", "हिन्दी")
                        }
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t("$count pages", "$count पृष्ठ") + " · " + t("Offline", "Offline") + ": $cached / $count",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (downloadState?.active == true) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            if (downloadState != null) {
                Text(downloadState.label, style = MaterialTheme.typography.bodySmall,
                    color = if (downloadState.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                if (downloadState.progress != null && downloadState.active) {
                    LinearProgressIndicator(progress = { downloadState.progress }, modifier = Modifier.fillMaxWidth())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { onOpen(doc) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(t("Read", "पढ़ें")) }
                TextButton(onClick = { onDownload(doc) }, enabled = !busy && downloadState?.active != true,
                    modifier = Modifier.weight(1f)) {
                    Text(t(if (cached == count) "Download again" else "Download offline",
                        if (cached == count) "फिर डाउनलोड करें" else "Offline डाउनलोड"))
                }
            }
            if (cached > 0) TextButton(onClick = { onRemoveOffline(doc) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(t("Remove offline copy", "Offline copy हटाएँ"), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DocumentReaderScreen(
    document: JSONObject,
    page: Int,
    image: androidx.compose.ui.graphics.ImageBitmap?,
    thumbnailImages: Map<Int, androidx.compose.ui.graphics.ImageBitmap>,
    loadingThumbnailPages: Set<String>,
    pageCount: Int,
    language: String,
    fullscreen: Boolean,
    busy: Boolean,
    error: String,
    cachedCount: Int,
    onPage: (Int) -> Unit,
    onRequestThumbnails: (List<Int>) -> Unit,
    onToggleFullscreen: () -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit
) {
    fun t(en: String, hi: String) = if (language == "hi") hi else en
    var zoomScale by rememberSaveable(document.optLongAny("document_id", "id")) { mutableStateOf(1f) }
    var imageOffset by remember(document.optLongAny("document_id", "id")) { mutableStateOf(Offset.Zero) }
    var fitWidth by rememberSaveable(document.optLongAny("document_id", "id")) { mutableStateOf(false) }
    var thumbnailsOpen by rememberSaveable(document.optLongAny("document_id", "id")) { mutableStateOf(false) }
    LaunchedEffect(page) {
        zoomScale = 1f
        imageOffset = Offset.Zero
        fitWidth = false
    }
    val thumbnailPages = if (pageCount <= 9) {
        (1..pageCount.coerceAtLeast(1)).toList()
    } else {
        ((page - 4).coerceAtLeast(1)..(page + 4).coerceAtMost(pageCount)).toList()
    }
    LaunchedEffect(thumbnailsOpen, page, pageCount, document.optLongAny("document_id", "id")) {
        if (thumbnailsOpen) onRequestThumbnails(thumbnailPages)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(if (fullscreen) 5.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(document.textAny("title").ifBlank { t("Textbook", "पुस्तक") },
                    style = if (fullscreen) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    maxLines = 1)
                Text(
                    t("Page ", "पृष्ठ ") + page + " / " + pageCount + " • " +
                        t("Offline pages: ", "Offline पृष्ठ: ") + cachedCount,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            TextButton(onClick = onToggleFullscreen) {
                Text(if (fullscreen) t("Exit full screen", "Fullscreen बंद करें") else t("Full screen", "Fullscreen"))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { onPage(page - 1) }, enabled = !busy && page > 1) { Text(t("← Previous", "← पिछला")) }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = { thumbnailsOpen = !thumbnailsOpen }, enabled = pageCount > 1) {
                Text(if (thumbnailsOpen) t("Hide pages", "पृष्ठ छिपाएँ") else t("Page thumbnails", "पृष्ठ थंबनेल"))
            }
            TextButton(onClick = onDownload, enabled = !busy && cachedCount < pageCount) { Text(t("Offline", "Offline")) }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = { onPage(page + 1) }, enabled = !busy && page < pageCount) { Text(t("Next →", "अगला →")) }
        }

        if (thumbnailsOpen) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                thumbnailPages.forEach { pageNumber ->
                    val selected = pageNumber == page
                    Surface(
                        modifier = Modifier.width(72.dp).height(94.dp).clickable(enabled = !busy) { onPage(pageNumber) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val thumbnail = thumbnailImages[pageNumber]
                            if (thumbnail != null) {
                                Image(
                                    bitmap = thumbnail,
                                    contentDescription = t("Preview of page ", "पृष्ठ का पूर्वावलोकन ") + pageNumber,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    if (loadingThumbnailPages.contains(document.optLongAny("document_id", "id").toString() + ":" + pageNumber)) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Text(t("Preview", "पूर्वावलोकन"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Text(pageNumber.toString(), style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }
        }

        if (image != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f); fitWidth = false; if (zoomScale == 1f) imageOffset = Offset.Zero },
                    enabled = zoomScale > 1f
                ) { Text("−") }
                Text(zoomScale.times(100).toInt().toString() + "%", style = MaterialTheme.typography.labelMedium)
                TextButton(
                    onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(4f); fitWidth = false },
                    enabled = zoomScale < 4f
                ) { Text("+") }
                TextButton(onClick = { zoomScale = 1f; fitWidth = false; imageOffset = Offset.Zero }) { Text(t("Fit page", "पृष्ठ में फिट करें")) }
                TextButton(onClick = { zoomScale = 1f; fitWidth = true; imageOffset = Offset.Zero }) { Text(t("Fit width", "चौड़ाई में फिट करें")) }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry, enabled = !busy) { Text(t("Retry page", "पृष्ठ फिर लोड करें")) }
            }
            Image(
                bitmap = image,
                contentDescription = t("Textbook page ", "पुस्तक का पृष्ठ ") + page,
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .pointerInput(page) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            zoomScale = (zoomScale * zoom).coerceIn(1f, 4f)
                            fitWidth = false
                            imageOffset = if (zoomScale == 1f) Offset.Zero else imageOffset + pan
                        }
                    }
                    .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale,
                        translationX = imageOffset.x, translationY = imageOffset.y),
                contentScale = if (fitWidth) ContentScale.FillWidth else ContentScale.Fit
            )
        } else {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (busy) {
                    CircularProgressIndicator()
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (error.isNotBlank()) error else t("This page could not be rendered.", "यह पृष्ठ नहीं दिखाया जा सका।"),
                            color = if (error.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = onRetry, enabled = !busy) { Text(t("Retry page", "पृष्ठ फिर लोड करें")) }
                    }
                }
            }
        }

        Text(t("Protected learning content stays inside this app; download/export/share of the source PDF is not available.",
            "संरक्षित पढ़ाई की सामग्री इसी ऐप में रहती है; मूल PDF को डाउनलोड/export/share नहीं किया जा सकता।"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
private fun ParentHomeScreen(
    parent: JSONObject,
    children: List<JSONObject>,
    section: String,
    language: String,
    busy: Boolean,
    onRefresh: () -> Unit,
    onCourses: () -> Unit,
    onReport: (JSONObject) -> Unit,
    onManageChild: (JSONObject) -> Unit,
    onAddChild: () -> Unit,
    onArchivedProfiles: () -> Unit,
    onProfile: () -> Unit,
    onLogout: () -> Unit,
    maxChildren: Int
) {
    val parentName = parent.textAny("parentName").ifBlank { if (language == "hi") "अभिभावक" else "Parent account" }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(HomeGreeting.text(LocalTime.now().hour, language),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold)
        Text(
            (if (language == "hi") "नमस्ते, " else "Hello, ") + parentName + " 👋",
            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.secondary
        )
        Text(
            text = if (section == "children") {
                if (language == "hi") "बच्चों के प्रोफ़ाइल" else "Children’s profiles"
            } else {
                if (language == "hi") "परिवार की रिपोर्ट" else "Family report"
            },
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            (if (language == "hi") "सक्रिय छात्र: " else "Active students: ") +
                parent.optInt("activeChildren", children.size) + " / " + maxChildren,
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRefresh, enabled = !busy) {
                Text(if (language == "hi") "रिफ्रेश" else "Refresh")
            }
            TextButton(onClick = onCourses, enabled = !busy) {
                Text(if (language == "hi") "कोर्स खरीदें / ट्रांसफर" else "Courses / transfers")
            }
            TextButton(onClick = onLogout, enabled = !busy) {
                Text(if (language == "hi") "साइन आउट" else "Sign out")
            }
        }
        Button(onClick = onAddChild, enabled = !busy && children.size < maxChildren,
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            Text(if (language == "hi") "नया छात्र प्रोफ़ाइल बनाएँ" else "Create child profile")
        }
        if (section == "children") {
            TextButton(onClick = onArchivedProfiles, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (language == "hi") "Archived profiles / Restore" else "Archived profiles / Restore")
            }
        }
        if (children.isEmpty()) EmptyState(
            if (language == "hi") "कोई सक्रिय छात्र प्रोफ़ाइल नहीं" else "No active child profiles",
            if (language == "hi") "अभिभावक खाते से जुड़े सक्रिय छात्र यहाँ दिखेंगे।" else "Active student profiles connected to this parent account appear here."
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(children) { child ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(child.textAny("display_name", "displayName").ifBlank { "छात्र" }, style = MaterialTheme.typography.titleMedium)
                        val assignedCourses = child.textAny("course_names")
                        val noCourse = if (language == "hi") "कोई कोर्स assign नहीं" else "No course assigned"
                        Text(
                            (if (language == "hi") "कक्षा " else "Grade ") +
                                child.textAny("class_code", "class_name") + " • " +
                                (if (language == "hi") "कोर्स: " else "Courses: ") +
                                assignedCourses.ifBlank { noCourse },
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (section == "children") {
                            Text(
                                (if (language == "hi") "यूज़रनेम: " else "Username: ") +
                                    child.textAny("login_username").ifBlank { if (language == "hi") "सेट नहीं" else "Not set" },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onReport(child) }, enabled = !busy,
                                modifier = Modifier.weight(1f)) {
                                Text(if (language == "hi") "सीखने की रिपोर्ट" else "Learning report")
                            }
                            if (section == "children") {
                                TextButton(onClick = { onManageChild(child) }, enabled = !busy,
                                    modifier = Modifier.weight(1f)) {
                                    Text(if (language == "hi") "Login / कोर्स" else "Login / courses")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentReportScreen(
    report: JSONObject,
    children: List<JSONObject>,
    language: String,
    busy: Boolean,
    certificates: List<JSONObject>,
    onSelectChild: (JSONObject) -> Unit,
    onSelectCourse: (Long) -> Unit,
    onViewCertificate: (Long, Long, Long) -> Unit,
    onDownloadCertificate: (Long, Long, Long, String) -> Unit
) {
    val childId = report.optLong("_childId", 0L)
    val selectedCourseId = report.optLong("_courseId", report.optLong("courseId", 0L))
    val needsCourseSelection = report.optBoolean("_requiresCourseSelection")
    val noEnrolledCourse = report.optBoolean("_noEnrolledCourse")
    val availableCourses = report.optJSONArray("_courses")?.objectItems()?.filter {
        it.optBoolean("enrolled") || it.optBoolean("paused")
    } ?: emptyList()
    val otherChildren = children.filter { it.longAny("id") > 0L && it.longAny("id") != childId }
    val compact = LocalConfiguration.current.screenWidthDp < 390
    val lessons = report.optJSONObject("lessonStats") ?: JSONObject()
    val questions = report.optJSONObject("questionStats") ?: JSONObject()
    val mastery = report.optJSONObject("mastery") ?: JSONObject()
    val sessions = report.optJSONObject("sessionStats") ?: JSONObject()
    val stats = report.optJSONObject("assessmentStats") ?: JSONObject()
    val curriculum = report.optJSONArray("curriculum")?.objectItems() ?: emptyList()
    val concepts = report.optJSONArray("masteryDetails")?.objectItems() ?: emptyList()
    val tests = report.optJSONArray("recentAssessments")?.objectItems() ?: emptyList()
    val practice = report.optJSONArray("recentAttempts")?.objectItems() ?: emptyList()
    fun t(en: String, hi: String) = if (language == "hi") hi else en

    Column(modifier = Modifier.fillMaxSize().widthIn(max = 1000.dp).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(report.textAny("_childName", "display_name").ifBlank { t("Student report", "छात्र की रिपोर्ट") },
            style = MaterialTheme.typography.headlineSmall)
        if (!needsCourseSelection && !noEnrolledCourse) {
            Text(t("Course: ", "कोर्स: ") + report.textAny("_courseName", "courseName", "course_name"),
                color = MaterialTheme.colorScheme.secondary)
        }
        if (otherChildren.isNotEmpty()) {
            Text(t("Switch child report", "दूसरे बच्चे की रिपोर्ट देखें"), style = MaterialTheme.typography.titleMedium)
            otherChildren.forEach { child ->
                OutlinedButton(
                    onClick = { onSelectChild(child) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(t("View report: ", "रिपोर्ट देखें: ") +
                        child.textAny("display_name", "displayName").ifBlank { t("Student", "छात्र") })
                }
            }
        }
        if (needsCourseSelection || noEnrolledCourse) {
            if (noEnrolledCourse || availableCourses.isEmpty()) {
                EmptyState(
                    t("No enrolled course is available", "कोई नामांकित कोर्स उपलब्ध नहीं है"),
                    t("Ask the institution to enrol this child in a course before opening the report.",
                        "रिपोर्ट खोलने से पहले संस्थान से बच्चे को किसी कोर्स में नामांकित करने के लिए कहें।")
                )
            } else {
                Text(t("Choose which course report to view", "जिस कोर्स की रिपोर्ट देखनी है, उसे चुनें"),
                    style = MaterialTheme.typography.titleMedium)
                Text(t("Each report contains only that course's subjects, lessons, practice and tests.",
                    "हर रिपोर्ट में केवल उसी कोर्स के विषय, पाठ, अभ्यास और टेस्ट शामिल हैं।"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                availableCourses.forEach { course ->
                    val courseId = course.longAny("id", "course_id")
                    if (courseId > 0L) {
                        OutlinedButton(
                            onClick = { onSelectCourse(courseId) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(course.textAny("display_name", "course_name", "code").ifBlank {
                                t("Course ", "कोर्स ") + courseId
                            })
                        }
                    }
                }
            }
        } else {
                if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ParentReportMetric(t("Lessons", "पाठ"), lessons.optString("completed_lessons","0")+" / "+lessons.optString("total_lessons","0"),
                    lessons.optString("completion_percent","0")+"% "+t("complete","पूरे"), Modifier.fillMaxWidth())
                ParentReportMetric(t("Practice accuracy","अभ्यास सटीकता"), questions.optString("accuracy_percent","0")+"%",
                    questions.optString("attempts","0")+" "+t("attempts","प्रयास"), Modifier.fillMaxWidth())
                ParentReportMetric(t("Average mastery","औसत महारत"), mastery.optString("average_mastery","0")+"%",
                    mastery.optString("mastered","0")+" "+t("concepts mastered","अवधारणाएँ पूरी"), Modifier.fillMaxWidth())
                ParentReportMetric(t("Tests released","जारी टेस्ट"), stats.optString("released","0"),
                    stats.optString("awaiting_review","0")+" "+t("awaiting review","समीक्षा बाकी"), Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ParentReportMetric(t("Lessons", "पाठ"), lessons.optString("completed_lessons","0")+" / "+lessons.optString("total_lessons","0"),
                    lessons.optString("completion_percent","0")+"% "+t("complete","पूरे"), Modifier.weight(1f))
                ParentReportMetric(t("Practice accuracy","अभ्यास सटीकता"), questions.optString("accuracy_percent","0")+"%",
                    questions.optString("attempts","0")+" "+t("attempts","प्रयास"), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ParentReportMetric(t("Average mastery","औसत महारत"), mastery.optString("average_mastery","0")+"%",
                    mastery.optString("mastered","0")+" "+t("concepts mastered","अवधारणाएँ पूरी"), Modifier.weight(1f))
                ParentReportMetric(t("Tests released","जारी टेस्ट"), stats.optString("released","0"),
                    stats.optString("awaiting_review","0")+" "+t("awaiting review","समीक्षा बाकी"), Modifier.weight(1f))
            }
        }
        ParentReportSectionTitle(t("Curriculum covered","पूरा किया गया पाठ्यक्रम"))
        if (curriculum.isEmpty()) {
            EmptyState(t("No curriculum summary yet","अभी पाठ्यक्रम सारांश नहीं है"),
                t("Published lessons will appear here when available.","प्रकाशित पाठ उपलब्ध होने पर यहाँ दिखेंगे।"))
        } else curriculum.forEach { item ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(13.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(item.textAny("subject_name","subject_code"), style=MaterialTheme.typography.titleMedium)
                Text(item.optString("completed","0")+" / "+item.optString("lessons","0")+" "+t("lessons","पाठ")+
                    " · "+item.optString("chapters","0")+" "+t("chapters","अध्याय"), style=MaterialTheme.typography.bodySmall)
            } }
        }
        ParentReportSectionTitle(t("Learning signals","सीखने के संकेत"))
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(13.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ParentReportLine(t("Mastered concepts","पूरी की गई अवधारणाएँ"), mastery.optString("mastered","0"))
            ParentReportLine(t("Needs support","सहायता चाहिए"), mastery.optString("needs_support","0"))
            ParentReportLine(t("Learning time · 30 days","अध्ययन समय · 30 दिन"), sessions.optString("minutes_30d","0")+" min")
            ParentReportLine(t("Average released score","जारी टेस्ट का औसत अंक"), stats.optString("average_released_percent","0")+"%")
        } }
        ParentReportSectionTitle(t("Test history and certificates","टेस्ट इतिहास और प्रमाणपत्र"))
        if (tests.isEmpty()) EmptyState(t("No test attempts yet","अभी कोई टेस्ट प्रयास नहीं"),
            t("The child's test attempts will appear here.","बच्चे के टेस्ट प्रयास यहाँ दिखाई देंगे।"))
        else tests.take(20).forEach { attempt ->
            val attemptId=attempt.optLongAny("attempt_id","attemptId","assessment_attempt_id","assessmentAttemptId")
            val cert=certificates.firstOrNull { it.optLongAny("assessment_attempt_id","assessmentAttemptId")==attemptId }
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(13.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(attempt.textAny("assessment_title","title").ifBlank { "Assessment" }, style=MaterialTheme.typography.titleMedium)
                Text(attempt.textAny("subject_name","chapter_name","assessment_type"), style=MaterialTheme.typography.bodySmall,
                    color=MaterialTheme.colorScheme.secondary)
                val state=attempt.textAny("status")
                Text(if(state=="RELEASED") attempt.textAny("final_score","score")+" / "+attempt.textAny("max_score")+" · "+t("Result released","परिणाम जारी")
                    else t("Status","स्थिति")+": "+state)
                when(cert?.textAny("status")) {
                    "ISSUED" -> {
                        Text(t("Certificate available","प्रमाणपत्र उपलब्ध है"), color=MaterialTheme.colorScheme.primary)
                        val certificateId = cert.optLong("id", 0L)
                        val canAccess = !busy && childId > 0L && selectedCourseId > 0L && certificateId > 0L
                        if (compact) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { onViewCertificate(childId, selectedCourseId, certificateId) },
                                    enabled = canAccess, modifier = Modifier.fillMaxWidth()) {
                                    Text(t("View certificate", "प्रमाणपत्र देखें"))
                                }
                                OutlinedButton(onClick = { onDownloadCertificate(childId, selectedCourseId, certificateId, "pdf") },
                                    enabled = canAccess, modifier = Modifier.fillMaxWidth()) {
                                    Text(t("Save PDF", "PDF सेव करें"))
                                }
                                OutlinedButton(onClick = { onDownloadCertificate(childId, selectedCourseId, certificateId, "png") },
                                    enabled = canAccess, modifier = Modifier.fillMaxWidth()) {
                                    Text(t("Save PNG", "PNG सेव करें"))
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = { onViewCertificate(childId, selectedCourseId, certificateId) },
                                    enabled = canAccess, modifier = Modifier.weight(1f)) {
                                    Text(t("View", "देखें"))
                                }
                                OutlinedButton(onClick = { onDownloadCertificate(childId, selectedCourseId, certificateId, "pdf") },
                                    enabled = canAccess, modifier = Modifier.weight(1f)) {
                                    Text(t("Save PDF", "PDF सेव करें"))
                                }
                                OutlinedButton(onClick = { onDownloadCertificate(childId, selectedCourseId, certificateId, "png") },
                                    enabled = canAccess, modifier = Modifier.weight(1f)) {
                                    Text(t("Save PNG", "PNG सेव करें"))
                                }
                            }
                        }
                    }
                    "REVOKED" -> Text(t("Certificate revoked","प्रमाणपत्र निरस्त है"), color=MaterialTheme.colorScheme.error)
                }
            } }
        }
        ParentReportSectionTitle(t("Concepts needing support","जिन अवधारणाओं में सहायता चाहिए"))
        if (concepts.isEmpty()) Text(t("No concept mastery details are available yet.","अभी अवधारणा महारत का विवरण उपलब्ध नहीं है।"),
            color=MaterialTheme.colorScheme.secondary)
        else concepts.take(6).forEach { item ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(item.textAny("concept_title").ifBlank { "Concept" }, style=MaterialTheme.typography.titleSmall)
                Text(item.textAny("subject_name","chapter_name"), style=MaterialTheme.typography.bodySmall)
                Text(item.optString("mastery_percent","0")+"% "+t("mastery","महारत"))
            } }
        }
        ParentReportSectionTitle(t("Recent practice","हाल का अभ्यास"))
        if(practice.isEmpty()) Text(t("No recent practice attempts.","अभ्यास के हाल के प्रयास नहीं हैं。"), color=MaterialTheme.colorScheme.secondary)
        else practice.take(6).forEach { item ->
            Card(Modifier.fillMaxWidth()) { Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(item.textAny("concept_title","chapter_name").ifBlank{"Practice"},style=MaterialTheme.typography.titleSmall)
                    Text(item.textAny("question_type").ifBlank{"Question"},style=MaterialTheme.typography.bodySmall)
                }
                Text(if(item.optBoolean("correct")) t("Correct","सही") else if(item.has("correct")&&!item.isNull("correct")) t("Incorrect","गलत") else t("Review","समीक्षा"))
            } }
        }
        Text(t("Parent view is read-only. The child must sign in with their own credentials to learn and take assessments.",
            "अभिभावक दृश्य केवल देखने के लिए है। पढ़ाई और टेस्ट के लिए बच्चे को अपने लॉगिन से प्रवेश करना होगा।"),
            style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.secondary)
        }
    }
}
@Composable private fun ParentReportMetric(title:String,value:String,detail:String,modifier:Modifier) {
    Card(modifier=modifier) { Column(Modifier.padding(11.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(title,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.secondary)
        Text(value,style=MaterialTheme.typography.titleLarge); Text(detail,style=MaterialTheme.typography.bodySmall)
    } }
}
@Composable private fun ParentReportSectionTitle(title:String) { Text(title,style=MaterialTheme.typography.titleLarge) }
@Composable private fun ParentReportLine(label:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(label,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium); Text(value,style=MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ProfileScreen(
    auth: JSONObject,
    profile: JSONObject,
    language: String,
    onToggleLanguage: () -> Unit,
    onLogout: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(localizedUiText("प्रोफ़ाइल और सेटिंग"), style = MaterialTheme.typography.headlineSmall)
        Text(auth.textAny("displayName", "display_name", "role"), style = MaterialTheme.typography.titleMedium)
        Text(localizedUiText("खाता: ") + auth.textAny("role"), style = MaterialTheme.typography.bodyMedium)
        Text(localizedUiText("कक्षा: ") + profile.textAny("class_code", "classCode"), style = MaterialTheme.typography.bodyMedium)
        Text(localizedUiText("ऐप भाषा: ") + if (language == "hi") "हिंदी" else "English", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onToggleLanguage, modifier = Modifier.fillMaxWidth()) {
            Text(if (language == "hi") "Switch to English" else "हिंदी में बदलें")
        }
        Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text(localizedUiText("साइन आउट")) }
        Text(localizedUiText("डाउनलोड की गई अध्ययन सामग्री ऐप के निजी स्टोरेज में encrypted रहती है और Android backup में शामिल नहीं होती।"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
    }
}
