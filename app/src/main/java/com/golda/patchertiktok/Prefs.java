package com.golda.patchertiktok;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Settings stored inside TikTok's own data directory. Hooks read cached values,
 * so a toggle applies immediately where the hooked code is consulted again.
 */
public final class Prefs {
    static final String FILE = "tiktokpatchxposed";

    /** v1.3.8: công tắc tổng của module TikTok — mặc định BẬT, tắt thì mọi
     *  tính năng dừng (xem on() bên dưới). */
    static final String MODULE_ENABLED = "module_enabled";

    static final String ADS = "block_ads";
    static final String LIVE = "hide_live";
    static final String ACQUAINTANCES = "hide_acquaintances";
    static final String SEEKBAR = "seekbar";
    static final String NO_WATERMARK = "no_watermark";
    static final String DOWNLOAD_ANY = "download_any";
    static final String SCREENSHOTS = "allow_screenshots";
    static final String QUALITY_PICKER = "download_quality_picker";
    static final String AUTO_SCROLL = "auto_scroll_everywhere";
    /** Auto-scroll in a person's videos (profile, liked list), switched on its own in the long-press menu. */
    static final String AUTO_SCROLL_PROFILES = "auto_scroll_profiles";
    static final String COMMENT_MEDIA = "comment_media_save";
    /** Favourite sticker sent by auto streaks instead of the flame; empty for the flame. */
    static final String STREAK_STICKER = "auto_streak_sticker_id";
    static final String STREAK_STICKER_TITLE = "auto_streak_sticker_title";
    /** Preview picture of the chosen sticker, for the settings preview. */
    static final String STREAK_STICKER_URL = "auto_streak_sticker_url";
    /** 0: when the streak starts to fade; otherwise 1 + minute of the day to send at. */
    static final String STREAK_TIME = "auto_streak_time";
    /** Comma-separated conversation ids that auto streaks skip. */
    static final String STREAK_EXCLUDED = "auto_streak_excluded";
    /** Off: every streak chat; on: all but {@link #STREAK_EXCLUDED}. */
    static final String STREAK_ONLY_SELECTED = "auto_streak_only_selected";
    static final String SAVE_ALL_PHOTOS = "save_all_photos";
    static final String COMMENT_REPOSTS = "comment_reposts";
    static final String NEW_PROFILE = "new_profile";
    /** Read only when upgrading an existing installation or importing an old backup. */
    static final String EXTRA_FEATURES = "extra_features";
    static final String EXTRA_GESTURES = "extra_gestures";
    static final String EXTRA_FAVORITES = "extra_favorites";
    static final String EXTRA_COMMENT_MEDIA = "extra_comment_media";
    static final String EXTRA_COMMENT_TOOLS = "extra_comment_tools";
    static final String EXTRA_CHAT_ARCHIVE = "extra_chat_archive";
    static final String EXTRA_BACKGROUND_PLAY = "extra_background_play";
    static final String EXTRA_AUTO_SCROLL = "extra_auto_scroll";
    static final String EXTRA_FEED_DATE = "extra_feed_date";
    static final String[] EXTRA_GROUPS = {EXTRA_GESTURES, EXTRA_FAVORITES, EXTRA_COMMENT_MEDIA,
            EXTRA_COMMENT_TOOLS, EXTRA_CHAT_ARCHIVE, EXTRA_BACKGROUND_PLAY, EXTRA_AUTO_SCROLL, EXTRA_FEED_DATE};
    static final String CLEAN_LINKS = "clean_links";
    static final String REGION = "region";
    /** True once the user (or the region migration) has settled the region choice. */
    static final String REGION_CHOSEN = "region_chosen";
    /** With a region selected: keep recommendations in the user's language instead of the country's. */
    static final String REGION_LANGUAGE = "region_keep_language";
    /** Recommendations from another country than the SIM's region. */
    static final String FEED_REGION_OWN = "feed_region_own";
    static final String FEED_REGION = "feed_region";
    static final String AUTO_STREAK = "auto_streak";
    static final String GHOST_STORIES = "ghost_stories";
    /** Profile highlights; until set, it follows {@link #GHOST_STORIES}, which covered them before (#2). */
    static final String GHOST_HIGHLIGHTS = "ghost_highlights";
    static final String GHOST_PROFILE = "ghost_profile_views";
    static final String GHOST_POSTS = "ghost_post_views";
    /** Chats: no "typing…" and no "online" heartbeat. */
    static final String GHOST_TYPING = "ghost_typing";
    static final String GHOST_ONLINE = "ghost_online";
    /** Chats: the read mark is not sent; "Mark as read" sends it on demand. */
    static final String GHOST_READ = "ghost_read";
    /** With "Read" hidden, replying in a chat still sends "Read" for that chat. */
    static final String READ_ON_REPLY = "ghost_read_on_reply";
    /** The sent time under each chat message. */
    static final String MESSAGE_TIME = "message_time";
    /** Hide recommended videos published longer ago than {@link #oldVideoSeconds()}. */
    static final String OLD_VIDEOS = "hide_old_videos";
    /** Leave videos already watched out of For You when TikTok sends them again. */
    static final String HIDE_SEEN = "hide_seen_videos";
    static final String KEEP_UNSENT = "keep_unsent_messages";
    /** Replaced by DOUBLE_TAP_ACTION. Keep the key for existing installations and backups. */
    static final String NO_DOUBLE_TAP_LIKE = "no_double_tap_like";
    static final String DOUBLE_TAP_ACTION = "double_tap_action";
    static final String ACCOUNT_DATE = "account_created_date";
    /** A REC button in LIVE rooms. Idea and first version by RSR1337 (PR #16). */
    static final String LIVE_RECORD = "live_record";
    static final String OLD_VIDEO_DAYS = "old_video_days";
    static final String OLD_VIDEO_HOURS = "old_video_hours";
    static final int DEFAULT_OLD_VIDEO_DAYS = 90;
    /** Paid content, shop/product videos and search ads. */
    static final String PROMO = "hide_promo";
    static final String AI_CONTENT = "hide_ai";
    /** The user's own filter, see {@link FilterRules}. */
    static final String CUSTOM_FILTER = "custom_filter";
    static final String FILTER_WORDS = "filter_words";
    static final String FILTER_AUTHORS = "filter_authors";
    /** Comma-separated ISO codes of countries whose authors the own filter hides. */
    static final String FILTER_COUNTRIES = "filter_countries";
    static final String FILTER_MIN_LIKES = "filter_min_likes";
    static final String FILTER_MIN_VIEWS = "filter_min_views";
    static final String REMEMBER_CLEAN = "remember_clean_screen";
    static final String RESUME_POSITION = "resume_position";
    static final String REMEMBER_SPEED = "remember_speed";
    static final String COPY_COMMENT_TEXT = "copy_comment_text";
    static final String EXTERNAL_BROWSER = "external_browser";
    static final String HIDE_INBOX_STORIES = "hide_inbox_stories";
    static final String HIDE_INBOX_SUGGESTED = "hide_inbox_suggested";
    static final String COMMENT_NO_LIMIT = "comment_no_limit";
    static final String CLASSIC_EMOJI = "classic_emoji";
    static final String OFFLINE_MORE = "offline_more";
    /** The settings screen opens on its short list of main features. */
    static final String SETTINGS_SIMPLE = "settings_simple";
    static final String ACCENT = "accent_enabled";
    static final String ACCENT_COLOR = "accent_color";
    static final long DEFAULT_ACCENT = 0x8B5CF6;
    /** Opacity of the layer over videos, 10..100 percent. */
    static final String OVERLAY_OPACITY = "overlay_opacity";
    static final String BURN_IN = "burn_in_protection";
    static final String AUTHOR_REGION = "author_region";
    static final String REGION_DETAILS = "region_details";
    static final String COMMENT_HANDLE = "comment_handle";
    static final String KEEP_BRIGHTNESS = "keep_brightness";
    static final String EXACT_TIME = "exact_time";
    static final String EXACT_TIME_SECONDS = "exact_time_seconds";
    static final String EXACT_COUNTS = "exact_counts";
    static final String HIDE_ROOT = "hide_root";
    static final String HIDE_PASSKEY = "hide_passkey";
    static final String NO_MOTION_SENSORS = "no_motion_sensors";
    static final String NO_HDR = "no_hdr";
    static final String PREFER_H264 = "prefer_h264";
    static final String PHOTO_BEST = "photo_best";
    static final String PIP_FEED = "pip_feed";
    static final String NO_TRACKERS = "no_trackers";
    static final String UPLOAD_ORIGINAL = "upload_original";
    static final String NO_TIKTOK_ANALYTICS = "no_tiktok_analytics";
    /** Playback quality per network: 0 TikTok's pick, 1 best, 2 smallest. */
    static final String QUALITY_WIFI = "quality_wifi";
    static final String QUALITY_MOBILE = "quality_mobile";
    static final String NO_LOGIN_WALL = "no_login_wall";
    static final String AUTO_TRANSLATE = "auto_translate_comments";
    static final String HIDE_BUTTONS = "hide_side_buttons";
    static final String HIDE_CAPTION = "hide_caption";
    static final String HIDE_MUSIC = "hide_music_disc";
    static final String HIDE_TAKO = "hide_tako";
    /** Off: burn-in protection only shifts the buttons. */
    static final String BURN_IN_DIM = "burn_in_dim";
    static final String AMOLED = "amoled_theme";
    static final String BLOCK_LOCATION = "block_location";
    static final String HIDE_VPN = "hide_vpn";
    static final String SPOOF_ANDROID_ID = "spoof_android_id";
    /** Play videos TikTok muted over a copyright claim, while their audio is still delivered. */
    static final String UNMUTE = "unmute_copyright";
    static final String SELF_REPOST = "self_repost";
    static final String BLOCK_HOLD_REPOST = "block_hold_repost";
    /** Replace TikTok's interface font: {@link #FONT_SOURCE} is "system" or "file" (a copy in TikTok's files). */
    static final String FONT = "custom_font";
    static final String FONT_SOURCE = "custom_font_source";
    /** Name of the imported font file, shown in settings. */
    static final String FONT_FILE = "custom_font_file";
    /** Screen refresh rate in Hz while TikTok is open; 0 lets TikTok decide. */
    static final String REFRESH_RATE = "refresh_rate";
    /** Holding a story or highlight opens the download sheet. */
    static final String STORY_DOWNLOAD = "story_download";
    /** Holding the enlarged profile photo saves it in full size. */
    static final String AVATAR_DOWNLOAD = "avatar_download";
    /** Holding a sticker in a chat adds "Download sticker" to TikTok's menu. */
    static final String CHAT_STICKER = "chat_sticker_download";
    /** Uploads as with TikTok's "Upload HD" switched on. */
    static final String HD_UPLOAD = "hd_upload";
    /** With HD upload: the encoder's bitrate floor in Mbit/s; 0 keeps TikTok's. */
    static final String HD_BITRATE = "hd_upload_mbps";
    /** TikTok features behind its own experiment flags, read once at start. */
    static final String READ_ALL = "inbox_read_all";
    static final String COMMENT_PHOTOS = "comment_multi_photos";
    static final String NO_HASHTAG_LIMIT = "no_hashtag_limit";
    static final String SPEED_3X = "speed_3x";
    static final String CAMERA_EXTRAS = "camera_extras";
    /** The random Android ID shown instead of the real one; made once. */
    static final String ANDROID_ID = "android_id_value";
    /** Languages left untranslated, e.g. "en, uk". */
    static final String TRANSLATE_EXCLUDE = "translate_exclude";
    static final String DOWNLOAD_NAME = "download_name_template";
    static final String DOWNLOAD_FOLDER = "download_folder";
    static final String DOWNLOAD_PLACE = "download_place";
    /** Comma-separated speeds for TikTok's speed menu; empty keeps TikTok's own list. */
    static final String SPEEDS = "custom_speeds";
    /** No region spoofing until the user picks a country (audit C1). */
    static final String DEFAULT_REGION = "";

