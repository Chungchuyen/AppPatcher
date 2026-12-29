/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import io.github.libxposed.api.XposedInterface;

/** Cài đặt Messenger: remote preferences nhóm messenger_settings, ghi từ
 *  màn hình Messenger trong AppPatcher, đọc trong tiến trình Messenger. */
public final class MessengerConfig {
    public static final String GROUP = "messenger_settings";
    public static final String[] KEYS = {
            // v1.3.8: công tắc tổng — mặc định BẬT (defaultFor trả true cho
            // mọi khoá trừ messenger_hide_instant); đọc hỏng thì fail-closed
            // như mọi công tắc khác (bundle() tắt hết).
            "messenger_enabled",
            "messenger_seen", "messenger_local_read", "messenger_markers",
            "messenger_typing", "messenger_story_seen", "messenger_hide_ai",
            "messenger_presence", "messenger_inbox_ads", "messenger_ai_summary",
            "messenger_hide_instant"};
    private static volatile XposedInterface module;
    /** Lần đọc remote preferences gần nhất có hỏng không (C3): hỏng thì
     *  mọi công tắc tắt (fail-closed), không mặc định bật gần hết. Chỉ
     *  khi prefs đọc được mà khóa vắng mặt mới dùng mặc định gốc. */
    private static volatile boolean lastReadFailed;
    private static volatile Bundle snapshot;
    private MessengerConfig() {}
    public static void init(XposedInterface m) { module = m; snapshot = null; }
    static boolean lastReadFailed() { return lastReadFailed; }
    /** Bản Messenger này có nằm trong danh sách bindings đã kiểm chứng không. */
    public static boolean supported(String versionName, long versionCode) {
        return MessengerBuild.identify(versionName, versionCode) != MessengerBuild.UNSUPPORTED;
    }
    public static boolean defaultFor(String key) {
        return !"messenger_hide_instant".equals(key);
    }
    static Bundle bundle() {
        // Snapshot đọc một lần lúc Messenger khởi động: hideAi (module) và
        // refresh() (privacy hooks) phải thấy cùng một cấu hình, kể cả khi
        // lần đọc đầu hỏng thoáng qua.
        Bundle cached = snapshot;
        if (cached != null) return new Bundle(cached);
        Bundle out = new Bundle();
        SharedPreferences prefs = null;
        boolean failed = false;
        try {
            if (module == null) failed = true;
            else prefs = module.getRemotePreferences(GROUP);
        } catch (Throwable ignored) { failed = true; }
        if (prefs == null) failed = true;
        for (String key : KEYS) {
            boolean value = defaultFor(key);
            if (!failed) {
                try { value = prefs.getBoolean(key, value); }
                catch (Throwable ignored) { failed = true; }
            }
            out.putBoolean(key, failed ? false : value);
        }
        if (failed) {
            // Đọc hỏng giữa chừng: khóa đã ghi mặc định ở vòng trên cũng
            // phải tắt hết, không để lại vài công tắc bật dở dang.
            for (String key : KEYS) out.putBoolean(key, false);
        }
        lastReadFailed = failed;
        snapshot = new Bundle(out);
        return out;
    }
    static void report(Context app, Bundle status) {
        // Gửi bộ đếm chẩn đoán về provider của AppPatcher như SettingsProvider
        // gốc, để màn hình Messenger hiện số lần từng hook đã bắn.
        try {
            app.getContentResolver().call(
                    com.apppatcher.module.MessengerDiagnosticsProvider.URI,
                    "report", null, status);
        } catch (RuntimeException ignored) { }
    }
}
