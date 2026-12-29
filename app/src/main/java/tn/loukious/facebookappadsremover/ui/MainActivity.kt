package tn.loukious.facebookappadsremover.ui

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.window.WindowDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import io.github.libxposed.service.XposedService
import com.apppatcher.module.XposedServiceHub
import tn.loukious.facebookappadsremover.core.AdSettingsMigration
import tn.loukious.facebookappadsremover.core.SessionBackup
import tn.loukious.facebookappadsremover.core.SessionCrypto
import tn.loukious.facebookappadsremover.core.Settings

/**
 * Settings screen — the toggle surface for every feature the module ports.
 * The UI is Jetpack Compose (SettingsScreens.kt); this activity owns the
 * state and the side effects behind it ([SettingsModel]).
 *
 * CHANNEL: toggles live in the framework's remote-preferences storage
 * (Vector/LSPosed daemon), reached from the module app through the libxposed
 * SERVICE library — XposedServiceHub (the single listener for the whole
 * AppPatcher app) delivers the framework binder, and
 * service.getRemotePreferences(NAME) returns a WRITABLE SharedPreferences
 * whose edits go over binder. The hooks inside the Facebook process read the
 * same group read-only via XposedInterface.getRemotePreferences. Verified the
 * hard way (2026-09-06): plain SharedPreferences files in the module's own
 * storage — credential-encrypted OR device-protected — are never read by the
 * daemon; writes must go through the service.
 *
 * Until the service binds, switches show disabled with defaults.
 */
class MainActivity : ComponentActivity(), SettingsModel {

