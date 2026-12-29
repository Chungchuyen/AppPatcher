package com.apppatcher.module.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.apppatcher.module.MessengerDiagnosticsProvider
import com.apppatcher.module.PhotosDiagnosticsProvider
import com.apppatcher.module.XposedServiceHub
import com.ez.zalopatch.SettingsStore
import com.ez.zalopatch.Tweaks
import com.kinginu.pixelmask.PhotosModule
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListPosition
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Switch as CouiSwitch
import io.github.suqi8.coui.kmp.basic.TagView
import io.github.suqi8.coui.kmp.basic.TagViewDefaults
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.Home
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Layers
import io.github.suqi8.coui.kmp.icon.extended.Mic
import io.github.suqi8.coui.kmp.icon.extended.Photos
import io.github.suqi8.coui.kmp.icon.extended.Refresh
import io.github.suqi8.coui.kmp.icon.extended.Search
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.PreferenceCategoryMarginStartType
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import my.MrxSiN.gmailhideads.GmailModule
import tn.loukious.facebookappadsremover.core.Settings as FbSettings
import ymg.pwcca.facebookgoodies.MessengerConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Shell giao diện Coogle/COUI của AppPatcher: lớp hiển thị tách khỏi lõi
 *  hook từng module (entry/prefs/hook giữ nguyên) để sau này gộp vào
 *  OnePlus Ace3V chỉ gắn màn hình + entry. Icon và tên module dùng chung
 *  màu nổi bật của chủ đề đang chọn. */
open class AppPatcherShellActivity : ComponentActivity() {
    protected open val initialModule: String? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ShellRoot(initialModule) }
    }
}
class MessengerCoogleActivity : AppPatcherShellActivity() {
    override val initialModule = "messenger"
}
class PhotosCoogleActivity : AppPatcherShellActivity() {
    override val initialModule = "photos"
}
class GmailCoogleActivity : AppPatcherShellActivity() {
    override val initialModule = "gmail"
}

private data class ModuleInfo(
    val id: String, val name: String, val desc: String,
    val packages: List<String>, val icon: ImageVector, val activity: String?,
)

private val MODULES = listOf(
    ModuleInfo("facebook", "Facebook", "Chặn quảng cáo, lọc bảng tin, tải video và story, AMOLED, mở link ngoài…",
        listOf("com.facebook.katana"), COUIIcons.Layers, "tn.loukious.facebookappadsremover.ui.MainActivity"),
    ModuleInfo("tiktok", "TikTok", "Chặn quảng cáo, tải không watermark, tự cuộn, ẩn LIVE, lọc video, ẩn danh…",
        listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), COUIIcons.Search, "com.golda.patchertiktok.OpenInTikTok"),
    ModuleInfo("messenger", "Messenger", "Ẩn đã xem/đang nhập, xem story ẩn danh, ẩn quảng cáo hộp thư, ẩn Meta AI…",
        listOf("com.facebook.orca"), COUIIcons.Mic, null),
    ModuleInfo("zalo", "Zalo", "Ẩn quảng cáo và mục thừa, lọc thông báo, quyền riêng tư, ghi âm cuộc gọi…",
        listOf("com.zing.zalo"), COUIIcons.Info, "com.ez.zalopatch.StatusActivity"),
    ModuleInfo("photos", "Google Photos", "Sao lưu ảnh/video chất lượng gốc không giới hạn…",
        listOf("com.google.android.apps.photos"), COUIIcons.Photos, null),
    ModuleInfo("gmail", "Gmail", "Ẩn quảng cáo tài trợ trong tab Quảng cáo/Mạng xã hội…",
        listOf("com.google.android.gm"), COUIIcons.Refresh, null),
)

private class ServiceState {
    var service by mutableStateOf<XposedService?>(null)
    var framework by mutableStateOf<String?>(null)
    var scope by mutableStateOf<Set<String>>(emptySet())
    var running by mutableStateOf<Set<String>>(emptySet())
    fun refresh() {
        val svc = service ?: return
        try { scope = svc.scope?.toSet() ?: emptySet() } catch (_: Throwable) {}
        try {
            running = svc.runningTargets?.mapNotNull { it.processName }?.toSet() ?: emptySet()
        } catch (_: Throwable) {}
    }
}

@Composable
private fun rememberServiceState(): ServiceState {
    val ctx = LocalContext.current
    val state = remember { ServiceState() }
    DisposableEffect(Unit) {
        val listener = object : XposedServiceHub.Listener {
            override fun onServiceBind(bound: XposedService) {
                state.service = bound
                state.framework = try {
                    "${bound.frameworkName} ${bound.frameworkVersion} (API ${bound.apiVersion})"
                } catch (_: Throwable) { null }
                state.refresh()
                UiPrefs.syncRemote(ctx)
            }
            override fun onServiceDied(dead: XposedService) {
                if (state.service == dead) {
                    state.service = null; state.framework = null
                    state.scope = emptySet(); state.running = emptySet()
                }
            }
        }
        XposedServiceHub.addListener(listener)
        onDispose { XposedServiceHub.removeListener(listener) }
    }
    return state
}

@Composable
private fun ShellRoot(initialModule: String?) {
    val ctx = LocalContext.current
    var snap by remember { mutableStateOf(UiPrefs.read(ctx)) }
    AppPatcherCoogleTheme(snap.style, snap.theme, snap.accent) {
        Shell(snap, initialModule) { key, value ->
            UiPrefs.write(ctx, key, value)
            snap = UiPrefs.read(ctx)
        }
    }
}

@Composable
private fun bgColor(): Color =
    if (LocalUiStyle.current.isCouiLike) COUITheme.colorScheme.background
    else MaterialTheme.colorScheme.background

@Composable
private fun titleColor(): Color =
    if (LocalUiStyle.current.isCouiLike) COUITheme.colorScheme.labelPrimary
    else MaterialTheme.colorScheme.onBackground

@Composable
private fun subColor(): Color =
    if (LocalUiStyle.current.isCouiLike) COUITheme.colorScheme.labelSecondary
    else MaterialTheme.colorScheme.onSurfaceVariant

