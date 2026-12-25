package com.apppatcher.module.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem

/** Thanh tab COUI chuẩn Coogle (FloatingNavigationBar gốc), trích từ
 *  CouiTabBar.kt của OnePlus Ace3V. Cần COUITheme bao ngoài. */
data class CouiTabItem(val label: String, val icon: ImageVector)

@Composable
fun CouiFloatingTabBar(
    items: List<CouiTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier) {
        FloatingNavigationBar {
            items.forEachIndexed { index, item ->
                FloatingNavigationBarItem(
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    icon = item.icon,
                    label = item.label
                )
            }
        }
    }
}
