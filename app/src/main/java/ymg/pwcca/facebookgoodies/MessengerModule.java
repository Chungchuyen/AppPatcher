/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

import android.app.Application;
import android.app.Instrumentation;
import android.content.pm.PackageInfo;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/** Entry Messenger của AppPatcher, chuyển từ FacebookModule.initializeMessenger
 *  của FacebookGoodies (chỉ phần Messenger, không lấy phần Facebook). */
public final class MessengerModule extends XposedModule {
    private static final String MESSENGER = "com.facebook.orca";
    private static final AtomicBoolean started = new AtomicBoolean();
    private String processName;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        if (!MESSENGER.equals(param.getPackageName())) return;
        if (!MESSENGER.equals(processName)) return;
        XposedBridge.init(this);
        MessengerConfig.init(this);
        // v1.3.8: công tắc tổng — tắt thì không hook cả
        // Instrumentation.callApplicationOnCreate, Messenger chạy như không
        // có module. bundle() đọc một lần ở đây và cache cùng snapshot mà
        // initializeMessenger dùng sau, nên không đọc lệch nhau.
        if (!MessengerConfig.bundle().getBoolean("messenger_enabled", true)) {
            XposedBridge.log("AppPatcher Messenger: module disabled by master switch");
            return;
        }
        try {
            hook(Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class))
                    .intercept(chain -> {
                        try {
                            Application app = (Application) chain.getArgs().get(0);
                            if (MESSENGER.equals(app.getPackageName())
                                    && app.getApplicationContext() != null
                                    && started.compareAndSet(false, true)) {
                                try { initializeMessenger(app); }
                                catch (Throwable failure) {
                                    XposedBridge.log("AppPatcher Messenger: startup incomplete");
                                }
                            }
                        } catch (Throwable ignored) {
                            // Lỗi module không được chặn Application.onCreate gốc.
                        }
                        return chain.proceed();
                    });
        } catch (Throwable failure) {
            XposedBridge.log("AppPatcher Messenger: cannot hook application startup");
        }
    }

    private void initializeMessenger(Application app) {
        MessengerBuild build;
        try {
            PackageInfo info = app.getPackageManager().getPackageInfo(MESSENGER, 0);
            build = MessengerBuild.identify(info.versionName, info.getLongVersionCode());
            if (build == MessengerBuild.UNSUPPORTED) {
                XposedBridge.log("AppPatcher Messenger: unsupported Messenger build "
                        + info.versionName + "; hooks disabled");
                // Báo unsupported để màn hình chẩn đoán không hiện số cũ
                // của tiến trình/phiên bản trước (C1).
                android.os.Bundle status = new android.os.Bundle();
                status.putBoolean("supported", false);
                status.putInt("hooks", 0);
                MessengerConfig.report(app, status);
                return;
            }
        } catch (Exception failure) {
            XposedBridge.log("AppPatcher Messenger: Messenger build unavailable");
            return;
        }
        int aiHooks = 0;
        // v1.4.3: giữ lại lỗi AiFab để báo tên nhóm + loại exception về
        // chẩn đoán (trước đây chỉ log, mà log đi vào hư không).
        Throwable aiFabFailure = null;
        boolean hideAi = MessengerConfig.bundle().getBoolean("messenger_hide_ai", true);
        if (hideAi) {
            try {
                aiHooks = MessengerAiFabHooks.install(app.getClassLoader(), build);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                aiFabFailure = failure;
                XposedBridge.log("AppPatcher Messenger: AI FAB hook unavailable");
            }
        }
        MessengerPrivacyHooks.install(app, app.getClassLoader(), aiHooks, build, aiFabFailure);
    }
}
