package com.ez.zalopatch;

import android.app.Application;
import android.content.Context;

import com.ez.zalopatch.xposed.core.MainFeatures;
import com.ez.zalopatch.xposed.core.XpHooks;
import com.ez.zalopatch.xposed.core.XpLog;

import java.util.concurrent.atomic.AtomicBoolean;

final class ModuleBootstrap {
    private static final String TAG = "ZaloPatch";
    private final AtomicBoolean featuresStarted = new AtomicBoolean(false);

    void hookContextCapture(ClassLoader classLoader, String hostProcessName) {
        try {
            XpHooks.After onAttached = (XpHooks.HookParam param) -> {
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof Context)) {
                    return;
                }
                Context context = (Context) param.args[0];
                RuntimeMode.Decision mode = RuntimeMode.resolve(context);
                XpLog.i(TAG + ": runtime_mode=" + mode.loader.wireValue
                        + " config_owner=" + mode.owner.wireValue
                        + " evidence=" + mode.evidence);
                if (!HostPackages.admitted(context)) return;
                HookConfig.setAppContext(context);
                ClassLoader appClassLoader = context.getClassLoader();
                startFeatures(
                        appClassLoader != null ? appClassLoader : classLoader,
                        HostPackages.mainProcess(context, hostProcessName));
            };
            XpHooks.hookAllMethods("entry", Application.class, "attach", onAttached);
        } catch (Throwable throwable) {
            XpLog.e(TAG + ": Application#attach hook failed", throwable);
        }
    }

    void startFeatures(ClassLoader classLoader, boolean mainProcess) {
        if (!featuresStarted.compareAndSet(false, true)) {
            return;
        }
        // v1.4.3: không chạy MainFeatures.start trên main thread nữa.
        // Trước đây MainFeatures.start (cài ~60 feature + SymbolPreflight.inspect
        // nhiều lần, kể cả inspect lần 2 khi áp overlay DexKit) chạy đồng bộ
        // trên main thread ngay lúc Zalo cold start — đúng lúc Zalo đang xử lý
        // cuộc gọi đến (chuông, mic, thông báo tên người gọi). Main thread bị
        // chiếm thì khâu setup cuộc gọi của Zalo bị trễ, cuộc gọi đầu tiên lúc
        // Zalo đang ngủ mất mic + thông báo không hiện tên.
        // Không có gì trong MainFeatures.start bắt buộc phải chạy đồng bộ trước
        // khi Zalo xử lý cuộc gọi, nên KHÔNG giữ lại gì trên main thread:
        // hook Xposed chỉ chặn các lần gọi hàm SAU khi cài — Zalo không có hook
        // vẫn xử lý cuộc gọi đầu tiên bình thường (đó chính là hành vi cần có
        // để mic không bị mất). NotificationFeature cũng không cần cài trước:
        // nó chỉ lọc/lưu lịch sử thông báo, không tạo ra thông báo cuộc gọi
        // của Zalo. Luồng nền chạy NGAY (không hoãn) để cửa sổ chưa có hook
        // là ngắn nhất; thứ tự cài hook bên trong MainFeatures.start giữ nguyên.
        Thread worker = new Thread(() -> {
            HookConfig.logStartupSnapshot();
            MainFeatures.start(classLoader, mainProcess);
        }, "zalopatch-features");
        worker.setDaemon(true);
        worker.start();
    }
}
