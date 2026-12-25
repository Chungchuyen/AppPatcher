package tn.loukious.facebookappadsremover.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.apppatcher.module.ui.AppPatcherCoogleTheme
import com.apppatcher.module.ui.UiPrefs

/**
 * Theme của mục Facebook trong AppPatcher: dùng chung theme Coogle/COUI của
 * shell (AppPatcherCoogleTheme + UiPrefs style/theme/accent, AMOLED đen
 * tuyền) để đồng bộ toàn app. Style Material 3 đi đường Material của shell.
 * Chỉ lớp hiển thị đổi; khóa prefs/công tắc/hành vi hook giữ nguyên.
 */
@Composable
fun SettingsTheme(content: @Composable () -> Unit) {
    val snap = UiPrefs.read(LocalContext.current)
    AppPatcherCoogleTheme(snap.style, snap.theme, snap.accent, content)
}
