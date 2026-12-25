package com.golda.patchertiktok;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Version-independent lookup of obfuscated TikTok classes by string fingerprints.
 * Results are cached per TikTok build, so the dex scan runs once after each update.
 *
 * <p>Cache identity (audit C2): {@link #SCHEMA} + TikTok versionCode + every code
 * path actually scanned (base, non-config splits, relocated/LSPatch copies) with
 * size and mtime. Bump SCHEMA whenever fingerprint or finder semantics change, or
 * a fixed fingerprint would keep reading the old build's cached misses. An empty
 * result is cached with a timestamp and retried after {@link #EMPTY_RETRY_MS}
 * instead of locking the feature out for the whole TikTok build.
 *
 * <p>The scan itself stays synchronous on the calling thread (audit C3): every
 * caller installs hooks during {@code Application.attach}, before TikTok's own
 * onCreate, and needs the result before TikTok code runs. Moving the scan to a
 * background thread would race TikTok startup and silently miss early calls, so
 * it is not done; instead scan count/time are recorded for the bug report, and
 * the cache makes it a once-per-TikTok-build cost.
 */
final class Discovery {
    private static final String FILE = "tiktokpatchxposed_index";
    /** Bump when fingerprint/finder semantics change; old entries are dropped. */
    private static final int SCHEMA = 2;
    private static final String NONE = "-";
    /** Empty results are retried after this long, never locked forever. */
    private static final long EMPTY_RETRY_MS = 24L * 60L * 60L * 1000L;
    private static SharedPreferences cache;
    private static String build;
    private static ApplicationInfo info;
    private static DexFinder finder;
    /** Where compressed dex files are unpacked for the startup lookups; emptied afterwards. */
    private static java.io.File scratch;
    /** The APKs TikTok's class loader really reads (differs from the installed APK under LSPatch). */
    private static java.util.Set<String> loaded = java.util.Collections.emptySet();
    private static int scans;
    private static long scanMillis;

    private Discovery() { }

    private interface Lookup {
        List<String> find();
    }

    static synchronized void init(Context context) {
        if (cache != null) return;
        info = context.getApplicationInfo();
        scratch = new java.io.File(context.getCacheDir(), "tpx_dex");
        loaded = Relocated.codePaths(context.getClassLoader());
        long version;
        try {
            android.content.pm.PackageInfo packageInfo = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            version = android.os.Build.VERSION.SDK_INT >= 28 ? packageInfo.getLongVersionCode() : packageInfo.versionCode;
        } catch (Exception error) {
            version = 0;
        }
        build = buildKey(version);
        cache = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        String savedBuild;
        try {
            savedBuild = cache.getString("build", null);
        } catch (ClassCastException damaged) {
            savedBuild = null;
        }
        if (!build.equals(savedBuild)) {
            cache.edit().clear().putString("build", build).apply();
        }
    }

    /** Schema + version + every scanned code path with size/mtime, sorted for stability. */
    private static String buildKey(long version) {
        java.util.Set<String> paths = new java.util.TreeSet<>();
        if (info.sourceDir != null) paths.add(info.sourceDir);
        if (info.splitSourceDirs != null) {
            for (String split : info.splitSourceDirs) {
                if (!split.contains("split_config.")) paths.add(split);
            }
        }
        paths.addAll(loaded);
        StringBuilder key = new StringBuilder("s").append(SCHEMA).append(':').append(version);
        for (String path : paths) {
            java.io.File file = new java.io.File(path);
            key.append('|').append(path).append(':').append(file.length())
                    .append(':').append(file.lastModified());
        }
        return key.toString();
    }

    /** Classes whose code loads {@code literal}, in dex order. */
    static synchronized List<String> classesUsing(String literal) {
        return lookup("c:" + literal, () -> new ArrayList<>(finder().classesUsing(literal)));
    }

    /** "class#method" entries for methods whose code loads {@code literal}. */
    static synchronized List<String> methodsUsing(String literal) {
        return lookup("m:" + literal, () -> {
            List<String> found = new ArrayList<>();
            for (DexFinder.Hit hit : finder().methodsUsing(literal)) found.add(hit.className + "#" + hit.methodName);
            return new ArrayList<>(found);
        });
    }

    /** "class#method" entries for the calls made from {@code className#methodName}. */
    static synchronized List<String> invokedBy(String className, String methodName) {
        return lookup("i:" + className + "#" + methodName,
                () -> new ArrayList<>(new java.util.LinkedHashSet<>(finder().invokedBy(className, methodName))));
    }

    /** "class#method" entries that call the supplied method (including constructors). */
    static synchronized List<String> methodsCalling(String className, String methodName) {
        return lookup("r:" + className + "#" + methodName, () -> {
            java.util.Set<String> found = new java.util.LinkedHashSet<>();
            for (DexFinder.Hit hit : finder().methodsCalling(className, methodName)) {
                found.add(hit.className + "#" + hit.methodName);
            }
            return new ArrayList<>(found);
        });
    }

    private static List<String> lookup(String key, Lookup scan) {
        if (cache == null) return Collections.emptyList();
        String saved;
        try {
            saved = cache.getString(key, null);
        } catch (ClassCastException damaged) {
            saved = null;
        }
        if (saved != null && !emptyExpired(saved)) {
            return isEmpty(saved) ? Collections.emptyList() : Arrays.asList(saved.split(","));
        }
        long start = System.currentTimeMillis();
        List<String> found = scan.find();
        long took = System.currentTimeMillis() - start;
        scans++;
        scanMillis += took;
        String value = found.isEmpty() ? NONE + "@" + System.currentTimeMillis()
                : String.join(",", found);
        cache.edit().putString(key, value).apply();
        RuntimeLog.log("indexed " + key + " in " + took + " ms: " + value);
        return found;
    }

    private static boolean isEmpty(String saved) {
        return NONE.equals(saved) || saved.startsWith(NONE + "@");
    }

    /** Legacy "-" entries carry no timestamp and are retried immediately. */
    private static boolean emptyExpired(String saved) {
        if (!isEmpty(saved)) return false;
        if (NONE.equals(saved)) return true;
        try {
            long at = Long.parseLong(saved.substring(NONE.length() + 1));
            return System.currentTimeMillis() - at >= EMPTY_RETRY_MS;
        } catch (NumberFormatException damaged) {
            return true;
        }
    }

    /** One line for the bug report: how much synchronous scanning this launch paid. */
    static synchronized String scanSummary() {
        return scans + " lần quét dex, tổng " + scanMillis + " ms"
                + (scans == 0 ? " (dùng cache)" : "");
    }

    static Class<?> firstClass(ClassLoader loader, String literal) {
        for (String name : classesUsing(literal)) {
            try {
                return Class.forName(name, false, loader);
            } catch (Throwable ignored) { }
        }
        return null;
    }

    private static DexFinder finder() {
        if (finder == null) {
            java.util.Set<String> paths = new java.util.LinkedHashSet<>();
            paths.add(info.sourceDir);
            if (info.splitSourceDirs != null) {
                for (String split : info.splitSourceDirs) {
                    // Configuration splits (abi, density, language) carry no code.
                    if (!split.contains("split_config.")) paths.add(split);
                }
            }
            // Patched installs (LSPatch) load TikTok's code from a copy elsewhere.
            paths.addAll(loaded);
            finder = new DexFinder(new ArrayList<>(paths), scratch);
        }
        return finder;
    }

    /** Releases the mapped dex files once startup lookups are done, and any unpacked copies. */
    static synchronized void release() {
        finder = null;
        Relocated.release();
        java.io.File[] files = scratch == null ? null : scratch.listFiles();
        if (files != null) for (java.io.File file : files) file.delete();
    }
}
