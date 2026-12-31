package com.apppatcher.module.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apppatcher.module.BuildConfig
import com.apppatcher.module.backup.AppBackup
import com.apppatcher.module.backup.ForceStopPolicy
import com.apppatcher.module.backup.PrefsXml
import com.ez.zalopatch.SettingsBackup
import com.ez.zalopatch.SettingsStore
import com.ez.zalopatch.TranslationApiConfig
import com.ez.zalopatch.TranslationApiStore
import com.ez.zalopatch.Tweaks
import com.golda.patchertiktok.Prefs as TikTokPrefs
import com.kinginu.pixelmask.PhotosModule
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.window.WindowDialog
import my.MrxSiN.gmailhideads.GmailModule
import org.json.JSONObject
import tn.loukious.facebookappadsremover.core.Settings as FbSettings
import tn.loukious.facebookappadsremover.ui.TOGGLE_SECTIONS
import ymg.pwcca.facebookgoodies.MessengerConfig
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Sao lưu/khôi phục toàn bộ cấu hình + buộc dừng app đang hook (v1.4.6).
// Hai mục riêng trong Cài đặt theo chốt của Nguyễn; hộp thoại sau khôi
// phục dùng chung danh sách buộc dừng với mục riêng.

private val SECTION_NAMES = listOf(
    "facebook", "tiktok", "messenger", "zalo", "photos", "gmail", "ui")
private val MODULE_SECTION_IDS = listOf(
    "facebook", "tiktok", "messenger", "zalo", "photos", "gmail")

private fun facebookDefaults(): Map<String, Any> {
    val out = LinkedHashMap<String, Any>()
    for (section in TOGGLE_SECTIONS) for (toggle in section.toggles) {
        // Theo dõi phiên phục vụ xuất token/cookie: không sao lưu, khôi
        // phục không tự bật lại (nghi phạm lỗi chuyển tài khoản).
        if (toggle.key == FbSettings.ACCOUNT_SESSION_TRACKING) continue
        out[toggle.key] = toggle.default
    }
    out[FbSettings.FEED_KEYWORDS] = ""
    return out
}

private fun defaultsFor(section: String): Map<String, Any> = when (section) {
    "facebook" -> facebookDefaults()
    "messenger" -> MessengerConfig.KEYS.associateWith { MessengerConfig.defaultFor(it) }
    "photos" -> mapOf(PhotosModule.KEY_ENABLED to false)
    "gmail" -> mapOf(GmailModule.KEY_ENABLED to false)
    "tiktok" -> TikTokPrefs.backupDefaults()
    "ui" -> mapOf("style" to "COUI", "theme" to "auto", "accent" to "", "accent_custom" to "")
    else -> emptyMap()
}

private fun remoteGroup(section: String): String = when (section) {
    "facebook" -> FbSettings.NAME
    "messenger" -> MessengerConfig.GROUP
    "photos" -> PhotosModule.GROUP
    "gmail" -> GmailModule.GROUP
    else -> throw BackupError("Mục cấu hình không hợp lệ: $section")
}

private fun sectionLabel(section: String): String = when (section) {
    "facebook" -> "Facebook"; "tiktok" -> "TikTok"; "messenger" -> "Messenger"
    "zalo" -> "Zalo"; "photos" -> "Google Photos"; "gmail" -> "Gmail"
    "ui" -> "Giao diện"; else -> section
}

private class BackupError(message: String) : Exception(message)

// ---------- Thu thập ----------

private fun collectRemote(state: ServiceState, section: String): Map<String, Any> {
    val svc = state.service ?: throw BackupError(
        "Chưa kết nối LSPosed nên không đọc được cấu hình ${sectionLabel(section)}. " +
            "Không xuất file thiếu — mở LSPosed kiểm tra rồi thử lại.")
    val prefs = try {
        svc.getRemotePreferences(remoteGroup(section))
    } catch (e: Throwable) {
        throw BackupError("Không đọc được cấu hình ${sectionLabel(section)}: ${e.message}")
    }
    val out = LinkedHashMap<String, Any>()
    for ((key, def) in defaultsFor(section)) {
        val raw = try {
            prefs.all[key]
        } catch (e: Throwable) {
            throw BackupError("Không đọc được cấu hình ${sectionLabel(section)}: ${e.message}")
        }
        out[key] = when {
            raw == null -> def
            def is Boolean && raw is Boolean -> raw
            def is String && raw is String -> raw
            else -> throw BackupError(
                "Cấu hình ${sectionLabel(section)} mục $key sai kiểu, không xuất file thiếu/hỏng.")
        }
    }
    return out
}

private fun jsonToMap(json: JSONObject): Map<String, Any?> {
    val out = LinkedHashMap<String, Any?>()
    val keys = json.keys()
    while (keys.hasNext()) {
        val key = keys.next()
        out[key] = when (val v = json.get(key)) {
            is JSONObject -> jsonToMap(v)
            is org.json.JSONArray -> (0 until v.length()).map { i ->
                val item = v.get(i)
                if (item is JSONObject) jsonToMap(item) else item
            }
            JSONObject.NULL -> null
            else -> v
        }
    }
    return out
}

private fun collectZalo(ctx: Context, includeApiKey: Boolean): Map<String, Any> {
    val root = JSONObject(SettingsBackup.exportJson(ctx))
    val settings = jsonToMap(root.getJSONObject("settings"))
    val rules = jsonToMap(root.getJSONObject("notification_rules"))
    val api = TranslationApiStore.load(ctx)
    val translation = LinkedHashMap<String, Any>()
    translation["endpoint"] = api.endpoint
    translation["model"] = api.model
    translation["prompt"] = api.customPrompt
    // Khóa dịch chỉ vào bản mã hoá mật khẩu, tuyệt đối không xuất thường.
    if (includeApiKey) translation["apiKey"] = api.apiKey
    return mapOf(
        "settings" to settings,
        "notification_rules" to rules,
        "translation" to translation,
    )
}

private val TIKTOK_PACKAGES_B = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")

private fun rootOk(): Boolean = runSu("echo ap_ok")?.trim() == "ap_ok"

/** Đọc file prefs TikTok bằng root (base64 để không hỏng ký tự). null = chưa có file. */
private fun readTikTokXml(pkg: String): String? {
    val file = "/data/data/$pkg/shared_prefs/tiktokpatchxposed.xml"
    val out = runSu("if [ -f \"$file\" ]; then base64 \"$file\"; else echo __AP_NO_FILE__; fi")
        ?: throw BackupError("Không đọc được cấu hình TikTok bằng root. Không xuất file thiếu.")
    val trimmed = out.trim()
    if (trimmed == "__AP_NO_FILE__") return null
    return try {
        String(Base64.decode(trimmed, Base64.DEFAULT), Charsets.UTF_8)
    } catch (e: Throwable) {
        throw BackupError("File cấu hình TikTok đọc về bị hỏng, không xuất file thiếu.")
    }
}

