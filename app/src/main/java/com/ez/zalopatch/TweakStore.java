package com.ez.zalopatch;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;

public final class TweakStore {
    private static final String RETIRED_ZINSTANT_LEVEL = "zinstant.suppression_level";
    private static final int RETIRED_ZINSTANT_AD_ONLY = 1;
    private static final int RETIRED_ZINSTANT_ALL_RELATED = 2;
    private static volatile boolean initialized;
    private static final java.util.Set<String> initializedScopes =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private TweakStore() {
    }

    public static synchronized void initialize(Context context) {
        // Scope initialization by the existing host suffix. A clone must get its own defaults
        // and must not be skipped because the original's module process ran first.
        String scope = HostPackages.scopeSuffix(context);
        if (!scope.isEmpty()) {
            if (initializedScopes.contains(scope)) restrictToOwner(context);
            else {
                initializeScope(context);
                initializedScopes.add(scope);
            }
            return;
        }
        if (initialized) {
            restrictToOwner(context);
            return;
        }
        initializeScope(context);
        initialized = true;
    }

    private static void initializeScope(Context context) {
        deleteRetiredSchemaOverride(context);
        SharedPreferences preferences = preferences(context);
        removeRetiredDiagnostics(preferences);
        SettingsStore.initialize(context);
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        int schemaVersion = preferences.getInt(Tweaks.KEY_PREFS_SCHEMA_VERSION, 0);
        if (schemaVersion < 2) {
            editor.putBoolean(Tweaks.KEY_HIDE_MEDIA_BOX, true);
            changed = true;
        }
        if (schemaVersion < 3) {
            editor.putBoolean(Tweaks.KEY_HIDE_ZCLOUD_BANNER, true);
            changed = true;
        }
        if (schemaVersion < 4) {
            removeRetiredKeys(editor);
            changed = true;
        }
        if (schemaVersion < 5) {
            migrateRetiredZinstantLevel(preferences, editor);
            changed = true;
        }
        if (schemaVersion < 6) {
            editor.putBoolean(Tweaks.KEY_HIDE_PROMO_SERVICES, false);
            changed = true;
        }
        if (schemaVersion < 8) {
            // v1.3.6: the call-recording probe sat on the voice path and is the
            // prime suspect for outgoing voice going silent; force it off once
            // on upgrade. The user can re-enable it for diagnostics (the audio
            // callback hooks are gone, only per-call lifecycle events remain).
            editor.putBoolean(Tweaks.KEY_CALL_RECORDING_PROBE, false);
            changed = true;
        }
        if (schemaVersion < Tweaks.PREFS_SCHEMA_VERSION) {
            editor.putInt(Tweaks.KEY_PREFS_SCHEMA_VERSION, Tweaks.PREFS_SCHEMA_VERSION);
            changed = true;
        }
        if (changed) {
            editor.commit();
        }
        restrictToOwner(context);
    }

    public static SharedPreferences preferences(Context context) {
        return ModulePreferences.open(context);
    }

    public static boolean isEnabled(Context context, String key) {
        return SettingsStore.getBoolean(context, key);
    }

    public static boolean setEnabled(Context context, String key, boolean enabled) {
        return SettingsStore.putBoolean(context, key, enabled);
    }

    private static void removeRetiredKeys(SharedPreferences.Editor editor) {
        editor.remove("inbox.enable_top_dock_categories");
        editor.remove("inbox.show_category_badges");
        editor.remove("inbox.keep_oa_legacy_access");
        editor.remove("inbox.category.focused");
        editor.remove("inbox.category.other");
        editor.remove("inbox.category.business_box");
        editor.remove("inbox.category.tags");
        editor.remove("settings.hide_qr_wallet");
        editor.remove("settings.hide_zcloud");
        editor.remove("settings.hide_zstyle");
        editor.remove("inbox.debug_log");
        editor.remove("telemetry.disable_legacy_action_log");
    }

    private static void migrateRetiredZinstantLevel(SharedPreferences preferences, SharedPreferences.Editor editor) {
        int level = preferences.getInt(RETIRED_ZINSTANT_LEVEL, 0);
        if (level >= RETIRED_ZINSTANT_AD_ONLY) {
            editor.putBoolean(Tweaks.KEY_HIDE_MESSAGE_ADS, true);
            editor.putBoolean(Tweaks.KEY_HIDE_FEED_ADS, true);
        }
        if (level >= RETIRED_ZINSTANT_ALL_RELATED) {
            editor.putBoolean(Tweaks.KEY_HIDE_PROMO_SERVICES, true);
        }
        editor.remove(RETIRED_ZINSTANT_LEVEL);
    }

    /**
     * The tweaks prefs hold the translation API key in clear text, so they stay
     * MODE_PRIVATE and owner-only (audit A1). Earlier builds chmodded the data
     * dir, shared_prefs and the prefs file world-readable for a direct-file
     * fallback that no longer exists: the Zalo process reads configuration via
     * LSPosed remote preferences, the ConfigProvider snapshot/IPC and the
     * property mirror (see HookConfig), never by opening this file. Restricting
     * in place is the migration: no data moves, existing settings and the API
     * key are kept exactly.
     */
    private static void restrictToOwner(Context context) {
        File dataDir = new File(context.getApplicationInfo().dataDir);
        File prefsDir = new File(dataDir, "shared_prefs");
        dataDir.setReadable(true, true);
        dataDir.setExecutable(true, true);
        prefsDir.setReadable(true, true);
        prefsDir.setExecutable(true, true);
        // Every scoped tweaks file (original + clones) and its .bak sibling.
        File[] files = prefsDir.listFiles((dir, name) ->
                name.startsWith(Tweaks.PREFS_NAME) && (name.endsWith(".xml") || name.endsWith(".bak")));
        if (files != null) {
            for (File file : files) {
                file.setReadable(true, true);
                file.setWritable(true, true);
            }
        }
    }

    private static void deleteRetiredSchemaOverride(Context context) {
        File retired = new File(context.getFilesDir(), "symbol-schema-imported.json");
        if (retired.exists()) {
            retired.delete();
        }
    }

    private static void removeRetiredDiagnostics(SharedPreferences preferences) {
        String[] features = new String[]{
                "telemetry.legacy_action_log",
                "telemetry.event_analytics",
                "telemetry.screen_analytics",
                "telemetry.session_analytics",
                "telemetry.view_analytics",
                "telemetry.advertisingid_cache",
                "zinstant.router",
                "me_cleanup.legacy",
                "messages.recall_capture",
                "messages.recall_capture.database",
                "messages.recall_restore",
                "messages.discovery",
                "messages.discovery.recall_render"
        };
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        String[] retiredSettings = new String[]{
                "inbox.debug_log",
                "telemetry.disable_legacy_action_log",
                "messages.restore_recalled"
        };
        for (String key : retiredSettings) {
            if (preferences.contains(key)) {
                editor.remove(key);
                changed = true;
            }
        }
        for (String feature : features) {
            String prefix = "selfcheck." + feature + ".";
            for (String key : preferences.getAll().keySet()) {
                if (key.startsWith(prefix)) {
                    editor.remove(key);
                    changed = true;
                }
            }
        }
        if (changed) {
            editor.apply();
        }
    }
}
