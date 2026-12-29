package com.ez.zalopatch.xposed.core;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;

import com.apppatcher.module.BuildConfig;
import com.ez.zalopatch.DexKitCache;
import com.ez.zalopatch.DexKitMirror;
import com.ez.zalopatch.DexKitPilotPolicy;
import com.ez.zalopatch.DexKitZinstantFingerprint;
import com.ez.zalopatch.EmbeddedConfig;
import com.ez.zalopatch.HookConfig;
import com.ez.zalopatch.HostPackages;
import com.ez.zalopatch.ModuleIpcContract;
import com.ez.zalopatch.RuntimeMode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

final class DexKitScanTransport {
    private static final AtomicBoolean FAMILY_SCAN_KICKED = new AtomicBoolean(false);

    // v1.3.6: a cold DexKit scan (3 Java workers + 4 native threads + APK hash)
    // must not compete with Zalo waking up for an incoming call: on the first
    // call after Zalo slept, the scan coincided with the outgoing voice going
    // silent. The scan result only ever applies at the next restart, so
    // deferring it costs nothing functionally. Wait until the process is past
    // its cold-start window and no call audio mode is active; give up for this
    // process after the cap and let the next cold start retry.
    // v1.3.8: the gate also blocks MODE_RINGTONE (ringing before pickup) and
    // the scan now re-checks the audio mode mid-scan, so a call that starts
    // after the quiet window still stops the scan instead of running over
    // first-call setup; the previous cache is kept and the next cold start
    // retries.
    // v1.4.3: cửa chặn cũ vẫn có 3 lỗ hổng nên siết thêm:
    //  (1) chuông VoIP của Zalo chưa chắc set MODE_RINGTONE — nhạc chuông
    //      thường phát qua STREAM_MUSIC nên chỉ kiểm tra mode là chưa đủ;
    //      xem thêm AudioManager.isMusicActive() (xem callAudioActive).
    //  (2) chỉ kiểm tra "hiện tại không có cuộc gọi" — một cuộc gọi vừa dứt
    //      (hoặc vừa bắt đầu nhưng mode chưa kịp đổi) vẫn lọt; nay yêu cầu
    //      thêm KHÔNG CÓ cuộc gọi trong 5 phút qua (CALL_FREE_MS) và một
    //      khoảng yên lặng LIÊN TỤC 60s (QUIET_STREAK_MS) trước khi quét.
    //      Process ấm-ngủ bị FCM đánh thức vì cuộc gọi đến cũng dính cửa này:
    //      cuộc gọi sẽ phá vỡ streak, và sau khi cuộc gọi dứt vẫn phải chờ
    //      đủ 5 phút không có cuộc gọi mới được quét.
    //  (3) kiểm tra giữa các family chỉ chặn được query CHƯA chạy — query
    //      đang chạy trong lúc cuộc gọi đến vẫn chạy tiếp; nay hủy các
    //      Future đang chờ và bỏ kết quả của family vừa chạy xong (xem
    //      DexKitFamilyResolver.executeColdScan), chỉ giữ cache cũ.
    private static final long SCAN_MIN_PROCESS_AGE_MS = 120_000L;
    private static final long SCAN_POLL_MS = 10_000L;
    private static final long SCAN_MAX_WAIT_MS = 20L * 60_000L;
    // Yêu cầu không có tín hiệu âm thanh cuộc gọi/nhạc chuông trong 5 phút qua
    // mới được quét (chứ không chỉ "hiện tại không có"). Scan chỉ áp dụng ở
    // lần khởi động sau nên chờ thêm 5 phút không tốn gì về tính năng.
    static final long CALL_FREE_MS = 5L * 60_000L;
    // Khoảng yên lặng phải liên tục 60s (6 lần poll): cuộc gọi bắt đầu/kết thúc
    // giữa chừng sẽ reset streak về 0, tránh quét ngay sát sau cuộc gọi.
    private static final long QUIET_STREAK_MS = 60_000L;

