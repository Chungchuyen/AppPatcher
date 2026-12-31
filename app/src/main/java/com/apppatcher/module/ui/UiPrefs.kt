package com.apppatcher.module.ui

import android.content.Context
import com.apppatcher.module.XposedServiceHub

enum class UiStyle(val title: String) {
    COUI("COUI"), MATERIAL("Material 3");
    val isCouiLike: Boolean get() = this == COUI
    companion object {
        val default = COUI
        fun fromPreference(value: String?): UiStyle =
            entries.firstOrNull { it.name == value } ?: default
    }
}

/** Cài đặt giao diện dùng chung, cùng khóa/giá trị với UiPrefs của Coogle
 *  (theme auto|light|dark|amoled, style, accent hex 6 ký tự) để sau này
 *  gộp vào OnePlus Ace3V chỉ việc nối nguồn đọc. */
object UiPrefs {
    private const val FILE = "ap_ui_shared"
    data class Snapshot(val style: UiStyle, val theme: String, val accent: String, val accentCustom: String = "")
    fun read(ctx: Context): Snapshot {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return Snapshot(
            UiStyle.fromPreference(p.getString("style", null)),
            p.getString("theme", "auto") ?: "auto",
            p.getString("accent", "") ?: "",
            // Màu tùy chọn gần nhất (accent_custom như OnePlus Ace3V): mở lại
            // bộ chọn HSV khởi tạo đúng vị trí thanh màu đã lưu.
            (p.getString("accent_custom", "") ?: "").lowercase()
                .takeIf { Regex("^[0-9a-f]{6}$").matches(it) } ?: "",
        )
    }
    fun write(ctx: Context, key: String, value: String) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(key, value).putLong("rev_$key", System.currentTimeMillis()).apply()
        syncRemote(ctx)
    }

    /** Ghi hàng loạt có commit cho khôi phục sao lưu (v1.4.6). */
    fun writeAll(ctx: Context, values: Map<String, String>): Boolean {
        val editor = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        for ((key, value) in values) {
            editor.putString(key, value)
                .putLong("rev_$key", System.currentTimeMillis())
        }
        val ok = editor.commit()
        if (ok) syncRemote(ctx)
        return ok
    }

    /** Ghi bản sao giao diện sang remote preferences "ap_ui" để màn hình
     *  cài đặt TikTok trong tiến trình TikTok đọc được theme/accent chung
     *  (tiến trình TikTok không đọc được prefs private của AppPatcher). */
    fun syncRemote(ctx: Context) {
        try {
            val snap = read(ctx)
            XposedServiceHub.currentService()?.getRemotePreferences("ap_ui")?.edit()
                ?.putString("theme", snap.theme)
                ?.putString("style", snap.style.name)
                ?.putString("accent", snap.accent)
                ?.putString("accent_custom", snap.accentCustom)
                ?.apply()
        } catch (_: Throwable) {}
    }
}
