package com.ez.zalopatch;

import com.apppatcher.module.BuildConfig;
import com.apppatcher.module.R;

import android.content.Context;
import android.content.SharedPreferences;

public final class SettingsStore {
    private static volatile java.util.function.BiPredicate<String, String> remoteTranslationPublisher;
    private SettingsStore() {}
    static void setRemoteTranslationPublisher(java.util.function.BiPredicate<String, String> publisher) { remoteTranslationPublisher = publisher; }

    public static void initialize(Context context) {
        SharedPreferences preferences = ModulePreferences.open(context);
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (Tweaks.SettingDef setting : Tweaks.ALL) {
            if (setting instanceof Tweaks.IntChoice choice) {
                int value = preferences.getInt(choice.key(), choice.defaultValue());
                int coerced = choice.coerce(value);
                if (!preferences.contains(choice.key()) || coerced != value) {
                    editor.putInt(choice.key(), coerced);
                    changed = true;
                }
            } else if (setting instanceof Tweaks.StringSetting str) {
                String value = preferences.getString(str.key(), str.defaultValue());
                String normalized = str.normalize(value);
                if (!preferences.contains(str.key()) || !normalized.equals(value)) {
                    editor.putString(str.key(), normalized);
                    changed = true;
                }
            } else if (!preferences.contains(setting.key())) {
                // Ghi đúng mặc định của từng toggle: riêng công tắc tổng
                // module (v1.3.8) mặc định BẬT, ghi false ở đây sẽ tắt module
                // của mọi người dùng cũ ngay khi mở màn cài đặt.
                editor.putBoolean(setting.key(), (Boolean) setting.defaultValue());
                changed = true;
            }
        }
        if (changed) {
            editor.commit();
        }
    }

    public static boolean getBoolean(Context context, String key) { return ModulePreferences.open(context).getBoolean(key, Tweaks.defaultBoolean(key)); }
    public static boolean putBoolean(Context context, String key, boolean value) { return save(context, java.util.Collections.singletonMap(key, value)); }
    public static int getInt(Context context, String key) { return Tweaks.coerceInt(key, ModulePreferences.open(context).getInt(key, Tweaks.defaultInt(key))); }
    public static boolean putInt(Context context, String key, int value) { return save(context, java.util.Collections.singletonMap(key, Tweaks.coerceInt(key, value))); }
    public static String getString(Context context, String key) { return Tweaks.normalizeString(key, ModulePreferences.open(context).getString(key, Tweaks.defaultString(key))); }
    public static boolean putString(Context context, String key, String value) { return save(context, java.util.Collections.singletonMap(key, Tweaks.normalizeString(key, value))); }

    /** One durable transaction for an accepted edit, master switch, or typed import. */
    static boolean save(Context context, java.util.Map<String, ?> changes) {
        boolean saved;
        synchronized (ModulePreferences.SETTINGS_LOCK) {
            saved = SettingsTransaction.save(
                    ModulePreferences.open(context),
                    changes,
                    true,
                    ModulePreferences.settingsGeneration(context));
        }
        if (saved && changes != null && changes.keySet().stream().anyMatch(Tweaks::isLiveTranslationKey)) {
            publishTranslationLive(context);
        }
        return saved;
    }

    /**
     * Publish lại snapshot chính từ mọi giá trị đã lưu (v1.4.0).
     * Zalo trong tiến trình đích chỉ đọc snapshot đã publish
     * (ConfigSnapshot.KEY, đường authoritative); chỉ ghi giá trị thô qua
     * putBoolean thì Zalo mở lại vẫn đọc snapshot cũ. Màn chính gọi hàm
     * này sau khi gạt công tắc tổng Zalo, theo đúng cách SettingsRestart
     * publish trước khi khởi động lại Zalo từ trong cài đặt. Chạy nền:
     * ghi remote prefs + IPC, không gọi trên luồng giao diện. Trả false
     * khi chưa publish được (vd LSPosed chưa bound mà cần remote).
     */
    public static boolean publishSettings(Context context) {
        return FrameworkConfig.apply(context);
    }

    static boolean publishTranslationLive(Context context) {
        try {
            long generation; java.util.Map<String, ?> persisted;
            synchronized (ModulePreferences.SETTINGS_LOCK) {
                if (!canPublish(context)) return false;
                generation = ModulePreferences.settingsGeneration(context);
                persisted = ModulePreferences.open(context).getAll();
            }
            java.util.Map<String, String> values = new java.util.TreeMap<>();
            Tweaks.ALL.stream().filter(s -> Tweaks.isLiveTranslationKey(s.key()))
                    .forEach(s -> values.put(s.key(), String.valueOf(java.util.Objects.requireNonNullElse(persisted.get(s.key()), s.defaultValue()))));
            values.put(ModulePreferences.KEY_TRANSLATION_API_MIRROR, persisted.get(ModulePreferences.KEY_TRANSLATION_API_PREF) instanceof String s ? s : null);
            String host = HostPackages.transportHost(context);
            String encoded = ConfigSnapshot.encodeTranslationLive(values, host, generation, BuildConfig.VERSION_CODE);
            java.util.function.BiPredicate<String, String> remote = remoteTranslationPublisher;
            boolean remoteOk = remote == null || remote.test(ConfigSnapshot.remoteGroup(host), encoded);
            return ModulePreferences.open(context).edit().putString(ConfigSnapshot.TRANSLATION_KEY, encoded).commit() && remoteOk;
        } catch (Throwable error) {
            android.util.Log.i("ZaloPatch", "Translation live publish failed " + error.getClass().getSimpleName());
            return false;
        }
    }

    static boolean confirmSaved(Context context, boolean saved) {
        if (!saved) android.widget.Toast.makeText(context, R.string.zp_settings_save_failed,
                android.widget.Toast.LENGTH_SHORT).show();
        return saved;
    }

    static boolean canPublish(Context context) {
        return SettingsTransaction.canPublish(ModulePreferences.open(context));
    }
}
