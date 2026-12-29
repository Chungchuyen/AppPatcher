package tn.loukious.facebookappadsremover.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apppatcher.module.R
import com.apppatcher.module.ui.LocalAccent
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.CardListPosition
import io.github.suqi8.coui.kmp.basic.CompleteStateDefaults
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.TagView
import io.github.suqi8.coui.kmp.basic.TagViewDefaults
import io.github.suqi8.coui.kmp.basic.Text as CouiText
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.PreferenceCategoryMarginStartType
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.text.NumberFormat

/**
 * Lớp hiển thị màn hình Facebook, đồng bộ với shell AppPatcher
 * (AppPatcherShellActivity): chỉ dùng component gốc COUI 2.0.0
 * (Card/CardListGroup/BasicComponent/SwitchPreference/ArrowPreference/
 * PreferenceCategory/TagView, công tắc COUI Switch). Màu lấy từ
 * AppPatcherCoogleTheme + UiPrefs (style/theme/accent, AMOLED đen tuyền)
 * qua SettingsTheme. Chỉ hiển thị đổi: công tắc/khóa prefs/mặc định/
 * hành vi giữ nguyên.
 */

@Composable
internal fun settingsBackground(): Color = COUITheme.colorScheme.background

@Composable
internal fun settingsTitleColor(): Color = COUITheme.colorScheme.labelPrimary

@Composable
internal fun settingsSubColor(): Color = COUITheme.colorScheme.labelSecondary

/** Thẻ nhóm như GroupCard của shell: COUI Card. */
@Composable
fun ContentCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cardModifier = modifier.fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 16.dp)
    CouiCard(modifier = cardModifier) { content() }
}

/** Các hàng trong một thẻ: COUI CardListGroup (tự chia vị trí/đường kẻ như
 *  Coogle gốc). */
