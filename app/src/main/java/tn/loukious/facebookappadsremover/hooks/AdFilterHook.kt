package tn.loukious.facebookappadsremover.hooks

import android.content.Context
import android.os.Build
import tn.loukious.facebookappadsremover.core.AdTargets
import tn.loukious.facebookappadsremover.core.AdSurface
import tn.loukious.facebookappadsremover.core.AdSurfacePolicy
import tn.loukious.facebookappadsremover.core.BannerClassCacheEntry
import tn.loukious.facebookappadsremover.core.HookAction
import tn.loukious.facebookappadsremover.core.HookTarget
import tn.loukious.facebookappadsremover.core.L
import tn.loukious.facebookappadsremover.core.MethodCache
import tn.loukious.facebookappadsremover.core.Settings
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * M2 ad/filter hook installation — ports the three original-mod native
 * installers (AdjzonOq0OhXgiiuU6H feed, Rn0LbcxLisWuSI9YThk video-ads,
 * kEMr0xnlytyyfRWPypcd banner dex-scan) onto the libxposed API.
 *
 * Callback semantics (recovered from libnc.so):
 *  - BLOCK_NULL:     toggle on → skip original, return null/false-safe default
 *                    (mod: bsrncODWYJ5TNENFG95a preset-result)
 *  - BLOCK_FALSE:    toggle on → skip original, return false
 *                    (mod: banner-ads XC_MethodReplacement)
 *  - SPONSORED_NULL: toggle on → run the ad check on receiver + args; null the
 *                    call only for sponsored stories
 *                    (mod: FNjBxTKppvYVTRFkExAd + X.2Wa.A00 classifier).
 *
 * The mod's ad check ultimately asked GraphQLStory for its sponsored-data
 * subtree (A0l() != null in its build). Getter names drift per release, so we
 * use TreeJNI.hasFieldValue(FIELD_NAME_HASH_CODE_sponsored_data) — the hash
 * (-132939024) is identical in the mod's build and stock 576.0.0.42.73.
 */
object AdFilterHook {

    private const val TAG = "FBAR.Ads"

    /** Safety cap on the banner dex-scan (the mod's dexplore query was limited too). */
    private const val MAX_BANNER_CLASSES = 100

    /** Banner-scan class cache — internal state, kept in the FB process. */
    private const val BANNER_CACHE_NAME = "fbar_prefs_banner"
    private const val KEY_BANNER_CLASSES = "cached_banner_classes"
    private const val KEY_BANNER_SCHEMA = "cached_banner_schema"
    // 3 (AppPatcher v1.0.6): xây lại banner cache một lần cùng CACHE_SCHEMA 5,
    // bỏ cache tích từ các bản gộp trước. Từ nay BANNER_SCHEMA là khoá duy
    // nhất khi ngữ nghĩa quét banner thay đổi (không khoá theo version app).
    private const val BANNER_SCHEMA = 6 // v1.1.8: bỏ hẳn banner sweep chứa REELS (xem installBannerScan).

    /**
     * Version stamps for the banner class cache.
     *
     * The cached names are obfuscated members of the host build, so they are
     * only meaningful for the exact Facebook build that produced them — that is
     * [KEY_BANNER_HOST_VERSION]. The scan's own semantics are versioned by
     * [BANNER_SCHEMA] alone.
     *
     * AppPatcher note: this cache must NOT be keyed by the module version.
     * MethodCache dropped its moduleVersion key in v1.0.5 (AppPatcher bumps
     * its version on every fix, and a full DexKit rescan takes minutes with
     * ads slipping through), but the banner cache kept the key — so on the
     * cache-hit path (bridge == null) a stale banner cache was skipped
     * forever and the banner hooks silently never installed again. Both
     * caches now use host version + schema only, exactly like each other.
     *
     * Version/schema changes trigger a new scan. Never reuse old bare class
     * names without their feed/story/Reels origin: that bypasses the user's
     * independent ad toggles even if the class happens to load successfully.
     */
    private const val KEY_BANNER_HOST_VERSION = "cached_banner_host_version"

