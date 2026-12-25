package com.ez.zalopatch;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Locale;
import java.util.Set;

/** Module-process presentation preferences. These never propagate into the hooked Zalo process. */
final class UiSettings {
    static final String KEY_DISPLAY_MODE = "module_ui.display_mode";
    static final String KEY_LANGUAGE = "module_ui.language";
    static final String KEY_AUTO_UPDATE_CHECK = "module_ui.auto_update_check";
    static final String MODE_SIMPLIFIED = "simplified";
    static final String MODE_DETAILED = "detailed";
    static final String LANGUAGE_ENGLISH = "en";
    static final String LANGUAGE_VIETNAMESE = "vi";
    static final String LANGUAGE_CHINESE = "zh";
    // AppPatcher chỉ dùng tiếng Việt: mọi giá trị ngôn ngữ đã lưu (kể cả en/zh
    // từ bản Zalo Patch riêng) đều được hiểu là tiếng Việt.
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of(LANGUAGE_VIETNAMESE);

    /**
     * Module-process only: presentation preferences for the settings app itself. Deliberately not
     * the hook-readable Tweaks file and not the SettingsChanges file; see {@link Tweaks#PREFS_NAME}.
     */
    static final String PREFS_NAME = "module_ui";

    private UiSettings() {
    }

    static String displayMode(Context context) {
        String value = preferences(context).getString(KEY_DISPLAY_MODE, MODE_SIMPLIFIED);
        return MODE_DETAILED.equals(value) ? MODE_DETAILED : MODE_SIMPLIFIED;
    }

    static void setDisplayMode(Context context, String value) {
        preferences(context).edit().putString(KEY_DISPLAY_MODE,
                MODE_DETAILED.equals(value) ? MODE_DETAILED : MODE_SIMPLIFIED).apply();
    }

    static boolean isDetailed(Context context) {
        return MODE_DETAILED.equals(displayMode(context));
    }

    static boolean autoUpdateCheckEnabled(Context context) {
        // AppPatcher cập nhật qua Release của chính nó, không kiểm tra bản Zalo Patch gốc.
        return false;
    }

    static void setAutoUpdateCheckEnabled(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(KEY_AUTO_UPDATE_CHECK, enabled).apply();
    }

    static boolean isSupportedLanguage(String value) {
        return value != null && SUPPORTED_LANGUAGES.contains(value);
    }

    static String language(Context context) {
        return LANGUAGE_VIETNAMESE;
    }

    static String languageForTags(String tags) {
        return LANGUAGE_VIETNAMESE;
    }

    static void setLanguage(Context context, String value) {
        String tags = LANGUAGE_VIETNAMESE;
        preferences(context).edit().putString(KEY_LANGUAGE, tags).commit();
        applyApplicationLocales(context, tags);
    }

    static void ensureDefaultLanguage(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.getSystemService(LocaleManager.class) == null) {
            return;
        }
        String tags = activeApplicationTags(context);
        String selected = languageForInitialization(preferences(context).getString(KEY_LANGUAGE, ""), tags);
        preferences(context).edit().putString(KEY_LANGUAGE, selected).commit();
        if (!selected.equals(tags)) {
            applyApplicationLocales(context, selected);
        }
    }

    private static String activeApplicationTags(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            return manager == null ? "" : manager.getApplicationLocales().toLanguageTags();
        }
        return AppCompatDelegate.getApplicationLocales().toLanguageTags();
    }

    private static void applyApplicationLocales(Context context, String tags) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager != null) {
                manager.setApplicationLocales(LocaleList.forLanguageTags(tags));
            }
            return;
        }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags));
    }

    /**
     * Overrides only the locale. A full copy of the current configuration would freeze uiMode,
     * fontScale, density, and screen size at creation, so live Day/Night switches would not apply.
     */
    static Context localizedContext(Context context) {
        Configuration configuration = new Configuration();
        configuration.setLocales(new LocaleList(Locale.forLanguageTag(language(context))));
        return context.createConfigurationContext(configuration);
    }

    static String languageForInitialization(String stored, String activeTags) {
        return LANGUAGE_VIETNAMESE;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