    // Mốc (elapsedRealtime) lần cuối thấy âm thanh cuộc gọi/nhạc chuông.
    // -1 = chưa từng thấy trong process này. Dùng chung cho cả cửa quét và
    // chẩn đoán "scan bắt đầu/kết thúc so với lúc cuộc gọi đến".
    private static volatile long lastCallAudioSeenElapsedMs = -1L;

    /** Ghi nhận một tín hiệu cuộc gọi mà AudioManager mode không thấy được (vd. call intent / FCM đánh thức vì cuộc gọi đến). Chưa nối dây ở v1.4.3 — điểm nối dự kiến: NotificationFeature/CallConfirm khi thấy cuộc gọi đến; xem báo cáo v1.4.3. */
    static void noteCallSignal() {
        lastCallAudioSeenElapsedMs = SystemClock.elapsedRealtime();
    }

    static long lastCallAudioSeenElapsedMs() {
        return lastCallAudioSeenElapsedMs;
    }

    /** Mô tả ngắn phục vụ SelfCheck: cuộc gọi gần nhất cách đây bao lâu. */
    static String lastCallSummary() {
        long seen = lastCallAudioSeenElapsedMs;
        if (seen < 0L) return "chưa ghi nhận cuộc gọi nào trong process này";
        long agoMs = SystemClock.elapsedRealtime() - seen;
        return "cuộc gọi gần nhất cách đây " + (agoMs / 1000L) + "s";
    }

