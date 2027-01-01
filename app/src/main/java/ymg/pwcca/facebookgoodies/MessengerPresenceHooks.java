/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/** Stops Messenger from reporting that the user is active. */
final class MessengerPresenceHooks {
    private MessengerPresenceHooks() { }

    static int install(ClassLoader loader, BooleanSupplier enabled, AtomicInteger blocked)
            throws ReflectiveOperationException {
        int installed = 0;
        // v1.6.3: KHÔNG chặn vòng đời presence (onAppActive/onDeviceActive
        // hay paused/stopped). Chặn active mà vẫn cho paused/stopped chạy
        // làm máy trạng thái phiên lệch nhau: đăng nhập hai tài khoản,
        // chuyển qua lại nhắn tin thì phiên tài khoản mới không đăng ký
        // active trong khi phiên cũ đã bị dọn, Messenger báo "Phiên đã
        // hết hạn" (không cài module thì không bị). Ẩn trạng thái hoạt
        // động chỉ qua cài đặt presence chính thức bên dưới
        // (setPresenceUserSettingEnabled=false theo từng tài khoản),
        // vòng đời phiên đăng nhập giữ nguyên như không có module.
        for (String name : new String[]{
                "com.facebook.distribgw.client.presence.binding.DgwPresenceClient",
                "com.facebook.distribgw.client.presence.DgwPresenceClientImpl"}) {
            try {
                Class<?> client = Class.forName(name, false, loader);
                Method setting = client.getDeclaredMethod("setPresenceUserSettingEnabled", boolean.class, String.class);
                XposedBridge.hookMethod(setting, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        if (enabled.getAsBoolean() && Boolean.TRUE.equals(param.args[0])) {
                            param.args[0] = false;
                            blocked.incrementAndGet();
                        }
                    }
                });
                installed++;
            } catch (ClassNotFoundException | NoSuchMethodException | RuntimeException ignored) {
                // This build does not use the Distributed Gateway presence client.
            }
        }
        return installed;
    }

}
