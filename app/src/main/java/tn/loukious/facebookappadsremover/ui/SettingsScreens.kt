package tn.loukious.facebookappadsremover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiScaffold
import io.github.suqi8.coui.kmp.basic.TagView
import io.github.suqi8.coui.kmp.basic.TagViewDefaults
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.basic.TopAppBar as CouiTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apppatcher.module.BuildConfig
import com.apppatcher.module.R
import com.apppatcher.module.ui.LocalAccent
import io.github.suqi8.coui.kmp.theme.COUITheme
import tn.loukious.facebookappadsremover.core.Settings

/** Everything the screens read; owned by MainActivity. */
interface SettingsModel {
    val moduleState: ModuleState
    val frameworkDetail: String?
    val bound: Boolean
    /** v1.3.9: công tắc tổng Facebook có đang bật không. */
    val masterOn: Boolean
    val changed: Boolean
    val keywords: String
    val contributors: List<Pair<Contributor, ImageBitmap?>>
    fun isOn(spec: ToggleSpec): Boolean
    fun setOn(spec: ToggleSpec, on: Boolean)
    fun updateKeywords(value: String)
    fun restartFacebook()
    fun sessionExport()
    fun sessionImportLatest()
    fun sessionImportFile()
    fun openUrl(url: String)
    val reportLoading: Boolean
    fun saveReport()
    fun shareReport()
}

private sealed interface Screen {
    data object Home : Screen
    data class Section(val title: String) : Screen
    data object Diagnostics : Screen
    data object About : Screen

    val route: String
        get() = when (this) {
            Home -> "home"
            is Section -> "section:$title"
            Diagnostics -> "diagnostics"
            About -> "about"
        }

    companion object {
        fun fromRoute(route: String): Screen = when {
            route == "diagnostics" -> Diagnostics
            route == "about" -> About
            route.startsWith("section:") ->
                route.removePrefix("section:").let { t ->
                    if (TOGGLE_SECTIONS.any { it.title == t }) Section(t) else Home
                }
            else -> Home
        }
    }
}

private const val REPO = "https://github.com/Loukious/FacebookAppAdsRemover"

@Composable
fun SettingsApp(model: SettingsModel) {
    // Saved as route strings so rotation or a theme switch keeps the page.
    val stack = rememberSaveable(
        saver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Screen>, String>(
            save = { list -> list.map { it.route } },
            restore = { routes -> mutableStateListOf(*routes.map(Screen::fromRoute).toTypedArray()) },
        ),
    ) { mutableStateListOf<Screen>(Screen.Home) }
    // Home's scroll position survives a visit to a section page.
    val homeList = rememberLazyListState()
    BackHandler(enabled = stack.size > 1) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    val slide = with(LocalDensity.current) { 24.dp.roundToPx() }
    var depth by remember { mutableStateOf(1) }
    Column(Modifier.fillMaxSize().background(settingsBackground())) {
        AnimatedContent(
            targetState = stack.last(),
            modifier = Modifier.weight(1f),
            transitionSpec = {
                // Forward slides in from the right, back from the left.
                val sign = if (stack.size >= depth) 1 else -1
                depth = stack.size
                (slideInHorizontally(tween(220)) { sign * slide } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { -sign * slide } + fadeOut(tween(220)))
            },
            label = "screen",
        ) { screen ->
            val back: (() -> Unit)? = if (screen == Screen.Home) null else ({
                // AnimatedContent keeps the outgoing page clickable during exit.
                if (stack.size > 1 && stack.last() == screen) stack.removeAt(stack.lastIndex)
            })
            when (screen) {
                Screen.Home -> HomeScreen(model, homeList) { stack.add(it) }
                is Screen.Section -> SectionScreen(model, screen.title, back!!)
                Screen.Diagnostics -> DiagnosticsScreen(model, back!!)
                Screen.About -> AboutScreen(model, back!!)
            }
        }
        // One bar for every page where settings are edited, so it stays put
        // while pages slide and is there the moment something changes.
        val current = stack.last()
        ApplyBar(visible = model.changed && (current == Screen.Home || current is Screen.Section), model::restartFacebook)
    }
}