/** Parse XML shared_prefs (v1.4.8: PrefsXml, parser Android không hỗ trợ
 * feature disallow-doctype-decl nên không gọi setFeature trần nữa). */
private fun parsePrefsXml(xml: String): LinkedHashMap<String, Any?> {
    val out = LinkedHashMap<String, Any?>()
    for ((key, value) in PrefsXml.parse(xml)) out[key] = value
    return out
}


/** v1.5.1: thư mục/file cấu hình TikTok phải thuộc uid TikTok và ghi
 * được bởi chính TikTok. Ghi root trước đây chỉ sửa chủ file khi lệch,
 * không sửa thư mục shared_prefs; thư mục root-owned làm TikTok không
 * tạo/đổi tên được file .bak khi apply(), cấu hình mới chỉ nằm trong
 * bộ nhớ (48/89) còn đĩa giữ bản cũ (41/89) mà sao lưu đọc phải. */
private fun repairTikTokPerms(pkg: String): Boolean {
    val dir = "/data/data/$pkg/shared_prefs"
    val file = "$dir/tiktokpatchxposed.xml"
    val (ok, out) = runSuStage(
        "uid=\$(stat -c %u \"/data/data/$pkg\") || exit 1; " +
            "if [ -d \"$dir\" ]; then chown \$uid:\$uid \"$dir\"; chmod 771 \"$dir\"; fi; " +
            "if [ -f \"$file\" ]; then chown \$uid:\$uid \"$file\"; chmod 660 \"$file\"; fi; " +
            "restorecon \"$dir\" \"$file\" 2>/dev/null || true; echo ap_perms_ok")
    return ok && out.contains("ap_perms_ok")
}

private fun collectTikTok(ctx: Context): Map<String, Any> {
    val defaults = defaultsFor("tiktok")
    val installedPkgs = TIKTOK_PACKAGES_B.filter { installed(ctx, it) }
    if (installedPkgs.isEmpty()) return defaults
    if (!rootOk()) throw BackupError(
        "Chưa cấp root nên không đọc được cấu hình TikTok. Không xuất file thiếu.")
    for (pkg in installedPkgs) repairTikTokPerms(pkg)
    // Gói đầu chưa có file thì thử gói còn lại, không trả mặc định vội.
    var xml: String? = null
    for (pkg in installedPkgs) { xml = readTikTokXml(pkg); if (xml != null) break }
    if (xml == null) return defaults
    val stored = try {
        parsePrefsXml(xml)
    } catch (e: BackupError) {
        throw e
    } catch (e: Throwable) {
        throw BackupError("File cấu hình TikTok không đọc được (${e.message}), không xuất file thiếu.")
    }
    val out = LinkedHashMap<String, Any>()
    for ((key, def) in defaults) {
        var raw = stored[key]
        // ghost_highlights vắng mặt thì theo ghost_stories như module đọc.
        if (raw == null && key == "ghost_highlights") raw = stored["ghost_stories"]
        out[key] = normalizeValue("tiktok", key, raw ?: def, def)
    }
    return out
}

private fun collectAll(ctx: Context, state: ServiceState,
                       includeApiKey: Boolean): Map<String, Map<String, Any>> {
    val out = LinkedHashMap<String, Map<String, Any>>()
    out["facebook"] = collectRemote(state, "facebook")
    out["tiktok"] = collectTikTok(ctx)
    out["messenger"] = collectRemote(state, "messenger")
    out["zalo"] = collectZalo(ctx, includeApiKey)
    out["photos"] = collectRemote(state, "photos")
    out["gmail"] = collectRemote(state, "gmail")
    val snap = UiPrefs.read(ctx)
    out["ui"] = mapOf(
        "style" to snap.style.name, "theme" to snap.theme,
        "accent" to snap.accent, "accent_custom" to snap.accentCustom)
    return out
}

// ---------- Kiểm tra ----------

/** Chuẩn hoá + kiểm tra một giá trị theo mặc định (kiểu là chuẩn). */
private fun normalizeValue(section: String, key: String, raw: Any?, def: Any): Any {
    fun bad(): Nothing = throw BackupError(
        "Mục ${sectionLabel(section)} khóa $key sai kiểu/giá trị, không khôi phục.")
    return when (def) {
        is Boolean -> raw as? Boolean ?: bad()
        is String -> {
            val s = raw as? String ?: bad()
            when {
                section == "ui" && key == "style" ->
                    if (s in listOf("COUI", "MATERIAL")) s else bad()
                section == "ui" && key == "theme" ->
                    if (s in listOf("auto", "light", "dark", "amoled")) s else bad()
                section == "ui" && (key == "accent" || key == "accent_custom") ->
                    if (s.isEmpty() || Regex("^[0-9a-fA-F]{6}$").matches(s)) s else bad()
                section == "tiktok" && key == "double_tap_action" ->
                    if (s in listOf("like", "comments", "none")) s else bad()
                section == "tiktok" && (key == "region" || key == "feed_region") ->
                    if (s.isEmpty() || Regex("^[a-z]{2}$").matches(s)) s else bad()
                else -> s
            }
        }
        is Int -> {
            val n = (raw as? Number)?.takeIf {
                it.toDouble() == it.toLong().toDouble()
            }?.toLong() ?: bad()
            if (n < 0 || n > Int.MAX_VALUE) bad()
            if (key == "old_video_days" && n < 1) bad()
            n.toInt()
        }
        is Long -> {
            val n = (raw as? Number)?.takeIf {
                it.toDouble() == it.toLong().toDouble()
            }?.toLong() ?: bad()
            if (n < 0) bad()
            if (key == "overlay_opacity" && n !in 10..100) bad()
            if ((key == "quality_wifi" || key == "quality_mobile" ||
                    key == "download_place") && n !in 0..2) bad()
            n
        }
        else -> bad()
    }
}

private fun validateFlatSection(section: String,
                                values: Map<String, Any?>): Map<String, Any> {
    val defaults = defaultsFor(section)
    val unknown = values.keys - defaults.keys
    if (unknown.isNotEmpty()) throw BackupError(
        "Mục ${sectionLabel(section)} có khóa lạ ${unknown.first()}, không khôi phục.")
    val missing = defaults.keys - values.keys
    if (missing.isNotEmpty()) throw BackupError(
        "File thiếu cấu hình ${sectionLabel(section)} (${missing.first()}), không khôi phục file thiếu.")
    return defaults.mapValues { (key, def) -> normalizeValue(section, key, values[key], def) }
}

