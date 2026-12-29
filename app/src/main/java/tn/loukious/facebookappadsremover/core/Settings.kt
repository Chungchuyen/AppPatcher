package tn.loukious.facebookappadsremover.core

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface

/**
 * Single source of truth for feature toggles.
 *
 * Storage = the framework's remote-preferences group "fbar_settings"
 * (Vector/LSPosed daemon, SQLite configs table). The settings UI in the
 * module app writes through the libxposed service library
 * (ui.MainActivity); the hooks run inside the Facebook process, where the
 * libxposed API exposes the same group read-only through
 * [XposedInterface.getRemotePreferences]. Plain SharedPreferences files in
 * either app's storage are NOT part of this channel — verified the hard way
 * (2026-09-06): the daemon never reads them, so writes must go over the
 * service binder.
 *
 * The remote group may also push live updates to hooked processes, but
 * several hooks read their toggle only once at install — treat changes as
 * apply-on-next-Facebook-restart (the settings UI says the same).
 *
 * Until the settings app has written at least one toggle (group empty), we
 * fall back to the legacy FB-process-local "fbar_prefs" file that earlier
 * builds read — preserving state set via root during on-device verification.
 */
object Settings {

    private const val TAG = "FBAR.Settings"

    /** Prefs file name — must match the group name the settings UI writes. */
    const val NAME = "fbar_settings"

    /** Legacy FB-process-local file from earlier builds (root-editable). */
    const val LEGACY_NAME = "fbar_prefs"

    // Toggle keys + defaults, mirroring the original mod's switches:
    //   mod pref                              module key                      default
    //   app.telegram.bemai3012_swHOME_ADS   → ads.enabled (legacy, migrated
    //                                        to newsFeed/stories/reels)       TRUE
    //   swHOME_THREADS                       → feed.threads                    FALSE
    //   swHOME_REELS                         → feed.reels                      FALSE
    //   swHOME_GOIY                          → feed.suggestions                FALSE
    //   swNhungNguoiBanCoTheBiet             → feed.pymk                       FALSE
    //   Story24hInNewsFeed                   → feed.stories                    FALSE
    //   hideSeenStory                        → stories.hideSeen                FALSE
    //   privacy.disable_flag_secure          → privacy.allowCapture            FALSE
    //   privacy.capture_detection            → privacy.blockCaptureDetection   FALSE
    //   (download "use browser" setting)     → download.useBrowser             TRUE
    //   swVIDEO_RESUME                       → media.video.resume              FALSE
    //   swBACKGROUND_PLAYBACK                → media.video.background          FALSE

    /** Three independent ad surfaces. The old ads.enabled master is retained
     *  only as a read/migration fallback, not a live gate for any hook. */
    const val ADS_NEWS_FEED = "ads.newsFeed"
    const val ADS_STORIES = "ads.stories"
    const val ADS_REELS = "ads.reels"
    internal const val LEGACY_ADS_ENABLED = "ads.enabled"

    /** Marketplace and in-app games remain independently switchable. */
    const val ADS_MARKETPLACE = "ads.marketplace"
    const val ADS_GAME_ADS = "ads.gameAds"
    /** Advanced option: sponsored filter on CSR and late-cache feed paths.
     * Does not disable non-ad categories, AI or keyword rules. */
    const val ADS_FEED_GUARD = "ads.feedGuard"

    const val FEED_THREADS = "feed.threads"
    const val FEED_REELS = "feed.reels"
    const val FEED_SUGGESTIONS = "feed.suggestions"
    const val FEED_PYMK = "feed.pymk"
    const val FEED_STORIES = "feed.stories"

    /** AI-content filter — drops stories whose GenAI transparency model marks
     *  them as either self-disclosed or Meta-detected AI content. The matcher
     *  uses stable GraphQL field hashes rather than obfuscated Java names. */
    const val FEED_AI_CONTENT = "feed.aiContent"

    /** Keyword filter master switch; the list itself is [FEED_KEYWORDS]. */
    const val FEED_KEYWORDS_ENABLED = "feed.keywords.enabled"

    /** Comma/semicolon/newline-separated keyword list — a story whose TreeJNI
     *  dump contains any entry (case-insensitive) is dropped from the feed. */
    const val FEED_KEYWORDS = "feed.keywords"
    const val STORIES_HIDE_SEEN = "stories.hideSeen"

    /** Stories tray hide — the "Stories" card at the top of the News Feed
     *  (mod: hideTagStory, X.2dd.addStoriesAdapter null-out). */
    const val STORIES_HIDE_TRAY = "stories.hideTray"
    const val PRIVACY_ALLOW_CAPTURE = "privacy.allowCapture"
    const val PRIVACY_BLOCK_DETECTION = "privacy.blockCaptureDetection"
    const val DOWNLOAD_USE_BROWSER = "download.useBrowser"