    private var prefs: SharedPreferences? = null
    private val ui by lazy { ViewModelProvider(this)[SettingsUiViewModel::class.java] }
    private val uiListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        ui.refresh()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) handlePendingReport()
    }
    private var reportTimeout: Runnable? = null

    // ------------------------------------------------------------- state --

    override var moduleState by mutableStateOf(ModuleState.CONNECTING)
        private set
    override var frameworkDetail by mutableStateOf<String?>(null)
        private set
    override var bound by mutableStateOf(false)
        private set
    /** Something changed since the last Apply: shows the Apply row. */
    override val changed: Boolean get() = ui.changed
    override var keywords by mutableStateOf("")
        private set
    override val contributors: List<Pair<Contributor, ImageBitmap?>> by lazy {
        loadContributors(this).map { c ->
            c to runCatching {
                assets.open(c.avatar).use(BitmapFactory::decodeStream)?.asImageBitmap()
            }.getOrNull()
        }
    }

    private val values = mutableStateMapOf<String, Boolean>()

    /** v1.3.9: công tắc tổng có đang bật không — đọc từ map values (state) nên
     *  màn hình recompose ngay khi gạt công tắc tổng. */
    override val masterOn: Boolean get() = values[Settings.MODULE_ENABLED] ?: true

    override val reportLoading: Boolean get() = ui.report != null

    /**
     * System file browser for importing a specific session export. The FB
     * process cannot open another app's content URIs without a grant, so the
     * picked JSON is read here (~15 KB) and shipped inside the broadcast.
     */
    private val pickSessionFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> onSessionFilePicked(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A fresh launch can recover a picker whose task was discarded; a
        // recreated activity lets ActivityResultRegistry deliver its result.
        ui.store.report?.takeIf { savedInstanceState == null && it.phase == ReportPhase.PICKER }?.let {
            ui.store.report = it.copy(phase = ReportPhase.READY)
        }
        setContent {
            SettingsTheme {
                SettingsApp(this)
                passwordDialog?.let { kind ->
                    SessionPasswordDialog(
                        kind = kind,
                        onDismiss = {
                            passwordDialog = null
                            pendingImportText = null
                        },
                        onConfirm = { password -> onPasswordConfirmed(kind, password) },
                    )
                }
            }
        }

        // No bind within a few seconds: the framework doesn't know this
        // module (not enabled in LSPosed/Vector), so say so instead of
        // showing "connecting" forever.
        window.decorView.postDelayed({ if (!bound) moduleState = ModuleState.INACTIVE }, 3000)

        XposedServiceHub.addListener(serviceListener)
    }

    private val serviceListener = object : XposedServiceHub.Listener {
        override fun onServiceBind(service: XposedService) {
            prefs = runCatching { service.getRemotePreferences(Settings.NAME) }.getOrNull()
            migrateFromLocalStorage()
            migrateSplitAdToggles()
            val detail = runCatching {
                "${service.frameworkName} ${service.frameworkVersion} (API ${service.apiVersion})"
            }.getOrNull()
            runOnUiThread { onServiceReady(detail) }
        }

        override fun onServiceDied(service: XposedService) {
            prefs = null
            runOnUiThread {
                bound = false
                moduleState = ModuleState.INACTIVE
            }
        }
    }

    private fun onServiceReady(detail: String?) {
        if (bound) return
        // Load the real stored state, then unlock the switches.
        reloadValues()
        frameworkDetail = detail
        moduleState = ModuleState.ACTIVE
        bound = true
    }

    /**
     * v1.3.9: đọc lại toàn bộ toggle từ remote prefs mỗi lần mở/quay lại màn
     * này — công tắc tổng gạt ngoài màn chính phải thấy xám ngay, không đợi
     * mở lại activity.
     */
    private fun reloadValues() {
        val p = prefs ?: return
        for (spec in TOGGLE_SECTIONS.flatMap { it.toggles } + DEBUG_TOGGLES) {
            values[spec.key] = p.getBoolean(spec.key, spec.default)
        }
        keywords = p.getString(Settings.FEED_KEYWORDS, "") ?: ""
    }

    // ----------------------------------------------------------- actions --

    override fun isOn(spec: ToggleSpec) = values[spec.key] ?: spec.default

    override fun setOn(spec: ToggleSpec, on: Boolean) {
        values[spec.key] = on
        val editor = prefs?.edit()?.putBoolean(spec.key, on)
        if (spec.key == Settings.MODULE_ENABLED) {
            // Công tắc tổng: ghi đồng bộ (commit) để lần khởi động lại
            // Facebook ngay sau đó không đọc phải giá trị cũ — apply()
            // ghi bất đồng bộ, Facebook có thể đọc trước khi kịp ghi.
            // Chỉ cờ này đổi sang commit, các toggle khác giữ apply().
            editor?.commit()
        } else {
            editor?.apply()
        }
        ui.markChanged()
    }

    /**
     * The keyword list for the feed filter (Settings.FEED_KEYWORDS). Saved on
     * every change: focus-loss saving proved fragile (a force-stop skips
     * onPause entirely), which silently dropped typed keywords.
     */
    override fun updateKeywords(value: String) {
        if (value == keywords) return
        keywords = value
        prefs?.edit()?.putString(Settings.FEED_KEYWORDS, value)?.apply()
        ui.markChanged()
    }

    /**
     * Preparation gathers running processes without terminating them. The
     * ViewModel waits for all acknowledged processes to die before this
     * activity relaunches Facebook, including across activity recreation.
     */
    override fun restartFacebook() {
        if (packageManager.getLaunchIntentForPackage(FACEBOOK) == null) {
            Toast.makeText(this, "Facebook chưa được cài", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ui.beginRestart()) return
        Toast.makeText(this, "Đang khởi động lại Facebook…", Toast.LENGTH_SHORT).show()
    }

    private fun handleRestartResult() {
        val outcome = ui.takeRestartResult() ?: return
        if (outcome.result == FacebookRestartController.Result.FAILED) {
            Toast.makeText(this, "Không xác nhận được việc khởi động lại. Thay đổi vẫn đang chờ áp dụng.", Toast.LENGTH_LONG).show()
            return
        }
        val launched = runCatching {
            val launch = checkNotNull(packageManager.getLaunchIntentForPackage(FACEBOOK))
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }.isSuccess
        if (!launched) {
            Toast.makeText(this, "Không mở được Facebook. Thay đổi vẫn đang chờ áp dụng.", Toast.LENGTH_LONG).show()
        } else if (outcome.result == FacebookRestartController.Result.CONFIRMED) {
            if (!ui.markApplied(outcome.revision)) {
                Toast.makeText(this, "Facebook đã khởi động lại. Thay đổi mới hơn vẫn cần áp dụng.", Toast.LENGTH_LONG).show()
            }
        } else {
            // No receiver can mean a cold app or a module update that has not
            // loaded yet. Opening it alone does not prove an old process exited.
            Toast.makeText(this, "Đã mở Facebook. Quay lại đây để áp dụng thay đổi; nếu cần, hãy đóng hẳn Facebook trước.", Toast.LENGTH_LONG).show()
        }
    }

    private val createReportFile = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val request = ui.store.report?.takeIf { it.phase == ReportPhase.PICKER }
            ?: return@registerForActivityResult
        val file = ui.store.reportFile(request)
        if (uri == null) {
            ui.store.clearReport()
            return@registerForActivityResult
        }
        val ok = runCatching {
            check(file?.isFile == true)
            contentResolver.openOutputStream(uri)?.use { output ->
                file!!.inputStream().use { it.copyTo(output) }
            } != null
        }.getOrDefault(false)
        ui.store.clearReport()
        Toast.makeText(this, if (ok) "Đã lưu báo cáo" else "Không lưu được báo cáo", Toast.LENGTH_SHORT).show()
    }

    /**
     * Track the operation before sending it. Both its purpose and the reply
     * survive recreation, and a late reply cannot fulfil a newer request.
     */
    private fun fetchReport(action: ReportAction) {
        if (ui.store.report != null) {
            handlePendingReport()
            return
        }
        val kind = if (action == ReportAction.SAVE) SessionRequestKind.DIAGNOSTICS_SAVE
            else SessionRequestKind.DIAGNOSTICS_SHARE
        val nonce = SessionResultReceiver.newRequestNonce(this, kind)
        ui.store.report = DiagnosticsRequest(nonce, action, android.os.SystemClock.elapsedRealtime())
        val intent = Intent(SessionBackup.ACTION_DIAGNOSTICS).setPackage(FACEBOOK)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(SessionBackup.EXTRA_NONCE, nonce)
        if (runCatching { sendBroadcast(intent) }.isFailure) {
            SessionResultReceiver.cancelRequestNonce(this, nonce)
            ui.store.clearReport()
            Toast.makeText(this, "Không yêu cầu được báo cáo", Toast.LENGTH_SHORT).show()
            return
        }
        handlePendingReport()
    }

    override fun saveReport() = fetchReport(ReportAction.SAVE)

    override fun shareReport() = fetchReport(ReportAction.SHARE)

    private fun handlePendingReport() {
        reportTimeout?.let(window.decorView::removeCallbacks)
        reportTimeout = null
        val request = ui.store.report ?: return
        if (request.phase == ReportPhase.PICKER) return
        if (request.phase == ReportPhase.WAITING) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (request.expired(now)) {
                SessionResultReceiver.cancelRequestNonce(this, request.nonce)
                ui.store.clearReport()
                Toast.makeText(this, "Facebook không trả lời. Mở Facebook một lần rồi thử lại.", Toast.LENGTH_LONG).show()
            } else {
                reportTimeout = Runnable { handlePendingReport() }.also {
                    window.decorView.postDelayed(it, DiagnosticsRequest.TIMEOUT_MILLIS - (now - request.startedAt))
                }
            }
            return
        }
        val file = ui.store.reportFile(request)
        if (file?.isFile != true) {
            ui.store.clearReport()
            Toast.makeText(this, "Báo cáo đã lưu không còn dùng được. Hãy yêu cầu báo cáo mới.", Toast.LENGTH_LONG).show()
            return
        }
        if (request.action == ReportAction.SAVE) {
            ui.store.report = request.copy(phase = ReportPhase.PICKER)
            runCatching { createReportFile.launch(reportFileName(file)) }.onFailure {
                ui.store.clearReport()
                Toast.makeText(this, "Không mở được hộp thoại lưu", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val shared = runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.reports", file, reportFileName(file))
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Báo cáo chẩn đoán Facebook · AppPatcher")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, "Chia sẻ báo cáo"))
        }.isSuccess
        // Keep the file backing the URI grant after launching the chooser.
        ui.store.clearReport(deleteFile = !shared)
        if (!shared) Toast.makeText(this, "Không chia sẻ được báo cáo", Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        ui.store.preferences.registerOnSharedPreferenceChangeListener(uiListener)
        ui.refresh()
    }

    override fun onResume() {
        super.onResume()
        reloadValues()
        ui.refresh()
        ui.onRestartReady = ::handleRestartResult
        handleRestartResult()
        handlePendingReport()
    }

    override fun onPause() {
        ui.onRestartReady = null
        super.onPause()
    }

    override fun onStop() {
        ui.store.preferences.unregisterOnSharedPreferenceChangeListener(uiListener)
        reportTimeout?.let(window.decorView::removeCallbacks)
        reportTimeout = null
        super.onStop()
    }

    override fun onDestroy() {
        XposedServiceHub.removeListener(serviceListener)
        reportTimeout?.let(window.decorView::removeCallbacks)
        super.onDestroy()
    }

    private fun reportFileName(file: java.io.File): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
            .format(java.util.Date(file.lastModified()))
        return "AppPatcher-Facebook-chan-doan-$stamp.txt"
    }

    override fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    /**
     * Session export/import — broadcasts into the Facebook process
     * (core.SessionBackup answers; it holds the session files and the
     * captured cookies).
     */
    /** Dialog mat khau dang mo (null = khong mo); noi dung file da chon
     *  dang cho nhap mat khau. Mat khau khong luu o dau: chi gui kem
     *  broadcast toi tien trinh Facebook roi xoa khoi bo nho. */
    private var passwordDialog by mutableStateOf<SessionPasswordKind?>(null)
    private var pendingImportText: String? = null

    override fun sessionExport() {
        passwordDialog = SessionPasswordKind.EXPORT
    }

    override fun sessionImportLatest() {
        // File moi nhat nam trong Downloads do tien trinh Facebook doc nen
        // phia nay khong biet truoc da ma hoa hay chua: hoi mat khau (de
        // trong neu la file cu chua ma hoa), ben Facebook tu nhan dien.
        passwordDialog = SessionPasswordKind.IMPORT_LATEST
    }

    private fun onPasswordConfirmed(kind: SessionPasswordKind, password: CharArray) {
        passwordDialog = null
        when (kind) {
            SessionPasswordKind.EXPORT -> sendSession(SessionBackup.ACTION_EXPORT, password)
            SessionPasswordKind.IMPORT_LATEST -> sendSession(SessionBackup.ACTION_IMPORT, password)
            SessionPasswordKind.IMPORT_FILE -> {
                val text = pendingImportText
                pendingImportText = null
                if (text == null) password.fill('\u0000') else sendImportData(text, password)
            }
        }
    }

    override fun sessionImportFile() {
        pickSessionFile.launch(arrayOf("application/json", "text/*", "*/*"))
    }

    private fun sendSession(action: String, password: CharArray?) {
        val kind = if (action == SessionBackup.ACTION_EXPORT) SessionRequestKind.EXPORT else SessionRequestKind.IMPORT
        val nonce = SessionResultReceiver.newRequestNonce(this, kind)
        val intent = Intent(action).setPackage(FACEBOOK).putExtra(SessionBackup.EXTRA_NONCE, nonce)
        if (password != null && password.isNotEmpty()) intent.putExtra(SessionBackup.EXTRA_PASSWORD, password)
        val sent = try {
            runCatching { sendBroadcast(intent) }.isSuccess
        } finally {
            password?.fill('\u0000')
        }
        if (!sent) SessionResultReceiver.cancelRequestNonce(this, nonce)
        Toast.makeText(
            this,
            if (sent) "Đang hỏi Facebook…" else "Gửi yêu cầu thất bại — Facebook đã cài chưa?",
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun onSessionFilePicked(uri: Uri?) {
        if (uri == null) return // picker cancelled
        val text = runCatching {
            contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            Toast.makeText(this, "Không đọc được file đã chọn", Toast.LENGTH_LONG).show()
            return
        }
        // Quick client-side sanity check so obvious wrong files fail here
        // rather than as a silent FB-side toast. File moi da ma hoa khong
        // chua "files" o dang ro: nhan dien bang magic cua SessionCrypto
        // roi hoi mat khau; file cu Base64 thuong nhap thang nhu truoc.
        if (!text.trimStart().startsWith("{") ||
            (!text.contains("\"files\"") && !SessionCrypto.looksEncrypted(text))
        ) {
            Toast.makeText(this, "File này không giống bản xuất phiên đăng nhập", Toast.LENGTH_LONG).show()
            return
        }
        if (SessionCrypto.looksEncrypted(text)) {
            pendingImportText = text
            passwordDialog = SessionPasswordKind.IMPORT_FILE
            return
        }
        sendImportData(text, null)
    }

    private fun sendImportData(text: String, password: CharArray?) {
        val nonce = SessionResultReceiver.newRequestNonce(this, SessionRequestKind.IMPORT)
        val intent = Intent(SessionBackup.ACTION_IMPORT_DATA)
            .setPackage(FACEBOOK)
            .putExtra(SessionBackup.EXTRA_DATA, text)
            .putExtra(SessionBackup.EXTRA_NONCE, nonce)
        if (password != null && password.isNotEmpty()) intent.putExtra(SessionBackup.EXTRA_PASSWORD, password)
        val sent = try {
            runCatching { sendBroadcast(intent) }.isSuccess
        } finally {
            password?.fill('\u0000')
        }
        if (sent) {
            Toast.makeText(this, "Đang hỏi Facebook…", Toast.LENGTH_SHORT).show()
        } else {
            SessionResultReceiver.cancelRequestNonce(this, nonce)
            Toast.makeText(this, "Gửi yêu cầu thất bại — Facebook đã cài chưa?", Toast.LENGTH_SHORT).show()
        }
    }

    // -------------------------------------------------------- migrations --

    /**
     * One-time carry-over from the plain-SharedPreferences writes of the first
     * settings build (which the framework never saw). Runs once per bind but
     * only pushes when the remote storage is still empty.
     */
    private fun migrateFromLocalStorage() {
        val remote = prefs ?: return
        runCatching {
            if (remote.all.isNotEmpty()) return
            val legacy = getSharedPreferences(Settings.NAME, MODE_PRIVATE)
            val old = legacy.all
            if (old.isEmpty()) return
            remote.edit().apply {
                for ((key, value) in old) {
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is String -> putString(key, value)
                        is Int -> putInt(key, value)
                        is Long -> putLong(key, value)
                        is Float -> putFloat(key, value)
                        is Set<*> -> @Suppress("UNCHECKED_CAST") (value as? Set<String>)?.let { putStringSet(key, it) }
                    }
                }
            }.apply()
        }
    }

    /**
     * The previous Block ads setting was a master gate over feed, video,
     * stories, Marketplace and games. Convert it once into independent surface
     * preferences so an existing disabled master stays disabled after upgrade.
     * A user can then enable any individual ad family without the old master
     * overriding their choice. The retired Reels shopping setting is removed.
     */
    private fun migrateSplitAdToggles() {
        val remote = prefs ?: return
        runCatching {
            val updates = AdSettingsMigration.updates(remote.all)
            if (updates.isEmpty() && !remote.contains(AdSettingsMigration.RETIRED_SHOPPING)) {
                return
            }
            remote.edit().apply {
                for ((key, value) in updates) putBoolean(key, value)
                remove(AdSettingsMigration.RETIRED_SHOPPING)
                remove(Settings.LEGACY_ADS_ENABLED)
            }.apply()
        }.onFailure {
            android.util.Log.w("FBAR.Settings", "Ad toggle migration failed", it)
        }
    }
}

private enum class SessionPasswordKind { EXPORT, IMPORT_LATEST, IMPORT_FILE }

/**
 * Hoi mat khau file phien ngay trong app module (Activity that, an toan
 * hon chen dialog vao tien trinh Facebook). Xuat: nhap 2 lan khop, toi
 * thieu [SessionCrypto.MIN_PASSWORD_LENGTH] ky tu. Nhap file da ma hoa:
 * nhap 1 lan. Nhap ban moi nhat: de trong neu la file cu chua ma hoa.
 * Mat khau chi ton tai trong trang thai dialog + CharArray gui di, khong
 * luu prefs/file.
 */
@Composable
private fun SessionPasswordDialog(
    kind: SessionPasswordKind,
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit,
) {
    var password by remember(kind) { mutableStateOf("") }
    var repeated by remember(kind) { mutableStateOf("") }
    var error by remember(kind) { mutableStateOf<String?>(null) }
    val title = when (kind) {
        SessionPasswordKind.EXPORT -> "Đặt mật khẩu cho file xuất"
        SessionPasswordKind.IMPORT_LATEST -> "Nhập bản mới nhất"
        SessionPasswordKind.IMPORT_FILE -> "Nhập mật khẩu của file"
    }
    val explanation = when (kind) {
        SessionPasswordKind.EXPORT ->
            "File phiên sẽ được mã hoá bằng mật khẩu này (AES-GCM). " +
                "Quên mật khẩu thì không khôi phục được file — hãy nhớ hoặc ghi lại ở nơi an toàn."
        SessionPasswordKind.IMPORT_LATEST ->
            "Nếu bản xuất mới nhất đã mã hoá, nhập mật khẩu của file. " +
                "Nếu đó là file cũ chưa mã hoá, để trống rồi bấm Nhập."
        SessionPasswordKind.IMPORT_FILE ->
            "File này đã mã hoá. Nhập đúng mật khẩu đã đặt lúc xuất để khôi phục phiên."
    }
    // WindowDialog COUI (cấp cửa sổ, không cần Scaffold — dialog này nằm
    // ngoài SettingsApp nên không dùng được OverlayDialog): tiêu đề +
    // giải thích vào summary có sẵn, ô nhập + nút vào content.
    WindowDialog(
        show = true,
        title = title,
        summary = explanation,
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            CouiTextField(
                value = password,
                onValueChange = { password = it; error = null },
                label = "Mật khẩu",
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (kind == SessionPasswordKind.EXPORT) {
                Spacer(Modifier.height(8.dp))
                CouiTextField(
                    value = repeated,
                    onValueChange = { repeated = it; error = null },
                    label = "Nhập lại mật khẩu",
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                CouiText(it)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CouiTextButton(text = "Huỷ", onClick = onDismiss,
                    modifier = Modifier.weight(1f))
                CouiTextButton(
                    text = if (kind == SessionPasswordKind.EXPORT) "Xuất" else "Nhập",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        error = when {
                            kind == SessionPasswordKind.EXPORT &&
                                password.length < SessionCrypto.MIN_PASSWORD_LENGTH ->
                                "Mật khẩu tối thiểu ${SessionCrypto.MIN_PASSWORD_LENGTH} ký tự"
                            kind == SessionPasswordKind.EXPORT && password != repeated ->
                                "Hai lần nhập mật khẩu không khớp"
                            kind == SessionPasswordKind.IMPORT_FILE && password.isEmpty() ->
                                "Chưa nhập mật khẩu của file"
                            else -> null
                        }
                        if (error == null) onConfirm(password.toCharArray())
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private const val FACEBOOK = "com.facebook.katana"
