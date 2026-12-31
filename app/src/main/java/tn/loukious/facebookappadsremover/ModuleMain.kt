package tn.loukious.facebookappadsremover

import android.app.Application
import android.content.Context
import tn.loukious.facebookappadsremover.core.AdSurface
import tn.loukious.facebookappadsremover.core.AdSurfacePolicy
import tn.loukious.facebookappadsremover.core.AdTargets
import tn.loukious.facebookappadsremover.core.Discovery
import tn.loukious.facebookappadsremover.core.L
import tn.loukious.facebookappadsremover.core.MethodCache
import tn.loukious.facebookappadsremover.core.PersistentDiagLog
import tn.loukious.facebookappadsremover.core.ProbeTargets
import tn.loukious.facebookappadsremover.core.Settings
import tn.loukious.facebookappadsremover.core.SessionBackup
import tn.loukious.facebookappadsremover.hooks.AccountHook
import tn.loukious.facebookappadsremover.hooks.ActivityListHook
import tn.loukious.facebookappadsremover.hooks.AdFilterHook
import tn.loukious.facebookappadsremover.hooks.MenuHideHook
import tn.loukious.facebookappadsremover.hooks.MenuResponseHook
import tn.loukious.facebookappadsremover.hooks.AdsOptOutHook
import tn.loukious.facebookappadsremover.hooks.AmoledThemeHook
import tn.loukious.facebookappadsremover.hooks.AutoRefreshHook
import tn.loukious.facebookappadsremover.hooks.BackgroundPlaybackHook
import tn.loukious.facebookappadsremover.hooks.CleanUrlHook
import tn.loukious.facebookappadsremover.hooks.ExternalBrowserHook
import tn.loukious.facebookappadsremover.hooks.ContextualDownloadHook
import tn.loukious.facebookappadsremover.hooks.DownloadHook
import tn.loukious.facebookappadsremover.hooks.DarkModeHook
import tn.loukious.facebookappadsremover.hooks.FeedGuardHook
import tn.loukious.facebookappadsremover.hooks.GameAdsHook
import tn.loukious.facebookappadsremover.hooks.HdrHook
import tn.loukious.facebookappadsremover.hooks.HideSeenStoryHook
import tn.loukious.facebookappadsremover.hooks.MarketplaceAdsHook
import tn.loukious.facebookappadsremover.hooks.NewsfeedFilterHook
import tn.loukious.facebookappadsremover.hooks.NavigationTabHook
import tn.loukious.facebookappadsremover.hooks.PrivacyHook
import tn.loukious.facebookappadsremover.hooks.ProfilePostsHook
import tn.loukious.facebookappadsremover.hooks.StoryFeedViewerHook
import tn.loukious.facebookappadsremover.hooks.StoriesTrayHook
import tn.loukious.facebookappadsremover.hooks.VideoResumeHook
import com.apppatcher.module.ModuleNativeLoader
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import org.luckypray.dexkit.DexKitBridge
import tn.loukious.facebookappadsremover.core.ProcessFilter
import java.io.File
import java.lang.reflect.Method
import kotlin.concurrent.thread

/**
 * Modern (libxposed API) module entry point.
 *
 * Rewrite of the original mod as a standalone LSPosed module targeting stock
 * com.facebook.katana.
 *
 * Facebook ships nearly all of its code in secondary dex archives that are
 * superpack-compressed inside the APK and only extracted/loaded at runtime
 * (data/dex/z-*.zip → split classloaders). Consequences:
 *
 *  1. onPackageReady fires BEFORE the secondary dex classloaders exist, so
 *     nothing beyond the bootstrap dex is hookable there.
 *  2. The secondary dex classes keep their real com.facebook.* names (only
 *     the bootstrap dex is name-obfuscated), so once the app is created we
 *     can resolve stable classes directly.
 *
 * Therefore: hook FacebookApplication.onCreate (its concrete class name
 * survives in the bootstrap dex) and run discovery after it completes.
 */
class ModuleMain : XposedModule() {

    companion object {
        const val TAG = "FacebookAppAdsRemover"
        const val FACEBOOK_PACKAGE = "com.facebook.katana"
        private const val APP_CLASS = "com.facebook.katana.app.FacebookApplication"

        /** Sau bao lâu thì quét lại các anchor quan trọng đang "absent". */
        private const val ABSENT_RETRY_MS = 6L * 60 * 60 * 1000

        /** Trạng thái trong tiến trình Facebook, đưa vào báo cáo chẩn đoán. */
        @Volatile var diagState: String = "chưa nạp module"
        @Volatile var diagProcess: String = "?"
        @Volatile var diagAppCreatedAt: Long = 0L
        /** Thăm dò dex phụ: bao nhiêu lớp ổn định đã resolve được. */
        @Volatile var diagProbe: String = "chưa thăm dò"
        /** Mục tiêu quảng cáo/nút tải tìm được hay chưa (v1.0.7). */
        @Volatile var diagTargets: String = "chưa quét"
        /** Lỗi gần nhất đáng kể (loại exception + ngữ cảnh), nếu có. */
        @Volatile var diagLastError: String? = null
    }