private fun validateZalo(values: Map<String, Any?>,
                         encrypted: Boolean): Map<String, Any> {
    val allowedTop = setOf("settings", "notification_rules", "translation")
    if (values.keys != allowedTop) throw BackupError(
        "Mục Zalo thiếu/thừa phần cấu hình, không khôi phục file thiếu.")
    @Suppress("UNCHECKED_CAST")
    val settings = values["settings"] as? Map<String, Any?>
        ?: throw BackupError("Mục Zalo phần cài đặt không hợp lệ.")
    val portable = Tweaks.ALL.filter { it.visible() && !it.key().startsWith("calls.") }
    val expected = portable.map { it.key() }.toSet()
    if (settings.keys != expected) throw BackupError(
        "Mục Zalo thiếu/thừa khóa cấu hình, không khôi phục file thiếu.")
    val normalizedSettings = LinkedHashMap<String, Any>()
    for (def in portable) {
        val raw = settings[def.key()]
        normalizedSettings[def.key()] = when (def) {
            is Tweaks.Toggle -> raw as? Boolean
                ?: throw BackupError("Mục Zalo khóa ${def.key()} sai kiểu.")
            is Tweaks.IntChoice -> {
                val n = (raw as? Number)?.takeIf {
                    it.toDouble() == it.toLong().toDouble()
                }?.toInt() ?: throw BackupError("Mục Zalo khóa ${def.key()} sai kiểu.")
                def.coerce(n)
            }
            is Tweaks.StringSetting -> def.normalize(raw as? String
                ?: throw BackupError("Mục Zalo khóa ${def.key()} sai kiểu."))
            else -> throw BackupError("Mục Zalo khóa ${def.key()} không hỗ trợ.")
        }
    }
    @Suppress("UNCHECKED_CAST")
    val rules = values["notification_rules"] as? Map<String, Any?>
        ?: throw BackupError("Mục Zalo phần luật thông báo không hợp lệ.")
    val ruleKeys = setOf("format_version", "keyword_blocklist", "keyword_exceptions",
        "account_blocklist", "account_exceptions")
    if (rules.keys != ruleKeys) throw BackupError("Luật thông báo Zalo thiếu/thừa mục.")
    for (key in ruleKeys - "format_version") {
        val list = rules[key] as? List<*>
            ?: throw BackupError("Luật thông báo Zalo mục $key không hợp lệ.")
        if (list.any { it !is String }) throw BackupError(
            "Luật thông báo Zalo mục $key không hợp lệ.")
    }
    @Suppress("UNCHECKED_CAST")
    val translation = values["translation"] as? Map<String, Any?>
        ?: throw BackupError("Mục Zalo phần dịch không hợp lệ.")
    val translationKeys = setOf("endpoint", "model", "prompt") +
        if (encrypted) setOf("apiKey") else emptySet()
    // Bản thường tuyệt đối không được chứa khóa dịch.
    if (!encrypted && translation.containsKey("apiKey")) throw BackupError(
        "File thường chứa khóa dịch, không khôi phục. Hãy dùng bản mã hoá mật khẩu.")
    if (translation.keys != translationKeys) throw BackupError(
        "Mục Zalo phần dịch thiếu/thừa khóa.")
    for ((key, value) in translation) {
        if (value !is String) throw BackupError("Mục Zalo phần dịch khóa $key sai kiểu.")
    }
    return mapOf(
        "settings" to normalizedSettings,
        "notification_rules" to rules,
        "translation" to translation,
    )
}

private fun validateAll(sections: Map<String, Map<String, Any?>>,
                        encrypted: Boolean): Map<String, Map<String, Any>> {
    if (sections.keys != SECTION_NAMES.toSet()) throw BackupError(
        "File thiếu/thừa mục cấu hình (cần đủ Facebook, TikTok, Messenger, " +
            "Zalo, Google Photos, Gmail, Giao diện), không khôi phục file thiếu.")
    val out = LinkedHashMap<String, Map<String, Any>>()
    for (section in SECTION_NAMES) {
        out[section] = if (section == "zalo") validateZalo(sections.getValue(section), encrypted)
            else validateFlatSection(section, sections.getValue(section))
    }
    return out
}

// ---------- Ghi từng section (không clear, commit + đọc lại) ----------

private fun writeRemote(state: ServiceState, section: String,
                        values: Map<String, Any>): Boolean {
    val svc = state.service ?: return false
    return try {
        val prefs = svc.getRemotePreferences(remoteGroup(section))
        val editor = prefs.edit()
        for ((key, value) in values) when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is String -> editor.putString(key, value)
            else -> return false
        }
        if (!editor.commit()) return false
        // Đọc lại kiểm chứng, không báo thành công giả.
        val all = svc.getRemotePreferences(remoteGroup(section)).all
        values.all { (key, value) -> all[key] == value }
    } catch (_: Throwable) {
        false
    }
}

private fun writeZalo(ctx: Context, values: Map<String, Any>,
                      keepExistingApiKey: Boolean): Boolean {
    return try {
        val root = JSONObject()
        root.put("format_version", 2)
        root.put("exported_at", System.currentTimeMillis())
        root.put("module_version", BuildConfig.VERSION_NAME)
        root.put("settings", JSONObject(values["settings"] as Map<*, *>))
        root.put("notification_rules",
            JSONObject(values["notification_rules"] as Map<*, *>))
        SettingsBackup.importJson(ctx,
            ByteArrayInputStream(root.toString().toByteArray(Charsets.UTF_8)))
        @Suppress("UNCHECKED_CAST")
        val translation = values["translation"] as Map<String, Any>
        val current = TranslationApiStore.load(ctx)
        val apiKey = (translation["apiKey"] as? String)
            ?: if (keepExistingApiKey) current.apiKey else ""
        if (!TranslationApiStore.save(ctx, TranslationApiConfig(
                translation["endpoint"] as String, apiKey,
                translation["model"] as String, translation["prompt"] as String))) {
            return false
        }
        SettingsStore.publishSettings(ctx)
    } catch (_: Throwable) {
        false
    }
}

private fun serializePrefsXml(values: Map<String, Any?>): String =
    PrefsXml.serialize(values)

/** Chạy root kèm mã thoát + stderr để báo đúng giai đoạn hỏng. */
private fun runSuStage(command: String): Pair<Boolean, String> = try {
    val process = ProcessBuilder("su", "-c", command)
        .redirectErrorStream(true).start()
    val out = process.inputStream.bufferedReader().readText()
    (process.waitFor() == 0) to out.trim().take(300)
} catch (e: Throwable) {
    false to (e.message ?: "không chạy được su")
}

/** Mọi tiến trình chính + phụ của gói, đọc bằng root qua ps (v1.4.9). */
private fun runningProcesses(pkg: String): List<ForceStopPolicy.ProcessInfo> {
    val out = runSu("ps -A -o PID,USER,NAME") ?: runSu("ps -A") ?: return emptyList()
    return ForceStopPolicy.parseProcesses(out, pkg)
}

