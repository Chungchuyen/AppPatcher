package com.ez.zalopatch;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.apppatcher.module.XposedServiceHub;

public final class ZpApplication extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(isRecordingWorker(base) ? base : UiSettings.localizedContext(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (isRecordingWorker(this)) return;
        // AppPatcher: đăng ký XposedService một lần duy nhất qua hub dùng chung
        // cho cả Facebook/Zalo, tránh ghi đè listener của nhau.
        XposedServiceHub.register();
        FrameworkConfig.initialize(this);
        RuntimeStatusTraceStore.archiveCurrent(this);
        UiSettings.ensureDefaultLanguage(this);
    }

    private static boolean isRecordingWorker(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                && (context.getPackageName() + CallRecordingFinalizationScheduler.PROCESS_SUFFIX)
                        .equals(Application.getProcessName());
    }
}
