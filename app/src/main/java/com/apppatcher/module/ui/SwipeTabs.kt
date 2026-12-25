package com.apppatcher.module.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * Vuốt ngang chuyển tab đồng bộ cảm giác app chính (webroot SW: kéo 64px
 * hoặc hất nhanh trên 30px): kéo quá ~48dp hoặc hất nhanh quá ~24dp là
 * chuyển, kéo dọc không bị giành vì detectHorizontalDragGestures chỉ nhận
 * khi ngang thắng dọc. canSwipe chặn giành cử chỉ khi đã ở tab đầu/cuối.
 * onSwipe nhận -1 (vuốt phải, về tab trước) hoặc +1 (vuốt trái, sang tab sau).
 */
fun Modifier.swipeTabs(
    canSwipe: (Int) -> Boolean = { true },
    onSwipe: (Int) -> Unit
): Modifier = pointerInput(onSwipe, canSwipe) {
    var totalX = 0f
    var startAt = 0L
    detectHorizontalDragGestures(
        onDragStart = {
            totalX = 0f
            startAt = System.currentTimeMillis()
        },
        onHorizontalDrag = { change, dragAmount ->
            totalX += dragAmount
            if (abs(totalX) > 16f * density && canSwipe(if (totalX < 0) 1 else -1)) change.consume()
        },
        onDragEnd = {
            val dt = (System.currentTimeMillis() - startAt).coerceAtLeast(1L)
            val minDx = 48f * density
            val fastDx = 24f * density
            val velocity = abs(totalX) / dt // px/ms
            val dir = if (totalX < 0) 1 else -1
            if (canSwipe(dir) && (abs(totalX) >= minDx || (abs(totalX) > fastDx && velocity > 0.4f * density))) {
                onSwipe(dir)
            }
        },
        onDragCancel = { totalX = 0f }
    )
}