@Composable
fun RowGroup(rows: List<@Composable () -> Unit>) {
    if (rows.isEmpty()) return
    ContentCard {
        CardListGroup {
            rows.forEachIndexed { index, row ->
                item(key = index) { row() }
            }
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        PreferenceCategory(
            title = text,
            marginStartType = PreferenceCategoryMarginStartType.Small,
        )
    }
}

@Composable
fun Footnote(text: String, modifier: Modifier = Modifier) {
    CouiText(
        text,
        color = settingsSubColor(),
        fontSize = 13.sp,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

/** Icon đầu hàng: cùng màu nổi bật của chủ đề như hàng module ở shell
 *  (CouiRowIcon của Coogle gốc nhuộm primary, tắt thì disabledNeutral). */
@Composable
private fun RowIcon(icon: Int, enabled: Boolean = true) {
    val tint = when {
        enabled -> LocalAccent.current
        else -> COUITheme.colorScheme.disabledNeutral
    }
    CouiIcon(
        painterResource(icon), contentDescription = null,
        modifier = Modifier.size(24.dp), tint = tint,
    )
}

@Composable
fun SwitchRow(
    icon: Int?,
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val change: (Boolean) -> Unit = { value ->
        haptics.performHapticFeedback(
            if (value) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
        )
        onChange(value)
    }
    SwitchPreference(
        checked = checked,
        onCheckedChange = change,
        title = title,
        summary = summary.takeIf { it.isNotEmpty() },
        startAction = { if (icon != null) RowIcon(icon, enabled) },
        enabled = enabled,
    )
}

enum class Trailing { Chevron, External, None }

@Composable
fun NavigationRow(
    icon: Int?,
    title: String,
    summary: String?,
    trailing: Trailing = Trailing.Chevron,
    onClick: () -> Unit,
) {
    if (trailing == Trailing.Chevron) {
        ArrowPreference(
            title = title,
            summary = summary,
            startAction = { if (icon != null) RowIcon(icon) },
            onClick = onClick,
        )
    } else {
        // Hàng mở link ngoài / hành động: BasicComponent như Coogle gốc
        // dùng cho hàng có biểu tượng cuối tùy biến, không mũi tên mặc định.
        BasicComponent(
            startAction = { if (icon != null) RowIcon(icon) },
            endActions = {
                if (trailing == Trailing.External) {
                    CouiIcon(
                        painterResource(R.drawable.fb_ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = COUITheme.colorScheme.labelTertiary,
                    )
                }
            },
            onClick = onClick,
        ) {
            Column {
                CouiText(title, fontSize = 16.sp, color = settingsTitleColor())
                if (!summary.isNullOrEmpty()) {
                    CouiText(summary, fontSize = 13.sp, color = settingsSubColor())
                }
            }
        }
    }
}

/** Hàng chứa nội dung tùy ý (ô từ khoá, nút phiên đăng nhập…). Giữ hộp đệm
 *  thường trong thẻ để ô nhập/nút bên trong nhận chạm như cũ, không bọc
 *  thêm lớp bấm của preference. */
@Composable
fun ContentRow(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        content()
    }
}

// ----------------------------------------------------------- status card ---

enum class ModuleState { CONNECTING, ACTIVE, INACTIVE }

@Composable
fun StatusCard(state: ModuleState, detail: String?) {
    val title = when (state) {
        ModuleState.ACTIVE -> "Đang hoạt động"
        ModuleState.CONNECTING -> "Đang kết nối…"
        ModuleState.INACTIVE -> "Chưa hoạt động"
    }
    val summary = when (state) {
        ModuleState.ACTIVE -> detail ?: ""
        ModuleState.CONNECTING -> "Đang chờ khung Xposed"
        ModuleState.INACTIVE -> "Bật AppPatcher cho Facebook trong LSPosed hoặc Vector"
    }
    val icon = when (state) {
        ModuleState.ACTIVE -> R.drawable.fb_ic_check
        ModuleState.CONNECTING -> R.drawable.fb_ic_hourglass
        ModuleState.INACTIVE -> R.drawable.fb_ic_priority_high
    }
    val tint = when (state) {
        // Màu trạng thái gốc COUI như thẻ trạng thái Coogle; đang chờ
        // dùng màu primary (màu nổi bật) như bản gốc.
        ModuleState.ACTIVE -> CompleteStateDefaults.SuccessColor
        ModuleState.CONNECTING -> COUITheme.colorScheme.primary
        ModuleState.INACTIVE -> CompleteStateDefaults.FailedColor
    }
    ContentCard(
        Modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        BasicComponent(
            title = title,
            summary = summary,
            startAction = {
                CouiIcon(
                    painterResource(icon), contentDescription = null,
                    modifier = Modifier.size(24.dp), tint = tint,
                )
            },
            cardListPosition = CardListPosition.Full,
        )
    }
}

// ----------------------------------------------------------- contributors ---

private val AddedGreen = Color(0xFF3FB950)

@Composable
private fun ContributorAvatar(avatar: ImageBitmap?) {
    val placeholder = COUITheme.colorScheme.fillSolid
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        if (avatar != null) {
            Image(avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun ContributorTitle(contributor: Contributor) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CouiText(
            contributor.login,
            fontSize = 16.sp,
            color = settingsTitleColor(),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (contributor.owner) {
            Spacer(Modifier.width(8.dp))
            TagView(
                text = "Chủ sở hữu",
                colors = TagViewDefaults.tagViewColors(
                    containerColor = COUITheme.colorScheme.fillSolid,
                    contentColor = COUITheme.colorScheme.labelPrimary,
                ),
            )
        }
    }
}

@Composable
private fun ContributorDiff(contributor: Contributor) {
    val fmt = remember { NumberFormat.getIntegerInstance() }
    val removedColor = CompleteStateDefaults.FailedColor
    val emptyColor = COUITheme.colorScheme.fillSolid
    Row(verticalAlignment = Alignment.CenterVertically) {
        CouiText(
            "+${fmt.format(contributor.added)}",
            fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = AddedGreen,
        )
        Spacer(Modifier.width(6.dp))
        CouiText(
            "−${fmt.format(contributor.removed)}",
            fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = removedColor,
        )
        Spacer(Modifier.width(8.dp))
        val (plus, minus) = diffBlocks(contributor.added, contributor.removed)
        repeat(5) { i ->
            val blockTint = when {
                i < plus -> AddedGreen
                i < plus + minus -> removedColor
                else -> emptyColor
            }
            Box(
                Modifier.padding(end = 2.dp).size(8.dp)
                    .clip(RoundedCornerShape(2.dp)).background(blockTint),
            )
        }
    }
}

@Composable
fun ContributorRow(contributor: Contributor, avatar: ImageBitmap?, onClick: () -> Unit) {
    BasicComponent(
        startAction = { ContributorAvatar(avatar) },
        endActions = {
            CouiIcon(
                painterResource(R.drawable.fb_ic_open_in_new),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = COUITheme.colorScheme.labelTertiary,
            )
        },
        onClick = onClick,
    ) {
        Column {
            ContributorTitle(contributor)
            Spacer(Modifier.size(4.dp))
            ContributorDiff(contributor)
        }
    }
}