    /**
     * Classes and members that must never be swept, whatever an anchor
     * resolves to.
     *
     * `com.facebook.soloader.SoLoader` holds the merged-native-library dispatch
     * table, which lists every native library name in the app — including
     * ad-related ones such as `libmailboxinthreadadcontextbannerjni.so`. So
     * SoLoader *references* the `mailboxinthreadadcontextbannerjni` banner
     * anchor, and its `loadLibrary` / `loadLibraryUnsafe` overloads return
     * boolean, so the banner sweep below swept them. The false-return hook never
     * calls the original, so no merged library ever had its `JNI_OnLoad`
     * invoked: every `initHybrid` threw UnsatisfiedLinkError and Facebook could
     * not start at all (reported 2026-09-16; reproduced on 578.0.0.40.75 by
     * clearing app data, which rebuilt the banner cache).
     *
     * The class list is cached and only rewritten when empty, so a poisoned
     * cache would keep killing the app on every launch. This guard is what
     * makes such a cache harmless, and what stops a future anchor from
     * re-introducing the same failure.
     */
    private val LOADER_INFRA_PREFIXES = listOf("com.facebook.soloader.")
    private val LOADER_INFRA_METHODS = setOf("loadLibrary", "loadLibraryUnsafe")

    /** Name-only form — scan results are filtered before the classes load. */
    private fun isLoaderInfra(name: String): Boolean =
        LOADER_INFRA_PREFIXES.any { name.startsWith(it) }