    /** Keys whose hooks only take effect when TikTok starts. */
    static final String[] RESTART_KEYS = {COMMENT_REPOSTS, BLOCK_HOLD_REPOST, NEW_PROFILE, EXTRA_GESTURES, EXTRA_FAVORITES,
            EXTRA_COMMENT_MEDIA, EXTRA_COMMENT_TOOLS, EXTRA_CHAT_ARCHIVE, EXTRA_BACKGROUND_PLAY,
            EXTRA_AUTO_SCROLL, EXTRA_FEED_DATE, REGION, REGION_LANGUAGE, FEED_REGION_OWN, ADS, HIDE_INBOX_STORIES,
            HIDE_INBOX_SUGGESTED, COMMENT_NO_LIMIT, CLASSIC_EMOJI, OFFLINE_MORE, ACCENT, AMOLED, SPOOF_ANDROID_ID, SELF_REPOST, FONT,
            COMMENT_PHOTOS, NO_HASHTAG_LIMIT, SPEED_3X, CAMERA_EXTRAS, PIP_FEED, HIDE_PASSKEY, NO_MOTION_SENSORS, NO_TRACKERS, UPLOAD_ORIGINAL};

    private static final Map<String, Boolean> DEFAULTS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> FLAGS = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile SharedPreferences preferences;
    /** v1.5.2: context TikTok để báo bản chụp cấu hình về AppPatcher qua
     *  provider (root không đọc được file shared_prefs trên máy Nguyễn). */
    private static volatile Context appContext;
    private static volatile long lastReportAt;
    /** v1.4.1: true once the master switch has been read from disk (present, or absent
     *  with the default). Until then the module is OFF — see {@link #moduleEnabledRaw()}. */
    private static volatile boolean masterRead;
    private static volatile String region = DEFAULT_REGION;
    private static volatile int oldVideoDays = DEFAULT_OLD_VIDEO_DAYS;
    private static volatile int oldVideoHours;
    private static final Map<String, String> TEXTS = new ConcurrentHashMap<>();
    private static final Map<String, Long> NUMBERS = new ConcurrentHashMap<>();
    private static volatile FilterRules rules = FilterRules.NONE;
    private static volatile String startSnapshot;