/**
 * Buộc dừng trọn một gói (v1.4.9): am force-stop + giết nốt tiến trình
 * phụ còn sót, lặp kiểm chứng tới khi mọi tiến trình chính/phụ biến mất
 * mới báo đã dừng. Trước đây chỉ pidof tiến trình chính, chờ 350ms một
 * lần nên Zalo phải buộc dừng nhiều lần, TikTok sống lại ghi đè cấu hình
 * vừa khôi phục. Trả null khi đã dừng hẳn, ngược lại mô tả tiến trình sót.
 */
private fun killPackageFully(pkg: String): String? {
    if (pkg !in ForceStopPolicy.ALLOWED_PACKAGES) return "gói ngoài danh sách phạm vi"
    var remaining = runningProcesses(pkg)
    if (remaining.isEmpty()) {
        runSu("am force-stop $pkg; echo stopped")
        return null
    }
    // v1.5.1: force-stop ĐÚNG MỘT LẦN rồi chỉ chờ kiểm chứng. Vòng lặp
    // v1.4.9/v1.5.0 phát lại force-stop 10 lượt: người dùng mở/restart
    // Zalo trong lúc luồng nền còn chạy thì lượt sau giết đúng lần mở
    // mới đó, thành văng liên tục. Main pid mới = lần mở mới, dừng vòng
    // và báo, tuyệt đối không giết main; kill -9 chỉ tiến trình phụ.
    val initialMainPids = remaining.filter { ForceStopPolicy.isMain(it, pkg) }
        .map { it.pid }.toSet()
    runSu("am force-stop $pkg; echo stopped")
    repeat(10) {
        Thread.sleep(300)
        remaining = runningProcesses(pkg)
        if (remaining.isEmpty()) return null
        if (remaining.any { ForceStopPolicy.isMain(it, pkg) && it.pid !in initialMainPids }) {
            return "app vừa được mở lại nên không dừng nữa"
        }
        if (pkg != "com.zing.zalo") {
            val pids = remaining.filter { !ForceStopPolicy.isMain(it, pkg) }
                .joinToString(" ") { it.pid.toString() }
            if (pids.isNotEmpty()) runSu("kill -9 $pids 2>/dev/null; echo killed")
        }
    }
    remaining = runningProcesses(pkg)
    if (remaining.isEmpty()) return null
    return "còn tiến trình " + remaining.joinToString(", ") { "${it.name} (${it.pid})" }
}

/**
 * Ghi TikTok (v1.4.7): buộc dừng trước, merge giữ key lạ, ghi đè TẠI CHỖ
 * file hiện có (truncation giữ inode/chủ sở hữu/SELinux context như
 * sed -i của công tắc tổng đã chạy thật; file tạm + rename v1.4.6 bị
 * chặn trên máy Nguyễn). Trả null khi thành công, ngược lại lỗi theo
 * giai đoạn kèm stderr. Hỏng sau khi đã ghi thì tự quay lui TikTok về
 * XML gốc đã chụp.
 */