    /** Show contextual reel/story download actions. The downloader itself
     *  stays armed when this is off; copied-link downloads still work. */
    const val DOWNLOAD_SHOW_ICON = "download.showIcon"

    /** Quick download via copied link — the clipboard trigger arm
     *  (mod: taiNhanh, `l6gJTzHczDDiahs77aMq` on setPrimaryClip, encrypted
     *  pref `app.telegram.bemai3012_taiNhanh`). Default FALSE: the mod's
     *  encrypted-pref read also defaulted FALSE. */
    const val DOWNLOAD_CLIPBOARD = "download.clipboardTrigger"

    const val APPEARANCE_DARK = "appearance.dark"

    /** Morphe-style AMOLED theme: keep Facebook's dark-mode semantics, but
     * turn its dark neutral background palette into true black. */
    const val APPEARANCE_AMOLED = "appearance.amoled"

    /** Show HDR photos and videos as SDR, so the screen never switches to its HDR mode. */
    const val APPEARANCE_NO_HDR = "appearance.noHdr"

    /** Facebook's blue accent follows the system accent colour (Android 12+ dynamic colour). */
    const val APPEARANCE_ACCENT = "appearance.systemAccent"

    /** Clean URL — unwrap facebook.com/l.php?u=…&fbclid=… redirect links to
     *  the real destination when FB hands them to the browser (mod:
     *  swFbclid, X.O1EMPB7OWX4fymeZ5Qom). Default FALSE: the mod's
     *  encrypted-pref read also defaulted FALSE. */
    const val LINKS_CLEAN_URL = "links.cleanUrl"

    /** Open outbound web links in the default external browser. Default ON. */
    const val LINKS_EXTERNAL_BROWSER = "links.externalBrowser"

    /** News Feed auto-refresh block (mod: swNewsFeedAutoReload). */
    const val FEED_AUTO_REFRESH_BLOCK = "feed.autoRefreshBlock"

    /** Activity list — Intent dump on every startActivityForResult
     *  (mod: navigation.activity_list.*). */
    const val NAVIGATION_ACTIVITY_LIST = "navigation.activityList"

    /** Hide only the Home navigation bar destinations (top or bottom).
     * Marketplace, Reels and Games remain accessible through menu, search,
     * notifications, deep links and their original activities/routes. */
    const val NAV_HIDE_REELS_TAB = "navigation.hideReelsTab"
    const val NAV_HIDE_MARKETPLACE_TAB = "navigation.hideMarketplaceTab"
    const val NAV_HIDE_GAMES_TAB = "navigation.hideGamesTab"
    /** Side-menu entry hiding: key = prefix + Facebook bookmark id. */
    const val MENU_HIDE_PREFIX = "menu.hide."
    /** Side-menu section hiding (list-style menu): key = prefix + Facebook's section key. */
    const val MENU_SECTION_PREFIX = "menu.section."
    /** Show every menu entry at once and drop the "See more" button (list-style menu). */
    const val MENU_EXPAND = "menu.expand"

    /** Opt-in video resume — restore a saved point ONCE when a video opens,
     *  never force an already-playing video back after the user seeks. The
     *  original mod defaulted this on; the port defaults it OFF for safety.
     *  Explicit existing user preferences are not overwritten on upgrade. */
    const val VIDEO_RESUME = "media.video.resume"

    /** Background video playback — keep the tracked video playing while the
     *  app is backgrounded (mod: swBACKGROUND_PLAYBACK). Default FALSE:
     *  the mod's default for this switch was not decoded, and the port's
     *  no-overlay variant changes audible behaviour, so it ships off. */
    const val VIDEO_BACKGROUND = "media.video.background"

    /** Theo dõi phiên đăng nhập (AccountHook: ViewerContext.equals +
     *  authentication store observer) phục vụ xuất phiên/token/cookie.
     *  v1.1.4 MẶC ĐỊNH TẮT: cơ chế gốc chưa từng kiểm chứng chuyển tài
     *  khoản trên máy thật và là nghi phạm số một làm bấm chuyển tài
     *  khoản không phản ứng trên Facebook 590. Tính năng phụ xuất phiên
     *  không đáng đánh đổi chuyển tài khoản; bật lại trong mục Tài khoản
     *  rồi khởi động lại Facebook nếu cần xuất phiên/Đăng lại. */
    const val ACCOUNT_SESSION_TRACKING = "account.sessionTracking"

    /** Công tắc tổng của module Facebook (v1.3.8): tắt thì không cài hook
     *  nào, không nạp libdexkit, không dò/probe DexKit. Mặc định BẬT:
     *  khoá vắng mặt (người dùng cũ chưa mở màn cài đặt) đọc thành bật. */
    const val MODULE_ENABLED = "module.enabled"