    static {
        DEFAULTS.put(MODULE_ENABLED, true);
        DEFAULTS.put(ADS, true);
        DEFAULTS.put(LIVE, true);
        DEFAULTS.put(ACQUAINTANCES, true);
        DEFAULTS.put(SEEKBAR, true);
        DEFAULTS.put(NO_WATERMARK, true);
        DEFAULTS.put(DOWNLOAD_ANY, true);
        DEFAULTS.put(SCREENSHOTS, true);
        DEFAULTS.put(QUALITY_PICKER, false);
        DEFAULTS.put(AUTO_SCROLL, false);
        DEFAULTS.put(AUTO_SCROLL_PROFILES, false);
        DEFAULTS.put(COMMENT_MEDIA, true);
        DEFAULTS.put(SAVE_ALL_PHOTOS, false);
        DEFAULTS.put(COMMENT_REPOSTS, true);
        DEFAULTS.put(NEW_PROFILE, true);
        for (String key : EXTRA_GROUPS) DEFAULTS.put(key, true);
        DEFAULTS.put(CLEAN_LINKS, true);
        DEFAULTS.put(REGION_LANGUAGE, true);
        DEFAULTS.put(FEED_REGION_OWN, false);
        DEFAULTS.put(GHOST_STORIES, false);
        DEFAULTS.put(GHOST_HIGHLIGHTS, false);
        DEFAULTS.put(GHOST_PROFILE, false);
        DEFAULTS.put(GHOST_POSTS, false);
        DEFAULTS.put(GHOST_TYPING, false);
        DEFAULTS.put(GHOST_ONLINE, false);
        DEFAULTS.put(GHOST_READ, false);
        DEFAULTS.put(READ_ON_REPLY, false);
        DEFAULTS.put(MESSAGE_TIME, false);
        DEFAULTS.put(OLD_VIDEOS, false);
        DEFAULTS.put(HIDE_SEEN, false);
        DEFAULTS.put(KEEP_UNSENT, false);
        TEXTS.put(DOUBLE_TAP_ACTION, "like");
        DEFAULTS.put(ACCOUNT_DATE, false);
        DEFAULTS.put(LIVE_RECORD, false);
        DEFAULTS.put(PROMO, true);
        DEFAULTS.put(AI_CONTENT, false);
        DEFAULTS.put(CUSTOM_FILTER, false);
        DEFAULTS.put(REMEMBER_CLEAN, false);
        DEFAULTS.put(RESUME_POSITION, false);
        DEFAULTS.put(REMEMBER_SPEED, false);
        DEFAULTS.put(COPY_COMMENT_TEXT, true);
        DEFAULTS.put(EXTERNAL_BROWSER, true);
        DEFAULTS.put(HIDE_INBOX_STORIES, false);
        DEFAULTS.put(HIDE_INBOX_SUGGESTED, false);
        DEFAULTS.put(COMMENT_NO_LIMIT, false);
        DEFAULTS.put(CLASSIC_EMOJI, false);
        DEFAULTS.put(OFFLINE_MORE, false);
        DEFAULTS.put(SETTINGS_SIMPLE, true);
        DEFAULTS.put(ACCENT, false);
        DEFAULTS.put(BURN_IN, false);
        DEFAULTS.put(AUTHOR_REGION, false);
        DEFAULTS.put(REGION_DETAILS, false);
        DEFAULTS.put(COMMENT_HANDLE, false);
        DEFAULTS.put(KEEP_BRIGHTNESS, false);
        DEFAULTS.put(EXACT_TIME, false);
        DEFAULTS.put(EXACT_TIME_SECONDS, false);
        DEFAULTS.put(EXACT_COUNTS, false);
        DEFAULTS.put(HIDE_ROOT, false);
        DEFAULTS.put(HIDE_PASSKEY, false);
        DEFAULTS.put(NO_MOTION_SENSORS, false);
        DEFAULTS.put(NO_HDR, false);
        DEFAULTS.put(PREFER_H264, false);
        DEFAULTS.put(PHOTO_BEST, false);
        DEFAULTS.put(PIP_FEED, false);
        DEFAULTS.put(NO_TRACKERS, false);
        DEFAULTS.put(UPLOAD_ORIGINAL, false);
        DEFAULTS.put(NO_TIKTOK_ANALYTICS, false);
        DEFAULTS.put(NO_LOGIN_WALL, true);
        DEFAULTS.put(AUTO_TRANSLATE, false);
        DEFAULTS.put(HIDE_BUTTONS, false);
        DEFAULTS.put(HIDE_CAPTION, false);
        DEFAULTS.put(HIDE_MUSIC, false);
        DEFAULTS.put(HIDE_TAKO, false);
        DEFAULTS.put(BURN_IN_DIM, true);
        DEFAULTS.put(AMOLED, false);
        DEFAULTS.put(BLOCK_LOCATION, false);
        DEFAULTS.put(HIDE_VPN, false);
        DEFAULTS.put(SPOOF_ANDROID_ID, false);
        DEFAULTS.put(UNMUTE, false);
        DEFAULTS.put(SELF_REPOST, false);
        DEFAULTS.put(BLOCK_HOLD_REPOST, false);
        DEFAULTS.put(FONT, false);
        DEFAULTS.put(STORY_DOWNLOAD, false);
        DEFAULTS.put(AVATAR_DOWNLOAD, false);
        DEFAULTS.put(CHAT_STICKER, false);
        DEFAULTS.put(HD_UPLOAD, false);
        DEFAULTS.put(READ_ALL, false);
        DEFAULTS.put(COMMENT_PHOTOS, false);
        DEFAULTS.put(NO_HASHTAG_LIMIT, false);
        DEFAULTS.put(SPEED_3X, false);
        DEFAULTS.put(CAMERA_EXTRAS, false);
        // Automated messages are opt-in only.
        DEFAULTS.put(AUTO_STREAK, false);
        DEFAULTS.put(STREAK_ONLY_SELECTED, false);
    }