    /** Blocks the scan worker until Zalo is warm and not in a call. */
    static boolean waitForQuietWindow(Context context) {
        long deadline = SystemClock.elapsedRealtime() + SCAN_MAX_WAIT_MS;
        long quietSince = -1L;
        while (true) {
            long now = SystemClock.elapsedRealtime();
            long processAge = now - Process.getStartElapsedRealtime();
            // Yên lặng = process đủ ấm + 5 phút qua không có cuộc gọi + hiện
            // tại không có âm thanh cuộc gọi/nhạc chuông.
            boolean quiet = processAge >= SCAN_MIN_PROCESS_AGE_MS
                    && (lastCallAudioSeenElapsedMs < 0L
                            || now - lastCallAudioSeenElapsedMs >= CALL_FREE_MS)
                    && !callAudioActive(context);
            if (quiet) {
                if (quietSince < 0L) quietSince = now;
                if (now - quietSince >= QUIET_STREAK_MS) {
                    return true;
                }
            } else {
                // Có cuộc gọi (hoặc vừa có trong 5 phút qua) -> streak về 0.
                quietSince = -1L;
            }
            long remaining = deadline - SystemClock.elapsedRealtime();
            if (remaining <= 0L) {
                return false;
            }
            try {
                Thread.sleep(Math.min(SCAN_POLL_MS, remaining));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /** Call audio is active in a call, in communication, or while ringing. */
    static boolean callAudioActive(Context context) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return false;
            int mode = audio.getMode();
            if (mode == AudioManager.MODE_IN_CALL
                    || mode == AudioManager.MODE_IN_COMMUNICATION
                    || mode == AudioManager.MODE_RINGTONE) {
                lastCallAudioSeenElapsedMs = SystemClock.elapsedRealtime();
                return true;
            }
            // Chuông VoIP của Zalo chưa chắc set MODE_RINGTONE: nhạc chuông
            // thường phát qua STREAM_MUSIC nên mode vẫn là NORMAL trong lúc
            // chuông đang đổ. Coi "đang phát nhạc" là bận để quét không đè
            // lên lúc chuông/cuộc gọi đến. Nhược điểm: nghe nhạc thường cũng
            // làm scan hoãn lại — chấp nhận được vì kết quả scan chỉ áp dụng
            // ở lần khởi động sau, hoãn không mất tính năng.
            if (mode == AudioManager.MODE_NORMAL && audio.isMusicActive()) {
                lastCallAudioSeenElapsedMs = SystemClock.elapsedRealtime();
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private DexKitScanTransport() {
    }

    static boolean markFamilyScanKicked() {
        return FAMILY_SCAN_KICKED.compareAndSet(false, true);
    }

    static boolean familyScanKicked() {
        return FAMILY_SCAN_KICKED.get();
    }

    static boolean preflights(ClassLoader loader, String adBind, String feedBind) {
        try {
            List<String> errors = new ArrayList<>();
            return SymbolPreflight.checkZinstantDescriptors(loader, adBind, feedBind, errors);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static List<DexKitZinstantFingerprint.MethodHit> withViewFlags(
            ClassLoader loader, String anchor, DexKitBridgeRunner.QueryResult result) {
        List<DexKitZinstantFingerprint.MethodHit> hits = new ArrayList<>();
        if (result == null) {
            return hits;
        }
        String owner = DexKitZinstantFingerprint.expectedOwner(anchor);
        boolean viewBoundary = false;
        boolean hasConstructor = false;
        try {
            Class<?> view = Class.forName(owner, false, loader);
            viewBoundary = android.view.View.class.isAssignableFrom(view);
            hasConstructor = view.getDeclaredConstructors().length > 0;
        } catch (Throwable ignored) {
        }
        for (DexKitBridgeRunner.RawHit raw : result.hits) {
            hits.add(new DexKitZinstantFingerprint.MethodHit(raw.className, raw.methodName,
                    raw.returnTypeName, raw.paramCount, viewBoundary, hasConstructor));
        }
        return hits;
    }

    static void clearCache(Context context) {
        if (HookConfig.isStandaloneEmbedded()) {
            EmbeddedConfig.clearDexKitCache(context);
            return;
        }
        try {
            if (context.getContentResolver().call(ModuleIpcContract.providerUri(),
                    ModuleIpcContract.METHOD_CLEAR_DEXKIT_CACHE, null, null) != null) {
                return;
            }
        } catch (Throwable ignored) {
        }
        sendDexkitFallback(context, ModuleIpcContract.ACTION_CLEAR_DEXKIT_CACHE, null);
    }

    static Bundle claimExtras(HostIdentity host) {
        Bundle extras = new Bundle();
        extras.putLong("version_code", host.versionCode);
        extras.putLong("last_update_time", host.lastUpdateTime);
        return extras;
    }

    static void recordFailure(Context context, HostIdentity host, String reason) {
        if (HookConfig.isStandaloneEmbedded()) {
            return;
        }
        try {
            Bundle extras = new Bundle();
            extras.putString("reason", reason);
            extras.putLong("version_code", host.versionCode);
            extras.putLong("last_update_time", host.lastUpdateTime);
            Bundle response = context.getContentResolver().call(
                    ModuleIpcContract.providerUri(),
                    ModuleIpcContract.METHOD_RECORD_DEXKIT_SCAN_FAILURE, null, extras);
            if (response != null && response.getBoolean("recorded", false)) {
                return;
            }
        } catch (Throwable ignored) {
        }
        Bundle fallback = new Bundle();
        fallback.putString("scope", mirrorScope(host));
        sendDexkitFallback(context, ModuleIpcContract.ACTION_RECORD_DEXKIT_FAILURE, fallback);
    }

    static Bundle recordCache(Context context, String json) {
        if (HookConfig.isStandaloneEmbedded()) {
            boolean saved = EmbeddedConfig.writeDexKitCache(context, json);
            Bundle result = new Bundle();
            result.putBoolean("recorded", saved);
            return result;
        }
        try {
            Bundle extras = new Bundle();
            extras.putString("json", json);
            return context.getContentResolver().call(ModuleIpcContract.providerUri(),
                    ModuleIpcContract.METHOD_RECORD_DEXKIT_CACHE, null, extras);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bundle providerCall(Context context, String method, String arg, Bundle extras) {
        try {
            return context.getContentResolver().call(
                    ModuleIpcContract.providerUri(), method, arg, extras);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static final class ClaimResult implements AutoCloseable {
        final Bundle bundle;
        private final EmbeddedConfig.ScanLease lease;

        ClaimResult(Bundle bundle, EmbeddedConfig.ScanLease lease) {
            this.bundle = bundle;
            this.lease = lease;
        }

        @Override
        public void close() {
            if (lease != null) {
                lease.close();
            }
        }
    }

    static ClaimResult claimScan(Context context, HostIdentity host) {
        if (HookConfig.isStandaloneEmbedded()) {
            EmbeddedConfig.ScanLease lease = EmbeddedConfig.tryClaimDexKitScanLock(context);
            Bundle embedded = new Bundle();
            if (lease != null) {
                embedded.putBoolean("allowed", true);
                embedded.putString("reason", "embedded");
                embedded.putInt("failures", 0);
            } else {
                embedded.putBoolean("allowed", false);
                embedded.putString("reason", "embedded scan already in progress");
                embedded.putInt("failures", 0);
            }
            return new ClaimResult(embedded, lease);
        }
        Bundle provider = providerCall(context, ModuleIpcContract.METHOD_CLAIM_DEXKIT_SCAN,
                String.valueOf(host.versionCode), claimExtras(host));
        if (provider != null) {
            return new ClaimResult(provider, null);
        }
        if (HostPackages.renamed(context)) {
            Bundle unavailable = new Bundle();
            unavailable.putBoolean("allowed", false);
            unavailable.putString("reason", "Clone provider unavailable");
            return new ClaimResult(unavailable, null);
        }
        DexKitMirror.Claim claim = DexKitMirror.claimFromMirror(
                DexKitMirror.readBudget(), mirrorScope(host), System.currentTimeMillis());
        Bundle mirror = new Bundle();
        mirror.putBoolean("allowed", claim.allowed);
        mirror.putString("reason", claim.reason.isEmpty() ? "mirror budget" : claim.reason);
        mirror.putInt("failures", claim.failures);
        return new ClaimResult(mirror, null);
    }

    static boolean reportCacheFallback(Context context, String json) {
        if (HookConfig.isStandaloneEmbedded() || json == null || json.isEmpty()) {
            return false;
        }
        Bundle extras = new Bundle();
        extras.putString("json", json);
        return sendDexkitFallback(context, ModuleIpcContract.ACTION_RECORD_DEXKIT_CACHE,
                extras);
    }

    static boolean sendDexkitFallback(Context context, String action, Bundle extras) {
        try {
            return ModuleIpcContract.sendModuleBroadcast(context, action, extras);
        } catch (Throwable throwable) {
            XpLog.i("ZaloPatch: DexKit fallback failed "
                    + throwable.getClass().getSimpleName());
            return false;
        }
    }

    static boolean cacheBinds(DexKitCache.Entry entry, HostIdentity host) {
        return DexKitCache.bindsTo(entry, host.versionCode, entry.codeDigest,
                host.lastUpdateTime, host.apkSize,
                DexKitZinstantFingerprint.QUERY_REVISION, DexKitCache.RESOLVER_FORMAT,
                BuildConfig.VERSION_CODE);
    }

    static HostIdentity hostIdentity(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(
                    HostPackages.target(context), 0);
            ApplicationInfo application = info.applicationInfo;
            if (application == null || application.sourceDir == null) {
                return null;
            }
            long versionCode = android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            String dexApkPath = RuntimeMode.resolveHostDexApkPath(context, application.sourceDir);
            long apkSize = resolveHostApkSize(application.sourceDir, dexApkPath);
            return new HostIdentity(versionCode, info.lastUpdateTime, dexApkPath,
                    apkSize, context.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    static long resolveHostApkSize(String pmSourceDir, String dexApkPath) {
        long installedSize = fileLength(pmSourceDir);
        return installedSize > 0L ? installedSize : fileLength(dexApkPath);
    }

    static long fileLength(String path) {
        try { long len = path == null || path.isEmpty() ? -1L : new File(path).length(); return len > 0L ? len : -1L; }
        catch (Throwable ignored) { return -1L; }
    }

    static CacheRead readCache(Context context, HostIdentity host) {
        if (HookConfig.isStandaloneEmbedded()) {
            CacheRead read = new CacheRead();
            String json = EmbeddedConfig.readDexKitCache(context);
            if (json != null && !json.isEmpty()) {
                try {
                    read.entry = DexKitCache.parse(json);
                } catch (Throwable ignored) {
                }
            }
            read.scanAllowed = true;
            read.scanFailures = 0;
            read.scanReason = "embedded";
            return read;
        }
        if (HostPackages.renamed(context)) return readProviderCache(context);
        if (HookConfig.hasAuthoritativeSnapshot()) {
            CacheRead mirror = readMirrorCache(host);
            if (!RuntimeMode.current().hasLspatchEvidence()
                    || (mirror != null && mirror.entry != null)) {
                return mirror;
            }
            CacheRead provider = readProviderCache(context);
            return provider != null ? provider : mirror;
        }
        CacheRead provider = readProviderCache(context);
        return provider != null ? provider : readMirrorCache(host);
    }

    static CacheRead readProviderCache(Context context) {
        try (Cursor cursor = context.getContentResolver().query(
                ModuleIpcContract.dexkitCacheUri(), null, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }
            CacheRead read = new CacheRead();
            int jsonIndex = cursor.getColumnIndex("json");
            int validIndex = cursor.getColumnIndex("valid");
            int allowedIndex = cursor.getColumnIndex("scan_allowed");
            int failuresIndex = cursor.getColumnIndex("scan_failures");
            int reasonIndex = cursor.getColumnIndex("scan_reason");
            String json = jsonIndex < 0 ? "" : cursor.getString(jsonIndex);
            boolean valid = validIndex >= 0 && cursor.getInt(validIndex) == 1;
            if (valid && json != null && !json.isEmpty()) {
                try {
                    read.entry = DexKitCache.parse(json);
                } catch (Throwable ignored) {
                }
            }
            read.scanAllowed = allowedIndex >= 0 && cursor.getInt(allowedIndex) == 1;
            read.scanFailures = failuresIndex < 0 ? 0 : cursor.getInt(failuresIndex);
            read.scanReason = reasonIndex < 0 ? "" : cursor.getString(reasonIndex);
            if (read.scanReason == null) {
                read.scanReason = "";
            }
            return read;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static CacheRead readMirrorCache(HostIdentity host) {
        try {
            if (host == null) {
                return null;
            }
            DexKitCache.Entry entry = DexKitMirror.readCacheEntry();
            DexKitMirror.Budget budget = DexKitMirror.readBudget();
            if (entry == null && budget == null) {
                return null;
            }
            String scope = mirrorScope(host);
            DexKitMirror.Claim claim = DexKitMirror.claimFromMirror(
                    budget, scope, System.currentTimeMillis());
            CacheRead read = new CacheRead();
            if (entry != null && DexKitMirror.mirrorBinds(entry, host.versionCode,
                    host.lastUpdateTime, host.apkSize,
                    DexKitZinstantFingerprint.QUERY_REVISION, DexKitCache.RESOLVER_FORMAT,
                    BuildConfig.VERSION_CODE)) {
                read.entry = entry;
            }
            read.scanAllowed = claim.allowed;
            read.scanFailures = claim.failures;
            read.scanReason = claim.reason;
            return read;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String mirrorScope(HostIdentity host) {
        return DexKitPilotPolicy.budgetScope(host.versionCode, host.lastUpdateTime,
                DexKitZinstantFingerprint.QUERY_REVISION, DexKitCache.RESOLVER_FORMAT,
                BuildConfig.VERSION_CODE);
    }

    static final class HostIdentity {
        final long versionCode;
        final long lastUpdateTime;
        final String sourceDir;
        final long apkSize;
        final ClassLoader loader;

        HostIdentity(long versionCode, long lastUpdateTime, String sourceDir, long apkSize,
                     ClassLoader loader) {
            this.versionCode = versionCode;
            this.lastUpdateTime = lastUpdateTime;
            this.sourceDir = sourceDir == null ? "" : sourceDir;
            this.apkSize = apkSize;
            this.loader = loader;
        }
    }

    static final class CacheRead {
        DexKitCache.Entry entry;
        boolean scanAllowed = true;
        int scanFailures;
        String scanReason = "";
    }
}