/** Pinned to the bottom while there are changes Facebook has not picked up yet. */
@Composable
private fun ApplyBar(visible: Boolean, restart: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(settingsBackground())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            CouiCard(modifier = Modifier.fillMaxWidth()) {
                BasicComponent(
                    startAction = {
                        CouiIcon(
                            painterResource(R.drawable.fb_ic_restart),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = LocalAccent.current,
                        )
                    },
                    endActions = {
                        CouiTextButton(
                            text = "Khởi động lại",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = restart,
                        )
                    },
                    onClick = {},
                ) {
                    CouiText(
                        "Khởi động lại Facebook để áp dụng thay đổi",
                        fontSize = 16.sp,
                        color = settingsTitleColor(),
                    )
                }
            }
        }
    }
}

/** Khung trang COUI: CouiScaffold + TopAppBar thu gọn tiêu đề lớn khi
 *  cuộn (giữ hiệu ứng của LargeFlexibleTopAppBar Material trước đây).
 *  Tiêu đề trang chính nhuộm màu nổi bật như CouiHeader cũ; nút quay lại
 *  màu nổi bật. */
@Composable
private fun SettingsScaffold(
    title: String,
    onBack: (() -> Unit)?,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = COUIScrollBehavior()
    CouiScaffold(
        containerColor = settingsBackground(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CouiTopAppBar(
                title = title,
                // Trang chính (không nút quay lại): tiêu đề lớn màu nổi bật.
                titleColor = if (onBack == null) LocalAccent.current else settingsTitleColor(),
                largeTitleColor = if (onBack == null) LocalAccent.current else settingsTitleColor(),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (onBack != null) {
                        CouiIconButton(onClick = onBack) {
                            CouiIcon(
                                painterResource(R.drawable.fb_ic_arrow_back),
                                contentDescription = "Quay lại",
                                tint = LocalAccent.current,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            content = content,
        )
    }
}

/** v1.3.9: công tắc tổng tắt thì mọi toggle khác xám + không bấm được, chỉ
 *  công tắc tổng còn bấm được. */
private fun toggleEnabled(model: SettingsModel, spec: ToggleSpec): Boolean =
    model.bound && (spec.key == Settings.MODULE_ENABLED || model.masterOn)

private fun summaryFor(model: SettingsModel, section: ToggleSection): String {
    if (section.toggles.isEmpty()) return when (section.extra) {
        SectionExtra.SESSION -> "Sao lưu và khôi phục đăng nhập"
        else -> ""
    }
    val on = section.toggles.count { model.isOn(it) }
    return when {
        on == 0 -> "Đang tắt"
        section.toggles.size == 1 -> "Đang bật"
        else -> "Bật $on/${section.toggles.size}"
    }
}

@Composable
private fun HomeScreen(model: SettingsModel, list: LazyListState, open: (Screen) -> Unit) {
    SettingsScaffold("Facebook", onBack = null, listState = list) {
        item("status") { StatusCard(model.moduleState, model.frameworkDetail) }
        val sections = TOGGLE_SECTIONS
        item("filters") {
            SectionHeader("Lọc nội dung")
            val rows: List<@Composable () -> Unit> =
                sections.take(3).map<ToggleSection, @Composable () -> Unit> { s ->
                    {
                        NavigationRow(SECTION_INFO[s.title]?.icon, s.title, summaryFor(model, s)) {
                            open(Screen.Section(s.title))
                        }
                    }
                }
            RowGroup(rows)
        }
        item("app") {
            SectionHeader("Ứng dụng")
            val rows: List<@Composable () -> Unit> =
                sections.drop(3).map<ToggleSection, @Composable () -> Unit> { s ->
                    {
                        NavigationRow(SECTION_INFO[s.title]?.icon, s.title, summaryFor(model, s)) {
                            open(Screen.Section(s.title))
                        }
                    }
                } + listOf<@Composable () -> Unit>(
                    {
                        NavigationRow(R.drawable.fb_ic_terminal, "Chẩn đoán", "Nhật ký tìm hook") {
                            open(Screen.Diagnostics)
                        }
                    },
                    {
                        NavigationRow(R.drawable.fb_ic_info, "Giới thiệu", "Phiên bản, người đóng góp và liên kết") {
                            open(Screen.About)
                        }
                    },
                )
            RowGroup(rows)
        }
    }
}

@Composable
private fun SectionScreen(model: SettingsModel, title: String, back: () -> Unit) {
    val section = TOGGLE_SECTIONS.first { it.title == title }
    SettingsScaffold(title, back) {
        SECTION_INFO[title]?.intro?.let { intro ->
            item("intro") { Footnote(intro, Modifier.padding(bottom = 4.dp)) }
        }
        // A page with sub-headings (Menu): one block of switches per heading, in declaration order.
        for (group in section.toggles.mapNotNull { it.group }.distinct()) {
            item("group:$group") {
                SectionHeader(group)
                RowGroup(section.toggles.filter { it.group == group }.map { spec ->
                    {
                        SwitchRow(
                            TOGGLE_ICONS[spec.key], spec.title, spec.subtitle,
                            checked = model.isOn(spec), enabled = toggleEnabled(model, spec),
                        ) { model.setOn(spec, it) }
                    }
                })
            }
        }
        item("rows") {
            val rows = ArrayList<@Composable () -> Unit>()
            for (spec in section.toggles.filter { it.group == null }) {
                rows += {
                    SwitchRow(
                        TOGGLE_ICONS[spec.key], spec.title, spec.subtitle,
                        checked = model.isOn(spec), enabled = toggleEnabled(model, spec),
                    ) { model.setOn(spec, it) }
                }
                // The keyword list belongs to its switch: right under it, and only while it is on.
                if (section.extra == SectionExtra.KEYWORDS &&
                    spec.key == Settings.FEED_KEYWORDS_ENABLED && model.isOn(spec)
                ) {
                    rows += {
                        ContentRow {
                            // COUI TextField (Line): ô nhập gốc COUI, tối/
                            // AMOLED không lòi hộp sáng mặc định Material.
                            // TextField COUI không có placeholder riêng
                            // (label đóng vai trò placeholder) nên ví dụ
                            // từ khoá cũ không còn chỗ hiện.
                            CouiTextField(
                                value = model.keywords,
                                onValueChange = model::updateKeywords,
                                enabled = model.bound && model.masterOn,
                                label = "Từ khoá",
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            when (section.extra) {
                SectionExtra.KEYWORDS -> {} // drawn with its switch above
                SectionExtra.SESSION -> rows += {
                    ContentRow {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CouiText(
                                "Sao lưu đăng nhập",
                                fontSize = 16.sp, color = settingsTitleColor(),
                            )
                            CouiText(
                                "Lưu vào Download/FacebookAppAdsRemover. Khôi phục trên máy này hoặc máy khác, " +
                                    "rồi bấm Khởi động lại.",
                                fontSize = 13.sp, color = settingsSubColor(),
                            )
                            CouiText(
                                "File xuất được mã hoá bằng mật khẩu bạn đặt lúc xuất (AES-GCM); " +
                                    "khi nhập lại sẽ hỏi mật khẩu đó. Quên mật khẩu thì không khôi phục " +
                                    "được file. Vẫn không nên chia sẻ file, dùng xong hãy xoá khỏi thư mục " +
                                    "Download. File xuất cũ chưa mã hoá vẫn nhập được như trước.",
                                fontSize = 13.sp, color = settingsSubColor(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CouiTextButton(
                                    text = "Xuất",
                                    onClick = model::sessionExport,
                                    modifier = Modifier.weight(1f),
                                )
                                CouiTextButton(
                                    text = "Nhập bản mới nhất",
                                    onClick = model::sessionImportLatest,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            CouiTextButton(
                                text = "Nhập từ file…",
                                onClick = model::sessionImportFile,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                SectionExtra.NONE -> {}
            }
            RowGroup(rows)
        }
        if (section.toggles.isNotEmpty()) {
            item("note") { Footnote("Thay đổi có hiệu lực sau khi Facebook khởi động lại.") }
        }
    }
}

@Composable
private fun DiagnosticsScreen(model: SettingsModel, back: () -> Unit) {
    SettingsScaffold("Chẩn đoán", back) {
        item("intro") {
            Footnote(
                "Báo cáo những gì AppPatcher tìm thấy trong Facebook. Đính kèm khi bạn báo lỗi. " +
                    "Facebook phải đã được mở ít nhất một lần.",
            )
        }
        item("debug") {
            RowGroup(DEBUG_TOGGLES.map<ToggleSpec, @Composable () -> Unit> { spec ->
                {
                    SwitchRow(
                        TOGGLE_ICONS[spec.key], spec.title, spec.subtitle,
                        checked = model.isOn(spec), enabled = toggleEnabled(model, spec),
                    ) { model.setOn(spec, it) }
                }
            })
        }
        item("actions") {
            val busy = model.reportLoading
            RowGroup(listOf<@Composable () -> Unit>(
                {
                    NavigationRow(
                        R.drawable.fb_ic_download, "Lưu báo cáo",
                        if (busy) "Đang hỏi Facebook…" else "Lưu thành file văn bản", Trailing.None,
                    ) { model.saveReport() }
                },
                {
                    NavigationRow(
                        R.drawable.fb_ic_open_in_new, "Chia sẻ báo cáo",
                        "Gửi file tới issue, email hoặc cuộc trò chuyện", Trailing.None,
                    ) { model.shareReport() }
                },
            ))
        }
    }
}

@Composable
private fun AboutScreen(model: SettingsModel, back: () -> Unit) {
    SettingsScaffold("Giới thiệu", back) {
        item("identity") {
            ContentCard {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(96.dp).clip(RoundedCornerShape(24.dp))) {
                        // The launcher icon's own blue background layer under its foreground.
                        Image(painterResource(R.drawable.fb_ic_launcher_background), null, Modifier.fillMaxSize())
                        Image(
                            painterResource(R.drawable.fb_ic_launcher_foreground), null,
                            Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    CouiText(
                        "Facebook · AppPatcher",
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                        color = settingsTitleColor(), textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    CouiText(
                        "Xoá quảng cáo và nội dung thừa khỏi Facebook. Thêm tải media và công cụ tài khoản. " +
                            "Dựa trên FacebookAppAdsRemover của Loukious.",
                        fontSize = 14.sp, color = settingsSubColor(),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    TagView(
                        text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        colors = TagViewDefaults.tagViewColors(
                            containerColor = COUITheme.colorScheme.fillSolid,
                            contentColor = COUITheme.colorScheme.labelPrimary,
                        ),
                    )
                    Spacer(Modifier.height(20.dp))
                    CouiTextButton(
                        text = "Gắn sao trên GitHub",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { model.openUrl(REPO) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item("links") {
            RowGroup(listOf<@Composable () -> Unit>(
                { NavigationRow(R.drawable.fb_ic_history, "Nhật ký thay đổi", "Ghi chú phát hành mọi phiên bản", Trailing.External) { model.openUrl("$REPO/releases") } },
                { NavigationRow(R.drawable.fb_ic_terminal, "Mã nguồn", "Loukious/FacebookAppAdsRemover", Trailing.External) { model.openUrl(REPO) } },
                { NavigationRow(R.drawable.fb_ic_bug, "Báo lỗi hoặc đề xuất tính năng", "Mở issue trên GitHub", Trailing.External) { model.openUrl("$REPO/issues") } },
            ))
        }
        item("contributors") {
            SectionHeader("Người đóng góp")
            RowGroup(model.contributors.map<Pair<Contributor, ImageBitmap?>, @Composable () -> Unit> { (c, avatar) ->
                { ContributorRow(c, avatar) { model.openUrl(c.url) } }
            })
            Footnote(
                "Thiết kế gốc bởi hxreborn",
                Modifier.clickable { model.openUrl("https://github.com/hxreborn") },
            )
        }
    }
}
