package tn.loukious.facebookappadsremover.core

import android.content.Context

/**
 * Bản dùng lâu dài v1.1.7: nhật ký bền qua tiến trình đã gỡ.
 *
 * Giai đoạn v1.1.3–v1.1.6 cần log bền để chốt lỗi nút tải/chuyển tài
 * khoản; cả hai đã xác nhận chạy trên máy thật nên không còn ghi prefs
 * (commit) cho từng sự kiện discovery/block-null/handler nữa. Lần init
 * đầu tiên xoá dữ liệu log cũ còn sót trong prefs `fbar_diag_log`.
 * Báo cáo chẩn đoán vẫn giữ header gọn + lỗi/cảnh báo trong tiến trình
 * qua [L.snapshot].
 */
object PersistentDiagLog {

    private const val PREFS = "fbar_diag_log"

    @Volatile private var cleared = false

    fun init(context: Context) {
        if (cleared) return
        cleared = true
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.all.isNotEmpty()) prefs.edit().clear().apply()
        }
    }

    /** Không còn ghi bền; giữ API để không churn callsite. */
    fun maybeRecord(level: Char, tag: String, message: String) = Unit

    /** Nhật ký bền đã gỡ ở v1.1.7. */
    fun snapshot(context: Context): List<String> = emptyList()
}