private fun writeTikTok(ctx: Context, values: Map<String, Any>): String? {
    val installedPkgs = TIKTOK_PACKAGES_B.filter { installed(ctx, it) }
    if (installedPkgs.isEmpty()) return null
    if (!rootOk()) return "giai đoạn root: chưa cấp root cho AppPatcher"
    // Giết hết tiến trình chính/phụ cả hai gói TikTok và kiểm chứng biến
    // mất TRƯỚC khi ghi (v1.4.9): tiến trình cũ còn sống giữ map cấu hình
    // trong bộ nhớ, ghi toàn bộ map cũ xuống file, đè mất bản vừa khôi phục.
    for (pkg in installedPkgs) {
        val killError = killPackageFully(pkg)
        if (killError != null) return "giai đoạn buộc dừng TikTok: $killError"
    }
    for (pkg in installedPkgs) {
        val dir = "/data/data/$pkg/shared_prefs"
        val file = "$dir/tiktokpatchxposed.xml"
        val existingXml = try {
            readTikTokXml(pkg)
        } catch (e: Throwable) {
            return "giai đoạn đọc cấu hình cũ TikTok: ${e.message}"
        }
        val merged = LinkedHashMap<String, Any?>()
        if (existingXml != null) {
            try {
                merged.putAll(parsePrefsXml(existingXml))
            } catch (e: Throwable) {
                return "giai đoạn phân tích cấu hình cũ TikTok: ${e.message}"
            }
        }
        merged.putAll(values)
        fun writeInPlace(xml: String): Pair<Boolean, String> {
            val encoded = Base64.encodeToString(
                xml.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val command = if (existingXml != null) {
                // Ghi đè tại chỗ: shell mở file cũ và cắt ngắn, không tạo
                // inode mới nên giữ nguyên chủ sở hữu + SELinux context.
                "printf %s '$encoded' | base64 -d > \"$file\" || exit 1; " +
                    "rm -f \"$file.bak\"; sync; echo ap_written"
            } else {
                "mkdir -p \"$dir\" || exit 1; " +
                    "printf %s '$encoded' | base64 -d > \"$file\" || exit 1; " +
                    "uid=\$(stat -c %u \"/data/data/$pkg\"); " +
                    "chown \$uid:\$uid \"$file\"; chmod 660 \"$file\"; " +
                    "restorecon \"$file\" 2>/dev/null || true; " +
                    "rm -f \"$file.bak\"; sync; echo ap_written"
            }
            val (ok, out) = runSuStage(command)
            return (ok && out.contains("ap_written")) to out
        }
        fun rollbackTikTok(): String {
            return if (existingXml != null) {
                if (writeInPlace(existingXml).first) "đã quay lui TikTok về cấu hình cũ"
                else "quay lui TikTok chưa trọn"
            } else {
                // Tuyệt đối không xoá file cấu hình TikTok (v1.4.8): trước
                // khôi phục chưa có file thì quay lui bằng XML trống ghi
                // tại chỗ, TikTok đọc mặc định như chưa có cấu hình.
                if (writeInPlace(serializePrefsXml(emptyMap())).first)
                    "đã quay lui TikTok về cấu hình trống, không xoá file"
                else "quay lui TikTok chưa trọn"
            }
        }
        val (writeOk, writeOut) = writeInPlace(serializePrefsXml(merged))
        if (!writeOk) return "giai đoạn ghi tại chỗ TikTok: $writeOut; ${rollbackTikTok()}"
        val verifyXml = try {
            readTikTokXml(pkg)
        } catch (e: Throwable) {
            return "giai đoạn đọc lại TikTok: ${e.message}; ${rollbackTikTok()}"
        } ?: return "giai đoạn đọc lại TikTok: không thấy file sau khi ghi; ${rollbackTikTok()}"
        val verify = try {
            parsePrefsXml(verifyXml)
        } catch (e: Throwable) {
            return "giai đoạn phân tích file TikTok sau ghi: ${e.message}; ${rollbackTikTok()}"
        }
        val defaults = defaultsFor("tiktok")
        for ((key, value) in values) {
            val readBack = try {
                normalizeValue("tiktok", key, verify[key], defaults.getValue(key))
            } catch (e: Throwable) {
                return "giai đoạn so khớp TikTok khóa $key: ${e.message}; ${rollbackTikTok()}"
            }
            if (readBack != value) return "giai đoạn so khớp TikTok khóa $key: " +
                "ghi $value đọc lại $readBack; ${rollbackTikTok()}"
        }
        // Chủ sở hữu/quyền/SELinux: file phải thuộc uid của TikTok, nếu
        // lệch thì sửa rồi đọc lại so khớp lần nữa.
        if (!repairTikTokPerms(pkg)) {
            return "giai đoạn quyền thư mục/file TikTok; ${rollbackTikTok()}"
        }
        // TikTok sống lại giữa chừng có thể đã ghi đè file: giết lại và
        // kiểm chứng cấu hình trên đĩa vẫn khớp, lệch thì báo đúng giai đoạn.
        val revived = runningProcesses(pkg)
        if (revived.isNotEmpty()) {
            val killError = killPackageFully(pkg)
            if (killError != null) return "giai đoạn TikTok sống lại sau ghi: $killError"
            val afterXml = try {
                readTikTokXml(pkg)
            } catch (e: Throwable) {
                return "giai đoạn đọc lại sau khi TikTok sống lại: ${e.message}; ${rollbackTikTok()}"
            } ?: return "giai đoạn TikTok sống lại sau ghi: mất file cấu hình; ${rollbackTikTok()}"
            val after = try {
                parsePrefsXml(afterXml)
            } catch (e: Throwable) {
                return "giai đoạn phân tích sau khi TikTok sống lại: ${e.message}; ${rollbackTikTok()}"
            }
            for ((key, value) in values) {
                val readBack = try {
                    normalizeValue("tiktok", key, after[key], defaults.getValue(key))
                } catch (e: Throwable) {
                    return "giai đoạn TikTok sống lại ghi đè khóa $key: ${e.message}; ${rollbackTikTok()}"
                }
                if (readBack != value) return "giai đoạn TikTok sống lại ghi đè khóa $key: " +
                    "khôi phục $value, trên đĩa $readBack; ${rollbackTikTok()}"
            }
        }
    }
    return null
}

/** null = ghi xong; ngược lại mô tả lỗi theo giai đoạn. */
private fun writeSection(ctx: Context, state: ServiceState, section: String,
                         values: Map<String, Any>, encrypted: Boolean): String? =
    when (section) {
        "ui" -> if (UiPrefs.writeAll(ctx, values.mapValues { it.value as String })) null
            else "ghi giao diện không thành công"
        "zalo" -> if (writeZalo(ctx, values, keepExistingApiKey = !encrypted)) null
            else "ghi Zalo không thành công"
        "tiktok" -> writeTikTok(ctx, values)
        else -> if (writeRemote(state, section, values)) null
            else "ghi ${sectionLabel(section)} qua LSPosed không thành công"
    }

/**
 * Khôi phục: chụp trạng thái cũ trước, ghi từng section, section nào lỗi
 * thì quay lui các section đã ghi bằng trạng thái cũ. Không clear() ở đâu.
 */
private fun restoreAll(ctx: Context, state: ServiceState,
                       sections: Map<String, Map<String, Any>>,
                       encrypted: Boolean): String {
    val old = try {
        collectAll(ctx, state, includeApiKey = true)
    } catch (e: BackupError) {
        throw BackupError("Chưa khôi phục gì: ${e.message}")
    }
    // TikTok ghi trước (v1.4.7): mục dễ hỏng nhất hỏng thì chưa mục nào bị động.
    val order = listOf("tiktok", "ui", "facebook", "messenger", "photos", "gmail", "zalo")
    val written = mutableListOf<String>()
    for (section in order) {
        val error = writeSection(ctx, state, section, sections.getValue(section), encrypted)
        if (error == null) {
            written.add(section)
        } else {
            var rollbackOk = true
            for (done in written.asReversed()) {
                if (writeSection(ctx, state, done, old.getValue(done), encrypted = true) != null) {
                    rollbackOk = false
                }
            }
            throw BackupError(
                "Khôi phục dừng ở mục ${sectionLabel(section)} ($error)" +
                    if (rollbackOk) ", các mục đã ghi đã quay về cấu hình cũ."
                    else ", quay lui chưa trọn — kiểm tra lại cấu hình từng module.")
        }
    }
    return "Đã khôi phục đủ 6 module và giao diện. " +
        "Buộc dừng các app đích rồi mở lại để áp dụng (TikTok đã được buộc dừng khi ghi)."
}

// ---------- Buộc dừng ----------

private data class ForceCandidate(
    val moduleId: String, val name: String, val packageName: String,
    val eligible: Boolean, val reason: String,
)

private fun loadCandidates(ctx: Context, state: ServiceState,
                           masterStates: Map<String, Boolean?>): List<ForceCandidate> {
    val root = rootOk()
    val out = mutableListOf<ForceCandidate>()
    for (m in MODULES) {
        val installedPkgs = m.packages.filter { installed(ctx, it) }
        val pkgs = if (installedPkgs.isEmpty()) listOf(m.packages.first()) else installedPkgs
        for (pkg in pkgs) {
            val running: Boolean? = when {
                state.running.any { it == pkg || it.startsWith("$pkg:") } -> true
                root -> runningProcesses(pkg).isNotEmpty()
                state.service != null -> false
                else -> null
            }
            val candidate = ForceStopPolicy.Candidate(
                m.id, m.name, pkg,
                installed = installed(ctx, pkg),
                scopeTicked = pkg in state.scope,
                masterOn = masterStates[m.id],
                running = running,
            )
            out.add(ForceCandidate(m.id, m.name, pkg,
                candidate.eligible(), candidate.reason()))
        }
    }
    return out
}

/** Dừng tuần tự (Zalo cuối), kiểm chứng tiến trình biến mất từng app. */
private val stopInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

private fun stopPackages(packages: List<String>,
                         names: Map<String, String>): List<String> {
    if (!stopInFlight.compareAndSet(false, true)) {
        return listOf("Đang buộc dừng dở, chờ kết quả rồi thử lại.")
    }
    try {
        return stopPackagesLocked(packages, names)
    } finally {
        stopInFlight.set(false)
    }
}

private fun stopPackagesLocked(packages: List<String>,
                               names: Map<String, String>): List<String> {
    val ordered = ForceStopPolicy.orderSelected(packages)
    if (ordered.isEmpty()) return listOf("Chưa chọn app nào đủ điều kiện.")
    if (!rootOk()) return listOf(
        "Chưa cấp root nên không buộc dừng được. Cấp root cho AppPatcher rồi thử lại, " +
            "hoặc buộc dừng thủ công trong Cài đặt hệ thống.")
    val results = mutableListOf<String>()
    for (pkg in ordered) {
        val name = names[pkg] ?: pkg
        if (runningProcesses(pkg).isEmpty()) {
            results.add("$name: chưa chạy, bỏ qua.")
            continue
        }
        // Một lần dừng giết hết chính + phụ, kiểm chứng biến mất (v1.4.9),
        // chung cho Zalo/Facebook/Messenger/TikTok/Photos/Gmail.
        val error = killPackageFully(pkg)
        results.add(if (error == null) "$name: đã buộc dừng."
            else "$name: chưa dừng được ($error), thử buộc dừng thủ công trong Cài đặt hệ thống.")
    }
    return results
}

// ---------- Thư mục chung lưu/khôi phục (v1.4.7) ----------
// Chọn một lần, nhớ bền (quyền SAF), dùng cho cả sao lưu lẫn khôi phục;
// đổi được trong Cài đặt. Không nằm trong file sao lưu.

private const val BACKUP_FOLDER_PREFS = "ap_backup_folder"

private fun savedFolderUri(ctx: Context): Uri? =
    ctx.getSharedPreferences(BACKUP_FOLDER_PREFS, Context.MODE_PRIVATE)
        .getString("tree_uri", null)?.let { Uri.parse(it) }

private fun saveFolderUri(ctx: Context, uri: Uri) {
    ctx.getSharedPreferences(BACKUP_FOLDER_PREFS, Context.MODE_PRIVATE)
        .edit().putString("tree_uri", uri.toString()).commit()
}

private fun folderDisplayName(ctx: Context, uri: Uri): String = try {
    val docUri = DocumentsContract.buildDocumentUriUsingTree(
        uri, DocumentsContract.getTreeDocumentId(uri))
    ctx.contentResolver.query(docUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) ?: "Thư mục đã chọn"
        else "Thư mục đã chọn"
    } ?: "Thư mục đã chọn"
} catch (_: Throwable) {
    "Thư mục đã chọn"
}