    private Prefs() { }

    static synchronized void load(Context context) {
        if (context != null) appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        if (context == null) return;
        if (preferences != null) {
            // v1.5.3: load() được gọi lại mỗi lần mở màn cài đặt TikTok.
            // Trước đây return ngay nên bản chụp chỉ báo một lần lúc tiến
            // trình khởi động; lần đó provider chưa sẵn sàng là mất hẳn.
            applyPendingRestore();
            reportSnapshot();
            return;
        }
        SharedPreferences loaded = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        // Assign before reading: a damaged value must not leave every toggle unsavable.
        preferences = loaded;
        try {
            read(loaded);
        } catch (RuntimeException damaged) {
            // read() already tolerates wrong-typed values key by key; anything else
            // keeps the in-memory defaults instead of crashing TikTok/settings.
        }
        startSnapshot = snapshot();
        applyPendingRestore();
        reportSnapshot();
    }

    /** v1.5.2: nhận bản khôi phục đang chờ từ AppPatcher và tự áp trong
     *  tiến trình TikTok (đúng cơ chế importJson gốc), không cần root ghi
     *  file. Áp xong báo ack kèm bản chụp mới để AppPatcher kiểm chứng. */
    private static void applyPendingRestore() {
        Context context = appContext;
        if (context == null || preferences == null) return;
        try {
            android.os.Bundle pending = context.getContentResolver().call(
                    com.apppatcher.module.TikTokSettingsProvider.URI,
                    "fetch_pending", null, null);
            if (pending == null) return;
            String json = pending.getString("json");
            long id = pending.getLong("id");
            if (json == null || json.isEmpty() || id == 0) return;
            if (!importJson(json)) return;
            android.os.Bundle ack = new android.os.Bundle();
            ack.putLong("id", id);
            ack.putString("json", export());
            ack.putString("pkg", context.getPackageName());
            context.getContentResolver().call(
                    com.apppatcher.module.TikTokSettingsProvider.URI, "ack", null, ack);
        } catch (Throwable ignored) { }
    }

    /** v1.5.2: báo bản chụp cấu hình hiện tại về AppPatcher cho sao lưu. */
    private static void reportSnapshot() { reportSnapshot(0); }

