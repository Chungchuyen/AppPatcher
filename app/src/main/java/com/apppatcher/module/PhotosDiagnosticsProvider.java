package com.apppatcher.module;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import java.util.Arrays;

/** Nhận chẩn đoán Google Photos từ tiến trình Photos (như HookReport của
 *  PixelMask gốc): hook đã cài ở tiến trình nào, ghi được mấy trường
 *  Build.*, MODEL Photos thật sự thấy, cờ tính năng được hỏi mấy lần.
 *  Màn hình Google Photos đọc lại để xác minh giả lập có ăn thật không.
 *  Chỉ Google Photos mới được báo. */
public final class PhotosDiagnosticsProvider extends ContentProvider {
    public static final String PREFS = "diagnostics_photos";

    @Override public boolean onCreate() { return true; }

    private boolean isPhotos(int uid) {
        if (getContext() == null) return false;
        String[] names = getContext().getPackageManager().getPackagesForUid(uid);
        return names != null
                && Arrays.asList(names).contains("com.google.android.apps.photos");
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        int uid = Binder.getCallingUid();
        if (!"report".equals(method)) throw new IllegalArgumentException("Unknown operation");
        if (uid != Process.myUid() && !isPhotos(uid))
            throw new SecurityException("Only Google Photos can report");
        if (extras == null || getContext() == null) return new Bundle();
        SharedPreferences.Editor edit = getContext().getSharedPreferences(PREFS, 0).edit();
        edit.putString("process", extras.getString("process"));
        edit.putInt("buildOk", extras.getInt("buildOk"));
        edit.putInt("buildTotal", extras.getInt("buildTotal"));
        edit.putString("buildDetail", extras.getString("buildDetail"));
        edit.putBoolean("featureHook", extras.getBoolean("featureHook"));
        edit.putInt("featureTrue", extras.getInt("featureTrue"));
        edit.putInt("featureFalse", extras.getInt("featureFalse"));
        edit.putString("model", extras.getString("model"));
        edit.putString("manufacturer", extras.getString("manufacturer"));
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