    /**
     * Host (Facebook) versionCode — the identity of the build whose obfuscated
     * member names the banner cache holds. Deliberately the same key and the
     * same -1 sentinel as MethodCache, so the banner cache and the discovery
     * cache invalidate on the same Facebook update.
     */
    private fun hostVersionCode(context: Context): Int = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pi.versionCode
    }.getOrDefault(-1)

    /** The Facebook app classloader — module code can't see secondary-dex classes otherwise. */
    @Volatile
    internal var appClassLoader: ClassLoader? = null

    /** Read per-surface prefs for every invocation (live settings changes). */
    private fun enabled(surfaces: Set<AdSurface>): Boolean = Settings.blockAdsOn(surfaces)

    fun init(context: Context) {
        appClassLoader = context.classLoader
        L.i(TAG, "Ad filters: newsFeed=${Settings.blockAdsOn(setOf(AdSurface.NEWS_FEED))} " +
            "stories=${Settings.blockAdsOn(setOf(AdSurface.STORIES))} " +
            "reels=${Settings.blockAdsOn(setOf(AdSurface.REELS))}")
    }

    /**
     * Installs every resolved method target from the discovery report.
     * Returns how many method hooks were actually installed (v1.0.7, for
     * honest diagnostics — 0 means ads are NOT being blocked).
     */
    /**
     * v1.1.8 — target cấu trúc mơ hồ bị loại khỏi điều kiện Reels.
     * Guard stack v1.1.6 không ổn định trên FB590 (chuyển được một lần rồi
     * lại kẹt ở v1.1.7, tắt Reels thì được), nên không dựa vào stack nữa:
     * các target dưới đây là state-machine/launch-params builder dùng chung,
     * không có bằng chứng quảng cáo dương tính trong arg/this lúc chạy, và
     * BLOCK_NULL vô điều kiện của chúng có thể trúng đường tài khoản.
     * Giữ lại target có neo quảng cáo rõ trong chính method (fetch/query/
     * render) và target sponsored-checked. Đánh đổi: ad-break state machine,
     * post-loop banner và affiliate/in-content eligibility params có thể lọt.
     */
    private val AMBIGUOUS_REELS_KEYS = setOf(
        "ads.adBreakController",   // STORIES+REELS state machine, multi-method
        "ads.reelsAdParams",       // REELS launch-params builder dùng chung
        "ads.reelsPostLoopBanner", // REELS IdleState.onEnter state machine
    )

    fun install(module: XposedInterface, targets: List<HookTarget>, methods: Map<String, List<Method>>): Int {
        // An obfuscated method can match multiple semantic anchors. Intercept
        // it only once and require ALL affected surfaces to be enabled so an
        // off toggle is never bypassed by another anchor on the same method.
        val resolved = LinkedHashMap<Method, Triple<HookAction, Set<AdSurface>, Set<String>>>()
        val ambiguous = HashSet<Method>()
        for (target in targets) {
            if (target.key in AMBIGUOUS_REELS_KEYS) {
                L.w(TAG, "v1.1.8: skipping ambiguous Reels target ${target.key}")
                continue
            }
            val action = target.action ?: continue
            val surfaces = AdSurfacePolicy.targetSurfaces(target.key)
            if (surfaces.isNullOrEmpty()) {
                L.w(TAG, "Unclassified ad target: ${target.key}; skipping")
                continue
            }
            for (m in methods[target.key].orEmpty()) {
                val existing = resolved[m]
                if (existing == null) resolved[m] = Triple(action, surfaces, setOf(target.key))
                else if (existing.first != action) {
                    ambiguous.add(m)
                    L.w(TAG, "Conflicting ad actions for ${m.declaringClass.name}.${m.name}; refusing")
                } else resolved[m] = Triple(action, existing.second + surfaces, existing.third + target.key)
            }
        }
        var installed = 0
        for ((m, binding) in resolved) {
                if (m in ambiguous) continue
                val (action, surfaces, keys) = binding
                // R8 centralizes string constants into dispatch tables —
                // `static String xxx(int)` with a giant switch. Anchor strings
                // then resolve to the TABLE, not the real method, and nulling
                // its return corrupts every caller (execSQL(null), non-null
                // contract NPEs, null event names in logging). Never hook them.
                if (isStringDispatchTable(m)) {
                    L.w(TAG, "skipping string-table method: ${m.declaringClass.name}.${m.name}/${m.parameterCount}")
                    continue
                }
                if (isLoaderInfra(m.declaringClass.name) || m.name in LOADER_INFRA_METHODS) {
                    L.w(TAG, "skipping loader infra: ${m.declaringClass.name}.${m.name}/${m.parameterCount}")
                    continue
                }
                try {
                    // v1.1.8: sponsoredPoolAdd (NEWS_FEED+REELS) chỉ chặn khi
                    // arg/this có bằng chứng sponsored dương tính, không
                    // BLOCK_NULL vô điều kiện như trước.
                    val effectiveAction = if ("ads.sponsoredPoolAdd" in keys &&
                        action == HookAction.BLOCK_NULL) HookAction.SPONSORED_NULL else action
                    module.hook(m).intercept(hookerFor(effectiveAction, surfaces,
                        "${keys.joinToString("+")} ${m.declaringClass.name}.${m.name}/${m.parameterCount}"))
                    installed++
                    L.i(TAG, "hooked ads=$surfaces keys=$keys: ${m.declaringClass.name}.${m.name}/${m.parameterCount}")
                } catch (t: Throwable) {
                    L.w(TAG, "hook failed ads=$surfaces: ${m.declaringClass.name}.${m.name}", t)
                }
        }
        L.i(TAG, "Ad filter: $installed method hook(s) installed")
        return installed
    }

    private fun hookerFor(action: HookAction, surfaces: Set<AdSurface>, label: String): Hooker = when (action) {
        HookAction.BLOCK_NULL -> LoggingBlockHook(label, surfaces)
        HookAction.BLOCK_FALSE -> SurfaceFalseHook(label, surfaces)
        HookAction.SPONSORED_NULL -> SponsoredNullHook(label, surfaces)
        HookAction.RECEIVER_SPONSORED_NULL -> ReceiverSponsoredNullHook(label, surfaces)
    }

    /**
     * v1.1.6 — bằng chứng máy thật của Nguyễn: bật công tắc Chặn quảng cáo
     * Reels là bấm chuyển tài khoản nhanh không phản ứng (tắt Reels, giữ
     * nguyên 5 công tắc còn lại thì chuyển được). Mọi hook chỉ kích hoạt
     * khi Reels bật đều nằm trong nhóm này: target REELS, STORIES+REELS,
     * NEWS_FEED+REELS, banner generic (cả 3 bề mặt) và AdsOptOutHook.
     * Một số method discovery cấu trúc trên Facebook 590 dùng chung đường
     * menu/tài khoản, nên trước khi chặn phải kiểm chứng ngữ cảnh: stack
     * đang ở đường tài khoản/menu/auth thì luôn proceed (fail-open), chỉ
     * chặn khi không thấy dấu hiệu đường tài khoản. Tên class ổn định
     * com.facebook.* sống qua obfuscation; frame X.* bị bỏ qua.
     */
    private val ACCOUNT_CONTEXT_WORDS = listOf(
        "account", "switcher", "bookmark", "viewercontext",
        "auth", "authentication", "authorization", "login", "logout", "profile", "menu",
    )

    /**
     * F7: khớp theo segment tên class, không substring trần — "author"
     * không còn bị coi là ngữ cảnh tài khoản vì chứa "auth". Segment khớp
     * khi bằng từ khoá, hoặc bắt đầu bằng từ khoá rồi tới chữ hoa
     * (AccountSwitcher, AuthManager, MenuHost...).
     */
    private fun isAccountContextClass(className: String): String? {
        for (segment in className.split('.', '$')) {
            if (segment.isEmpty()) continue
            val lower = segment.lowercase()
            for (word in ACCOUNT_CONTEXT_WORDS) {
                if (lower == word) return word
                if (lower.startsWith(word) && segment.length > word.length &&
                    segment[word.length].isUpperCase()
                ) return word
            }
        }
        return null
    }
    private val accountSkipLogged = ConcurrentHashMap.newKeySet<String>()

    internal fun isAccountContext(label: String): Boolean {
        val frames = Throwable().stackTrace
        for (i in frames.indices) {
            if (i > 40) break
            val cls = frames[i].className
            if (cls.startsWith("tn.loukious.") || cls.startsWith("io.github.libxposed") ||
                cls.startsWith("java.") || cls.startsWith("kotlin.")) continue
            val hit = isAccountContextClass(cls) ?: continue
            if (accountSkipLogged.add(label)) {
                L.i(TAG, "reels hook skipped account-context ($hit): $label via ${frames[i].className}")
            }
            return true
        }
        return false
    }

    /** Chỉ hook chứa REELS mới cần guard; bề mặt khác giữ nguyên hành vi gốc. */
    private fun shouldSkipForAccount(surfaces: Set<AdSurface>, label: String): Boolean =
        AdSurface.REELS in surfaces && isAccountContext(label)

    /**
     * Logs the first blocked invocation of each
     * hooked method so the log right before any crash identifies the hook
     * that fired (hot paths — one log per method, then silent).
     */
    private class LoggingBlockHook(
        private val label: String,
        private val surfaces: Set<AdSurface>,
    ) : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (!enabled(surfaces)) return chain.proceed()
            if (shouldSkipForAccount(surfaces, label)) return chain.proceed()
            if (!logged) {
                logged = true
                L.i(TAG, "block-null fired ($surfaces): $label")
            }
            return nullResult(chain.executable as? Method)
        }
        private var logged = false
    }

    /**
     * Banner-ads dex-scan — port of the mod's kEMr0xnlytyyfRWPypcd installer:
     * find every class referencing any of the ~40 banner QPL/log anchors (the
     * dexplore reference filter was an OR over the anchor set, so we run one
     * DexKit class query per anchor and union the results), then hook each
     * declared method that returns boolean and takes at least one param,
     * replacing it with false. Found class names and semantic surface sets
     * are cached in prefs
     * ('cached_banner_classes' in the mod) so later launches skip the scan.
     *
     * Unlike the mod's cache, this one is stamped with the host version and
     * scan schema it was built from and is rebuilt when either moves — see
     * KEY_BANNER_HOST_VERSION. Without that, a class set discovered on an older
     * Facebook build is reused verbatim forever: Facebook's obfuscated names
     * drift every release, so the stale names stop resolving and the banner
     * filter silently degrades to doing nothing, with no way to notice or
     * recover short of clearing app data.
     */
    /** Trả true khi quét banner có lỗi truy vấn (caller hẹn retry, F1). */
    fun installBannerScan(module: XposedInterface, bridge: DexKitBridge?, classLoader: ClassLoader, context: Context): Boolean {
        // F4: mọi anchor banner hiện tại đều chứa bề mặt REELS và sweep
        // chứa REELS đã bỏ hẳn từ v1.1.8 — quét DexKit ~34 anchor rồi
        // hook 0 lớp chỉ tốn thời gian và cache stale còn gây vòng quét
        // lại cách nhật. Không anchor nào ngoài REELS thì bỏ qua hẳn,
        // xoá cache banner cũ để không kích hoạt invalidateAll.
        val sweepable = AdTargets.bannerAnchors.any { anchor ->
            val surfaces = AdSurfacePolicy.bannerSurfaces(anchor)
            surfaces.isNotEmpty() && AdSurface.REELS !in surfaces
        }
        if (!sweepable) {
            runCatching {
                context.getSharedPreferences(BANNER_CACHE_NAME, Context.MODE_PRIVATE)
                    .edit().clear().apply()
            }
            L.i(TAG, "Banner sweep disabled (all anchors contain REELS, v1.1.8) — skipping scan")
            return false
        }
        val cache = context.getSharedPreferences(BANNER_CACHE_NAME, Context.MODE_PRIVATE)
        val cached: Set<String> = cache.getStringSet(KEY_BANNER_CLASSES, emptySet()).orEmpty()
        val hostVersion = hostVersionCode(context)
        val fresh = hostVersion > 0 &&
            cache.getInt(KEY_BANNER_HOST_VERSION, -1) == hostVersion &&
            cache.getInt(KEY_BANNER_SCHEMA, -1) == BANNER_SCHEMA

        var bannerQueryFailed = false
        val classSurfaces: Map<String, Set<AdSurface>> = if (fresh) {
            L.i(TAG, "Banner scan: using ${cached.size} cached class(es) (fb=$hostVersion)")
            val parsed = cached.mapNotNull { spec ->
                BannerClassCacheEntry.parse(spec)
                    ?: run { L.w(TAG, "Skipping unclassified banner cache entry"); null }
            }
            parsed.groupBy { it.className }
                .mapValues { (_, records) -> records.flatMap { it.surfaces }.toSet() }
        } else if (bridge == null) {
            // No bridge is available on MethodCache fast path. Old unscoped
            // banner records cannot safely be assigned to a new surface.
            // If a stale cache exists, force a full discovery on the next
            // Facebook start instead of skipping the banner hooks forever;
            // an empty cache may mean the last scan genuinely found nothing,
            // so it must not trigger a rescan loop.
            if (cached.isNotEmpty()) {
                L.w(TAG, "Banner cache stale with no DexKit; forcing rediscovery next FB start")
                MethodCache.invalidateAll(context)
            } else {
                L.w(TAG, "Banner cache missing with no DexKit; skipping until fresh discovery")
            }
            return false
        } else {
            val found = LinkedHashMap<String, MutableSet<AdSurface>>()
            for (anchor in AdTargets.bannerAnchors) {
                val origin = AdSurfacePolicy.bannerSurfaces(anchor)
                if (origin.isEmpty()) continue // Unrelated Messenger/plan banners.
                // Exact string-pool equality — the mod's dexplore reference
                // filter matched whole constants (its anchor list carries
                // 'banner_ad' AND 'banner_ads' separately). DexKit's default
                // is Contains, which over-matches ('bannerPo' also hits
                // 'bannerPosition'…) and pulled in event-logging plumbing
                // that crashed the app when its boolean checks were nulled.
                val hits = try {
                    bridge.findClass { matcher { addUsingString(anchor, StringMatchType.Equals) } }
                } catch (t: Throwable) {
                    bannerQueryFailed = true
                    L.w(TAG, "banner anchor query failed: $anchor", t)
                    null
                } ?: continue
                for (c in hits) {
                    if (isLoaderInfra(c.name)) continue
                    if (c.name !in found && found.size >= MAX_BANNER_CLASSES) continue
                    found.getOrPut(c.name) { linkedSetOf() }.addAll(origin)
                }
            }
            L.i(TAG, "Banner scan: found ${found.size} class(es)")
            // Ghi cả khi rỗng (quét xong rỗng là absent thật, có stamp
            // version/schema) để không quét lại vòng lặp; partial do lỗi
            // vẫn ghi phần đã tìm, caller hẹn retry theo cờ trả về.
            cache.edit()
                .putStringSet(KEY_BANNER_CLASSES, found.map { (name, origin) ->
                    BannerClassCacheEntry(name, origin).encode()
                }.toSet())
                .putInt(KEY_BANNER_HOST_VERSION, hostVersion)
                .putInt(KEY_BANNER_SCHEMA, BANNER_SCHEMA)
                .commit()
            found
        }

        var classesHooked = 0
        var methodsHooked = 0
        for ((name, surfaces) in classSurfaces) {
            // v1.1.8: bỏ hẳn banner boolean sweep cho mọi lớp chứa bề mặt
            // REELS (generic cả 3 bề mặt, instream STORIES+REELS, anchor
            // reel riêng). Quét mù boolean method là lớp mơ hồ nhất và chỉ
            // kích hoạt khi Reels bật — đúng điều kiện mất chuyển tài khoản;
            // guard stack v1.1.6 không đủ ổn định. Banner Reels vẫn bị chặn
            // bởi target neo rõ ads.reelsBannerRender; đánh đổi là banner
            // generic/instream phụ có thể lọt. Lớp chỉ feed/stories giữ nguyên.
            if (AdSurface.REELS in surfaces) continue
            // See LOADER_INFRA_PREFIXES: never sweep the native library loader,
            // even when it comes out of a cache written before this guard.
            if (isLoaderInfra(name)) {
                L.w(TAG, "banner scan: refusing to sweep loader infra $name")
                continue
            }
            val cls = runCatching { Class.forName(name, false, classLoader) }.getOrNull() ?: continue
            try {
                var hookedInClass = 0
                // v1.1.6: lớp banner generic (anchor không rõ bề mặt, gán cả
                // 3 bề mặt) chỉ kích hoạt khi Reels bật cùng feed/stories —
                // đúng nhóm nghi phạm làm mất chuyển tài khoản. Quét mù mọi
                // boolean method của lớp generic quá nguy hiểm trên FB590:
                // chỉ giữ method tự nhận diện quảng cáo qua tên, còn lại bỏ
                // qua (đánh đổi: vài banner generic có thể lọt, banner
                // Reels/Stories/instream theo anchor riêng vẫn chặn đủ).
                val generic = surfaces.size == AdSurface.values().size
                for (m in cls.declaredMethods) {
                    if (generic && listOf("ad", "banner", "instream", "reel", "sponsored")
                            .none { it in m.name.lowercase() }) continue
                    if (m.returnType != java.lang.Boolean.TYPE) continue
                    if (m.parameterCount < 1) continue
                    if (Modifier.isAbstract(m.modifiers)) continue
                    // Never intercept equals(): the mod's blind
                    // boolean-method sweep hooked overridden equals() in
                    // Quicksilver data classes, breaking HashMap lookups
                    // app-wide (manifested as NPEs deep in event logging).
                    if (m.name == "equals" && m.parameterCount == 1) continue
                    if (m.isSynthetic || m.isBridge) continue
                    // Belt and braces: whatever class an anchor lands on, the
                    // native loader's entry points are never replaced.
                    if (m.name in LOADER_INFRA_METHODS) continue
                    try {
                        module.hook(m).intercept(SurfaceFalseHook("banner $name.${m.name}/${m.parameterCount}", surfaces))
                        methodsHooked++; hookedInClass++
                        L.i(TAG, "banner hook surfaces=$surfaces: $name.${m.name}/${m.parameterCount}")
                    } catch (t: Throwable) {
                        L.w(TAG, "banner hook failed: $name.${m.name}", t)
                    }
                }
                if (hookedInClass > 0) classesHooked++
            } catch (t: Throwable) {
                L.w(TAG, "banner class scan failed: $name", t)
            }
        }
        L.i(TAG, "Banner filter: $methodsHooked boolean method(s) in $classesHooked class(es)")
        return bannerQueryFailed
    }

    // ------------------------------------------------------------------
    // Hookers
    // ------------------------------------------------------------------

    /**
     * R8 string-constant dispatch table: `static String m(int)` — hundreds of
     * interned literals behind a switch. Anchored discovery resolves to these
     * whenever the anchor literal was centralized, so they must be excluded.
     */
    internal fun isStringDispatchTable(m: Method): Boolean {
        return Modifier.isStatic(m.modifiers) &&
            m.returnType == String::class.java &&
            m.parameterCount == 1 &&
            m.parameterTypes[0] == Int::class.javaPrimitiveType
    }

    /** Skip original, return false — gated per banner/ad-method surface. */
    private class SurfaceFalseHook(
        private val label: String,
        private val surfaces: Set<AdSurface>,
    ) : Hooker {
        private var logged = false
        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (!enabled(surfaces)) return chain.proceed()
            if (shouldSkipForAccount(surfaces, label)) return chain.proceed()
            if (!logged && AdSurface.REELS in surfaces) {
                logged = true
                L.i(TAG, "reels hook blocked (false): $label surfaces=$surfaces")
            }
            return java.lang.Boolean.FALSE
        }
    }

    /** Ad-check receiver + args, null only sponsored — mod FNjBxTKppvYVTRFkExAd. */
    private class SponsoredNullHook(
        private val label: String,
        private val surfaces: Set<AdSurface>,
    ) : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (!enabled(surfaces)) return chain.proceed()
            if (shouldSkipForAccount(surfaces, label)) return chain.proceed()
            return if (SponsoredCheck.isSponsored(chain.thisObject) ||
                chain.args.any { SponsoredCheck.isSponsored(it) }
            ) {
                L.i(TAG, "blocked sponsored render: ${chain.executable.name}")
                nullResult(chain.executable as? Method)
            } else {
                chain.proceed()
            }
        }
    }

    /**
     * Null only when the receiver stringifies with "SPONSORED" — mod
     * UVFD3BoJI5sq4SwfZZu0 on X.4qr.A00 (the FBShortsMidCardFeedUnit TreeJNI
     * type-node getter): String.valueOf(thisObject).contains("SPONSORED")
     * decides, so the getter nulls only sponsored mid-card units.
     */
    private class ReceiverSponsoredNullHook(
        private val label: String,
        private val surfaces: Set<AdSurface>,
    ) : Hooker {
        private var logged = false

        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (!enabled(surfaces)) return chain.proceed()
            if (shouldSkipForAccount(surfaces, label)) return chain.proceed()
            val sponsored = runCatching {
                chain.thisObject?.toString()?.contains("SPONSORED") == true
            }.getOrDefault(false)
            if (!sponsored) return chain.proceed()
            if (!logged) {
                logged = true
                L.i(TAG, "receiver-sponsored null fired: ${chain.executable.name}")
            }
            return nullResult(chain.executable as? Method)
        }
    }

    /** Returning null from a primitive-returning method crashes; substitute defaults. */
    private fun nullResult(m: Method?): Any? {
        return when (m?.returnType) {
            java.lang.Boolean.TYPE -> java.lang.Boolean.FALSE
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Double.TYPE -> 0.0
            java.lang.Float.TYPE -> 0f
            java.lang.Short.TYPE -> 0.toShort()
            java.lang.Byte.TYPE -> 0.toByte()
            java.lang.Character.TYPE -> ' '
            else -> null
        }
    }

    // ------------------------------------------------------------------
    // Ad check (mod: X.2Wa.A00 -> C2Rc.A0H -> GraphQLStory.A0l() != null)
    // ------------------------------------------------------------------

    private object SponsoredCheck {
        private const val PARTIAL_STORY = "com.facebook.graphql.model.GraphQLPartialStory"

        @Volatile private var hashField: Field? = null
        @Volatile private var resolvedHash = false
        // Optional.empty = "class checked, no hasFieldValue method" — a plain
        // null value would NPE on ConcurrentHashMap.put.
        private val hasFieldValueCache = ConcurrentHashMap<Class<*>, java.util.Optional<Method>>()

        /**
         * True if the object is a sponsored story or wraps one. Mirrors the
         * mod's classifier: any GraphQLStory in the wrapper chain with a
         * non-null sponsored_data subtree.
         */
        fun isSponsored(obj: Any?): Boolean {
            if (obj == null) return false
            if (isSponsoredTree(obj)) return true
            if (isSkippable(obj)) return false
            return try {
                // Wrapper types (FeedProps and friends): test every object
                // field one level deep — the mod walked the same parent chain.
                var cls: Class<*> = obj.javaClass
                while (cls != null && cls != Any::class.java) {
                    for (f in cls.declaredFields) {
                        if (f.isSynthetic || Modifier.isStatic(f.modifiers)) continue
                        val t = f.type
                        if (t.isPrimitive || t == String::class.java || t.isArray) continue
                        f.isAccessible = true
                        val v = runCatching { f.get(obj) }.getOrNull() ?: continue
                        if (v !== obj && !isSkippable(v) && isSponsoredTree(v)) return true
                    }
                    cls = cls.superclass
                }
                false
            } catch (t: Throwable) {
                L.w(TAG, "isSponsored walk failed on ${obj.javaClass.name}", t)
                false
            }
        }

        /** Direct test: TreeJNI-backed object whose sponsored_data field is set. */
        private fun isSponsoredTree(obj: Any): Boolean {
            val hash = sponsoredHash() ?: return false
            var cls: Class<*>? = obj.javaClass
            while (cls != null) {
                val c = cls
                val cached = hasFieldValueCache[c]
                val m = if (cached != null) cached.orElse(null) else run {
                    val found = runCatching {
                        val mm = c.getDeclaredMethod("hasFieldValue", Int::class.javaPrimitiveType)
                        mm.isAccessible = true; mm
                    }.getOrNull()
                    hasFieldValueCache[c] = java.util.Optional.ofNullable(found)
                    found
                }
                if (m != null) {
                    return runCatching { m.invoke(obj, hash) as Boolean }.getOrDefault(false)
                }
                cls = c.superclass
            }
            return false
        }

        /** Cheap value types we never want to reflect into. */
        private fun isSkippable(obj: Any): Boolean {
            val n = obj.javaClass.name
            return n.startsWith("java.") || n.startsWith("android.") || n.startsWith("kotlin.")
        }

        /** Resolves FIELD_NAME_HASH_CODE_sponsored_data from GraphQLPartialStory (stable name+constant). */
        private fun sponsoredHash(): Int? {
            if (resolvedHash) return hashField?.get(null) as? Int
            resolvedHash = true
            return runCatching {
                val c = Class.forName(PARTIAL_STORY, false, appClassLoader)
                val f = c.getDeclaredField("FIELD_NAME_HASH_CODE_sponsored_data")
                f.isAccessible = true
                hashField = f
                f.get(null) as Int
            }.getOrElse {
                L.w(TAG, "sponsored_data hash constant not found — ad check degraded", it)
                null
            }
        }
    }
}