    private var processName: String? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        L.module = this
        processName = param.processName
        diagProcess = param.processName
        diagState = "module đã nạp, chờ Facebook khởi tạo"
        L.i(TAG, "Module loaded in process: ${param.processName}")
    }

    override fun onPackageLoaded(param: PackageLoadedParam) {
        L.i(TAG, "Package loaded: ${param.packageName} (first=${param.isFirstPackage})")
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage) return
        if (param.packageName != FACEBOOK_PACKAGE) return
        if (ProcessFilter.isSkipped(processName)) {
            L.i(TAG, "Skipping background process $processName — no UI to patch")
            return
        }

        L.i(TAG, "Facebook ready — hooking app onCreate")

        // Authentication preferences live in the bootstrap dex. Observe the
        // factory before onCreate can cache a ViewerContext; install() retries
        // this observer later if the class is not yet available.
        // v1.1.4: theo dõi phiên mặc định TẮT (A/B chuyển tài khoản).
        // Tắt thì không cài factory observer/getString/equals chút nào.
        // v1.4.1: khối này từng chạy TRƯỚC cổng tổng bên dưới, nên
        // installSessionSource hook thật vào LightSharedPreferencesImpl
        // (constructor + getString) dù module đã tắt — thêm điều kiện
        // công tắc tổng vào đây (cách ít xáo trộn hơn dời khối).
        if (Settings.sessionTrackingEnabledEarly(this) &&
            Settings.moduleEnabledEarly(this) == true
        ) {
            runCatching { AccountHook.installSessionSource(this, param.classLoader) }
                .onFailure { L.w(TAG, "early account store observer failed", it) }
        } else {
            L.i(TAG, "theo dõi phiên đăng nhập: TẮT (mặc định v1.1.4) — " +
                "không cài AccountHook, chuyển tài khoản không bị hook phiên chạm vào")
        }

        // v1.3.8: công tắc tổng — tắt thì không hook cả onCreate của
        // Facebook, onAppCreated cũng không chạy; mặc định BẬT.
        // v1.4.1: moduleEnabledEarly() trả Boolean? — null = không đọc
        // được cờ → fail-closed (coi như TẮT); đọc được mà khoá chưa có
        // thì BẬT (máy mới cài).
        val masterEnabledEarly = Settings.moduleEnabledEarly(this)
        if (masterEnabledEarly != true) {
            if (masterEnabledEarly == null) {
                L.w(TAG, "không đọc được cờ module.enabled, fail-closed — skipping Facebook hooks")
            } else {
                L.i(TAG, "Module disabled by master switch — skipping Facebook hooks")
            }
            return
        }

        val appClass = runCatching {
            Class.forName(APP_CLASS, false, param.classLoader)
        }.getOrNull()

        if (appClass == null) {
            L.e(TAG, "$APP_CLASS not found in bootstrap classloader — aborting")
            return
        }

        // onCreate is declared on the abstract parent (NonBlockingApp); the
        // concrete class inherits it. Walk up until we find the declaration.
        var cls: Class<*> = appClass
        var onCreate: Method? = null
        while (cls != Any::class.java) {
            onCreate = runCatching {
                cls.getDeclaredMethod("onCreate")
            }.getOrNull()
            if (onCreate != null) break
            cls = cls.superclass ?: break
        }

        if (onCreate == null) {
            L.e(TAG, "No onCreate declaration found on $APP_CLASS hierarchy — aborting")
            return
        }

        hook(onCreate).intercept(AppCreatedHooker)
        L.i(TAG, "Hooked ${onCreate.declaringClass.name}.onCreate")
    }

    /** Runs after FacebookApplication.onCreate: the secondary dexes are loaded. */
    object AppCreatedHooker : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val result = chain.proceed()
            val module = L.module
            val app = chain.thisObject
            if (module != null && app is Context) {
                try {
                    module.onAppCreated(app)
                } catch (t: Throwable) {
                    L.e(TAG, "onAppCreated failed", t)
                }
            }
            return result
        }
    }

    internal fun onAppCreated(context: Context) {
        diagAppCreatedAt = System.currentTimeMillis()
        diagState = "Facebook đã khởi tạo, đang chờ dex phụ / dò hook"
        // Log bền phải sẵn sàng trước mọi discovery/hook để không mất dòng nào.
        PersistentDiagLog.init(context)
        L.i(TAG, "App onCreate completed — running discovery")

        // Toggle source FIRST: the settings UI (module app) writes remote
        // preferences; every hook reads them through core.Settings.
        runCatching { Settings.init(this, context) }
            .onFailure { L.e(TAG, "Settings init failed — toggles fall back to defaults", it) }

        // v1.3.8: công tắc tổng (phòng thủ thêm cho điểm chặn ở
        // onPackageReady) — tắt thì không cài hook nào, không nạp libdexkit,
        // không dò/probe DexKit; mặc định BẬT.
        // v1.4.1: moduleEnabled() trả Boolean? — null = không đọc được cờ
        // → fail-closed (coi như TẮT).
        val masterEnabled = Settings.moduleEnabled()
        if (masterEnabled != true) {
            if (masterEnabled == null) {
                diagState = "không đọc được cờ module.enabled — fail-closed"
                L.w(TAG, "không đọc được cờ module.enabled, fail-closed — no hooks installed")
            } else {
                diagState = "module đã tắt theo công tắc"
                L.i(TAG, "Module disabled by master switch — no hooks installed")
            }
            return
        }

        // Morphe-style AMOLED theme. Framework seams are available as soon as
        // the app process exists; Facebook's own colour resolvers arrive with
        // the secondary dexes and are attached by the retry probe below.
        runCatching { AmoledThemeHook.installFramework(this, context) }
            .onFailure { L.e(TAG, "AMOLED framework hooks failed", it) }

        // Platform methods only, and Facebook may ask about the screen once and keep the
        // answer: these go in before any of its UI exists.
        runCatching { HdrHook.install(this) }
            .onFailure { L.e(TAG, "HDR hooks failed", it) }

        // v1.0.8: nạp libdexkit nhiều lớp dự phòng (loadLibrary như gốc,
        // findLibrary, nativeLibraryDir/APK module theo đường dẫn tuyệt
        // đối, trích xuất vào codeCache). Báo cáo v1.0.7 cho thấy chỉ
        // loadLibrary là không đủ trong tiến trình host ở bản gộp.
        // Without the native library every DexKitBridge.create() fails
        // and discovery can never run — say so in the report instead of
        // letting it look like a scan that found nothing.
        val nativeResult = ModuleNativeLoader.load(
            "dexkit",
            context,
            runCatching { moduleApplicationInfo }.getOrNull(),
        ) { message -> L.i(TAG, message) }
        if (nativeResult.ok) {
            L.i(TAG, "DexKit native library loaded")
        } else {
            diagLastError = "nạp libdexkit thất bại: ${nativeResult.detail}"
            L.e(TAG, "Failed to load dexkit native library")
        }

        probeStableClasses(context.classLoader)

        // M3: account capture needs no DexKit (ViewerContext is a stable
        // com.facebook.* class), but it only resolves once the secondary
        // dexes attach — so it rides the same retry cadence as the probe.
        // Per-account UI caches must not survive an account switch: Litho
        // recycles menu hosts/listeners, and a stale menu hit/cut could
        // hide or shift the new account's switcher row.
        // F2: đăng ký reset cache menu vô điều kiện (chỉ thêm listener
        // vào danh sách, không đọc store/không cài hook phiên). Khi
        // sessionTracking tắt, tín hiệu chính là root menu detach trong
        // MenuHideHook.watch; listener này chỉ bắn khi AccountHook chạy.
        AccountHook.onAccountChanged { MenuHideHook.resetForAccountChange() }
        if (Settings.sessionTrackingEnabled()) {
            AccountHook.init(context)
            L.i(TAG, "theo dõi phiên đăng nhập: BẬT theo công tắc — AccountHook sẽ cài")
        } else {
            L.i(TAG, "theo dõi phiên đăng nhập: TẮT — bỏ qua AccountHook.init/equals; " +
                "xuất phiên cần bật công tắc trong mục Tài khoản rồi khởi động lại Facebook")
        }

        // M4: media download — the quick-link overlay + activity tracker need
        // only the app context; the capture hook rides the discovery paths.
        // (Capture is throttled to ≤1 full pass/sec + params-class gating, so
        // the 46-method hook-all stays cheap on the UI thread.)
        DownloadHook.init(context)

        // Discovery now runs alongside the first activity. Count activity
        // starts before it can finish and install the playback hooks; a late
        // tracker would mistake that visible activity for a background app.
        runCatching { BackgroundPlaybackHook.init(context) }
            .onFailure { L.e(TAG, "Background-playback foreground tracker failed", it) }

        // Game ads: framework seams only (activity lifecycle closer, launch
        // blockers, JS-interface + script watchers) — they need no DexKit,
        // so they arm immediately and close the cold-start window before
        // discovery finds the bridge classes.
        runCatching { GameAdsHook.installEarly(this, context) }
            .onFailure { L.e(TAG, "Game-ads early arm failed", it) }

        // Privacy: FLAG_SECURE removal (per-activity lifecycle callbacks) and
        // the capture-detection block (boot-classloader hooks, no DexKit).
        // Both default OFF — see PrivacyHook for the mod evidence.
        if (context is Application) {
            runCatching { PrivacyHook.init(context) }
                .onFailure { L.e(TAG, "Privacy init failed", it) }
        }
        runCatching { PrivacyHook.install(this) }
            .onFailure { L.e(TAG, "Privacy hooks failed", it) }

        // Hide only selected top/bottom navigation icons, not the backing
        // navigation routes. Framework fallback is ready before FB inflates
        // the bar; stable TabBarContainerLayout callback is armed on the same
        // secondary-dex retry cadence as other Facebook-specific hooks.
        runCatching { NavigationTabHook.installFramework(this) }
            .onFailure { L.e(TAG, "Navigation tab framework hook failed", it) }

        // Activity list: framework-class observer on
        // Activity.startActivityForResult — no DexKit, installed at boot like
        // the mod's "Hook Start Activity" installer. Dump output is gated on
        // the navigation.activityList toggle inside the callback.
        runCatching { ActivityListHook.install(this) }
            .onFailure { L.e(TAG, "Activity-list hook failed", it) }

        // Clean URL: l.php unwrap on Activity.startActivity — same boot-time
        // framework-class family as the activity-list hook (mod:
        // O1EMPB7OWX4fymeZ5Qom, swFbclid gate). Toggle is read in-callback.
        runCatching { CleanUrlHook.install(this) }
            .onFailure { L.e(TAG, "Clean-URL hook failed", it) }

        runCatching { ExternalBrowserHook.install(this, context) }
            .onFailure { L.e(TAG, "External-browser hook failed", it) }

        // Session export/import (ShareAccounts port): the module app's buttons
        // drive this receiver; it copies FB's authentication/logged_in session
        // files through MediaStore Downloads.
        runCatching { SessionBackup.install(context) }
            .onFailure { L.e(TAG, "Session backup receiver failed", it) }

        // The secondary dexes are injected into the app classloader's
        // dexElements some time after onCreate (dextricks async init). Retry
        // the probe until all stable classes resolve, then run discovery.
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        // Keep probing for slow cold starts (e.g. the first launch after a
        // Facebook update re-extracts the secondary dex); discovery runs once.
        // v1.0.7: probe up to 15 minutes (was 4) and, on the final attempt,
        // run discovery even if not every stable class resolved — the old
        // schedule silently gave up for the whole session, leaving ads and
        // the download button dead with no trace in the report.
        val delays = longArrayOf(
            1000, 3000, 7000, 15000, 30000, 60000, 120000, 240000, 360000, 600000, 900000,
        )
        for ((index, d) in delays.withIndex()) {
            val isFinal = index == delays.lastIndex
            main.postDelayed({ probeAndMaybeDiscover(context, isFinal) }, d)
        }
        probeAndMaybeDiscover(context)
    }

    private var accountHookTried = false
    private var paramsHookTried = false
    private var clipboardHookTried = false
    private var darkActivityHookTried = false
    private var amoledResolversReady = false
    private var newsfeedUiFallbackReady = false
    private var menuHideReady = false
    private var menuResponseReady = false
    private var navigationTabNativeReady = false
    private var discoveryRan = false
    private var contextualRescanRan = false
    private var probeAttempts = 0

    private fun probeAndMaybeDiscover(context: Context, finalAttempt: Boolean = false) {
        val classLoader = context.classLoader ?: return
        if (!accountHookTried) {
            accountHookTried = if (Settings.sessionTrackingEnabled()) {
                AccountHook.install(this, classLoader)
            } else {
                true // tắt theo công tắc: không thử lại, không cài equals
            }
            if (accountHookTried && Settings.sessionTrackingEnabled()) {
                L.i(TAG, "Account capture hook installed")
            }
        }
        // Dark mode, stable-name arm: FbFragmentActivity.isDarkMode needs only
        // the secondary dexes to attach (same cadence as the account hook).
        if (!darkActivityHookTried) {
            darkActivityHookTried = DarkModeHook.installActivityHook(this, classLoader)
            if (darkActivityHookTried) L.i(TAG, "Dark-mode activity hook installed")
        }
        if (!amoledResolversReady) {
            amoledResolversReady = AmoledThemeHook.installFacebookResolvers(this, classLoader)
            if (amoledResolversReady) L.i(TAG, "AMOLED Facebook colour resolvers installed")
        }
        if (!newsfeedUiFallbackReady) {
            newsfeedUiFallbackReady = NewsfeedFilterHook.installUiFallback(this, classLoader)
        }
        if (!navigationTabNativeReady) {
            navigationTabNativeReady = NavigationTabHook.installNative(this, classLoader)
        }
        if (!menuHideReady) {
            menuHideReady = MenuHideHook.install(this, classLoader)
        }
        if (!menuResponseReady) {
            menuResponseReady = MenuResponseHook.install(this, classLoader)
        }
        // M4: video params capture — stable class name, needs only the
        // secondary dexes to attach (same cadence as the account hook).
        if (!paramsHookTried) {
            paramsHookTried = DownloadHook.installVideoParamsHook(this, classLoader)
            if (paramsHookTried) L.i(TAG, "Video params capture hook installed")
        }
        // M4: the mod's clipboard trigger for the qualities fetch — copying
        // any http(s) link (FB's "Copy link" on a video) opens the picker.
        // Framework class, installable immediately.
        if (!clipboardHookTried) {
            clipboardHookTried = DownloadHook.installClipboardHook(this)
        }
        probeAttempts++
        val foundCount = probeStableClasses(classLoader)
        val total = ProbeTargets.stableClasses.size
        diagProbe = "$foundCount/$total lớp ổn định (lần thăm dò $probeAttempts)"
        L.i(TAG, "Probe stable classes: $foundCount/$total (attempt $probeAttempts)")

        val current = Thread.currentThread().contextClassLoader
        if (current != null && current !== classLoader) {
            L.i(TAG, "Thread contextClassLoader: $current")
            probeStableClasses(current)
        }

        if (discoveryRan) return
        if (foundCount < total && !finalAttempt) {
            diagState = "đang chờ dex phụ: $foundCount/$total lớp ổn định"
            return
        }
        discoveryRan = true
        if (foundCount < total) {
            // Final probe (15 min): never die silently. DexKit scans dex
            // files directly, so discovery may still succeed; the
            // completeness gate in installAdFilters stops a partial scan
            // from caching "absent" sentinels.
            L.w(TAG, "Proceeding to discovery with only $foundCount/$total stable classes")
        }
        // Fast path: cached discovery results (same FB version) install in
        // ~1s. The full DexKit scan runs only on cache miss — during the
        // minutes-long scan no hooks exist, which is exactly when ads slip
        // through on every cold start without the cache.
        val storedSchema = MethodCache.cachedSchema(context)
        if (storedSchema != -1 && storedSchema != MethodCache.currentSchema()) {
            L.i(TAG, "cache purge v1.1.4: schema cũ=$storedSchema -> " +
                "${MethodCache.currentSchema()}, quét sạch discovery từ đầu như gốc " +
                "(quảng cáo có thể lọt trong lúc quét đầu)")
        }
        if (installFromCache(classLoader, context)) {
            return
        }
        // v1.3.8: cache trượt (thường do absent-retry tới hạn) thì cài tạm
        // hook từ cache cũ ngay, để quảng cáo không lọt trong vài phút quét
        // DexKit; quét xong runDiscovery cài lại bằng kết quả mới. Chỉ qua
        // được khi cache còn đúng phiên bản Facebook và schema — cache sai
        // phiên bản/thiếu khoá mới vẫn phải quét sạch như trước.
        val shieldInstalled = installFromCache(classLoader, context, ignoreAbsentRetry = true)
        if (shieldInstalled) {
            L.i(TAG, "Old-cache shield installed while the fresh scan runs")
        }
        // The scan must stay off the main thread: this path runs inside
        // Application.onCreate, and blocking it for the whole scan gets the
        // process killed for "failed to complete startup" before any hook
        // or cache write lands.
        diagState = if (shieldInstalled) {
            "đang quét DexKit (vài phút) — đã chặn tạm bằng cache cũ"
        } else {
            "đang quét DexKit (vài phút, quảng cáo có thể lọt qua)"
        }
        L.i(TAG, "No discovery cache — running full DexKit scan")
        thread(name = "FBAR-Discovery", isDaemon = true) {
            runCatching { runDiscovery(classLoader, context) }
                .onSuccess { outcome ->
                    // v1.0.7: report what discovery actually did. The old
                    // code overwrote every outcome — including "no dex
                    // source worked, nothing cached" — with a success
                    // message, which is how an empty cache hid behind
                    // "quét DexKit xong, hook đã cài".
                    diagState = outcome.summary
                    if (!outcome.hooksInstalled) {
                        // Rescan (e.g. absent-retry) failed before installing
                        // anything: fall back to the previous cache so this
                        // session still gets its hooks.
                        L.w(TAG, "Discovery installed nothing; falling back to cache if present")
                        if (installFromCache(classLoader, context, ignoreAbsentRetry = true)) {
                            diagState = outcome.summary + " — đã dùng lại cache cũ cho phiên này"
                        }
                    }
                }
                .onFailure {
                    diagState = "quét DexKit thất bại: ${it.javaClass.simpleName}"
                    diagLastError = "discovery: ${it.javaClass.simpleName}"
                    L.e(TAG, "Discovery thread failed", it)
                }
        }
    }

    /** Cache-hit path: resolve stored hook methods directly, no DexKit. */
    private fun installFromCache(
        classLoader: ClassLoader,
        context: Context,
        ignoreAbsentRetry: Boolean = false,
    ): Boolean {
        val methods = try {
            MethodCache.loadMethods(context, classLoader)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache read failed", t); null
        } ?: return false
        if (!ignoreAbsentRetry && MethodCache.absentRetryDue(context)) {
            // Absent critical anchors (feed ads / download) get a periodic
            // rescan instead of being locked forever; if that rescan fails,
            // the caller falls back to this cache for the session.
            L.i(TAG, "Absent-retry due — rescanning instead of trusting absent sentinels")
            return false
        }
        val runnableClass = try {
            MethodCache.loadClass(context, "feed.processNewStories")
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (runnableClass == null) return false
        val adsOptOutClass = try {
            MethodCache.loadClass(context, AdsOptOutHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        // A cache written before M2.6 lacks the ads-opt-out class; treat that
        // as a miss so the full scan re-runs and re-caches with the new key.
        if (adsOptOutClass == null) {
            L.i(TAG, "Discovery cache predates ads-opt-out hook — rescanning")
            return false
        }
        val playerClass = try {
            MethodCache.loadClass(context, DownloadHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        // Same for a pre-M4 cache: the player-container class is needed for
        // the download capture hook.
        if (playerClass == null) {
            L.i(TAG, "Discovery cache predates download hook — rescanning")
            return false
        }
        val mediaSetupClass = try {
            MethodCache.loadClass(context, DownloadHook.MEDIA_CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        // Same for a pre-M4b cache: the media-setup controller class.
        if (mediaSetupClass == null) {
            L.i(TAG, "Discovery cache predates media-setup hook — rescanning")
            return false
        }
        val contextualStoryState = try {
            MethodCache.loadClass(context, ContextualDownloadHook.STORY_CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        val contextualReelState = try {
            MethodCache.loadClass(context, ContextualDownloadHook.REEL_CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (contextualStoryState == null || contextualReelState == null) {
            L.i(TAG, "Discovery cache predates contextual downloader — rescanning")
            return false
        }
        // v1.1.0: nút tải story/reel stale hoặc absent KHÔNG còn chặn đường
        // cache-hit nữa. Hook quảng cáo cài ngay từ cache, riêng phần nút tải
        // quét targeted chạy nền (rescanContextualDownloads) — bản cũ trả
        // false ở đây nên mỗi lần quét lại nút tải là quảng cáo lọt vài phút,
        // và absent bị khoá tới 72 giờ khiến nút không bao giờ hiện.
        var downloadRescanNeeded = false
        if (ContextualDownloadHook.storyCacheNeedsRescan(contextualStoryState)) {
            L.i(TAG, "Contextual story cache stale/absent ($contextualStoryState) — " +
                "targeted rescan in background")
            downloadRescanNeeded = true
        }
        if (ContextualDownloadHook.reelCacheNeedsRescan(contextualReelState)) {
            L.i(TAG, "Contextual reel cache stale/absent — targeted rescan in background")
            downloadRescanNeeded = true
        }
        if (!ContextualDownloadHook.isReelAbsent(contextualReelState) &&
            methods[ContextualDownloadHook.REEL_CACHE_KEY]?.size != 4
        ) {
            L.i(TAG, "Contextual reel cache missing native-sidebar methods — targeted rescan")
            downloadRescanNeeded = true
        }
        // Same for a pre-M2.7 cache: the story-viewer render methods. The
        // class-map entry doubles as a discovery outcome sentinel — "absent"
        // means the anchor wasn't found on this FB build (no methods to
        // cache), which must NOT trigger a rescan on every launch.
        val storyViewerState = try {
            MethodCache.loadClass(context, StoryFeedViewerHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (storyViewerState == null) {
            L.i(TAG, "Discovery cache predates story-viewer hook — rescanning")
            return false
        }
        // Same for a pre-M2.8 cache: the hide-seen-story setup methods.
        val hideSeenState = try {
            MethodCache.loadClass(context, HideSeenStoryHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (hideSeenState == null) {
            L.i(TAG, "Discovery cache predates hide-seen-story hook — rescanning")
            return false
        }
        // Same for a pre-dark-mode cache: the theme getter methods.
        val darkState = try {
            MethodCache.loadClass(context, DarkModeHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (darkState == null) {
            L.i(TAG, "Discovery cache predates dark-mode hook — rescanning")
            return false
        }
        val amoledResolverState = try {
            MethodCache.loadClass(context, AmoledThemeHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (amoledResolverState == null) {
            L.i(TAG, "Discovery cache predates AMOLED view resolver — rescanning")
            return false
        }
        // Same for a pre-auto-refresh cache: the refresh blocker methods.
        val refreshState = try {
            MethodCache.loadClass(context, AutoRefreshHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (refreshState == null) {
            L.i(TAG, "Discovery cache predates auto-refresh hook — rescanning")
            return false
        }
        // Same for a pre-stories-tray cache: the addStoriesAdapter method.
        val trayState = try {
            MethodCache.loadClass(context, StoriesTrayHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (trayState == null) {
            L.i(TAG, "Discovery cache predates stories-tray hook — rescanning")
            return false
        }
        // v1.4.5: bai viet tren trang ca nhan (ProfilePostsHook).
        val profileState = try {
            MethodCache.loadClass(context, ProfilePostsHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (profileState == null) {
            L.i(TAG, "Discovery cache predates profile-posts hook — rescanning")
            return false
        }
        // Same for a pre-M5 cache: the player-controller class shared by the
        // video-resume and background-playback hooks.
        val videoPlayerState = try {
            MethodCache.loadClass(context, VideoResumeHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (videoPlayerState == null) {
            L.i(TAG, "Discovery cache predates video-playback hooks — rescanning")
            return false
        }
        val backgroundState = try {
            MethodCache.loadClass(context, BackgroundPlaybackHook.CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (backgroundState == null) {
            L.i(TAG, "Discovery cache predates background-playback hook — rescanning")
            return false
        }
        // Same for a pre-v1.10 cache: the DexKit-resolved player members (the
        // position getter and pause methods) must be cached too, or the
        // structural hooks silently degrade on the cache fast-path.
        val positionState = try {
            MethodCache.loadClass(context, VideoResumeHook.POSITION_CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (positionState == null) {
            L.i(TAG, "Discovery cache predates position-getter key — rescanning")
            return false
        }
        val pauseState = try {
            MethodCache.loadClass(context, BackgroundPlaybackHook.PAUSE_CACHE_KEY)
        } catch (t: Throwable) {
            L.w(TAG, "discovery cache class read failed", t); null
        }
        if (pauseState == null) {
            L.i(TAG, "Discovery cache predates pause-method key — rescanning")
            return false
        }
        // Same for the ported ad guards (marketplace, game ads, feed guard):
        // each caches its discovered classes in the
        // shared class map, so a cache written before a port lacks that
        // hook's entry.
        if (!MarketplaceAdsHook.cachePresent(context) ||
            !GameAdsHook.cachePresent(context) ||
            !FeedGuardHook.cachePresent(context)
        ) {
            L.i(TAG, "Discovery cache predates a ported ad guard — rescanning")
            return false
        }

        // F1: "retry" = lần quét trước lỗi, hẹn quét lại theo
        // absentRetryAt; cache cũ có retry mà chưa hẹn thì hẹn 6 giờ.
        fun isAbsentOrRetry(value: String?): Boolean =
            value == "absent" || value == "retry" || value?.startsWith("absent-") == true
        val retryStates = listOf(
            runnableClass, adsOptOutClass, playerClass, mediaSetupClass,
            storyViewerState, hideSeenState, darkState, amoledResolverState,
            refreshState, trayState, profileState, videoPlayerState, backgroundState,
            positionState, pauseState,
            runCatching { MethodCache.loadClass(context, MarketplaceAdsHook.CACHE_KEY) }.getOrNull(),
            runCatching { MethodCache.loadClass(context, GameAdsHook.CACHE_KEY) }.getOrNull(),
            runCatching { MethodCache.loadClass(context, FeedGuardHook.CACHE_KEY) }.getOrNull(),
        )
        if (retryStates.any { it == "retry" || it?.startsWith("retry:") == true } &&
            MethodCache.absentRetryAt(context) <= 0L
        ) {
            MethodCache.deferAbsentRetry(
                context, System.currentTimeMillis() + ABSENT_RETRY_MS)
        }
        L.i(TAG, "Discovery cache HIT: ${methods.size} target(s), installing without DexKit")
        val sectionErrors = mutableListOf<String>()
        try {
            AdFilterHook.init(context)
            val adHooksInstalled = AdFilterHook.install(this, AdTargets.all, methods)
            if (adHooksInstalled == 0) sectionErrors.add("chặn quảng cáo: 0 hook")
            runCatching {
                // The banner class set has its own prefs cache; bridge is only
                // needed when that cache is empty (first launch).
                if (AdFilterHook.installBannerScan(this, null, classLoader, context)) {
                    sectionErrors.add("banner: lỗi truy vấn")
                }
            }.onFailure {
                sectionErrors.add("banner: ${it.javaClass.simpleName}")
                L.e(TAG, "Banner scan failed", it)
            }
            if (!isAbsentOrRetry(runnableClass)) {
                runCatching {
                    NewsfeedFilterHook.init(context)
                    val feedReady = NewsfeedFilterHook.installCached(this, classLoader, runnableClass)
                    if (!feedReady) {
                        L.w(TAG, "Cached classic-feed hook invalid — rediscovering next FB start")
                        MethodCache.invalidateClass(context, "feed.processNewStories")
                    }
                }.onFailure {
                    sectionErrors.add("lọc bảng tin: ${it.javaClass.simpleName}")
                    L.e(TAG, "Newsfeed filter installation failed", it)
                }
            } else {
                L.i(TAG, "Newsfeed Runnable anchor not found on this build — skipping")
            }
            adsOptOutClass.takeIf { !isAbsentOrRetry(it) }?.let {
                runCatching {
                    AdsOptOutHook.installCached(this, classLoader, it)
                }.onFailure {
                    sectionErrors.add("ads-opt-out: ${it.javaClass.simpleName}")
                    L.e(TAG, "Ads opt-out installation failed", it)
                }
            }
            // Each guard isolated: one throwing must not abort the rest or
            // trigger a full rescan that double-hooks everything before it.
            runCatching { MarketplaceAdsHook.installFromCache(this, classLoader, context) }
                .onFailure {
                    sectionErrors.add("Marketplace: ${it.javaClass.simpleName}")
                    L.e(TAG, "Marketplace cache install failed", it)
                }
            runCatching { GameAdsHook.installFromCache(this, classLoader, context) }
                .onFailure {
                    sectionErrors.add("game: ${it.javaClass.simpleName}")
                    L.e(TAG, "Game-ads cache install failed", it)
                }
            runCatching { FeedGuardHook.installFromCache(this, classLoader, context) }
                .onFailure {
                    sectionErrors.add("FeedGuard: ${it.javaClass.simpleName}")
                    L.e(TAG, "FeedGuard cache install failed", it)
                }
            if (storyViewerState != "absent") {
                runCatching {
                    StoryFeedViewerHook.installCached(this, methods[StoryFeedViewerHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("story viewer: ${it.javaClass.simpleName}")
                    L.e(TAG, "Story viewer installation failed", it)
                }
            } else {
                L.i(TAG, "Story viewer anchor not found on this build — skipping")
            }
            if (hideSeenState != "absent") {
                runCatching {
                    HideSeenStoryHook.installCached(this, methods[HideSeenStoryHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("ẩn đã xem story: ${it.javaClass.simpleName}")
                    L.e(TAG, "Hide-seen-story installation failed", it)
                }
            } else {
                L.i(TAG, "Hide-seen-story anchor not found on this build — skipping")
            }
            if (darkState != "absent") {
                runCatching {
                    DarkModeHook.installCached(this, methods[DarkModeHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("ép tối: ${it.javaClass.simpleName}")
                    L.e(TAG, "Dark-mode installation failed", it)
                }
            } else {
                L.i(TAG, "Dark-mode anchor not found on this build — skipping")
            }
            if (amoledResolverState != "absent") {
                runCatching {
                    AmoledThemeHook.installViewResolverCached(
                        this, methods[AmoledThemeHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("AMOLED resolver: ${it.javaClass.simpleName}")
                    L.e(TAG, "AMOLED view resolver installation failed", it)
                }
            } else {
                L.i(TAG, "AMOLED view resolver not found on this build — skipping")
            }
            if (refreshState != "absent") {
                runCatching {
                    AutoRefreshHook.installCached(this, methods[AutoRefreshHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("chặn tự làm mới: ${it.javaClass.simpleName}")
                    L.e(TAG, "Auto-refresh installation failed", it)
                }
            } else {
                L.i(TAG, "Auto-refresh anchor not found on this build — skipping")
            }
            if (trayState != "absent") {
                runCatching {
                    StoriesTrayHook.installCached(this, methods[StoriesTrayHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("ẩn khay story: ${it.javaClass.simpleName}")
                    L.e(TAG, "Stories-tray installation failed", it)
                }
            } else {
                L.i(TAG, "Stories-tray anchor not found on this build — skipping")
            }
            if (profileState != "absent") {
                runCatching {
                    ProfilePostsHook.installCached(this, methods[ProfilePostsHook.CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("bài trang cá nhân: ${it.javaClass.simpleName}")
                    L.e(TAG, "Profile-posts installation failed", it)
                }
            } else {
                L.i(TAG, "Profile-posts anchor not found on this build — skipping")
            }
            playerClass.takeIf { !isAbsentOrRetry(it) }?.let {
                runCatching {
                    DownloadHook.installCached(this, classLoader, it)
                }.onFailure {
                    sectionErrors.add("nút tải player: ${it.javaClass.simpleName}")
                    L.e(TAG, "Download hook installation failed", it)
                }
            }
            mediaSetupClass.takeIf { !isAbsentOrRetry(it) }?.let {
                runCatching {
                    DownloadHook.installMediaSetupCached(this, classLoader, it)
                }.onFailure {
                    sectionErrors.add("nút tải media: ${it.javaClass.simpleName}")
                    L.e(TAG, "Media-setup hook installation failed", it)
                }
            }
            // Chỉ cài story từ cache khi đúng schema hiện tại; schema cũ để
            // quét targeted thay thế, tránh hook trùng builder hai thế hệ.
            if (contextualStoryState == ContextualDownloadHook.STORY_CACHE_VERSION) {
                val installed = runCatching {
                    ContextualDownloadHook.installStoryCached(
                        this, methods[ContextualDownloadHook.STORY_CACHE_KEY].orEmpty())
                }.onFailure {
                    sectionErrors.add("tải story: ${it.javaClass.simpleName}")
                    L.e(TAG, "Contextual story download installation failed", it)
                }
                    .getOrDefault(false)
                if (!installed) {
                    L.w(TAG, "Cached story hook incomplete; targeted rescan will retry")
                    downloadRescanNeeded = true
                }
            }
            if (!ContextualDownloadHook.isReelAbsent(contextualReelState) &&
                !ContextualDownloadHook.reelCacheNeedsRescan(contextualReelState)
            ) {
                val installed = runCatching {
                    ContextualDownloadHook.installReelsCached(
                        this,
                        classLoader,
                        methods[ContextualDownloadHook.REEL_CACHE_KEY].orEmpty(),
                        contextualReelState,
                    )
                }.onFailure {
                    sectionErrors.add("tải reel: ${it.javaClass.simpleName}")
                    L.e(TAG, "Contextual reel download installation failed", it)
                }
                    .getOrDefault(false)
                if (!installed) {
                    L.w(TAG, "Cached reel hook failed; targeted rescan will retry")
                    downloadRescanNeeded = true
                }
            }
            if (!isAbsentOrRetry(videoPlayerState)) {
                runCatching {
                    VideoResumeHook.init(context)
                    // Background playback first, then resume: the stale-seek
                    // clamp must run before the resume's seek observer (the
                    // mod registered them at default priority vs 10000).
                    if (!isAbsentOrRetry(backgroundState)) {
                        val cachedPauses = pauseState.takeIf { !isAbsentOrRetry(it) }
                            ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
                        BackgroundPlaybackHook.installCached(
                            this, classLoader, videoPlayerState, context, cachedPauses)
                    }
                    VideoResumeHook.installCached(
                        this, classLoader, videoPlayerState,
                        positionState.takeIf { !isAbsentOrRetry(it) })
                }.onFailure {
                    sectionErrors.add("phát video: ${it.javaClass.simpleName}")
                    L.e(TAG, "Video playback hooks installation failed", it)
                }
            } else {
                L.i(TAG, "Video player anchor not found on this build — skipping")
            }
            // Honest summary: which critical anchors the cache actually had.
            val adFound = AdTargets.all.count { !methods[it.key].isNullOrEmpty() }
            val feedFound = AdTargets.all.count {
                AdSurfacePolicy.targetSurfaces(it.key)?.contains(AdSurface.NEWS_FEED) == true &&
                    !methods[it.key].isNullOrEmpty()
            }
            val feedTotal = AdTargets.all.count {
                AdSurfacePolicy.targetSurfaces(it.key)?.contains(AdSurface.NEWS_FEED) == true
            }
            fun stateOf(value: String?): String = when {
                value == null -> "thiếu"
                value == "retry" || value.startsWith("retry:") -> "retry (hẹn quét lại)"
                value == "absent" || value.startsWith("absent-") -> "absent"
                else -> "có"
            }
            diagTargets = "quảng cáo $adFound/${AdTargets.all.size} mục tiêu " +
                "(bảng tin $feedFound/$feedTotal), lọc bảng tin=${stateOf(runnableClass)}, " +
                "ads-opt-out=${stateOf(adsOptOutClass)}, " +
                "nút tải: player=${stateOf(playerClass)}, media=${stateOf(mediaSetupClass)}, " +
                "story=${stateOf(contextualStoryState)}, " +
                "reel=${stateOf(contextualReelState)}" +
                if (downloadRescanNeeded) " (đang quét lại nút tải trong nền)" else ""
            diagState = if (sectionErrors.isEmpty()) {
                "hook đã cài từ cache dò"
            } else {
                "hook cài từ cache nhưng có phần lỗi: ${sectionErrors.joinToString(", ")}"
            }
            L.i(TAG, "Cache-hit install: $diagTargets; errors=$sectionErrors")
            L.i(TAG, "Hooks installed from cache")
            if (downloadRescanNeeded && !contextualRescanRan) {
                contextualRescanRan = true
                thread(name = "FBAR-ContextualRescan", isDaemon = true) {
                    rescanContextualDownloads(classLoader, context)
                }
            }
            return true
        } catch (t: Throwable) {
            diagLastError = "cài từ cache: ${t.javaClass.simpleName}"
            L.e(TAG, "Cache install failed — falling back to full discovery", t)
            return false
        }
    }

    /** Sanity probe: stable (non-obfuscated) classes resolvable directly. */
    private fun probeStableClasses(classLoader: ClassLoader?): Int {
        if (classLoader == null) return 0
        var found = 0
        for (name in ProbeTargets.stableClasses) {
            val ok = runCatching { Class.forName(name, false, classLoader) }.isSuccess
            if (ok) found++
            L.i(TAG, "STABLE_CLASS $name -> ${if (ok) "FOUND" else "NOT_FOUND"}")
        }
        return found
    }

    /** Kết quả một lần discovery, để trạng thái chẩn đoán nói đúng sự thật. */
    private data class DiscoveryOutcome(val summary: String, val hooksInstalled: Boolean)

    /**
     * Mở DexKitBridge trên nguồn dex đầu tiên dò được mục tiêu thăm dò.
     * Dùng chung cho quét toàn bộ và quét targeted nút tải (v1.1.0).
     * Trả về (bridge, nhãn nguồn, danh sách nguồn đã thử); bridge null nếu
     * không nguồn nào dùng được. Caller chịu trách nhiệm close bridge.
     */
    private fun openDexBridge(
        classLoader: ClassLoader,
        context: Context?,
    ): Triple<DexKitBridge?, String, List<String>> {
        val discovery = Discovery()
        // Scan sources in order until one yields resolvable targets. The
        // extracted secondary dex archive is preferred when fresh, but it is
        // only regenerated lazily after an app update — an archive older than
        // the installed APK may hold the previous version's class names,
        // whose methods resolve against nothing. The installed APK is always
        // current but its secondary dex is superpack-compressed, so probe
        // targets usually do not resolve from it either.
        // v1.1.4: quay đúng hai nguồn như gốc — archive dex phụ MỚI + APK
        // Facebook. Archive cũ (v1.0.7 thêm làm phương án cuối) bị bỏ hẳn:
        // probe qua không đảm bảo mọi method đều đúng, và cache/method sai
        // từ dex cũ là nghi phạm làm lỗi dai qua nhiều bản sửa.
        val archives = findSecondaryDexZips(context)
        val staleCount = archives.count { !it.second }
        if (staleCount > 0) {
            L.i(TAG, "discovery sources: bỏ qua $staleCount archive dex phụ cũ (v1.1.4, như gốc)")
        }
        val sources = buildList {
            archives.filter { it.second }.take(3)
                .forEach { add("dex phụ mới ${it.first.name}" to it.first.absolutePath) }
            context?.applicationInfo?.sourceDir?.let { add("APK Facebook" to it) }
        }.distinctBy { it.second }

        val tried = mutableListOf<String>()
        for ((label, src) in sources) {
            val candidate = runCatching { DexKitBridge.create(src) }
                .onFailure {
                    diagLastError = "DexKitBridge.create($label): ${it.javaClass.simpleName}"
                    L.e(TAG, "DexKit bridge create failed for $label", it)
                }
                .getOrNull()
            if (candidate == null) {
                tried.add("$label: không mở được")
                continue
            }
            val reports = discovery.discover(candidate, classLoader, ProbeTargets.all)
            val ok = reports.count { it.status == Discovery.Status.FOUND }
            val statuses = reports.joinToString(", ") { "${it.key}=${it.status}" }
            L.i(TAG, "DexKit source $label: probe $ok/${reports.size} ($statuses)")
            tried.add("$label: thăm dò $ok/${reports.size}")
            if (ok > 0) {
                return Triple(candidate, label, tried)
            }
            candidate.close()
        }
        return Triple(null, "", tried)
    }

    /**
     * v1.1.0: quét targeted riêng nút tải story/reel trong nền, sau khi hook
     * quảng cáo đã cài từ cache. Cài hook ngay khi dò được và cập nhật riêng
     * hai mục cache nút tải; absent ghi kèm mốc thử lại 30 phút (v1.1.3).
     */
    private fun rescanContextualDownloads(classLoader: ClassLoader, context: Context) {
        runCatching {
            L.i(TAG, "Contextual download targeted rescan started")
            val (bridge, source, tried) = openDexBridge(classLoader, context)
            if (bridge == null) {
                L.w(TAG, "Contextual rescan: no usable dex source (tried: $tried)")
                diagLastError = "quét lại nút tải: không nguồn dex nào dùng được"
                return
            }
            try {
                val result = ContextualDownloadHook.install(this, bridge, classLoader)
                val storyState = if (result.storyMethods != null) {
                    ContextualDownloadHook.STORY_CACHE_VERSION
                } else {
                    ContextualDownloadHook.storyDiscoveryFailedEntry()
                }
                val reelState = result.reelMetadata
                    ?: ContextualDownloadHook.reelDiscoveryFailedEntry()
                val stored = MethodCache.updateContextual(
                    context,
                    ContextualDownloadHook.STORY_CACHE_KEY,
                    result.storyMethods,
                    storyState,
                    ContextualDownloadHook.REEL_CACHE_KEY,
                    result.reelMethods,
                    reelState,
                )
                val storyText = if (result.storyMethods != null) "có" else "absent (thử lại sau 30 phút)"
                val reelText = if (result.reelMetadata != null) "có" else "absent (thử lại sau 30 phút)"
                diagTargets = diagTargets
                    .replace(" (đang quét lại nút tải trong nền)", "") +
                    " | quét lại nút tải ($source): story=$storyText, reel=$reelText" +
                    if (stored) "" else ", cache CHƯA ghi được"
                L.i(TAG, "Contextual download targeted rescan done: story=$storyText " +
                    "reel=$reelText stored=$stored source=$source")
            } finally {
                bridge.close()
            }
        }.onFailure {
            diagLastError = "quét lại nút tải: ${it.javaClass.simpleName}"
            L.e(TAG, "Contextual download targeted rescan failed", it)
        }
    }

    /** M1+M2: run probe + ad-filter targets through discovery, then install hooks. */
    private fun runDiscovery(classLoader: ClassLoader, context: Context?): DiscoveryOutcome {
        val (bridge, bridgeSource, tried) = openDexBridge(classLoader, context)
        if (bridge == null) {
            // F10: quét lại thất bại thì đẩy hẹn absent-retry thêm 6 giờ
            // (nếu có cache cũ), không quét toàn bộ mỗi lần mở.
            if (context != null) {
                MethodCache.deferAbsentRetry(
                    context, System.currentTimeMillis() + ABSENT_RETRY_MS)
            }
            val summary = "quét DexKit thất bại: không nguồn dex nào dò được mục tiêu " +
                "(${tried.joinToString("; ").ifEmpty { "không có nguồn dex" }}); " +
                "chưa cài hook, sẽ thử lại sau"
            diagTargets = "chưa tìm được mục tiêu nào (nguồn dex không dùng được)"
            L.e(TAG, "No dex source produced resolvable targets (tried: $tried)")
            return DiscoveryOutcome(summary, hooksInstalled = false)
        }

        return try {
            // M2: ad/feed filters (ported from the original mod's hook map).
            if (context != null) {
                val summary = installAdFilters(bridge, classLoader, context)
                DiscoveryOutcome("$summary (nguồn: $bridgeSource)", hooksInstalled = true)
            } else {
                DiscoveryOutcome("quét DexKit bỏ qua: không có context", hooksInstalled = false)
            }
        } catch (t: Throwable) {
            diagLastError = "discovery: ${t.javaClass.simpleName}"
            if (context != null) {
                MethodCache.deferAbsentRetry(
                    context, System.currentTimeMillis() + ABSENT_RETRY_MS)
            }
            L.e(TAG, "Discovery failed", t)
            // installAdFilters isolates its sections; reaching here means a
            // partial install may already exist, so do not fall back to the
            // cache and double-hook.
            DiscoveryOutcome(
                "quét DexKit lỗi giữa chừng: ${t.javaClass.simpleName} (hook có thể đã cài một phần)",
                hooksInstalled = true,
            )
        } finally {
            bridge.close()
        }
    }

    /**
     * Discovers and installs the M2 ad-filter hooks (feed + video + banner).
     * Returns an honest summary for the diagnostics state. Every section is
     * isolated: one failing hook family must not abort the rest or swallow
     * the cache write (the old outer try/catch did both, then the caller
     * reported success over an empty cache).
     */
    private fun installAdFilters(bridge: DexKitBridge, classLoader: ClassLoader, context: Context): String {
        val sectionErrors = mutableListOf<String>()
        fun section(name: String, block: () -> Unit) {
            runCatching(block).onFailure {
                sectionErrors.add("$name: ${it.javaClass.simpleName}")
                diagLastError = "$name: ${it.javaClass.simpleName}"
                L.e(TAG, "Section failed: $name", it)
            }
        }
        run {
            section("khởi tạo chặn quảng cáo") { AdFilterHook.init(context) }

            val discovery = Discovery()
            val targets = AdTargets.all
            val reports = discovery.discover(bridge, classLoader, targets)
            val methods = reports
                .filter { it.status == Discovery.Status.FOUND }
                .associate { it.key to it.methods }
            val adFound = reports.count { it.status == Discovery.Status.FOUND }
            val adNotFound = reports.count { it.status == Discovery.Status.NOT_FOUND }
            val adNotUnique = reports.count { it.status == Discovery.Status.NOT_UNIQUE }
            val adQueryFailed = reports.count { it.status == Discovery.Status.QUERY_FAILED }
            val feedReports = reports.filter {
                AdSurfacePolicy.targetSurfaces(it.key)?.contains(AdSurface.NEWS_FEED) == true
            }
            val feedFound = feedReports.count { it.status == Discovery.Status.FOUND }
            L.i(TAG, "Ad target discovery: found=$adFound/${targets.size} " +
                "feed=$feedFound/${feedReports.size} notFound=$adNotFound " +
                "notUnique=$adNotUnique queryFailed=$adQueryFailed")
            // A scan is only trusted to record "absent" sentinels when it
            // actually ran to completion on a usable dex: at least one ad
            // target resolved and no query blew up. Otherwise the cache
            // stays empty and the next Facebook start rescans, instead of
            // one bad scan disabling ads/download forever.
            val scanComplete = adFound > 0 && adQueryFailed == 0
            var adHooksInstalled = 0
            section("cài hook quảng cáo") {
                adHooksInstalled = AdFilterHook.install(this, targets, methods)
            }
            if (adHooksInstalled == 0) sectionErrors.add("chặn quảng cáo: 0 hook đã cài")

            var bannerFailed = false
            section("quét banner") {
                bannerFailed = AdFilterHook.installBannerScan(this, bridge, classLoader, context)
            }
            // F1: section nào ném lỗi khi quét/cài thì ghi "retry" + hẹn
            // absentRetryAt 6 giờ, không ghi "absent" vĩnh viễn. Chỉ quét
            // xong mà rỗng (NOT_FOUND) mới là "absent".
            val failedSections = mutableSetOf<String>()
            fun markFailed(name: String, label: String, failure: Throwable) {
                failedSections.add(name)
                sectionErrors.add("$label: ${failure.javaClass.simpleName}")
                L.e(TAG, "$label installation failed", failure)
            }

            // M2.5: newsfeed content filter (mod's content-filter installer,
            // category-based row removal on the processNewStories Runnable).
            var runnableClass: String? = null
            runCatching {
                NewsfeedFilterHook.init(context)
                runnableClass = NewsfeedFilterHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("newsfeed", "lọc bảng tin", it) }

            // M2.6: ads-opt-out spoof (mod's EQRQ hook #1, X.1wO.A03 →
            // Boolean.TRUE): makes FB itself believe an ad-free session is
            // active, so sponsored content — incl. story-tray ads — is never
            // served.
            var adsOptOutClass: String? = null
            runCatching {
                adsOptOutClass = AdsOptOutHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("adsOptOut", "ads-opt-out", it) }

            // M2.7: stories-in-feed viewer render block (mod's N38Ias3
            // callback, X.91I.A17 → null), gated on the stories-in-feed
            // toggle (mod: Story24hInNewsFeed) — same pref as the feed
            // filter's MULTI_FB_STORIES_TRAY category.
            var storyViewerMethods: List<Method>? = null
            runCatching {
                storyViewerMethods = StoryFeedViewerHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("storyViewer", "story viewer", it) }

            // M2.8: hide-seen-story block (mod's edEtjRgj callback, X.AI9.A0F
            // → null), gated on the mod's hideSeenStory toggle. X.AI9 =
            // StoryViewerFragment (real name survives via
            // __redex_internal_original_name); the anchor literal sits inside
            // the hooked setup method itself.
            var hideSeenMethods: List<Method>? = null
            runCatching {
                hideSeenMethods = HideSeenStoryHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("hideSeen", "ẩn đã xem story", it) }

            // Dark mode, theme-manager arm (mod's hzCa installer on
            // X.1XO.A04 → ThemePreferences.isDarkMode forced true).
            var darkMethods: List<Method>? = null
            runCatching {
                darkMethods = DarkModeHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("dark", "ép tối", it) }

            // Morphe AMOLED route 1: discover the obfuscated FDS resolver
            // reached by ordinary Android Views from stable FdsColorScheme.
            var amoledResolverMethods: List<Method>? = null
            runCatching {
                amoledResolverMethods =
                    AmoledThemeHook.discoverViewResolver(this, bridge, classLoader)
            }.onFailure { markFailed("amoled", "AMOLED resolver", it) }

            // M2.9: News Feed auto-refresh block (mod's AdjzonOq installer on
            // the four refresh trigger methods, gated on swNewsFeedAutoReload —
            // each blocker skips the original entirely).
            var autoRefreshMethods: List<Method>? = null
            runCatching {
                autoRefreshMethods = AutoRefreshHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("refresh", "chặn tự làm mới", it) }

            // M2.10: stories-tray hide (mod's JvXX installer nulling
            // X.2dd.addStoriesAdapter so the tray adapter never joins the
            // feed's adapter list), gated on the hideTagStory toggle.
            var trayMethods: List<Method>? = null
            runCatching {
                trayMethods = StoriesTrayHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("tray", "ẩn khay story", it) }

            // v1.4.5: quang cao/bai AI tren trang ca nhan (goc 2cf1d73).
            var profileMethods: List<Method>? = null
            runCatching {
                profileMethods = ProfilePostsHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("profile", "bài trang cá nhân", it) }

            // M4: media download capture hook (mod's oRfibdnyvv3dEUIoNSY0$Hk8o
            // installer on the RichVideoPlayer container).
            var playerClass: String? = null
            runCatching {
                playerClass = DownloadHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("player", "nút tải player", it) }

            // M4b: 576-renamed capture site — the video-setup controller that
            // BUILDS the {GraphQLMedia=…, NeedCenteringKey=…} map the mod's
            // callback regexed (C90164w8 in 576.0.0.42.73).
            var mediaSetupClass: String? = null
            runCatching {
                mediaSetupClass = DownloadHook.installMediaSetup(this, bridge, classLoader)
            }.onFailure { markFailed("media", "nút tải media", it) }

            // Morphe-style native download actions. Stories reuse Facebook's
            // Save row; reels append a real button to Facebook's own sidebar.
            var contextualDownloads: ContextualDownloadHook.Result? = null
            runCatching {
                contextualDownloads = ContextualDownloadHook.install(this, bridge, classLoader)
            }.onFailure { markFailed("contextual", "nút tải story/reel", it) }

            // M5: video playback trio, resume + background arms (mod:
            // qV2f0EclUxE76gtr3YEb + nlYTzRDfkAYF5jojqBcx). Both hook the
            // same player controller (X.4Qc = FbGrootPlayer, found via the
            // "FbGrootPlayer.pause" quicklog literal); the floating player
            // (kRbFm7USGDhCvFgJ8BvY) is deferred — see the feature matrix.
            // Background installs first so its Dz2 clamp runs before the
            // resume observer (mod priority: default vs 10000).
            var videoPlayerClass: String? = null
            var videoCtlFound = false
            var backgroundInstalled = false
            var positionName: String? = null
            var pauseNames: List<String> = emptyList()
            runCatching {
                VideoResumeHook.init(context)
                val ctl = VideoResumeHook.findPlayerClass(bridge)
                if (ctl != null) {
                    videoCtlFound = true
                    // DexKit-resolved player members (names rotate per release,
                    // so they're cached alongside the class name).
                    positionName = VideoResumeHook.findPositionGetter(bridge, ctl)
                    pauseNames = VideoResumeHook.findPauseMethods(bridge, ctl)
                    backgroundInstalled =
                        BackgroundPlaybackHook.install(this, classLoader, ctl, context, pauseNames)
                    if (VideoResumeHook.hookPlayerClass(this, classLoader, ctl, positionName)) {
                        videoPlayerClass = ctl
                    }
                }
            }.onFailure { markFailed("video", "phát video", it) }

            // Ported ad guards from the pre-rewrite module: marketplace ads,
            // game ads/rewards, and the CSR-experiment feed filter. Each owns discovery +
            // install and returns its class-map entry for the shared
            // discovery cache.
            var marketplaceCacheEntry = "retry"
            section("Marketplace") {
                marketplaceCacheEntry =
                    MarketplaceAdsHook.installAndCache(this, bridge, classLoader, context)
            }
            var gameAdsCacheEntry = "retry"
            section("quảng cáo game") {
                gameAdsCacheEntry =
                    GameAdsHook.installAndCache(this, bridge, classLoader, context)
            }
            var feedGuardCacheEntry = "retry"
            section("FeedGuard") {
                feedGuardCacheEntry =
                    FeedGuardHook.installAndCache(this, bridge, classLoader, context)
            }

            // F1: entry cache theo ba trạng thái found/absent-thật/retry.
            fun methodEntry(found: Boolean, failed: Boolean): String = when {
                found -> "cached"
                failed -> "retry"
                else -> "absent"
            }
            fun classEntry(value: String?, failed: Boolean): String =
                value ?: if (failed) "retry" else "absent"
            val storyViewerFailed = "storyViewer" in failedSections ||
                StoryFeedViewerHook.lastDiscoveryFailed
            val hideSeenFailed = "hideSeen" in failedSections ||
                HideSeenStoryHook.lastDiscoveryFailed
            val darkFailed = "dark" in failedSections || DarkModeHook.lastDiscoveryFailed
            val amoledFailed = "amoled" in failedSections || amoledResolverMethods == null
            val refreshFailed = "refresh" in failedSections ||
                AutoRefreshHook.lastDiscoveryFailed
            val trayFailed = "tray" in failedSections || StoriesTrayHook.lastDiscoveryFailed
            val profileFailed = "profile" in failedSections || ProfilePostsHook.lastDiscoveryFailed
            val videoFailed = "video" in failedSections ||
                VideoResumeHook.lastPlayerDiscoveryFailed ||
                (videoCtlFound && videoPlayerClass == null)
            // Mọi anchor absent/retry/incomplete đều hẹn quét lại 6 giờ,
            // không riêng nhóm critical cũ (F1).
            val criticalAbsent = listOfNotNull(
                "lọc bảng tin".takeIf { runnableClass == null },
                "ads-opt-out".takeIf { adsOptOutClass == null },
                "story viewer".takeIf { storyViewerMethods == null },
                "ẩn đã xem story".takeIf { hideSeenMethods == null },
                "ép tối".takeIf { darkMethods == null },
                "AMOLED resolver".takeIf { amoledResolverMethods == null },
                "chặn tự làm mới".takeIf {
                    autoRefreshMethods == null || AutoRefreshHook.lastDiscoveryIncomplete
                },
                "ẩn khay story".takeIf {
                    trayMethods == null || StoriesTrayHook.lastDiscoveryIncomplete
                },
                "bài trang cá nhân".takeIf {
                    profileMethods == null || ProfilePostsHook.lastDiscoveryIncomplete
                },
                "nút tải (player)".takeIf { playerClass == null },
                "nút tải (media)".takeIf { mediaSetupClass == null },
                "tải story".takeIf { contextualDownloads?.storyMethods == null },
                "tải reel".takeIf { contextualDownloads?.reelMetadata == null },
                "phát video".takeIf { videoPlayerClass == null },
                "phát nền".takeIf { videoCtlFound && !backgroundInstalled },
                "vị trí video".takeIf { videoCtlFound && positionName == null },
                "pause video".takeIf { videoCtlFound && pauseNames.isEmpty() },
                "banner".takeIf { bannerFailed },
                "FeedGuard".takeIf {
                    feedGuardCacheEntry == "absent" || feedGuardCacheEntry.startsWith("retry")
                },
                "Marketplace".takeIf {
                    marketplaceCacheEntry == "absent" || marketplaceCacheEntry.startsWith("retry")
                },
                "game".takeIf {
                    gameAdsCacheEntry == "absent" || gameAdsCacheEntry.startsWith("retry")
                },
            )
            diagTargets = "quảng cáo $adFound/${targets.size} mục tiêu " +
                "(bảng tin $feedFound/${feedReports.size}, không tìm thấy $adNotFound, " +
                "trùng $adNotUnique, lỗi truy vấn $adQueryFailed), " +
                "hook quảng cáo đã cài $adHooksInstalled, " +
                if (criticalAbsent.isEmpty()) "các anchor: có đủ"
                else "chưa có: ${criticalAbsent.joinToString(", ")}"

            // Cache everything so the next launch of this FB version skips the
            // minutes-long DexKit scan and installs hooks in ~1s — but only
            // when the scan completed (see scanComplete). An incomplete scan
            // leaves the cache empty so the next start rescans instead of
            // trusting absent sentinels recorded from a partial dex.
            var cacheStored = false
            if (scanComplete) {
                val absentRetryAt = if (criticalAbsent.isNotEmpty() || adNotFound > 0 ||
                    adNotUnique > 0 || bannerFailed || sectionErrors.isNotEmpty()
                ) {
                    System.currentTimeMillis() + ABSENT_RETRY_MS
                } else 0L
                if (absentRetryAt > 0L) {
                    L.i(TAG, "Discovery cache absent-retry scheduled in ${ABSENT_RETRY_MS / 3_600_000L}h " +
                        "(critical absent: $criticalAbsent, ad notFound=$adNotFound)")
                }
                runCatching {
                    cacheStored = MethodCache.store(
                    context,
                    methods + buildMap {
                        storyViewerMethods?.let { put(StoryFeedViewerHook.CACHE_KEY, it) }
                        hideSeenMethods?.let { put(HideSeenStoryHook.CACHE_KEY, it) }
                        darkMethods?.let { put(DarkModeHook.CACHE_KEY, it) }
                        amoledResolverMethods?.let { put(AmoledThemeHook.CACHE_KEY, it) }
                        autoRefreshMethods?.let { put(AutoRefreshHook.CACHE_KEY, it) }
                        trayMethods?.let { put(StoriesTrayHook.CACHE_KEY, it) }
                        profileMethods?.let { put(ProfilePostsHook.CACHE_KEY, it) }
                        contextualDownloads?.storyMethods?.let {
                            put(ContextualDownloadHook.STORY_CACHE_KEY, it)
                        }
                        contextualDownloads?.reelMethods?.let {
                            put(ContextualDownloadHook.REEL_CACHE_KEY, it)
                        }
                    },
                    buildMap {
                        // These four are required on the cache-hit path, so a
                        // NOT_FOUND anchor needs the "absent" sentinel too:
                        // without it every launch is a miss and rescans.
                        put("feed.processNewStories", classEntry(runnableClass,
                            "newsfeed" in failedSections || NewsfeedFilterHook.lastDiscoveryFailed))
                        put(AdsOptOutHook.CACHE_KEY, classEntry(adsOptOutClass, "adsOptOut" in failedSections))
                        put(DownloadHook.CACHE_KEY, classEntry(playerClass,
                            "player" in failedSections || DownloadHook.lastPlayerDiscoveryFailed))
                        put(DownloadHook.MEDIA_CACHE_KEY, classEntry(mediaSetupClass,
                            "media" in failedSections || DownloadHook.lastMediaDiscoveryFailed))
                        put(
                            ContextualDownloadHook.STORY_CACHE_KEY,
                            if (contextualDownloads?.storyMethods != null)
                                ContextualDownloadHook.STORY_CACHE_VERSION
                            else ContextualDownloadHook.storyDiscoveryFailedEntry(),
                        )
                        put(
                            ContextualDownloadHook.REEL_CACHE_KEY,
                            contextualDownloads?.reelMetadata
                                ?: ContextualDownloadHook.reelDiscoveryFailedEntry(),
                        )
                        videoPlayerClass?.let { put(VideoResumeHook.CACHE_KEY, it) }
                        // "absent" records a NOT_FOUND anchor so later launches
                        // skip the hook instead of rescanning forever.
                        put(StoryFeedViewerHook.CACHE_KEY, methodEntry(storyViewerMethods != null, storyViewerFailed))
                        put(HideSeenStoryHook.CACHE_KEY, methodEntry(hideSeenMethods != null, hideSeenFailed))
                        put(DarkModeHook.CACHE_KEY, methodEntry(darkMethods != null, darkFailed))
                        put(AmoledThemeHook.CACHE_KEY,
                            methodEntry(amoledResolverMethods != null, amoledFailed))
                        put(AutoRefreshHook.CACHE_KEY, methodEntry(autoRefreshMethods != null, refreshFailed))
                        put(StoriesTrayHook.CACHE_KEY, methodEntry(trayMethods != null, trayFailed))
                        put(ProfilePostsHook.CACHE_KEY, methodEntry(profileMethods != null, profileFailed))
                        // The resume key holds the class NAME (like the
                        // download keys above); "absent" doubles as sentinel.
                        if (videoPlayerClass == null) {
                            put(VideoResumeHook.CACHE_KEY,
                                if (videoFailed) "retry" else "absent")
                        }
                        put(BackgroundPlaybackHook.CACHE_KEY, when {
                            backgroundInstalled -> "cached"
                            videoCtlFound || videoFailed -> "retry"
                            else -> "absent"
                        })
                        // DexKit-resolved player members; "absent" keeps a
                        // failed resolution from forcing a rescan every launch.
                        put(VideoResumeHook.POSITION_CACHE_KEY, positionName
                            ?: if (VideoResumeHook.lastPositionDiscoveryFailed ||
                                "video" in failedSections) "retry" else "absent")
                        put(BackgroundPlaybackHook.PAUSE_CACHE_KEY,
                            pauseNames.joinToString(",").ifEmpty {
                                if (VideoResumeHook.lastPauseDiscoveryFailed ||
                                    "video" in failedSections) "retry" else "absent"
                            })
                        // Ported ad guards: role-prefixed class CSVs (or the
                        // "absent" sentinel — see each hook's installAndCache).
                        put(MarketplaceAdsHook.CACHE_KEY, marketplaceCacheEntry)
                        put(GameAdsHook.CACHE_KEY, gameAdsCacheEntry)
                        put(FeedGuardHook.CACHE_KEY, feedGuardCacheEntry)
                    },
                        absentRetryAt,
                    )
                }.onFailure {
                    sectionErrors.add("ghi cache: ${it.javaClass.simpleName}")
                    L.w(TAG, "Failed to cache discovery results", it)
                }
            } else {
                // F10: chưa hoàn tất thì không ghi cache mới, nhưng đẩy
                // hẹn của cache cũ thêm 6 giờ để không quét toàn bộ mỗi
                // lần mở (cache cũ vẫn cài hook cho phiên này ở caller).
                MethodCache.deferAbsentRetry(
                    context, System.currentTimeMillis() + ABSENT_RETRY_MS)
                L.w(TAG, "Discovery incomplete: found=$adFound queryFailed=$adQueryFailed; " +
                    "not caching absent sentinels, retry deferred 6h if cache exists")
            }

            val summary = buildString {
                if (scanComplete) {
                    append("quét DexKit xong: quảng cáo $adFound/${targets.size} mục tiêu, ")
                    append("hook quảng cáo đã cài $adHooksInstalled, ")
                    append(if (cacheStored) "cache đã ghi" else "cache CHƯA ghi được")
                    if (criticalAbsent.isNotEmpty()) {
                        append(", chưa có: ${criticalAbsent.joinToString(", ")} (sẽ thử lại sau)")
                    }
                } else {
                    append("quét DexKit chưa hoàn tất: quảng cáo $adFound/${targets.size} mục tiêu, ")
                    append("lỗi truy vấn $adQueryFailed; không ghi cache mới, sẽ quét lại sau")
                }
                if (sectionErrors.isNotEmpty()) {
                    append("; lỗi phần: ${sectionErrors.joinToString(", ")}")
                }
            }
            L.i(TAG, "Discovery finished: $summary")
            return summary
        }
        error("installAdFilters: unreachable")
    }

    /**
     * Locates FB's extracted secondary dex archives (data/dex/z-*.zip) as
     * (file, fresh) pairs, freshest/largest first. "Fresh" = not older than
     * the installed APK. Stale archives are returned too (marked not fresh)
     * so discovery can try them as a last resort, validated by probe
     * targets resolving — see runDiscovery.
     */
    internal fun findSecondaryDexZips(context: Context?): List<Pair<File, Boolean>> {
        if (context == null) return emptyList()
        return runCatching {
            val installedAt = context.applicationInfo?.sourceDir
                ?.let(::File)?.takeIf { it.exists() }?.lastModified() ?: 0L
            val candidates = File(context.dataDir, "dex").listFiles { f ->
                f.name.startsWith("z-") && f.name.endsWith(".zip")
            }?.toList().orEmpty()
            val result = candidates
                .map { it to (installedAt == 0L || it.lastModified() >= installedAt) }
                .sortedWith(compareByDescending<Pair<File, Boolean>> { it.second }
                    .thenByDescending { it.first.length() })
            for ((file, fresh) in result) {
                L.i(TAG, "Secondary dex candidate ${file.name}: ${file.length() / 1_000_000}MB " +
                    "fresh=$fresh")
            }
            if (result.isEmpty()) L.w(TAG, "Secondary dex candidate: none in data/dex")
            result
        }.getOrDefault(emptyList())
    }
}
