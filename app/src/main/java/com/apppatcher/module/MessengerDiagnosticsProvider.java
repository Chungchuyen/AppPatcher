package com.apppatcher.module;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;

/** Nhận bộ đếm chẩn đoán Messenger từ tiến trình Messenger (cơ chế
 *  SettingsProvider của FacebookGoodies gốc, thu hẹp chỉ phần Messenger):
 *  hook báo số lần đã bắn, màn hình Messenger đọc lại để Nguyễn thấy
 *  tính năng nào đã hoạt động thật. Chỉ Messenger mới được báo. */
public final class MessengerDiagnosticsProvider extends ContentProvider {
    public static final Uri URI = Uri.parse("content://com.apppatcher.module.messenger");
    public static final String PREFS = "diagnostics_messenger";
    public static final String[] COUNTERS = {"hooks", "reads", "typing", "stories",
            "errors", "aiFab", "presence", "inboxAds", "chatMenu", "chatMenuShown",
            "aiSummary", "readsAllowed", "manualSeen"};

    @Override public boolean onCreate() { return true; }

    private boolean isMessenger(int uid) {
        if (getContext() == null) return false;
        String[] names = getContext().getPackageManager().getPackagesForUid(uid);
        return names != null && Arrays.asList(names).contains("com.facebook.orca");
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        int uid = Binder.getCallingUid();
        if (!"report".equals(method)) throw new IllegalArgumentException("Unknown operation");
        if (uid != Process.myUid() && !isMessenger(uid))
            throw new SecurityException("Only Messenger can report");
        if (extras == null || getContext() == null) return new Bundle();
        SharedPreferences.Editor edit = getContext().getSharedPreferences(PREFS, 0).edit();
        for (String name : COUNTERS)
            edit.putInt(name, Math.max(0, extras.getInt(name)));
        // v1.4.3: chi tiết lỗi từng nhóm hook ("Nhóm: LoạiException: ..."),
        // lưu thành một chuỗi nhiều dòng nối bằng \n. putString(null) xoá
        // khoá nên bản báo không kèm chi tiết (bản không hỗ trợ, hoặc lần
        // chạy sau không còn lỗi) sẽ xoá chi tiết cũ, khỏi hiện số liệu cũ.
        ArrayList<String> details = extras.getStringArrayList("errorDetails");
        edit.putString("errorDetails", details == null || details.isEmpty()
                ? null : TextUtils.join("\n", details));
        edit.putBoolean("supported", extras.getBoolean("supported"));
        edit.putLong("updated", System.currentTimeMillis());
        edit.apply();
        return new Bundle();
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
