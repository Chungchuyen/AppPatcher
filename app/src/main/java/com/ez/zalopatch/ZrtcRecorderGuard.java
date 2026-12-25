package com.ez.zalopatch;

import com.apppatcher.module.ModuleNativeLoader;

/** Initializes the inspected native recorder before ZRTC publishes it to either audio thread. */
public final class ZrtcRecorderGuard {
    private static volatile boolean loaded;
    private static String loadError;

    private ZrtcRecorderGuard() { }

    public static synchronized void load() {
        if (loaded || loadError != null) return;
        // v1.0.8: cùng cơ chế nạp nhiều lớp với libdexkit — recorder guard
        // cũng là .so của module nạp trong tiến trình Zalo, chịu cùng rủi
        // ro đường tìm thư viện như lỗi UnsatisfiedLinkError của DexKit.
        ModuleNativeLoader.Result result = ModuleNativeLoader.load(
                "zalo_recorder_guard", null, null, null);
        if (result.ok) {
            loaded = true;
        } else {
            loadError = result.detail;
        }
    }

    public static synchronized boolean loaded() { return loaded; }

    /**
     * Đồng bộ toggle ghi âm xuống native (Z-2). Native mặc định tắt vì
     * native_init chạy trước khi Java đọc cấu hình; chỉ gọi setEnabled(true)
     * khi toggle bật mới armed guard (hook bù nếu libzrtc.so đã nạp).
     * Toggle Zalo đọc từ snapshot đóng băng lúc mở Zalo nên đổi toggle vẫn
     * phải buộc dừng/mở lại Zalo như đa số toggle khác.
     *
     * @return mã trạng thái như {@link #status()} (-5 khi đang tắt)
     */
    public static synchronized int setEnabled(boolean enabled) {
        load();
        return loaded ? nativeSetEnabled(enabled) : -2;
    }

    public static synchronized int status() {
        load();
        return loaded ? nativePrepare() : -2;
    }

    public static synchronized String errorForState(int state) {
        return errorForState(state, loadError);
    }

    static String errorForState(int state, String failure) {
        switch (state) {
            case 1:
            case 2:
                return null;
            case -2:
                return "Recorder guard load failed: " + failure;
            case 0:
                return "Thư viện native ZRTC chưa được nạp";
            case -3:
                return "Không tìm thấy biểu tượng ZRTC FileRecorderImpl";
            case -4:
                return "Bố cục ZRTC FileRecorderImpl không được bộ gác ghi âm hỗ trợ";
            case -5:
                return "Bộ gác ghi âm native đang tắt theo công tắc ghi âm";
            default:
                return "Bộ ghi âm native đã kiểm tra cần bộ gác khởi tạo";
        }
    }

    public static synchronized String prepare() {
        // Đường bắt đầu ghi âm: armed lại phòng khi libzrtc.so nạp muộn,
        // trước khi ZRTC dựng FileRecorder trong start_record_audio.
        setEnabled(true);
        return errorForState(status(), loadError);
    }

    public static int constructions() { return loaded ? nativeConstructions() : 0; }
    private static native int nativeSetEnabled(boolean enabled);
    private static native int nativePrepare();
    private static native int nativeConstructions();
}