private fun writeExportToFolder(ctx: Context, treeUri: Uri,
                                fileName: String, text: String): String {
    val parent = DocumentsContract.buildDocumentUriUsingTree(
        treeUri, DocumentsContract.getTreeDocumentId(treeUri))
    val doc = DocumentsContract.createDocument(
        ctx.contentResolver, parent, "application/json", fileName)
        ?: throw BackupError("Không tạo được file trong thư mục đã chọn. " +
            "Đổi thư mục sao lưu rồi thử lại.")
    ctx.contentResolver.openOutputStream(doc)?.use {
        it.write(text.toByteArray(Charsets.UTF_8))
    } ?: throw BackupError("Không ghi được file trong thư mục đã chọn.")
    return "Đã sao lưu cấu hình vào thư mục ${folderDisplayName(ctx, treeUri)} ($fileName)."
}

private data class BackupFileEntry(val name: String, val uri: Uri, val modified: Long)

private fun listBackupFiles(ctx: Context, treeUri: Uri): List<BackupFileEntry> {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(
        treeUri, DocumentsContract.getTreeDocumentId(treeUri))
    val out = mutableListOf<BackupFileEntry>()
    ctx.contentResolver.query(children, arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED),
        null, null, null)?.use { cursor ->
        while (cursor.moveToNext()) {
            val name = cursor.getString(1) ?: continue
            val mime = cursor.getString(2) ?: ""
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
            if (!name.endsWith(".json", ignoreCase = true)) continue
            out.add(BackupFileEntry(name,
                DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0)),
                if (cursor.isNull(3)) 0L else cursor.getLong(3)))
        }
    } ?: throw BackupError("Không đọc được thư mục đã chọn. Đổi thư mục rồi thử lại.")
    return out.sortedByDescending { it.modified }
}


/** Chẩn đoán một lần ấn (v1.5.1): bằng chứng máy thật khi TikTok/Zalo
 * còn lệch — gói, đường file, chủ/quyền/context, hash, số khóa bật
 * trên đĩa, tiến trình đang chạy. Không chứa giá trị cấu hình. */
private fun diagnosticText(ctx: Context): String {
    val out = StringBuilder("AppPatcher ${BuildConfig.VERSION_NAME}\n")
    for (pkg in TIKTOK_PACKAGES_B + "com.zing.zalo") {
        out.append("\n$pkg cài=${installed(ctx, pkg)} tiến trình=" +
            runningProcesses(pkg).joinToString(",") { it.name }.ifEmpty { "không" } + "\n")
        if (pkg == "com.zing.zalo") continue
        val dir = "/data/data/$pkg/shared_prefs"
        val file = "$dir/tiktokpatchxposed.xml"
        out.append(runSu("ls -ldZ \"$dir\" 2>&1; ls -lZ \"$file\" 2>&1; " +
            "sha256sum \"$file\" 2>&1") ?: "không đọc được bằng root").append("\n")
        try {
            val xml = readTikTokXml(pkg)
            if (xml == null) out.append("file cấu hình: chưa có\n")
            else {
                val map = parsePrefsXml(xml)
                val defaults = defaultsFor("tiktok")
                val on = defaults.keys.count { map[it] == true }
                out.append("khóa trên đĩa=${map.size} khóa bật trong danh sách sao lưu=$on\n")
            }
        } catch (e: Throwable) {
            out.append("đọc file lỗi: ${e.message}\n")
        }
    }
    return out.toString()
}

// ---------- Giao diện: hai mục riêng trong Cài đặt ----------

private fun <T> runBackground(ctx: Context, work: () -> T,
                              done: (T?, String?) -> Unit) {
    Thread {
        val result = try {
            work() to null
        } catch (e: BackupError) {
            null to e.message
        } catch (e: Throwable) {
            null to (e.message ?: "Lỗi không rõ")
        }
        (ctx as? ComponentActivity)?.runOnUiThread { done(result.first, result.second) }
    }.start()
}

