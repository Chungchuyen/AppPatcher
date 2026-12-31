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

/**
 * Cầu cấu hình TikTok không qua root (v1.5.2). Chẩn đoán v1.5.1 trên máy
 * Nguyễn: root không đọc được file shared_prefs trong dữ liệu TikTok nên
 * sao lưu/khôi phục qua file đều mù. Nay hook trong TikTok tự báo bản chụp
 * cấu hình (Prefs.export) về đây mỗi lần nạp/đổi công tắc, và nhận bản
 * khôi phục đang chờ (pending) để tự áp bằng Prefs.importJson khi TikTok
 * mở. Chỉ tiến trình TikTok (2 gói) hoặc chính AppPatcher mới gọi được.
 */
public final class TikTokSettingsProvider extends ContentProvider {
    public static final Uri URI = Uri.parse("content://com.apppatcher.module.tiktok");
    public static final String PREFS = "tiktok_bridge";
    public static final String KEY_SNAPSHOT = "snapshot_json";
    public static final String KEY_SNAPSHOT_AT = "snapshot_at";
    public static final String KEY_SNAPSHOT_PKG = "snapshot_pkg";
    public static final String KEY_PENDING = "pending_json";
    public static final String KEY_PENDING_ID = "pending_id";
    public static final String KEY_PENDING_AT = "pending_at";
    public static final String KEY_APPLIED_ID = "applied_id";
    public static final String KEY_APPLIED_AT = "applied_at";

    @Override public boolean onCreate() { return true; }

    private boolean isTikTok(int uid) {
        if (getContext() == null) return false;
        String[] names = getContext().getPackageManager().getPackagesForUid(uid);
        return names != null && (Arrays.asList(names).contains("com.ss.android.ugc.trill")
                || Arrays.asList(names).contains("com.zhiliaoapp.musically"));
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        int uid = Binder.getCallingUid();
        boolean own = uid == Process.myUid();
        if (!own && !isTikTok(uid))
            throw new SecurityException("Only TikTok can use the settings bridge");
        if (getContext() == null) return new Bundle();
        SharedPreferences prefs = getContext().getSharedPreferences(PREFS, 0);
        Bundle out = new Bundle();
        switch (method == null ? "" : method) {
            case "report": {
                if (extras == null) break;
                String json = extras.getString("json");
                if (json == null || json.isEmpty()) break;
                prefs.edit()
                        .putString(KEY_SNAPSHOT, json)
                        .putLong(KEY_SNAPSHOT_AT, System.currentTimeMillis())
                        .putString(KEY_SNAPSHOT_PKG, extras.getString("pkg", ""))
                        .commit();
                break;
            }
            case "fetch_pending": {
                String pending = prefs.getString(KEY_PENDING, null);
                if (pending != null) {
                    out.putString("json", pending);
                    out.putLong("id", prefs.getLong(KEY_PENDING_ID, 0));
                }
                break;
            }
            case "ack": {
                if (extras == null) break;
                long id = extras.getLong("id");
                SharedPreferences.Editor edit = prefs.edit()
                        .putLong(KEY_APPLIED_ID, id)
                        .putLong(KEY_APPLIED_AT, System.currentTimeMillis());
                if (prefs.getLong(KEY_PENDING_ID, 0) == id) {
                    edit.remove(KEY_PENDING);
                }
                String json = extras.getString("json");
                if (json != null && !json.isEmpty()) {
                    edit.putString(KEY_SNAPSHOT, json)
                            .putLong(KEY_SNAPSHOT_AT, System.currentTimeMillis())
                            .putString(KEY_SNAPSHOT_PKG, extras.getString("pkg", ""));
                }
                edit.commit();
                break;
            }
            default:
                throw new IllegalArgumentException("Unknown operation");
        }
        return out;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