    /**
     * Công tắc tổng, đọc qua prefs đã [init]: Boolean? — null khi KHÔNG
     * ĐỌC ĐƯỢC prefs (chưa init / prefs null / ném lỗi) → cổng tổng coi
     * như TẮT (fail-closed, xem ModuleMain). Đọc được prefs mà khoá chưa
     * có → BẬT (mặc định, máy mới cài). Đọc thẳng prefs, không qua
     * [getBoolean]/snapshot: snapshot nuốt lỗi thành map rỗng, trông như
     * "khoá chưa có" → BẬT, tức fail-open.
     */
    fun moduleEnabled(): Boolean? {
        val source = prefs ?: return null
        return runCatching {
            if (source.contains(MODULE_ENABLED)) source.getBoolean(MODULE_ENABLED, true) else true
        }.onFailure { L.w(TAG, "không đọc được cờ module.enabled, fail-closed", it) }
            .getOrNull()
    }

    /**
     * Đọc sớm ở onPackageReady (trước Settings.init, chưa có Context):
     * chỉ remote preferences. Boolean? — null khi không đọc được prefs
     * (remote null / ném lỗi) → cổng tổng coi như TẮT (fail-closed, mẫu
     * Photos/Gmail). Đọc được prefs mà khoá chưa có → BẬT (mặc định).
     */
    fun moduleEnabledEarly(module: XposedInterface?): Boolean? {
        val remote = try {
            module?.getRemotePreferences(NAME)
        } catch (t: Throwable) {
            L.w(TAG, "không đọc được cờ module.enabled (remote prefs lỗi), fail-closed", t)
            return null
        } ?: run {
            L.w(TAG, "không đọc được cờ module.enabled (remote prefs null), fail-closed")
            return null
        }
        return runCatching {
            if (remote.contains(MODULE_ENABLED)) remote.getBoolean(MODULE_ENABLED, true) else true
        }.onFailure { L.w(TAG, "không đọc được cờ module.enabled, fail-closed", it) }
            .getOrNull()
    }

    fun sessionTrackingEnabled(): Boolean =
        getBoolean(ACCOUNT_SESSION_TRACKING, false)

    /** Đọc sớm ở onPackageReady (trước Settings.init, chưa có Context):
     *  chỉ remote preferences; nhóm trống/không có khoá = tắt. */
    fun sessionTrackingEnabledEarly(module: XposedInterface?): Boolean =
        runCatching {
            module?.getRemotePreferences(NAME)
                ?.getBoolean(ACCOUNT_SESSION_TRACKING, false) == true
        }.getOrDefault(false)

    private var prefs: SharedPreferences? = null

    /** Nguồn cài đặt đang dùng, đưa vào báo cáo chẩn đoán (v1.0.7). */
    @Volatile
    var sourceName: String = "chưa khởi tạo (dùng mặc định)"
        private set

    /**
     * Picks the prefs source for the Facebook process. Call once from
     * ModuleMain.onAppCreated, before any hook reads a toggle.
     */
    fun init(module: XposedInterface?, context: Context) {
        // Remote đọc được hay không: remoteFailed = không đọc được (ném
        // lỗi / trả null / đọc .all lỗi) — khác với đọc được mà trống
        // (màn cài đặt chưa từng mở). Chỉ trường hợp đọc được mà trống
        // mới được rơi về legacy không có khoá mà vẫn BẬT (máy mới cài);
        // remote lỗi mà legacy cũng không ghi rõ cờ module.enabled thì
        // prefs = null để moduleEnabled() fail-closed, tránh fail-open
        // qua công tắc tổng đã tắt.
        var remote: SharedPreferences? = null
        var remoteNonEmpty = false
        var remoteFailed = false
        if (module != null) {
            try {
                remote = module.getRemotePreferences(NAME)
                if (remote == null) {
                    remoteFailed = true
                } else {
                    remoteNonEmpty = remote.all.isNotEmpty()
                }
            } catch (t: Throwable) {
                L.w(TAG, "getRemotePreferences($NAME) threw", t)
                remoteFailed = true
            }
        }
        val legacy = runCatching {
            context.getSharedPreferences(LEGACY_NAME, Context.MODE_PRIVATE)
        }.getOrNull()
        // Empty remote file = the settings app was never opened → keep
        // honoring whatever the legacy file holds until the UI takes over.
        val legacyHasMasterFlag = legacy?.let {
            runCatching { it.contains(MODULE_ENABLED) }.getOrDefault(false)
        } == true
        val source = when {
            remoteNonEmpty -> remote
            remoteFailed -> if (legacyHasMasterFlag) legacy else null
            else -> legacy
        }
        prefs = source
        sourceName = when {
            source != null && source === remote -> "remote preferences ($NAME)"
            source != null && source === legacy -> "legacy local prefs ($LEGACY_NAME)"
            remoteFailed -> "không đọc được cờ module.enabled " +
                "(remote lỗi, legacy không có cờ) — fail-closed"
            else -> "không có (dùng mặc định)"
        }
        L.i(TAG, "toggle source: $sourceName")
    }