    private static void reportSnapshot(int attempt) {
        Context context = appContext;
        if (context == null || preferences == null) return;
        long now = System.currentTimeMillis();
        if (attempt == 0 && now - lastReportAt < 500) return;
        boolean ok = false;
        try {
            android.os.Bundle extras = new android.os.Bundle();
            extras.putString("json", export());
            extras.putString("pkg", context.getPackageName());
            ok = context.getContentResolver().call(
                    com.apppatcher.module.TikTokSettingsProvider.URI, "report", null, extras) != null;
        } catch (Throwable ignored) { }
        if (ok) { lastReportAt = System.currentTimeMillis(); return; }
        // Provider có thể chưa sẵn sàng lúc TikTok vừa khởi động nguội
        // (AppPatcher bị đóng băng/buộc dừng). Thử lại vài lần thay vì
        // mất bản chụp tới lần đổi công tắc sau.
        if (attempt < 4) {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    () -> reportSnapshot(attempt + 1), 1500L * (attempt + 1));
        }
    }

    /**
     * v1.3.9: đọc lại riêng cờ tổng từ đĩa. Shell có thể gạt cờ này khi TikTok
     * đang chạy; FLAGS trong bộ nhớ sẽ cũ cho tới khi TikTok khởi động lại,
     * mà màn cài đặt phải xám đúng ngay khi mở. Chỉ đọc đúng 1 khoá nên rẻ
     * và không chạm tới các giá trị khác.
     * v1.4.1: MODE_MULTI_PROCESS — shell sửa file trực tiếp (su + sed) sau lưng
     * TikTok, mà getSharedPreferences MODE_PRIVATE không bao giờ nạp lại map đã
     * cache (AOSP chỉ nạp lại khi MODE_MULTI_PROCESS hoặc targetSdk < Honeycomb),
     * nên đọc MODE_PRIVATE ở đây sẽ trả về giá trị cũ trong bộ nhớ và lần apply()
     * sau đó sẽ ghi cả map cũ đè lên thay đổi của shell. Cờ này bắt instance đã
     * cache kiểm tra lại file (mtime/size) và nạp lại khi file đã đổi, nên cả
     * FLAGS lẫn map trong bộ nhớ đều tươi sau lần gọi này.
     */
    /**
     * v1.5.0: nạp lại TOÀN BỘ cấu hình từ đĩa. Khôi phục sao lưu ghi file
     * shared_prefs từ ngoài (root) trong khi tiến trình TikTok có thể vẫn
     * sống hoặc sống lại ngay; load() chỉ chạy một lần nên FLAGS giữ giá
     * trị cũ (41/89) dù file trên đĩa đã là bản khôi phục (48/89).
     * MODE_MULTI_PROCESS bắt instance đã cache kiểm tra mtime/size và nạp
     * lại file đã đổi, sau đó read() cập nhật mọi FLAGS/TEXTS/NUMBERS.
     */
    static synchronized void reloadFromDisk(Context context) {
        if (context == null) return;
        try {
            SharedPreferences fresh = context.getSharedPreferences(
                    FILE, Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS);
            preferences = fresh;
            // v1.5.1: MODE_MULTI_PROCESS chỉ nạp lại khi mtime/size đổi;
            // khôi phục ghi tại chỗ có thể giữ nguyên size và mtime cùng
            // giây nên cache cũ vẫn thắng. Đọc thẳng file XML trên đĩa
            // (đúng file sao lưu/khôi phục ghi bằng root) rồi cập nhật
            // FLAGS từ map đó, không qua cache SharedPreferences.
            java.io.File file = new java.io.File(
                    new java.io.File(context.getFilesDir().getParentFile(), "shared_prefs"),
                    FILE + ".xml");
            if (file.isFile()) {
                String xml = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                readMap(com.apppatcher.module.backup.PrefsXml.parse(xml), fresh, false);
            } else {
                read(fresh);
            }
            startSnapshot = snapshot();
            applyPendingRestore();
            notifyChanged();
        } catch (Throwable ignored) { }
    }

    static void reloadMaster(Context context) {
        if (context == null) return;
        try {
            boolean value = context.getSharedPreferences(FILE, Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS)
                    .getBoolean(MODULE_ENABLED, true);
            FLAGS.put(MODULE_ENABLED, value);
            masterRead = true;
        } catch (RuntimeException ignored) { }
    }

    /**
     * Reads every key tolerating a wrong-typed stored value (audit T5): the value
     * falls back to its default and is rewritten with the right type, so one damaged
     * key neither aborts the whole load nor crashes the settings screen. Numbers
     * stored as int/long interchangeably keep their value.
     */
    private static void read(SharedPreferences loaded) {
        SettingsMigration.upgrade(loaded);
        readMap(loaded.getAll(), loaded, true);
    }

    private static void readMap(Map<String, ?> all, SharedPreferences loaded, boolean allowRepair) {
        SharedPreferences.Editor repair = null;
        repair = readMaster(all, loaded, repair);
        for (String key : DEFAULTS.keySet()) {
            if (MODULE_ENABLED.equals(key)) continue;
            Object value = all.get(key);
            if (value instanceof Boolean) {
                FLAGS.put(key, (Boolean) value);
            } else {
                FLAGS.put(key, DEFAULTS.get(key));
                if (all.containsKey(key)) {
                    if (repair == null) repair = loaded.edit();
                    repair.putBoolean(key, DEFAULTS.get(key));
                }
            }
        }
        Object actionValue = all.get(DOUBLE_TAP_ACTION);
        TEXTS.put(DOUBLE_TAP_ACTION, SettingsMigration.validAction(actionValue)
                ? (String) actionValue : all.containsKey(DOUBLE_TAP_ACTION) ? "none" : "like");
        if (all.containsKey(DOUBLE_TAP_ACTION)
                && !SettingsMigration.validAction(all.get(DOUBLE_TAP_ACTION))) {
            if (repair == null) repair = loaded.edit();
            repair.putString(DOUBLE_TAP_ACTION, TEXTS.get(DOUBLE_TAP_ACTION));
        }
        // Saved right away: otherwise a later change of the story switch would move this one too.
        if (!all.containsKey(GHOST_HIGHLIGHTS)) {
            FLAGS.put(GHOST_HIGHLIGHTS, FLAGS.get(GHOST_STORIES));
            if (repair == null) repair = loaded.edit();
            repair.putBoolean(GHOST_HIGHLIGHTS, FLAGS.get(GHOST_STORIES));
        }
        repair = readRegion(all, loaded, repair);
        oldVideoDays = Math.max(1, intValue(all, OLD_VIDEO_DAYS, DEFAULT_OLD_VIDEO_DAYS));
        oldVideoHours = Math.max(0, intValue(all, OLD_VIDEO_HOURS, 0));
        if (all.containsKey(OLD_VIDEO_DAYS) && !(all.get(OLD_VIDEO_DAYS) instanceof Integer)) {
            if (repair == null) repair = loaded.edit();
            repair.putInt(OLD_VIDEO_DAYS, oldVideoDays);
        }
        if (all.containsKey(OLD_VIDEO_HOURS) && !(all.get(OLD_VIDEO_HOURS) instanceof Integer)) {
            if (repair == null) repair = loaded.edit();
            repair.putInt(OLD_VIDEO_HOURS, oldVideoHours);
        }
        for (String key : new String[]{FILTER_WORDS, FILTER_AUTHORS, FILTER_COUNTRIES, SPEEDS, TRANSLATE_EXCLUDE, STREAK_STICKER,
                STREAK_STICKER_TITLE, STREAK_STICKER_URL, STREAK_EXCLUDED, ANDROID_ID, FONT_SOURCE, FONT_FILE, FEED_REGION,
                DOWNLOAD_NAME, DOWNLOAD_FOLDER}) {
            Object value = all.get(key);
            TEXTS.put(key, value instanceof String ? (String) value : "");
            if (all.containsKey(key) && !(value instanceof String)) {
                if (repair == null) repair = loaded.edit();
                repair.putString(key, "");
            }
        }
        for (String key : LONG_KEYS) {
            long fallback = ACCENT_COLOR.equals(key) ? DEFAULT_ACCENT
                    : OVERLAY_OPACITY.equals(key) ? 100 : 0;
            Object value = all.get(key);
            NUMBERS.put(key, value instanceof Number ? ((Number) value).longValue() : fallback);
            if (all.containsKey(key) && !(value instanceof Long)) {
                if (repair == null) repair = loaded.edit();
                repair.putLong(key, NUMBERS.get(key));
            }
        }
        if (repair != null && allowRepair) repair.commit();
        rebuildRules();
    }

    /**
     * v1.4.1: the master switch fails closed. It is ON by default only when the file
     * was read and the key is absent (a fresh install). A value stored with the wrong
     * type is not a readable "on": it reads as OFF and is repaired to OFF, so a damaged
     * value can never silently re-enable the module. When the load fails before this
     * key is reached, {@link #masterRead} stays false and the module stays OFF.
     */
    private static SharedPreferences.Editor readMaster(Map<String, ?> all,
                                                       SharedPreferences loaded,
                                                       SharedPreferences.Editor repair) {
        Object value = all.get(MODULE_ENABLED);
        if (value instanceof Boolean) {
            FLAGS.put(MODULE_ENABLED, (Boolean) value);
        } else if (!all.containsKey(MODULE_ENABLED)) {
            FLAGS.put(MODULE_ENABLED, true);
        } else {
            FLAGS.put(MODULE_ENABLED, false);
            if (repair == null) repair = loaded.edit();
            repair.putBoolean(MODULE_ENABLED, false);
        }
        masterRead = true;
        return repair;
    }

    private static int intValue(Map<String, ?> all, String key, int fallback) {
        Object value = all.get(key);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    /**
     * Region migration (audit C1): fresh installs and resets get no spoofing.
     * A region stored before the {@link #REGION_CHOSEN} flag existed was an explicit
     * pick (including "de" or off) and is kept exactly; only a never-chosen region
     * changes, from the old implicit Germany to off.
     */
    private static SharedPreferences.Editor readRegion(Map<String, ?> all,
                                                       SharedPreferences loaded,
                                                       SharedPreferences.Editor repair) {
        Object chosen = all.get(REGION_CHOSEN);
        Object stored = all.get(REGION);
        if (Boolean.TRUE.equals(chosen)) {
            region = stored instanceof String ? Regions.normalize((String) stored) : DEFAULT_REGION;
            if (all.containsKey(REGION) && !(stored instanceof String)) {
                if (repair == null) repair = loaded.edit();
                repair.putString(REGION, region);
            }
            return repair;
        }
        region = stored instanceof String ? Regions.normalize((String) stored) : DEFAULT_REGION;
        if (repair == null) repair = loaded.edit();
        repair.putBoolean(REGION_CHOSEN, true);
        if (all.containsKey(REGION) && !(stored instanceof String)) repair.putString(REGION, region);
        return repair;
    }

    /** Text strings, numbers and the region, besides the switches in {@link #DEFAULTS}. */
    private static final String[] TEXT_KEYS = {REGION, FILTER_WORDS, FILTER_AUTHORS, FILTER_COUNTRIES, SPEEDS, DOUBLE_TAP_ACTION, TRANSLATE_EXCLUDE,
            STREAK_STICKER, STREAK_STICKER_TITLE, STREAK_STICKER_URL, STREAK_EXCLUDED, FEED_REGION, DOWNLOAD_NAME, DOWNLOAD_FOLDER};
    private static final String[] LONG_KEYS = {FILTER_MIN_LIKES, FILTER_MIN_VIEWS, ACCENT_COLOR, OVERLAY_OPACITY, REFRESH_RATE, HD_BITRATE, STREAK_TIME, QUALITY_WIFI, QUALITY_MOBILE, DOWNLOAD_PLACE};

    /** Danh sách trắng + mặc định cho sao lưu toàn app (v1.4.6): đúng 126 key
     *  của export() gốc, loại android_id_value/font/playback_speed/legacy. */
    public static java.util.Map<String, Object> backupDefaults() {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (java.util.Map.Entry<String, Boolean> e : DEFAULTS.entrySet()) {
            out.put(e.getKey(), e.getValue());
        }
        out.put(REGION, DEFAULT_REGION);
        out.put(REGION_CHOSEN, true);
        for (String key : TEXT_KEYS) {
            if (!REGION.equals(key)) out.put(key, DOUBLE_TAP_ACTION.equals(key) ? "like" : "");
        }
        for (String key : LONG_KEYS) {
            out.put(key, ACCENT_COLOR.equals(key) ? DEFAULT_ACCENT
                    : OVERLAY_OPACITY.equals(key) ? 100L : 0L);
        }
        out.put(OLD_VIDEO_DAYS, DEFAULT_OLD_VIDEO_DAYS);
        out.put(OLD_VIDEO_HOURS, 0);
        return out;
    }

    /** All settings as JSON, for a backup the user keeps wherever they like. */
    static String export() {
        org.json.JSONObject json = new org.json.JSONObject();
        try {
            json.put("module", "AppPatcher");
            json.put("version", 1);
            for (String key : DEFAULTS.keySet()) json.put(key, on(key));
            json.put(REGION, region);
            json.put(REGION_CHOSEN, true);
            for (String key : TEXT_KEYS) if (!REGION.equals(key)) json.put(key, text(key));
            for (String key : LONG_KEYS) json.put(key, number(key));
            json.put(OLD_VIDEO_DAYS, oldVideoDays);
            json.put(OLD_VIDEO_HOURS, oldVideoHours);
        } catch (org.json.JSONException ignored) {
            // Keys and values are plain; this does not happen.
        }
        try {
            return json.toString(2);
        } catch (org.json.JSONException error) {
            return json.toString();
        }
    }

    /** Applies a backup from {@link #export()}. Unknown keys are ignored. */
    static synchronized boolean importJson(String text) {
        SharedPreferences current = preferences;
        if (current == null) return false;
        org.json.JSONObject json = SettingsMigration.backup(text);
        if (json == null) return false;
        // An editor is private until commit. Never commit a partial or incorrectly typed backup.
        SharedPreferences.Editor editor = current.edit();
        boolean recognized = false;
        for (String key : DEFAULTS.keySet()) {
            if (!json.has(key)) continue;
            Object value = json.opt(key);
            if (!(value instanceof Boolean)) return false;
            editor.putBoolean(key, (Boolean) value);
            recognized = true;
        }
        for (String key : TEXT_KEYS) {
            if (!json.has(key)) continue;
            Object value = json.opt(key);
            if (!(value instanceof String)) return false;
            String textValue = (String) value;
            if (REGION.equals(key)) {
                // A region in an imported backup is an explicit choice, even "de"/off.
                editor.putBoolean(REGION_CHOSEN, true);
            }
            if (REGION.equals(key) || FEED_REGION.equals(key)) {
                String code = textValue.trim();
                textValue = Regions.normalize(code);
                // Empty means off. An unknown code must not silently turn an existing region off.
                if (!code.isEmpty() && textValue.isEmpty()) return false;
            }
            editor.putString(key, textValue);
            recognized = true;
        }
        for (String key : LONG_KEYS) {
            if (!json.has(key)) continue;
            Object value = json.opt(key);
            if (!(value instanceof Integer || value instanceof Long) || ((Number) value).longValue() < 0) return false;
            editor.putLong(key, ((Number) value).longValue());
            recognized = true;
        }
        for (String key : new String[]{OLD_VIDEO_DAYS, OLD_VIDEO_HOURS}) {
            if (!json.has(key)) continue;
            Object value = json.opt(key);
            if (!(value instanceof Integer || value instanceof Long)) return false;
            long number = ((Number) value).longValue();
            if (number < (OLD_VIDEO_DAYS.equals(key) ? 1 : 0) || number > Integer.MAX_VALUE) return false;
            editor.putInt(key, (int) number);
            recognized = true;
        }
        if (!recognized) return false;
        boolean saved = editor.commit();
        // Android may have updated its in-memory copy even if writing to disk failed.
        read(current);
        notifyChanged();
        return saved;
    }

    /** True when a setting that is applied only at startup differs from the running process. */
    static boolean restartPending() {
        return startSnapshot != null && !startSnapshot.equals(snapshot());
    }

    static boolean loaded() { return preferences != null; }

    static boolean on(String key) {
        // v1.3.8: công tắc tổng — tắt thì mọi tính năng đọc thành tắt, vì
        // mọi hook đều đọc toggle qua on() mỗi lần gọi (xem Module.load).
        // v1.4.1: cả khoá tổng cũng qua moduleEnabledRaw(): trước khi cờ tổng
        // được đọc từ đĩa lần nào thì on() trả TẮT cho mọi khoá, kể cả chính nó
        // (fail closed — xem moduleEnabledRaw). Khoá chưa lưu lần nào dùng mặc
        // định (tổng: BẬT) — nhưng chỉ khi file đã đọc được mà key chưa có.
        if (!moduleEnabledRaw()) return false;
        Boolean value = FLAGS.get(key);
        if (value != null) return value;
        Boolean fallback = DEFAULTS.get(key);
        return fallback != null && fallback;
    }

    /** Giá trị thật của công tắc tổng, không qua cửa chặn (tránh đệ quy).
     *  v1.4.1: fail closed — trước khi cờ tổng được đọc từ đĩa lần nào (chưa load
     *  cài đặt, hoặc load lỗi giữa chừng), module coi như TẮT, kể cả khi FLAGS
     *  trống và DEFAULTS ghi BẬT. */
    private static boolean moduleEnabledRaw() {
        if (preferences == null || !masterRead) return false;
        Boolean value = FLAGS.get(MODULE_ENABLED);
        if (value != null) return value;
        Boolean fallback = DEFAULTS.get(MODULE_ENABLED);
        return fallback != null && fallback;
    }

    static void set(String key, boolean value) {
        // A retired switch or a text choice must never become a boolean in the live settings.
        if (EXTRA_FEATURES.equals(key) || NO_DOUBLE_TAP_LIKE.equals(key) || DOUBLE_TAP_ACTION.equals(key)) return;
        FLAGS.put(key, value);
        // The user just set the master switch explicitly, so its value is known now.
        if (MODULE_ENABLED.equals(key)) masterRead = true;
        SharedPreferences current = preferences;
        if (current != null) {
            // v1.4.1: re-assert the master switch from FLAGS. apply() writes the whole
            // cached map, so a stale map would otherwise overwrite a change the shell
            // made to the file (module_enabled=false) with the old value.
            SharedPreferences.Editor editor = current.edit().putBoolean(key, value);
            Boolean master = FLAGS.get(MODULE_ENABLED);
            if (master != null && !MODULE_ENABLED.equals(key)) editor.putBoolean(MODULE_ENABLED, master);
            editor.commit();
        }
        notifyChanged();
    }

    /** Selected spoof region as lower-case ISO code, or empty when disabled. */
    static String region() { return region; }

    /** The country recommendations come from: the own one when picked, else empty (the SIM's region). */
    static String feedRegion() {
        return on(FEED_REGION_OWN) ? Regions.normalize(text(FEED_REGION)) : "";
    }

    static void setRegion(String iso) {
        region = Regions.normalize(iso);
        SharedPreferences current = preferences;
        if (current != null) {
            current.edit().putString(REGION, region).putBoolean(REGION_CHOSEN, true).commit();
        }
        notifyChanged();
    }

    static int oldVideoDays() { return oldVideoDays; }

    static int oldVideoHours() { return oldVideoHours; }

    static long oldVideoSeconds() { return oldVideoHours > 0 ? oldVideoHours * 3600L : oldVideoDays * 86400L; }

    static void setOldVideoDays(int days) {
        oldVideoDays = Math.max(1, days);
        oldVideoHours = 0;
        SharedPreferences current = preferences;
        if (current != null) current.edit().putInt(OLD_VIDEO_DAYS, oldVideoDays).putInt(OLD_VIDEO_HOURS, 0).commit();
        notifyChanged();
    }

    static void setOldVideoHours(int hours) {
        oldVideoHours = Math.max(1, hours);
        SharedPreferences current = preferences;
        if (current != null) current.edit().putInt(OLD_VIDEO_HOURS, oldVideoHours).commit();
        notifyChanged();
    }

    /**
     * Every setting back to its default; the random device id stays, so TikTok does not see a new
     * device. Idea by RSR1337 (PR #14).
     */
    static synchronized void reset() {
        SharedPreferences current = preferences;
        if (current == null) return;
        SharedPreferences.Editor editor = current.edit();
        for (String key : DEFAULTS.keySet()) editor.remove(key);
        for (String key : TEXT_KEYS) editor.remove(key);
        for (String key : LONG_KEYS) editor.remove(key);
        editor.remove(EXTRA_FEATURES).remove(NO_DOUBLE_TAP_LIKE);
        // Reset means region spoofing off, settled — not back to a default country.
        editor.putBoolean(REGION_CHOSEN, true);
        editor.remove(OLD_VIDEO_DAYS).remove(OLD_VIDEO_HOURS).remove(FONT_SOURCE).remove(FONT_FILE);
        editor.commit();
        read(current);
        rebuildRules();
        notifyChanged();
    }

    /** Every switch and whether it is on, for bug reports. */
    static Map<String, Boolean> switches() {
        return new java.util.TreeMap<>(FLAGS);
    }

    static String text(String key) {
        String value = TEXTS.get(key);
        return value == null ? "" : value;
    }

    static String doubleTapAction() { return text(DOUBLE_TAP_ACTION); }

    static void setDoubleTapAction(String action) { setText(DOUBLE_TAP_ACTION, action); }

    static void setText(String key, String value) {
        if (DOUBLE_TAP_ACTION.equals(key) && !SettingsMigration.validAction(value)) return;
        TEXTS.put(key, value == null ? "" : value);
        SharedPreferences current = preferences;
        if (current != null) current.edit().putString(key, text(key)).commit();
        rebuildRules();
        notifyChanged();
    }

    static long number(String key) {
        Long value = NUMBERS.get(key);
        return value == null ? 0 : value;
    }

    static void setNumber(String key, long value) {
        NUMBERS.put(key, Math.max(0, value));
        SharedPreferences current = preferences;
        if (current != null) current.edit().putLong(key, number(key)).commit();
        rebuildRules();
        notifyChanged();
    }

    /** The user's filter as parsed rules; empty when nothing is configured. */
    static FilterRules rules() { return rules; }

    private static void rebuildRules() {
        rules = FilterRules.parse(text(FILTER_WORDS), text(FILTER_AUTHORS),
                number(FILTER_MIN_LIKES), number(FILTER_MIN_VIEWS), text(FILTER_COUNTRIES));
    }

    static String snapshot() {
        StringBuilder value = new StringBuilder(region);
        for (String key : RESTART_KEYS) value.append(on(key) ? '1' : '0');
        if (on(ACCENT)) value.append(number(ACCENT_COLOR));
        if (on(FONT)) value.append(text(FONT_SOURCE)).append(text(FONT_FILE));
        if (on(FEED_REGION_OWN)) value.append(text(FEED_REGION));
        return value.toString();
    }

    static void listen(Runnable listener) { LISTENERS.addIfAbsent(listener); }

    static void unlisten(Runnable listener) { LISTENERS.remove(listener); }

    /** Each listener on its own: one that fails neither stops the others nor closes TikTok. */
    private static void notifyChanged() {
        for (Runnable listener : LISTENERS) Safe.run("settings listener", listener).run();
        reportSnapshot();
    }
}