@Composable
private fun Shell(snap: UiPrefs.Snapshot, initialModule: String?, onUiPref: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val state = rememberServiceState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // v1.3.9: công tắc tổng từng module trên màn chính. null = chưa đọc được cờ
    // (không đoán là tắt): công tắc xám, trạng thái giữ như cũ.
    val masterStates = remember { mutableStateMapOf<String, Boolean>() }
    fun loadMasterStates() {
        for (m in MODULES) {
            if (m.id == "tiktok") {
                // Đọc file TikTok bằng root: chạy nền, có kết quả mới đổi trạng thái.
                Thread {
                    val v = readTikTokMaster(ctx)
                    (ctx as? ComponentActivity)?.runOnUiThread {
                        if (v != null) masterStates[m.id] = v else masterStates.remove(m.id)
                    }
                }.start()
            } else {
                val v = readMasterFlag(ctx, state, m.id)
                if (v != null) masterStates[m.id] = v else masterStates.remove(m.id)
            }
        }
    }
    // Đọc lại khi service đổi (mới kết nối LSPosed) và mỗi lần quay về màn
    // chính (gạt công tắc trong màn module rồi quay ra phải thấy ngay).
    LaunchedEffect(state.service) { loadMasterStates() }
    DisposableEffect(ctx) {
        val owner = ctx as? androidx.lifecycle.LifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) loadMasterStates()
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    fun onMasterChange(m: ModuleInfo, value: Boolean) {
        fun done(ok: Boolean, publishFailed: Boolean = false) {
            (ctx as? ComponentActivity)?.runOnUiThread {
                if (ok) {
                    // Đổi trạng thái công tắc ngay, không cần thoát màn chính mở lại.
                    masterStates[m.id] = value
                    // v1.4.1: tắt Photos thì xóa báo cáo chẩn đoán cũ (xem
                    // clearPhotosDiagnostics) — không thì màn hình vẫn hiện
                    // "Giả lập Build: 6/6 · Pixel" từ lần chạy trước, nhìn
                    // như module vẫn hook dù hook đã hết thật.
                    if (m.id == "photos" && !value) clearPhotosDiagnostics(ctx)
                    Toast.makeText(ctx,
                        (if (value) "Đã bật" else "Đã tắt") + " module ${m.name}" +
                            " — buộc dừng ${m.name} rồi mở lại mới áp dụng",
                        Toast.LENGTH_LONG).show()
                } else if (publishFailed) {
                    // Giá trị thô đã ghi nhưng snapshot chưa publish: Zalo mở
                    // lại vẫn đọc snapshot cũ nên công tắc giữ trạng thái cũ.
                    Toast.makeText(ctx,
                        "Chưa áp dụng được cho ${m.name} — mở lại AppPatcher rồi thử lại",
                        Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(ctx,
                        "Chưa lưu được thay đổi cho ${m.name} — kiểm tra kết nối LSPosed rồi thử lại",
                        Toast.LENGTH_LONG).show()
                }
            }
        }
        // Zalo/TikTok ghi file local/root: chạy nền, chỉ đổi trạng thái khi
        // ghi xong. Remote prefs (4 module còn lại): commit() đồng bộ như
        // màn chi tiết module. Không tự buộc dừng app đích — có thể đang dùng.
        when (m.id) {
            // v1.4.0: Zalo đọc cài đặt qua snapshot đã publish (ConfigSnapshot.KEY).
            // Chỉ ghi giá trị thô (SettingsStore.putBoolean) thì Zalo mở lại vẫn
            // đọc snapshot cũ (đang bật) nên gạt tắt không có tác dụng — buộc
            // dừng mấy lần cũng vô ích. Publish snapshot mới rồi mới báo thành
            // công; publish lỗi thì trả lại giá trị cũ để công tắc hiển thị
            // đúng trạng thái thực (snapshot cũ) thay vì hiện đã tắt.
            "zalo" -> Thread {
                val saved = writeMasterFlag(ctx, state, m.id, value)
                val published = saved && SettingsStore.publishSettings(ctx.applicationContext ?: ctx)
                if (saved && !published) writeMasterFlag(ctx, state, m.id, !value)
                done(published, publishFailed = saved && !published)
            }.start()
            "tiktok" -> Thread { done(writeMasterFlag(ctx, state, m.id, value)) }.start()
            else -> done(writeMasterFlag(ctx, state, m.id, value))
        }
    }
    // Giữ vị trí cuộn từng tab khi vuốt qua lại, không load lại giật.
    val homeListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val settingsListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    // rememberSaveable: xoay máy/process death vẫn giữ màn chi tiết module.
    var detail by rememberSaveable { mutableStateOf(initialModule) }
    BackHandler(enabled = detail != null) { detail = null }
    // v1.3.2: Trang chính và Module trùng nhau nên gộp còn một tab.
    val tabs = listOf(
        CouiTabItem("Trang chính", COUIIcons.Home),
        CouiTabItem("Cài đặt", COUIIcons.Settings),
    )
    Scaffold(
        containerColor = bgColor(),
        bottomBar = {
            if (detail == null) {
                if (LocalUiStyle.current.isCouiLike) {
                    CouiFloatingTabBar(tabs, tab, { tab = it },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp))
                } else {
                    NavigationBar {
                        tabs.forEachIndexed { i, t ->
                            NavigationBarItem(
                                selected = tab == i, onClick = { tab = i },
                                icon = { CouiIcon(t.icon, null, Modifier.size(24.dp),
                                    tint = if (tab == i) LocalAccent.current else subColor()) },
                                label = { M3Text(t.label) },
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).statusBarsPadding()
            // Vuốt ngắn chuyển tab như OnePlus Ace3V (SwipeTabs gốc); chỉ
            // khi không ở màn hình chi tiết module.
            .then(if (detail == null) Modifier.swipeTabs(
                canSwipe = { dir -> (tab + dir) in tabs.indices },
            ) { dir -> tab = (tab + dir).coerceIn(tabs.indices) } else Modifier)) {
            when {
                detail != null -> ModuleDetail(detail!!, state) { detail = null }
                tab == 1 -> SettingsTab(snap, settingsListState, onUiPref)
                else -> HomeTab(state, homeListState, showStatus = true,
                    masterStates = masterStates, onMasterChange = ::onMasterChange) { m ->
                    if (m.activity != null) {
                        ctx.startActivity(Intent().setClassName(ctx, m.activity))
                    } else detail = m.id
                }
            }
        }
    }
}

private fun installed(ctx: Context, pkg: String): Boolean = try {
    ctx.packageManager.getPackageInfo(pkg, 0); true
} catch (_: Throwable) { false }

private fun moduleStatus(ctx: Context, state: ServiceState, m: ModuleInfo, masterOn: Boolean?): String {
    // v1.3.9: công tắc tổng tắt thì trạng thái là "Đã tắt", kiểm tra trước mọi
    // trạng thái khác. masterOn == null = chưa đọc được cờ — giữ trạng thái cũ,
    // không đoán là tắt.
    if (masterOn == false) return "Đã tắt"
    val pkgs = m.packages.filter { installed(ctx, it) }
    if (pkgs.isEmpty()) return "Chưa cài"
    if (state.service == null) return "Chưa kết nối LSPosed"
    if (pkgs.none { it in state.scope }) return "Chưa tick phạm vi"
    if (state.running.any { r -> pkgs.any { r == it || r.startsWith("$it:") } }) return "Đang chạy"
    return "Đã tick phạm vi"
}

/**
 * Công tắc tổng từng module (v1.3.9): đọc/ghi đúng chỗ module đó đọc, không
 * chế kênh riêng — shell chỉ là mặt tiền thứ hai của cùng một cờ.
 * - Zalo: SettingsStore (SharedPreferences của chính AppPatcher).
 * - Facebook/Messenger/Photos/Gmail: remote prefs qua LSPosed service
 *   (cùng cơ chế màn chi tiết module đã dùng từ trước).
 * - TikTok: file shared_prefs trong thư mục dữ liệu của TikTok — AppPatcher
 *   không đọc được trực tiếp (MODE_PRIVATE, khác uid) nên đọc/ghi bằng root.
 */
private fun masterGroupAndKey(id: String): Pair<String, String>? = when (id) {
    "facebook" -> FbSettings.NAME to FbSettings.MODULE_ENABLED
    "messenger" -> MessengerConfig.GROUP to "messenger_enabled"
    "photos" -> PhotosModule.GROUP to PhotosModule.KEY_ENABLED
    "gmail" -> GmailModule.GROUP to GmailModule.KEY_ENABLED
    else -> null
}

/** Mặc định cờ tổng khi key chưa có (v1.4.1): Photos/Gmail mặc định TẮT; các module khác giữ BẬT như cũ (khớp mặc định trong module). */
private fun masterDefaultOn(id: String): Boolean = id != "photos" && id != "gmail"

/** null = không đọc được cờ (chưa kết nối LSPosed, hoặc root lỗi). */
private fun readMasterFlag(ctx: Context, state: ServiceState, id: String): Boolean? {
    return when (id) {
        "zalo" -> try {
            SettingsStore.getBoolean(ctx, Tweaks.KEY_MODULE_ENABLED)
        } catch (_: Throwable) { null }
        "tiktok" -> readTikTokMaster(ctx)
        else -> {
            val (group, key) = masterGroupAndKey(id) ?: return null
            val svc = state.service ?: return null
            try {
                val prefs = svc.getRemotePreferences(group)
                // v1.4.1: key chưa có thì dùng mặc định theo module (Photos/
                // Gmail = tắt), không mặc định bật mù như trước.
                if (prefs.contains(key)) prefs.getBoolean(key, true) else masterDefaultOn(id)
            } catch (_: Throwable) { null }
        }
    }
}

private fun writeMasterFlag(ctx: Context, state: ServiceState, id: String, value: Boolean): Boolean {
    return when (id) {
        "zalo" -> try {
            SettingsStore.putBoolean(ctx, Tweaks.KEY_MODULE_ENABLED, value)
        } catch (_: Throwable) { false }
        "tiktok" -> writeTikTokMaster(ctx, value)
        else -> {
            val (group, key) = masterGroupAndKey(id) ?: return false
            try {
                state.service?.getRemotePreferences(group)?.edit()
                    ?.putBoolean(key, value)?.commit() == true
            } catch (_: Throwable) { false }
        }
    }
}

private val TIKTOK_PACKAGES = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
private const val TIKTOK_PREFS_FILE = "tiktokpatchxposed.xml"
private const val TIKTOK_MASTER_KEY = "module_enabled"

/** Chạy một lệnh root, trả stdout; null khi su lỗi hoặc lệnh thoát khác 0. */
private fun runSu(command: String): String? {
    return try {
        val process = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().readText()
        if (process.waitFor() == 0) out else null
    } catch (_: Throwable) { null }
}

/**
 * Đọc cờ tổng TikTok. File chưa có = BẬT (mặc định, module chưa từng lưu).
 * Đọc gói TikTok đầu tiên đã cài; ghi thì ghi cho mọi gói đã cài.
 */
private fun readTikTokMaster(ctx: Context): Boolean? {
    if (runSu("echo ap_ok")?.trim() != "ap_ok") return null
    for (pkg in TIKTOK_PACKAGES) {
        if (!installed(ctx, pkg)) continue
        val file = "/data/data/$pkg/shared_prefs/$TIKTOK_PREFS_FILE"
        val out = runSu("cat \"$file\" 2>/dev/null || echo __AP_NO_FILE__") ?: return null
        if ("__AP_NO_FILE__" in out) return true
        val match = Regex("<boolean name=\"$TIKTOK_MASTER_KEY\" value=\"(true|false)\"").find(out)
        return match?.groupValues?.getOrNull(1)?.toBoolean() ?: true
    }
    return null
}

private fun writeTikTokMaster(ctx: Context, value: Boolean): Boolean {
    if (runSu("echo ap_ok")?.trim() != "ap_ok") return false
    val v = if (value) "true" else "false"
    var wrote = false
    for (pkg in TIKTOK_PACKAGES) {
        if (!installed(ctx, pkg)) continue
        val file = "/data/data/$pkg/shared_prefs/$TIKTOK_PREFS_FILE"
        // 1. File đã có + có khoá: sửa đúng giá trị tại chỗ (giữ các khoá khác).
        // 2. File đã có, chưa có khoá: chèn trước </map>.
        // 3. File chưa có: tạo mới rồi chown/chmod/restorecon theo đúng app.
        val command = "f=\"$file\"; " +
            "if [ -f \"\$f\" ]; then " +
            "if grep -q 'name=\"$TIKTOK_MASTER_KEY\"' \"\$f\"; then " +
            "sed -i 's|name=\"$TIKTOK_MASTER_KEY\" value=\"[a-z]*\"|name=\"$TIKTOK_MASTER_KEY\" value=\"$v\"|' \"\$f\"; " +
            "else sed -i 's|</map>|    <boolean name=\"$TIKTOK_MASTER_KEY\" value=\"$v\" /></map>|' \"\$f\"; fi; " +
            "else mkdir -p \"/data/data/$pkg/shared_prefs\"; " +
            "printf '%s\\n' '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?>' '<map>' " +
            "'    <boolean name=\"$TIKTOK_MASTER_KEY\" value=\"$v\" />' '</map>' > \"\$f\"; " +
            "uid=\$(stat -c %u \"/data/data/$pkg\"); chown \$uid:\$uid \"\$f\"; chmod 660 \"\$f\"; " +
            "restorecon \"\$f\" 2>/dev/null || true; " +
            "fi"
        if (runSu(command) == null) return false
        wrote = true
    }
    if (!wrote) return false
    // Đọc lại để chắc chắn đã ghi đúng (tương đương commit() trả về).
    return readTikTokMaster(ctx) == value
}


@Composable
private fun ScreenTitle(text: String, accentName: Boolean = false) {
    M3Text(
        text, fontSize = 30.sp, fontWeight = FontWeight.Bold,
        color = if (accentName) LocalAccent.current else titleColor(),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

@Composable
private fun GroupCard(title: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (title != null) {
            if (LocalUiStyle.current.isCouiLike) {
                PreferenceCategory(title = title,
                    marginStartType = PreferenceCategoryMarginStartType.Small)
            } else {
                M3Text(title, color = subColor(), fontSize = 13.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            }
        }
        if (LocalUiStyle.current.isCouiLike) {
            CouiCard(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) { content() }
        } else {
            M3Card(Modifier.fillMaxWidth().padding(bottom = 16.dp)) { content() }
        }
    }
}

/** Hàng module: icon và tên app cùng màu nổi bật của chủ đề. v1.3.9: công tắc
 *  tổng đặt ngay trên thẻ trạng thái; bấm công tắc chỉ bật/tắt, không mở màn
 *  module (switch là clickable riêng nên không kích hoạt onClick của hàng). */
@Composable
private fun ModuleRow(m: ModuleInfo, status: String, masterOn: Boolean?,
                      onMasterChange: (Boolean) -> Unit, onClick: () -> Unit) {
    val accent = LocalAccent.current
    if (LocalUiStyle.current.isCouiLike) {
        BasicComponent(
            startAction = { CouiIcon(m.icon, null, Modifier.size(26.dp), tint = accent) },
            endActions = {
                Column(horizontalAlignment = Alignment.End) {
                    CouiSwitch(checked = masterOn ?: masterDefaultOn(m.id), onCheckedChange = onMasterChange,
                        enabled = masterOn != null)
                    TagView(text = status, colors = TagViewDefaults.tagViewColors(
                        containerColor = COUITheme.colorScheme.fillSolid,
                        contentColor = COUITheme.colorScheme.labelPrimary))
                }
            },
            onClick = onClick,
        ) {
            Column {
                M3Text(m.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = accent)
                M3Text(m.desc, fontSize = 13.sp, color = subColor())
            }
        }
    } else {
        ListItem(
            headlineContent = { M3Text(m.name, fontWeight = FontWeight.SemiBold, color = accent) },
            supportingContent = { M3Text(m.desc) },
            leadingContent = { CouiIcon(m.icon, null, Modifier.size(26.dp), tint = accent) },
            trailingContent = {
                Column(horizontalAlignment = Alignment.End) {
                    CouiSwitch(checked = masterOn ?: masterDefaultOn(m.id), onCheckedChange = onMasterChange,
                        enabled = masterOn != null)
                    M3Text(status, fontSize = 12.sp, color = subColor())
                }
            },
            modifier = Modifier.clickable { onClick() },
        )
    }
}

@Composable
private fun HomeTab(state: ServiceState, listState: LazyListState, showStatus: Boolean,
                    masterStates: Map<String, Boolean>,
                    onMasterChange: (ModuleInfo, Boolean) -> Unit,
                    onOpen: (ModuleInfo) -> Unit) {
    val ctx = LocalContext.current
    val accent = LocalAccent.current
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CouiIcon(COUIIcons.GridView, null,
                    Modifier.padding(start = 20.dp).size(30.dp), tint = accent)
                ScreenTitle("AppPatcher", accentName = true)
            }
        }
        if (showStatus) item {
            val ticked = MODULES.sumOf { m -> m.packages.count { it in state.scope } }
            GroupCard(null) {
                val title = if (state.service != null) "Đã kết nối LSPosed" else "Chưa kết nối LSPosed"
                val summary = (state.framework ?: "Bật AppPatcher trong LSPosed rồi mở lại") +
                    " · Phạm vi $ticked/7"
                if (LocalUiStyle.current.isCouiLike) {
                    BasicComponent(title = title, summary = summary,
                        startAction = { CouiIcon(COUIIcons.Home, null, Modifier.size(24.dp), tint = accent) },
                        endActions = { TagView(text = "API 102", colors = TagViewDefaults.tagViewColors(
                            containerColor = COUITheme.colorScheme.fillSolid,
                            contentColor = COUITheme.colorScheme.labelPrimary)) },
                        cardListPosition = CardListPosition.Full)
                } else {
                    ListItem(headlineContent = { M3Text(title) },
                        supportingContent = { M3Text(summary) },
                        leadingContent = { CouiIcon(COUIIcons.Home, null, Modifier.size(24.dp), tint = accent) })
                }
            }
            val missing = MODULES.flatMap { it.packages }
                .filter { installed(ctx, it) && it !in state.scope }
            if (state.service != null && missing.isNotEmpty()) {
                GroupCard(null) {
                    ArrowRow("Tick phạm vi còn thiếu", missing.joinToString(", ")) {
                        fun scopeToast(text: String) {
                            (ctx as? ComponentActivity)?.runOnUiThread {
                                Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
                            }
                        }
                        try {
                            val svc = state.service
                            if (svc == null) {
                                scopeToast("Chưa kết nối LSPosed nên chưa tick được phạm vi")
                            } else {
                                svc.requestScope(missing,
                                    object : XposedService.OnScopeEventListener {
                                        override fun onScopeRequestApproved(approved: List<String>) { state.refresh() }
                                        override fun onScopeRequestFailed(message: String) {
                                            scopeToast("Tick phạm vi không thành công: $message")
                                        }
                                    })
                            }
                        } catch (t: Throwable) {
                            scopeToast("Tick phạm vi không thành công: ${t.message ?: t.javaClass.simpleName}")
                        }
                    }
                }
            }
        }
        item {
            GroupCard("Ứng dụng được vá") {
                if (LocalUiStyle.current.isCouiLike) {
                    CardListGroup {
                        MODULES.forEach { m ->
                            item(key = m.id) {
                                ModuleRow(m, moduleStatus(ctx, state, m, masterStates[m.id]),
                                    masterStates[m.id], { v -> onMasterChange(m, v) }) { onOpen(m) }
                            }
                        }
                    }
                } else {
                    Column {
                        MODULES.forEach { m ->
                            ModuleRow(m, moduleStatus(ctx, state, m, masterStates[m.id]),
                                masterStates[m.id], { v -> onMasterChange(m, v) }) { onOpen(m) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrowRow(title: String, summary: String?, onClick: () -> Unit) {
    if (LocalUiStyle.current.isCouiLike) {
        ArrowPreference(title = title, summary = summary, onClick = onClick)
    } else {
        ListItem(headlineContent = { M3Text(title) },
            supportingContent = { if (summary != null) M3Text(summary) },
            modifier = Modifier.clickable { onClick() })
    }
}

@Composable
private fun SwitchRow(title: String, summary: String?, checked: Boolean,
                      enabled: Boolean, onChange: (Boolean) -> Unit) {
    if (LocalUiStyle.current.isCouiLike) {
        SwitchPreference(checked = checked, onCheckedChange = onChange,
            title = title, summary = summary, enabled = enabled)
    } else {
        ListItem(headlineContent = { M3Text(title) },
            supportingContent = { if (summary != null) M3Text(summary) },
            trailingContent = { CouiSwitch(checked, onChange, enabled = enabled) },
            modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SegmentRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (LocalUiStyle.current.isCouiLike) {
            SegmentButton(items = options, selectedIndex = selected,
                onSelectedIndexChange = onSelect, modifier = Modifier.fillMaxWidth())
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, label ->
                    SegmentedButton(selected = i == selected, onClick = { onSelect(i) },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                        M3Text(label)
                    }
                }
            }
        }
    }
}

private val ACCENTS = listOf(
    "" to Color(0xFF1A8CFF), "00A86B" to Color(0xFF00A86B),
    "FF7A00" to Color(0xFFFF7A00), "FF2E7E" to Color(0xFFFF2E7E),
    "7C4DFF" to Color(0xFF7C4DFF), "E53935" to Color(0xFFE53935),
    "00ACC1" to Color(0xFF00ACC1),
)


private fun accentLabel(hex: String): String = when (hex.uppercase()) {
    "" -> "Màu nổi bật mặc định (xanh dương)"
    "00A86B" -> "Màu nổi bật xanh lá"
    "FF7A00" -> "Màu nổi bật cam"
    "FF2E7E" -> "Màu nổi bật hồng"
    "7C4DFF" -> "Màu nổi bật tím"
    "E53935" -> "Màu nổi bật đỏ"
    "00ACC1" -> "Màu nổi bật xanh ngọc"
    else -> "Màu nổi bật #$hex"
}

private fun accentColorOrNull(hex: String): Color? =
    if (Regex("^[0-9a-fA-F]{6}$").matches(hex))
        Color(0xFF000000L or hex.toLong(16)) else null

/** hex 6 ký tự -> HSV, chép hexToHsv của OnePlus Ace3V. */
private fun hexToHsv(hex: String): Triple<Float, Float, Float> {
    val n = hex.toInt(16)
    val r = ((n shr 16) and 255) / 255f
    val g = ((n shr 8) and 255) / 255f
    val b = (n and 255) / 255f
    val mx = maxOf(r, g, b); val mn = minOf(r, g, b); val d = mx - mn
    var hue = 0f
    if (d > 0f) hue = when (mx) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    if (hue < 0f) hue += 360f
    return Triple(hue, if (mx == 0f) 0f else d / mx, mx)
}

/** HSV -> hex 6 ký tự, chép hsvToHex của OnePlus Ace3V. */
private fun hsvToHex(h: Float, s: Float, v: Float): String {
    val hue = ((h % 360f) + 360f) % 360f
    val c = v * s
    val x = c * (1f - abs((hue / 60f) % 2f - 1f))
    val m = v - c
    var r = 0f; var g = 0f; var b = 0f
    when {
        hue < 60f -> { r = c; g = x }
        hue < 120f -> { r = x; g = c }
        hue < 180f -> { g = c; b = x }
        hue < 240f -> { g = x; b = c }
        hue < 300f -> { r = x; b = c }
        else -> { r = c; b = x }
    }
    fun q(t: Float): String = ((t + m) * 255f).roundToInt().coerceIn(0, 255)
        .toString(16).padStart(2, '0')
    return q(r) + q(g) + q(b)
}

/** Một thanh HSV: nhãn + dải gradient + Slider (HsvBar gốc OnePlus Ace3V). */
@Composable
private fun HsvBar(label: String, valueLabel: String, gradient: List<Color>,
                   sliderValue: Float, valueRange: ClosedFloatingPointRange<Float>,
                   onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            M3Text(label, fontSize = 13.sp, color = titleColor())
            M3Text(valueLabel, fontSize = 13.sp, color = subColor())
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
            .background(Brush.horizontalGradient(gradient))
            .border(1.dp, subColor(), RoundedCornerShape(7.dp)))
        Slider(value = sliderValue.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onChange, valueRange = valueRange,
            colors = SliderDefaults.colors(thumbColor = LocalAccent.current,
                activeTrackColor = LocalAccent.current))
    }
}

/** Bộ chọn màu HSV 3 thanh; khởi tạo đúng màu tùy chọn đã lưu nên vị trí
 *  thanh trượt được khôi phục khi mở lại. */
@Composable
private fun AccentPickerDialog(startHex: String, onDismiss: () -> Unit,
                               onPick: (String) -> Unit) {
    var hue by remember(startHex) { mutableFloatStateOf(hexToHsv(startHex).first) }
    var sat by remember(startHex) { mutableFloatStateOf(hexToHsv(startHex).second) }
    var value by remember(startHex) { mutableFloatStateOf(hexToHsv(startHex).third) }
    val hex = hsvToHex(hue, sat, value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { M3Text("Chọn màu") },
        text = {
            Column {
                HsvBar("Màu sắc", "${hue.roundToInt()}°",
                    listOf(Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
                        Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF),
                        Color(0xFFFF0000)), hue, 0f..360f) { hue = it }
                HsvBar("Độ bão hòa", "${(sat * 100f).roundToInt()}%",
                    listOf(accentColorOrNull(hsvToHex(hue, 0f, value)) ?: Color.White,
                        accentColorOrNull(hsvToHex(hue, 1f, value)) ?: Color.Black),
                    sat * 100f, 0f..100f) { sat = it / 100f }
                HsvBar("Giá trị", "${(value * 100f).roundToInt()}%",
                    listOf(Color.Black,
                        accentColorOrNull(hsvToHex(hue, sat, 1f)) ?: Color.White),
                    value * 100f, 0f..100f) { value = it / 100f }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    M3Text("Màu đã chọn", color = titleColor())
                    Spacer(Modifier.size(12.dp))
                    Box(Modifier.size(36.dp).clip(CircleShape)
                        .background(accentColorOrNull(hex) ?: Color.Transparent)
                        .border(1.dp, subColor(), CircleShape))
                    Spacer(Modifier.size(10.dp))
                    M3Text("#$hex", color = subColor())
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(hex) }) { M3Text("Đặt") } },
        dismissButton = { TextButton(onClick = onDismiss) { M3Text("Huỷ") } },
    )
}

@Composable
private fun SettingsTab(snap: UiPrefs.Snapshot, listState: LazyListState, onUiPref: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Throwable) { "" }
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTitle("Cài đặt") }
        item {
            GroupCard("Giao diện") {
                Column {
                    SegmentRow(listOf("COUI", "Material 3"),
                        if (snap.style.isCouiLike) 0 else 1) {
                        onUiPref("style", if (it == 0) "COUI" else "MATERIAL")
                    }
                    val themes = listOf("auto" to "Tự động", "light" to "Sáng",
                        "dark" to "Tối", "amoled" to "AMOLED")
                    SegmentRow(themes.map { it.second },
                        themes.indexOfFirst { it.first == snap.theme }.coerceAtLeast(0)) {
                        onUiPref("theme", themes[it].first)
                    }
                    M3Text("Màu nổi bật", color = subColor(), fontSize = 13.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 6.dp))
                    var showPicker by remember { mutableStateOf(false) }
                    // Vùng bấm 48dp (vòng màu giữ 34dp) + nhãn TalkBack;
                    // 8 ô không vừa một hàng 48dp nên chia hai hàng.
                    Column(Modifier.padding(horizontal = 9.dp, vertical = 9.dp)) {
                        ACCENTS.chunked(4).forEachIndexed { rowIndex, rowAccents ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                rowAccents.forEach { (hex, color) ->
                                    Box(Modifier.size(48.dp)
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = accentLabel(hex) +
                                                if (snap.accent.equals(hex, true)) " (đang chọn)" else ""
                                        }
                                        .clickable { onUiPref("accent", hex) },
                                        contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(34.dp).clip(CircleShape).background(color),
                                            contentAlignment = Alignment.Center) {
                                            if (snap.accent.equals(hex, true))
                                                M3Text("✓", color = Color.White,
                                                    fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                if (rowIndex == 1) {
                                    // Ô màu tùy chọn: hiện màu đã lưu, chưa có thì cầu vồng;
                                    // bấm mở bộ chọn HSV khởi tạo đúng vị trí thanh đã lưu.
                                    val customColor = accentColorOrNull(snap.accentCustom)
                                    val customSelected = snap.accentCustom.isNotEmpty() &&
                                        snap.accent.equals(snap.accentCustom, true)
                                    Box(Modifier.size(48.dp)
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = "Màu nổi bật tùy chọn" +
                                                if (customSelected) " (đang chọn)" else ""
                                        }
                                        .clickable { showPicker = true },
                                        contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(34.dp).clip(CircleShape)
                                            .background(customColor ?: Color.Transparent)
                                            .then(if (customColor == null) Modifier.background(
                                                Brush.horizontalGradient(listOf(
                                                    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
                                                    Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF))))
                                                else Modifier)
                                            .border(1.dp, subColor(), CircleShape),
                                            contentAlignment = Alignment.Center) {
                                            if (customSelected)
                                                M3Text("✓", color = Color.White,
                                                    fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (showPicker) {
                        AccentPickerDialog(
                            startHex = snap.accentCustom.ifEmpty {
                                snap.accent.lowercase().takeIf {
                                    Regex("^[0-9a-f]{6}$").matches(it) } ?: "1a8cff"
                            },
                            onDismiss = { showPicker = false },
                        ) { hex ->
                            showPicker = false
                            // Lưu bền màu tùy chọn + áp ngay; mở lại bộ chọn
                            // thanh trượt khôi phục đúng vị trí (accent_custom).
                            onUiPref("accent_custom", hex)
                            onUiPref("accent", hex)
                        }
                    }
                    M3Text("Icon và tên app đổi màu theo màu nổi bật này.",
                        color = subColor(), fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        item {
            var showAbout by remember { mutableStateOf(false) }
            GroupCard("Về ứng dụng") {
                Column {
                    ArrowRow("AppPatcher $version",
                        "Facebook · TikTok · Messenger · Zalo · Google Photos · Gmail") {
                        showAbout = true
                    }
                }
            }
            if (showAbout) {
                AlertDialog(
                    onDismissRequest = { showAbout = false },
                    title = { M3Text("AppPatcher $version") },
                    text = {
                        Column {
                            M3Text("Module LSPosed vá 6 ứng dụng (phạm vi 7 gói). " +
                                "Đổi công tắc xong cần buộc dừng ứng dụng đích rồi mở lại mới áp dụng.")
                            Spacer(Modifier.height(10.dp))
                            MODULES.forEach { m ->
                                M3Text("• ${m.name}: ${m.desc}", fontSize = 13.sp)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAbout = false }) { M3Text("Đóng") }
                    },
                )
            }
        }
    }
}

private fun restartTarget(ctx: Context, pkg: String, name: String) {
    Thread {
        var ok = false
        try {
            val command = "launcher=\$(cmd package resolve-activity --brief " +
                "-a android.intent.action.MAIN -c android.intent.category.LAUNCHER $pkg | tail -n 1) " +
                "&& [ \"\${launcher#$pkg/}\" != \"\$launcher\" ] " +
                "&& am force-stop $pkg && am start -n \"\$launcher\""
            ok = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start().waitFor() == 0
        } catch (_: Throwable) {}
        val result = ok
        (ctx as? ComponentActivity)?.runOnUiThread {
            Toast.makeText(ctx, if (result) "Đã khởi động lại $name"
                else "Không khởi động lại được, hãy buộc dừng $name thủ công",
                Toast.LENGTH_SHORT).show()
        }
    }.start()
}

private data class ToggleItem(val key: String, val title: String, val desc: String)

private val MESSENGER_ITEMS = listOf(
    // v1.3.8: công tắc tổng — đầu danh sách, mặc định BẬT.
    ToggleItem("messenger_enabled", "Bật module Messenger", "Tắt để dừng toàn bộ tính năng của module trong Messenger. Bật lại rồi buộc dừng Messenger và mở lại để áp dụng (dùng nút Khởi động lại Messenger bên dưới)."),
    ToggleItem("messenger_seen", "Ẩn đã xem", "Đọc tin mà không gửi trạng thái đã xem. Khi nút biểu tượng cảm xúc cạnh ô nhập tin có chấm xanh, nhấn giữ nút đó để gửi đã xem thủ công."),
    ToggleItem("messenger_local_read", "Đánh dấu đã đọc trên máy", "Danh sách chat hiện đã đọc mà không gửi đã xem."),
    ToggleItem("messenger_markers", "Hiện biểu tượng trạng thái tin nhắn", "Hiện biểu tượng mắt gạch chéo cạnh tin chưa gửi đã xem, kể cả tin đã thu hồi."),
    ToggleItem("messenger_typing", "Ẩn trạng thái đang nhập", "Không gửi hoạt động đang nhập tới Messenger."),
    ToggleItem("messenger_story_seen", "Ẩn lượt xem story", "Xem story mà không bị ghi vào danh sách người xem. Story có thể vẫn hiện chưa xem."),
    ToggleItem("messenger_hide_ai", "Ẩn nút Meta AI", "Ẩn nút Meta AI nổi ở hộp thư đến, không ẩn tab Meta AI ở thanh dưới."),
    ToggleItem("messenger_ai_summary", "Ẩn nút tóm tắt AI", "Bỏ nút tóm tắt tin chưa đọc trong đoạn chat."),
    ToggleItem("messenger_presence", "Ẩn trạng thái hoạt động", "Không báo đang hoạt động; bạn bè cũng có thể không hiện trạng thái hoạt động nữa."),
    ToggleItem("messenger_inbox_ads", "Ẩn quảng cáo hộp thư đến", "Bỏ các cuộc trò chuyện được tài trợ khỏi danh sách chat."),
    ToggleItem("messenger_hide_instant", "Ẩn nút Instant", "Ẩn nút Instant ở hộp thư đến."),
)

@Composable
private fun ModuleDetail(id: String, state: ServiceState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val m = MODULES.first { it.id == id }
    val accent = LocalAccent.current
    var values by remember(id, state.service) {
        mutableStateOf<Map<String, Boolean>>(emptyMap())
    }
    val group = when (id) {
        "messenger" -> MessengerConfig.GROUP
        "photos" -> PhotosModule.GROUP
        else -> GmailModule.GROUP
    }
    val items = when (id) {
        "messenger" -> MESSENGER_ITEMS
        "photos" -> listOf(ToggleItem(PhotosModule.KEY_ENABLED,
            "Sao lưu chất lượng gốc không giới hạn",
            "Giả lập Pixel đời đầu trong Google Photos để sao lưu ảnh/video chất lượng gốc không tính dung lượng Google. Chỉ áp dụng ảnh sao lưu MỚI; ảnh cũ đã tính dung lượng vẫn giữ nguyên. Đổi xong khởi động lại Google Photos."))
        else -> listOf(ToggleItem(GmailModule.KEY_ENABLED, "Ẩn quảng cáo tài trợ",
            "Xóa dòng quảng cáo tài trợ trong tab Quảng cáo/Mạng xã hội của Gmail, không để lại khoảng trống. Đổi xong khởi động lại Gmail."))
    }
    // v1.4.1: Photos/Gmail mặc định TẮT khi key chưa có (khớp module);
    // Messenger giữ defaultFor riêng, các module khác giữ BẬT.
    fun defaultFor(key: String) = when (id) {
        "messenger" -> MessengerConfig.defaultFor(key)
        "photos", "gmail" -> false
        else -> true
    }
    DisposableEffect(id, state.service) {
        val svc = state.service
        if (svc != null) {
            try {
                val prefs = svc.getRemotePreferences(group)
                values = items.associate { it.key to prefs.getBoolean(it.key, defaultFor(it.key)) }
            } catch (_: Throwable) {}
        }
        onDispose {}
    }
    val note = when {
        state.service == null -> "Chưa kết nối LSPosed — bật AppPatcher trong LSPosed rồi mở lại."
        id == "messenger" -> "Đã kết nối LSPosed. Mọi thay đổi công tắc cần buộc dừng Messenger rồi mở lại mới áp dụng (dùng nút Khởi động lại Messenger bên dưới).\n" + messengerDiag(ctx, state)
        else -> "Đã kết nối LSPosed. Đổi công tắc xong bấm Khởi động lại ${m.name} để áp dụng.\n" +
            targetDiag(ctx, state, m)
    }
    // Ghi remote prefs bằng commit() để biết kết quả thật: chỉ đổi trạng
    // thái công tắc khi ghi thành công, lỗi thì giữ nguyên + báo người dùng
    // (không báo trạng thái giả, không nuốt lỗi).
    fun onToggle(item: ToggleItem, v: Boolean) {
        val saved = try {
            state.service?.getRemotePreferences(group)?.edit()
                ?.putBoolean(item.key, v)?.commit() == true
        } catch (_: Throwable) { false }
        if (saved) {
            values = values + (item.key to v)
            // v1.4.1: tắt công tắc tổng Photos ở màn chi tiết cũng xóa báo
            // cáo chẩn đoán cũ (đường này không qua onMasterChange).
            if (id == "photos" && item.key == PhotosModule.KEY_ENABLED && !v) {
                clearPhotosDiagnostics(ctx)
            }
        } else {
            Toast.makeText(ctx,
                "Chưa lưu được thay đổi \"${item.title}\" — kiểm tra kết nối LSPosed rồi thử lại",
                Toast.LENGTH_LONG).show()
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "Quay lại" }
                    .clickable { onBack() },
                    contentAlignment = Alignment.Center) {
                    M3Text("‹", fontSize = 30.sp, color = accent)
                }
                CouiIcon(m.icon, null, Modifier.padding(start = 8.dp).size(28.dp), tint = accent)
                ScreenTitle(m.name, accentName = true)
            }
            M3Text(note, color = subColor(), fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        item {
            GroupCard(null) {
                Column { ArrowRow("Khởi động lại ${m.name}", null) {
                    restartTarget(ctx, m.packages[0], m.name)
                } }
            }
        }
        item {
            // v1.3.9: công tắc tổng tắt thì mọi hàng khác xám + không bấm được,
            // chỉ công tắc tổng còn bấm được. Photos/Gmail chỉ có đúng 1 hàng
            // là công tắc tổng nên không đổi gì thêm.
            val masterKey = items.first().key
            val masterOn = values[masterKey] ?: defaultFor(masterKey)
            GroupCard(if (id == "messenger") "Quyền riêng tư và giao diện" else "Tính năng") {
                if (LocalUiStyle.current.isCouiLike) {
                    CardListGroup {
                        items.forEach { item ->
                            item(key = item.key) {
                                SwitchRow(item.title, item.desc,
                                    values[item.key] ?: defaultFor(item.key),
                                    state.service != null && (item.key == masterKey || masterOn)) { v ->
                                    onToggle(item, v)
                                }
                            }
                        }
                    }
                } else {
                    Column {
                        items.forEach { item ->
                            SwitchRow(item.title, item.desc,
                                values[item.key] ?: defaultFor(item.key),
                                state.service != null && (item.key == masterKey || masterOn)) { v ->
                                onToggle(item, v)
                            }
                        }
                    }
                }
            }
        }
        item {
            val footer = when (id) {
                // v1.4.1: cờ tổng tắt thì module không report gì nữa, số liệu
                // dưới đây là từ lần chạy trước — ghi rõ để khỏi tưởng vẫn hook.
                "messenger" -> (if (values[items.first().key]
                    ?: defaultFor(items.first().key)) ""
                    else "Đã tắt — số liệu dưới đây là từ lần chạy trước.\n") +
                    messengerCounters(ctx)
                "photos" -> "Dựa trên PixelMask (kinginu, MIT). Google quyết định quyền lợi phía máy chủ nên sao lưu không giới hạn có thể bị chấm dứt bất cứ lúc nào. Vào ảnh đại diện → Cài đặt Photos → Sao lưu: phải hiện dòng Pixel này sao lưu không giới hạn miễn phí. Chưa hiện thì xóa bộ nhớ đệm Google Photos rồi mở lại.\n\n" + photosDiag(ctx)
                else -> "Dựa trên Gmail Hide Ads (MrxSiN, GPL-3.0). Gmail chỉ đưa quảng cáo vào tab Quảng cáo/Mạng xã hội và không thường xuyên; tắt tab Quảng cáo trong Gmail thì không còn quảng cáo để xóa."
            }
            M3Text(footer, color = subColor(), fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
    }
}

private fun targetDiag(ctx: Context, state: ServiceState, m: ModuleInfo): String {
    val ver = try {
        val info = ctx.packageManager.getPackageInfo(m.packages[0], 0)
        "${info.versionName} (${info.longVersionCode})"
    } catch (_: Throwable) { "chưa cài?" }
    val ticked = m.packages.any { it in state.scope }
    return "${m.name} đang cài: $ver. Phạm vi LSPosed: " +
        if (ticked) "đã tick ${m.name}." else "CHƯA tick ${m.name} — tick rồi buộc dừng ${m.name} mở lại."
}

private fun messengerDiag(ctx: Context, state: ServiceState): String {
    val base = try {
        val info = ctx.packageManager.getPackageInfo("com.facebook.orca", 0)
        val supported = MessengerConfig.supported(info.versionName, info.longVersionCode)
        "Messenger đang cài: ${info.versionName} (${info.longVersionCode}) — " +
            if (supported) "được hỗ trợ." else "CHƯA được hỗ trợ, hook tự tắt."
    } catch (_: Throwable) { "Không đọc được phiên bản Messenger (chưa cài?)." }
    val ticked = "com.facebook.orca" in state.scope
    return base + if (ticked) " Phạm vi LSPosed: đã tick Messenger."
        else " Phạm vi LSPosed: CHƯA tick Messenger — tick rồi buộc dừng Messenger mở lại."
}

private fun messengerCounters(ctx: Context): String {
    val prefs = ctx.getSharedPreferences(MessengerDiagnosticsProvider.PREFS, 0)
    val updated = prefs.getLong("updated", 0)
    if (updated == 0L) return "Chẩn đoán hook: chưa nhận được số liệu từ Messenger. " +
        "Tick phạm vi Messenger rồi bấm Khởi động lại Messenger."
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(updated))
    return "Chẩn đoán hook (cập nhật $time):" +
        "\nHook đã cài: ${prefs.getInt("hooks", 0)} · Lỗi: ${prefs.getInt("errors", 0)}" +
        "\nĐã chặn đã xem: ${prefs.getInt("reads", 0)} · Đang nhập: ${prefs.getInt("typing", 0)}" +
        " · Lượt xem story: ${prefs.getInt("stories", 0)}" +
        "\nTrạng thái hoạt động: ${prefs.getInt("presence", 0)}" +
        " · Quảng cáo hộp thư đã bỏ: ${prefs.getInt("inboxAds", 0)}" +
        "\nNút Meta AI: ${if (prefs.getInt("aiFab", 0) > 0) "đã ẩn" else "chưa ẩn"}" +
        " · Tóm tắt AI đã ẩn: ${prefs.getInt("aiSummary", 0)}" +
        "\nMenu đoạn chat đã hiện: ${prefs.getInt("chatMenuShown", 0)}" +
        " · Đã xem được gửi (ngoại lệ): ${prefs.getInt("readsAllowed", 0)}" +
        " · Gửi đã xem thủ công: ${prefs.getInt("manualSeen", 0)}"
}

/** v1.4.1: xóa báo cáo chẩn đoán Photos cũ (prefs diagnostics_photos). */
private fun clearPhotosDiagnostics(ctx: Context) {
    try {
        ctx.getSharedPreferences(PhotosDiagnosticsProvider.PREFS, 0).edit().clear().apply()
    } catch (_: Throwable) {}
}

private fun photosDiag(ctx: Context): String {
    val prefs = ctx.getSharedPreferences(PhotosDiagnosticsProvider.PREFS, 0)
    val updated = prefs.getLong("updated", 0)
    if (updated == 0L) return "Chẩn đoán: chưa nhận được báo cáo từ Google Photos — tick phạm vi rồi khởi động lại Google Photos."
    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(updated))
    val detail = prefs.getString("buildDetail", "") ?: ""
    return "Chẩn đoán hook (cập nhật $time):" +
        "\nTiến trình: ${prefs.getString("process", "?")}" +
        "\nGiả lập Build: ${prefs.getInt("buildOk", 0)}/${prefs.getInt("buildTotal", 0)} trường" +
        (if (detail.isEmpty()) "" else "\nLớp ghi Build: $detail") +
        "\nPhotos thấy máy là: ${prefs.getString("manufacturer", "?")} ${prefs.getString("model", "?")}" +
        "\nHook cờ tính năng: ${if (prefs.getBoolean("featureHook", false)) "đã cài" else "CHƯA cài"}" +
        " · cờ Pixel 2016 được hỏi: ${prefs.getInt("featureTrue", 0)}" +
        " · cờ đời sau bị chặn: ${prefs.getInt("featureFalse", 0)}"
}