    // v1.1.3: snapshot cache 1 giây. getBoolean nằm trên đường nóng
    // (launch/layout/màu, hàng nghìn lần mỗi frame ở Amoled/NavTab); đọc
    // remote prefs + cấp phát setOf mỗi lần gọi nhân chồng đúng lúc bấm
    // chuyển tài khoản. Công tắc đổi trong AppPatcher áp dụng sau tối đa
    // 1 giây — UI vốn đã ghi áp dụng khi khởi động lại Facebook.
    @Volatile private var snapshotAt = 0L
    @Volatile private var snapshot: Map<String, Any?> = emptyMap()

    private fun snapshot(): Map<String, Any?> {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - snapshotAt < 1_000L) return snapshot
        val fresh = prefs?.let { source ->
            runCatching { HashMap(source.all) }.getOrNull()
        } ?: emptyMap()
        snapshot = fresh
        snapshotAt = now
        return fresh
    }

    private fun Map<String, Any?>.bool(key: String, default: Boolean): Boolean =
        this[key] as? Boolean ?: default

    /** Reads a toggle; safe on hot paths and before [init]. */
    fun getBoolean(key: String, default: Boolean): Boolean {
        if (prefs == null) return default
        val source = snapshot()
        return runCatching {
            if ((key == ADS_MARKETPLACE || key == ADS_GAME_ADS) &&
                !source.bool(AdSettingsMigration.MARKER, false) &&
                source.containsKey(LEGACY_ADS_ENABLED) &&
                !source.bool(LEGACY_ADS_ENABLED, true)) {
                false
            } else if (source.containsKey(key)) source.bool(key, default)
            else if (key in LEGACY_AD_SURFACE_KEYS &&
                source.containsKey(LEGACY_ADS_ENABLED)) {
                source.bool(LEGACY_ADS_ENABLED, default)
            } else default
        }.getOrDefault(default)
    }

    private val LEGACY_AD_SURFACE_KEYS = setOf(
        ADS_NEWS_FEED, ADS_STORIES, ADS_REELS, ADS_MARKETPLACE, ADS_GAME_ADS,
    )

    /** Shared ad fetchers cannot be assigned safely to one surface; blocking
     * them only when *every* affected surface is enabled preserves off toggles.
     */
    fun blockAdsOn(surfaces: Set<AdSurface>): Boolean =
        AdSurfacePolicy.shouldBlock(surfaces) { surface ->
            getBoolean(when (surface) {
                AdSurface.NEWS_FEED -> ADS_NEWS_FEED
                AdSurface.STORIES -> ADS_STORIES
                AdSurface.REELS -> ADS_REELS
            }, true)
        }

    @Volatile private var menuHidingCacheAt = 0L
    @Volatile private var menuHidingCache = false

    /**
     * True only when the user actually turned a menu-hiding switch on.
     * Menu hooks must stay completely inert otherwise: touching the menu's
     * layout or its Bloks response when nothing is hidden can only break
     * rows the module does not own (account switching sits in that menu).
     * Cached briefly because layout passes ask on every frame.
     */
    fun menuHidingEnabled(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - menuHidingCacheAt < 2_000L) return menuHidingCache
        val enabled = prefs?.let { source ->
            runCatching {
                source.all.any { (key, value) ->
                    value == true && (key.startsWith(MENU_HIDE_PREFIX) ||
                        key.startsWith(MENU_SECTION_PREFIX) || key == MENU_EXPAND)
                }
            }.getOrDefault(false)
        } ?: false
        menuHidingCache = enabled
        menuHidingCacheAt = now
        return enabled
    }

    /** Enabled menu-hiding keys, for the diagnostic report (ids only, no credentials). */
    fun enabledMenuKeys(): List<String> = prefs?.let { source ->
        runCatching {
            source.all.filter { (key, value) ->
                value == true && (key.startsWith(MENU_HIDE_PREFIX) ||
                    key.startsWith(MENU_SECTION_PREFIX) || key == MENU_EXPAND)
            }.keys.sorted()
        }.getOrDefault(emptyList())
    } ?: emptyList()

    /** Reads a string setting (e.g. the keyword list); safe before [init]. */
    fun getString(key: String, default: String): String =
        if (prefs == null) default else snapshot()[key] as? String ?: default
}