@Composable
internal fun BackupSettingsCard(state: ServiceState, onRestored: () -> Unit) {
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf<String?>(null) }
    var importPassword by remember { mutableStateOf("") }
    var confirmRestore by remember { mutableStateOf<AppBackup.Decoded?>(null) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var showForceStopAfterRestore by remember { mutableStateOf(false) }
    var folderUri by remember { mutableStateOf(savedFolderUri(ctx)) }
    var pendingExportName by remember { mutableStateOf<String?>(null) }
    var restoreFiles by remember { mutableStateOf<List<BackupFileEntry>?>(null) }
    var restoreAfterPick by remember { mutableStateOf(false) }

    fun handleImportText(text: String) {
        importText = text
        importPassword = ""
        if (!AppBackup.isEncrypted(text)) {
            try {
                val decoded = AppBackup.decode(text, null)
                validateAll(decoded.sections, encrypted = false)
                confirmRestore = decoded
            } catch (e: Throwable) {
                resultText = e.message ?: "File sao lưu không hợp lệ."
                importText = null
            }
        }
    }

    fun readImportUri(uri: Uri) {
        busy = true
        runBackground(ctx, {
            ctx.contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: throw BackupError("Không đọc được file đã chọn.")
        }) { ok, error ->
            busy = false
            if (ok != null) handleImportText(ok) else resultText = error
        }
    }

    fun writePendingExport(treeUri: Uri) {
        val text = pendingExport ?: return
        val name = pendingExportName ?: "apppatcher-backup.json"
        pendingExport = null
        pendingExportName = null
        busy = true
        runBackground(ctx, { writeExportToFolder(ctx, treeUri, name, text) }) { ok, error ->
            busy = false
            resultText = ok ?: error
        }
    }

    fun loadRestoreList(treeUri: Uri) {
        busy = true
        runBackground(ctx, { listBackupFiles(ctx, treeUri) }) { ok, error ->
            busy = false
            if (ok != null) restoreFiles = ok else resultText = error
        }
    }

    val treePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: Throwable) { }
            saveFolderUri(ctx, uri)
            folderUri = uri
            when {
                pendingExport != null -> writePendingExport(uri)
                restoreAfterPick -> { restoreAfterPick = false; loadRestoreList(uri) }
                else -> resultText = "Đã chọn thư mục ${folderDisplayName(ctx, uri)} " +
                    "cho cả sao lưu và khôi phục."
            }
        } else {
            pendingExport = null
            pendingExportName = null
            restoreAfterPick = false
        }
    }

    val openDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) readImportUri(uri)
    }

    fun startExport(encrypted: Boolean) {
        if (encrypted && (password.length < 6 || password != repeated)) {
            resultText = "Mật khẩu cần ít nhất 6 ký tự và hai lần nhập phải khớp."
            return
        }
        showExport = false
        busy = true
        val pwd = if (encrypted) password.toCharArray() else null
        password = ""; repeated = ""
        runBackground(ctx, {
            val sections = collectAll(ctx, state, includeApiKey = encrypted)
            AppBackup.encode(sections, BuildConfig.VERSION_NAME,
                System.currentTimeMillis(), pwd)
        }) { ok, error ->
            busy = false
            if (ok != null) {
                pendingExport = ok
                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                pendingExportName = "apppatcher-backup-$stamp.json"
                val folder = folderUri
                if (folder != null) writePendingExport(folder)
                else treePicker.launch(null)
            } else {
                resultText = error
            }
        }
    }

    GroupCard("Sao lưu và khôi phục") {
        Column {
            ArrowRow("Sao lưu cấu hình",
                if (busy) "Đang xử lý…" else
                    "Toàn bộ 6 module và giao diện vào một file") {
                if (!busy) showExport = true
            }
            ArrowRow("Khôi phục cấu hình",
                "Đọc file sao lưu, kiểm tra đủ rồi mới ghi") {
                if (!busy) {
                    val folder = folderUri
                    if (folder != null) loadRestoreList(folder)
                    else { restoreAfterPick = true; treePicker.launch(null) }
                }
            }
            ArrowRow("Chẩn đoán sao lưu",
                "Gói, file TikTok trên đĩa, quyền và tiến trình Zalo") {
                if (!busy) {
                    busy = true
                    runBackground(ctx, { diagnosticText(ctx) }) { ok, error ->
                        busy = false
                        resultText = ok ?: error
                    }
                }
            }
            ArrowRow("Thư mục lưu/khôi phục",
                folderUri?.let { remember(it) { folderDisplayName(ctx, it) } + " — ấn để đổi" }
                    ?: "Chưa chọn — chọn một lần dùng cho cả hai") {
                if (!busy) treePicker.launch(null)
            }
        }
    }

    restoreFiles?.let { files ->
        WindowDialog(show = true, title = "Chọn file khôi phục",
            summary = if (files.isEmpty())
                "Thư mục đã chọn chưa có file sao lưu .json nào."
            else "File trong thư mục lưu/khôi phục đã chọn, mới nhất trước.",
            onDismissRequest = { restoreFiles = null }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState())) {
                for (file in files) {
                    CouiTextButton(text = file.name,
                        onClick = { restoreFiles = null; readImportUri(file.uri) },
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                CouiTextButton(text = "Chọn file khác",
                    onClick = {
                        restoreFiles = null
                        openDoc.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                CouiTextButton(text = "Huỷ", onClick = { restoreFiles = null },
                    modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showExport) {
        WindowDialog(show = true, title = "Sao lưu cấu hình",
            summary = "Bản thường không chứa khóa dịch Zalo. Bản mã hoá mật khẩu " +
                "chứa cả khóa dịch; quên mật khẩu là không mở được.",
            onDismissRequest = { showExport = false }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                CouiTextButton(text = "Xuất bản thường (không khóa dịch)",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { startExport(false) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                CouiTextField(value = password, onValueChange = { password = it },
                    label = "Mật khẩu bản mã hoá", singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                CouiTextField(value = repeated, onValueChange = { repeated = it },
                    label = "Nhập lại mật khẩu", singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                CouiTextButton(text = "Xuất bản mã hoá (gồm khóa dịch)",
                    onClick = { startExport(true) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                CouiTextButton(text = "Huỷ", onClick = { showExport = false },
                    modifier = Modifier.fillMaxWidth())
            }
        }
    }

    val pendingImport = importText
    if (pendingImport != null && AppBackup.isEncrypted(pendingImport) &&
        confirmRestore == null) {
        WindowDialog(show = true, title = "File sao lưu đã mã hoá",
            summary = "Nhập mật khẩu đã đặt lúc sao lưu. Sai mật khẩu thì không ghi gì.",
            onDismissRequest = { importText = null }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                CouiTextField(value = importPassword,
                    onValueChange = { importPassword = it },
                    label = "Mật khẩu", singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CouiTextButton(text = "Huỷ", onClick = { importText = null },
                        modifier = Modifier.weight(1f))
                    CouiTextButton(text = "Kiểm tra file",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            try {
                                val decoded = AppBackup.decode(
                                    pendingImport, importPassword.toCharArray())
                                validateAll(decoded.sections, encrypted = true)
                                confirmRestore = decoded
                            } catch (e: Throwable) {
                                resultText = e.message ?: "Không mở được file sao lưu."
                                importText = null
                            }
                            importPassword = ""
                        }, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    confirmRestore?.let { decoded ->
        WindowDialog(show = true, title = "Khôi phục cấu hình?",
            summary = "File từ AppPatcher ${decoded.appVersion.ifEmpty { "?" }}" +
                (if (decoded.encrypted) ", bản mã hoá" else ", bản thường") +
                ". Đủ 6 module và giao diện, đã kiểm tra checksum và từng khóa. " +
                "TikTok sẽ bị buộc dừng để ghi cấu hình. Cấu hình hiện tại chỉ bị " +
                "ghi đè đúng các khóa trong file, không xoá sạch.",
            onDismissRequest = { confirmRestore = null; importText = null }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CouiTextButton(text = "Huỷ",
                        onClick = { confirmRestore = null; importText = null },
                        modifier = Modifier.weight(1f))
                    CouiTextButton(text = "Khôi phục",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            confirmRestore = null
                            importText = null
                            busy = true
                            runBackground(ctx, {
                                val validated = validateAll(
                                    decoded.sections, decoded.encrypted)
                                restoreAll(ctx, state, validated, decoded.encrypted)
                            }) { ok, error ->
                                busy = false
                                resultText = ok ?: error
                                if (ok != null) {
                                    onRestored()
                                    showForceStopAfterRestore = true
                                }
                            }
                        }, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    resultText?.let { text ->
        WindowDialog(show = true, title = "Sao lưu và khôi phục",
            summary = text, onDismissRequest = { resultText = null }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                CouiTextButton(text = "Đóng",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = { resultText = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showForceStopAfterRestore && resultText == null) {
        ForceStopDialog(state, masterStates = emptyMap(),
            title = "Buộc dừng app đã khôi phục?",
            onlyModuleIds = MODULE_SECTION_IDS.toSet(),
            onDismiss = { showForceStopAfterRestore = false })
    }
}

@Composable
internal fun ForceStopSettingsCard(state: ServiceState,
                                   masterStates: Map<String, Boolean>) {
    var show by remember { mutableStateOf(false) }
    GroupCard("Buộc dừng app đang hook") {
        Column {
            ArrowRow("Buộc dừng app đang hook",
                "Chọn từng app hoặc dừng các app đã chọn") { show = true }
        }
    }
    if (show) {
        ForceStopDialog(state, masterStates,
            title = "Buộc dừng app đang hook",
            onlyModuleIds = null,
            onDismiss = { show = false })
    }
}

@Composable
private fun ForceStopDialog(state: ServiceState,
                            masterStates: Map<String, Boolean>,
                            title: String,
                            onlyModuleIds: Set<String>?,
                            onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var candidates by remember { mutableStateOf<List<ForceCandidate>?>(null) }
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<String>>(emptyList()) }
    // Giữ trạng thái công tắc tổng đã đọc (v1.4.7): nạp lại sau khi dừng
    // không được rơi về masterStates rỗng thành "chưa rõ".
    var effectiveMasters by remember { mutableStateOf<Map<String, Boolean?>>(masterStates) }

    LaunchedEffect(Unit) {
        Thread {
            // Sau khôi phục masterStates có thể cũ: đọc lại cờ tổng từng module.
            val masters = if (masterStates.isEmpty()) {
                MODULES.associate { m ->
                    m.id to (try {
                        when (m.id) {
                            "zalo" -> com.ez.zalopatch.SettingsStore.getBoolean(
                                ctx, Tweaks.KEY_MODULE_ENABLED)
                            "tiktok" -> readTikTokMaster(ctx)
                            else -> {
                                val group = remoteGroup(m.id)
                                val key = when (m.id) {
                                    "facebook" -> FbSettings.MODULE_ENABLED
                                    "messenger" -> "messenger_enabled"
                                    "photos" -> PhotosModule.KEY_ENABLED
                                    else -> GmailModule.KEY_ENABLED
                                }
                                val prefs = state.service?.getRemotePreferences(group)
                                if (prefs == null) null
                                else if (prefs.contains(key)) prefs.getBoolean(key, true)
                                else m.id != "photos" && m.id != "gmail"
                            }
                        }
                    } catch (_: Throwable) {
                        null
                    })
                }
            } else {
                masterStates
            }
            val loaded = loadCandidates(ctx, state, masters)
                .filter { onlyModuleIds == null || it.moduleId in onlyModuleIds }
            (ctx as? ComponentActivity)?.runOnUiThread {
                effectiveMasters = masters
                candidates = loaded
                for (c in loaded) selected[c.packageName] = c.eligible
            }
        }.start()
    }

    fun stop(pkgs: List<String>) {
        val names = candidates.orEmpty().associate { it.packageName to it.name }
        busy = true
        results = emptyList()
        runBackground(ctx, { stopPackages(pkgs, names).joinToString("\n") }) { ok, error ->
            busy = false
            results = (ok ?: error ?: "").lines().filter { it.isNotBlank() }
            // Nạp lại trạng thái sau khi dừng.
            Thread {
                val loaded = loadCandidates(ctx, state, effectiveMasters)
                    .filter { onlyModuleIds == null || it.moduleId in onlyModuleIds }
                (ctx as? ComponentActivity)?.runOnUiThread {
                    candidates = loaded
                    for (c in loaded) selected[c.packageName] = c.eligible
                }
            }.start()
        }
    }

    WindowDialog(show = true, title = title,
        summary = "Cảnh báo: cuộc gọi đang diễn ra sẽ đứt, thông báo ngừng tới " +
            "cho tới khi mở lại từng app bằng tay, việc đang tải/đăng có thể bị hủy. " +
            "Không mất tài khoản hay dữ liệu đã lưu.",
        onDismissRequest = onDismiss) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState())) {
            val list = candidates
            if (list == null) {
                CouiText("Đang kiểm tra app đang chạy…")
            } else {
                for (c in list) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        CouiSwitch(
                            checked = selected[c.packageName] == true,
                            onCheckedChange = { selected[c.packageName] = it },
                            enabled = c.eligible && !busy)
                        Spacer(Modifier.size(10.dp))
                        Column(Modifier.weight(1f)) {
                            CouiText(c.name, fontWeight = FontWeight.SemiBold)
                            CouiText(c.reason,
                                fontSize = 12.sp)
                        }
                        CouiTextButton(text = "Buộc dừng",
                            enabled = c.eligible && !busy,
                            onClick = { stop(listOf(c.packageName)) })
                    }
                }
            }
            if (results.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                for (line in results) CouiText(line, fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
            val chosen = candidates.orEmpty()
                .filter { it.eligible && selected[it.packageName] == true }
                .map { it.packageName }
            CouiTextButton(
                text = if (busy) "Đang buộc dừng…"
                    else "Buộc dừng các app đã chọn (${chosen.size})",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                enabled = chosen.isNotEmpty() && !busy,
                onClick = { stop(chosen) },
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            CouiTextButton(text = "Đóng", onClick = onDismiss,
                modifier = Modifier.fillMaxWidth())
        }
    }
}
