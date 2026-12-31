package tn.loukious.facebookappadsremover.ui

import com.apppatcher.module.R
import tn.loukious.facebookappadsremover.core.Settings

/**
 * The full toggle surface, in display order. Keys and defaults must stay in
 * sync with core.Settings (which documents the original-mod pref each one
 * mirrors). Subtitles record the hook-level effect, so the cost of each
 * switch is visible where it's flipped.
 *
 * A section may also carry non-toggle controls, declared through [extra]. That
 * is a typed field rather than a match on [ToggleSection.title] because the
 * title is display text: the session buttons were dispatched on the literal
 * "Account", and when no such section existed the code silently never ran.
 */
data class ToggleSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val default: Boolean,
    /** Sub-heading the switch is listed under on its page; switches of one group stay together. */
    val group: String? = null,
)

/**
 * Non-toggle controls rendered inside a section, below its switches. [NONE] is
 * the common case: a section that is only switches.
 */
enum class SectionExtra {
    NONE,

    /** Free-text keyword list for the feed filter, shown under its switch while that is on. */
    KEYWORDS,

    /** Session export/import buttons. */
    SESSION,

}

data class ToggleSection(
    val title: String,
    val toggles: List<ToggleSpec>,
    val extra: SectionExtra = SectionExtra.NONE,
)

/** Leading icon of each switch row, keyed by setting. */
val TOGGLE_ICONS: Map<String, Int> = mapOf(
    Settings.MODULE_ENABLED to R.drawable.fb_ic_shield,
    Settings.ADS_NEWS_FEED to R.drawable.fb_ic_newspaper,
    Settings.ADS_STORIES to R.drawable.fb_ic_stories,
    Settings.ADS_REELS to R.drawable.fb_ic_movie,
    Settings.ADS_MARKETPLACE to R.drawable.fb_ic_store,
    Settings.ADS_GAME_ADS to R.drawable.fb_ic_gamepad,
    Settings.ADS_FEED_GUARD to R.drawable.fb_ic_layers,
    Settings.FEED_THREADS to R.drawable.fb_ic_at,
    Settings.FEED_REELS to R.drawable.fb_ic_movie,
    Settings.FEED_SUGGESTIONS to R.drawable.fb_ic_sparkle,
    Settings.FEED_PYMK to R.drawable.fb_ic_group,
    Settings.FEED_STORIES to R.drawable.fb_ic_stories,
    Settings.FEED_AI_CONTENT to R.drawable.fb_ic_sparkle,
    Settings.FEED_KEYWORDS_ENABLED to R.drawable.fb_ic_label,
    Settings.FEED_AUTO_REFRESH_BLOCK to R.drawable.fb_ic_sync_disabled,
    Settings.STORIES_HIDE_SEEN to R.drawable.fb_ic_visibility_off,
    Settings.STORIES_HIDE_TRAY to R.drawable.fb_ic_feed,
    Settings.APPEARANCE_DARK to R.drawable.fb_ic_dark_mode,
    Settings.APPEARANCE_AMOLED to R.drawable.fb_ic_contrast,
    Settings.APPEARANCE_NO_HDR to R.drawable.fb_ic_contrast,
    Settings.APPEARANCE_ACCENT to R.drawable.fb_ic_sparkle,
    Settings.PRIVACY_ALLOW_CAPTURE to R.drawable.fb_ic_screenshot,
    Settings.PRIVACY_BLOCK_DETECTION to R.drawable.fb_ic_visibility_off,
    Settings.NAV_HIDE_REELS_TAB to R.drawable.fb_ic_movie,
    Settings.NAV_HIDE_MARKETPLACE_TAB to R.drawable.fb_ic_store,
    Settings.NAV_HIDE_GAMES_TAB to R.drawable.fb_ic_gamepad,
    Settings.NAVIGATION_ACTIVITY_LIST to R.drawable.fb_ic_bug,
    Settings.MENU_HIDE_PREFIX + "1606854132932955" to R.drawable.fb_ic_store,
    Settings.MENU_HIDE_PREFIX + "1120393419403920" to R.drawable.fb_ic_sparkle,
    Settings.MENU_HIDE_PREFIX + "113779435978566" to R.drawable.fb_ic_person,
    Settings.MENU_HIDE_PREFIX + "204127677323356" to R.drawable.fb_ic_tag,
    Settings.MENU_HIDE_PREFIX + "2392950137" to R.drawable.fb_ic_movie,
    Settings.MENU_HIDE_PREFIX + "513746992167374" to R.drawable.fb_ic_gamepad,
    Settings.MENU_HIDE_PREFIX + "183217215062060" to R.drawable.fb_ic_at,
    Settings.MENU_HIDE_PREFIX + "1450761518367453" to R.drawable.fb_ic_star,
    Settings.MENU_HIDE_PREFIX + "303257506544370" to R.drawable.fb_ic_history,
    Settings.MENU_HIDE_PREFIX + "586254444758776" to R.drawable.fb_ic_label,
    Settings.MENU_HIDE_PREFIX + "2361831622" to R.drawable.fb_ic_group,
    Settings.MENU_HIDE_PREFIX + "608920319153834" to R.drawable.fb_ic_feed,
    Settings.MENU_HIDE_PREFIX + "2344061033" to R.drawable.fb_ic_tag,
    Settings.MENU_HIDE_PREFIX + "250100865708545" to R.drawable.fb_ic_layers,
    Settings.MENU_HIDE_PREFIX + "102784766491910" to R.drawable.fb_ic_person,
    Settings.MENU_HIDE_PREFIX + "295535957817803" to R.drawable.fb_ic_shield,
    Settings.MENU_HIDE_PREFIX + "413854060266105" to R.drawable.fb_ic_shield,
    Settings.MENU_HIDE_PREFIX + "528216224033913" to R.drawable.fb_ic_apps,
    Settings.MENU_HIDE_PREFIX + "280033845760645" to R.drawable.fb_ic_block,
    Settings.MENU_HIDE_PREFIX + "2805739562851096" to R.drawable.fb_ic_store,
    Settings.MENU_HIDE_PREFIX + "938806990723633" to R.drawable.fb_ic_history,
    Settings.MENU_HIDE_PREFIX + "1188298679798386" to R.drawable.fb_ic_sparkle,
    Settings.MENU_HIDE_PREFIX + "847392651283475" to R.drawable.fb_ic_shield,
    Settings.MENU_HIDE_PREFIX + "580614790498088" to R.drawable.fb_ic_info,
    Settings.MENU_HIDE_PREFIX + "528235453869350" to R.drawable.fb_ic_bug,
    Settings.MENU_HIDE_PREFIX + "943638756156161" to R.drawable.fb_ic_shield,
    Settings.MENU_HIDE_PREFIX + "1407107379423635" to R.drawable.fb_ic_newspaper,
    Settings.MENU_HIDE_PREFIX + "401948974882678" to R.drawable.fb_ic_sparkle,
    Settings.MENU_HIDE_PREFIX + "342556368906156" to R.drawable.fb_ic_movie,
    Settings.MENU_HIDE_PREFIX + "1546306509211461" to R.drawable.fb_ic_at,
    Settings.MENU_HIDE_PREFIX + "124024574287414" to R.drawable.fb_ic_stories,
    Settings.MENU_HIDE_PREFIX + "217974574879787" to R.drawable.fb_ic_at,
    Settings.MENU_HIDE_PREFIX + "603734381593708" to R.drawable.fb_ic_at,
    Settings.MENU_EXPAND to R.drawable.fb_ic_layers,
    Settings.MENU_SECTION_PREFIX + "shortcut" to R.drawable.fb_ic_link,
    Settings.MENU_SECTION_PREFIX + "help" to R.drawable.fb_ic_info,
    Settings.MENU_SECTION_PREFIX + "settings" to R.drawable.fb_ic_shield,
    Settings.MENU_SECTION_PREFIX + "upsell" to R.drawable.fb_ic_sparkle,
    Settings.MENU_SECTION_PREFIX + "apps_from_facebook" to R.drawable.fb_ic_apps,
    Settings.LINKS_EXTERNAL_BROWSER to R.drawable.fb_ic_open_in_new,
    Settings.LINKS_CLEAN_URL to R.drawable.fb_ic_link,
    Settings.DOWNLOAD_USE_BROWSER to R.drawable.fb_ic_open_in_new,
    Settings.DOWNLOAD_SHOW_ICON to R.drawable.fb_ic_download,
    Settings.DOWNLOAD_CLIPBOARD to R.drawable.fb_ic_clipboard,
    Settings.VIDEO_RESUME to R.drawable.fb_ic_history,
    Settings.VIDEO_BACKGROUND to R.drawable.fb_ic_headphones,
    Settings.ACCOUNT_SESSION_TRACKING to R.drawable.fb_ic_person,
)

/** Icon and one-paragraph explanation shown for each section page. */
data class SectionInfo(val icon: Int, val intro: String)

val SECTION_INFO: Map<String, SectionInfo> = mapOf(
    "Module" to SectionInfo(R.drawable.fb_ic_shield,
        "Bật/tắt toàn bộ module Facebook. Tắt thì Facebook chạy như không có module: không hook nào được cài, không quét DexKit. Bật lại rồi khởi động lại Facebook để áp dụng."),
    "Quảng cáo" to SectionInfo(R.drawable.fb_ic_block,
        "Xoá quảng cáo trước khi Facebook hiển thị. Tắt một công tắc nếu phần nào đó của app không tải được."),
    "Lọc bảng tin" to SectionInfo(R.drawable.fb_ic_feed,
        "Ẩn các loại bài bạn không muốn thấy trên bảng tin. Ẩn quá nhiều có thể làm bảng tin tải chậm."),
    "Stories" to SectionInfo(R.drawable.fb_ic_stories, "Cách Stories hoạt động và nơi chúng xuất hiện."),
    "Giao diện" to SectionInfo(R.drawable.fb_ic_dark_mode, "Chủ đề và HDR của Facebook."),
    "Quyền riêng tư" to SectionInfo(R.drawable.fb_ic_shield,
        "Facebook chặn chụp màn hình ở một số nơi và có thể nhận biết khi bạn chụp. Các công tắc này chặn cả hai."),
    "Thanh điều hướng" to SectionInfo(R.drawable.fb_ic_tabs,
        "Dọn gọn thanh tab. Tab đã ẩn vẫn vào được từ menu."),
    "Liên kết" to SectionInfo(R.drawable.fb_ic_link, "Link web mở ở đâu, và Facebook có theo dõi lượt bấm của bạn không."),
    "Tải xuống" to SectionInfo(R.drawable.fb_ic_download, "Lưu ảnh, video, Reels và Stories về máy."),
    "Video" to SectionInfo(R.drawable.fb_ic_play, "Tính năng phát video bổ sung."),
    "Tài khoản" to SectionInfo(R.drawable.fb_ic_person,
        "Chuyển đăng nhập Facebook sang máy khác hoặc khôi phục sau khi cài lại, không cần đăng nhập lại. " +
            "File sao lưu cho toàn quyền truy cập tài khoản: hãy giữ riêng tư."),
    "Menu" to SectionInfo(R.drawable.fb_ic_visibility_off,
        "Ẩn các mục khỏi menu ≡. Các mục còn lại tự dồn lên lấp chỗ trống."),
)

/** Developer switches, shown on the Diagnostics page rather than with features. */
val DEBUG_TOGGLES: List<ToggleSpec> = listOf(
    ToggleSpec(
        Settings.NAVIGATION_ACTIVITY_LIST,
        "Ghi nhật ký màn hình đã mở",
        "Ghi từng màn hình nội bộ của Facebook vào nhật ký, để nó xuất hiện trong báo cáo",
        false,
    ),
)

private const val MENU_MAIN = "Mục trong menu"
private const val MENU_SHORTCUTS = "Lối tắt của bạn"
private const val MENU_SETTINGS = "Cài đặt & quyền riêng tư"
private const val MENU_HELP = "Trợ giúp & hỗ trợ"
private const val MENU_APPS = "Sản phẩm khác của Meta"
private const val MENU_UPDATES = "Cập nhật"

val TOGGLE_SECTIONS: List<ToggleSection> = listOf(
    ToggleSection("Module", listOf(
        ToggleSpec(
            Settings.MODULE_ENABLED,
            "Bật module Facebook",
            "Tắt để dừng toàn bộ tính năng của module trong Facebook. Bật lại rồi khởi động lại Facebook để áp dụng",
            true,
        ),
    )),
    ToggleSection("Quảng cáo", listOf(
        ToggleSpec(
            Settings.ADS_NEWS_FEED,
            "Chặn quảng cáo bảng tin",
            "Bài được tài trợ và băng chuyền quảng cáo trên bảng tin và trang cá nhân",
            true,
        ),
        ToggleSpec(
            Settings.ADS_STORIES,
            "Chặn quảng cáo Stories",
            "Stories được tài trợ và quảng cáo giữa các story",
            true,
        ),
        ToggleSpec(
            Settings.ADS_REELS,
            "Chặn quảng cáo Reels",
            "Quảng cáo và biểu ngữ trong Reels. Quảng cáo chèn giữa video cũng cần bật chặn quảng cáo Stories",
            true,
        ),
        ToggleSpec(
            Settings.ADS_MARKETPLACE,
            "Chặn quảng cáo Marketplace",
            "Tin đăng được tài trợ, được đẩy và quảng cáo video trong Marketplace",
            true,
        ),
        ToggleSpec(
            Settings.ADS_GAME_ADS,
            "Chặn quảng cáo game",
            "Quảng cáo trong Instant Games. Bạn vẫn nhận phần thưởng của quảng cáo thưởng đã bỏ qua",
            true,
        ),
        ToggleSpec(
            Settings.ADS_FEED_GUARD,
            "Bảo vệ bảng tin bổ sung",
            "Lớp thứ hai cho quảng cáo bảng tin: xoá cả quảng cáo Facebook đã lưu trước và hiện khi mở app ngoại tuyến hoặc cuộn lại. Cần bật Chặn quảng cáo bảng tin",
            true,
        ),
    )),
    ToggleSection("Lọc bảng tin", listOf(
        ToggleSpec(Settings.FEED_THREADS, "Ẩn bài Threads", "Bài từ Threads được gợi ý trên bảng tin", false),
        ToggleSpec(Settings.FEED_REELS, "Ẩn Reels", "Reels nằm trong bảng tin", false),
        ToggleSpec(
            Settings.FEED_SUGGESTIONS,
            "Ẩn gợi ý",
            "Bài viết và nhóm được gợi ý. Bảng tin có thể tải chậm hơn khi có nhiều gợi ý",
            false,
        ),
        ToggleSpec(Settings.FEED_PYMK, "Ẩn Những người bạn có thể biết", "Gợi ý kết bạn trên bảng tin", false),
        ToggleSpec(Settings.FEED_STORIES, "Ẩn Stories trong bảng tin", "Khối Stories nằm trong bảng tin", false),
        ToggleSpec(
            Settings.FEED_AI_CONTENT,
            "Ẩn nội dung do AI tạo",
            "Bài viết trên bảng tin và trang cá nhân được Facebook gắn nhãn tạo bằng AI",
            false,
        ),
        ToggleSpec(
            Settings.FEED_KEYWORDS_ENABLED,
            "Lọc theo từ khoá",
            "Ẩn bài chứa bất kỳ từ hoặc cụm từ nào trong danh sách của bạn, cách nhau bằng dấu phẩy",
            false,
        ),
        ToggleSpec(
            Settings.FEED_AUTO_REFRESH_BLOCK,
            "Chặn tự làm mới",
            "Ngăn bảng tin nhảy lên đầu và tải lại khi bạn quay lại app",
            false,
        ),
    ), SectionExtra.KEYWORDS),
    ToggleSection("Stories", listOf(
        ToggleSpec(Settings.STORIES_HIDE_SEEN, "Xem Stories không đánh dấu đã xem", "Xem story mà không xuất hiện trong danh sách người xem", false),
        ToggleSpec(
            Settings.STORIES_HIDE_TRAY,
            "Ẩn khay Stories",
            "Xoá hàng Stories ở đầu bảng tin",
            false,
        ),
    )),
    ToggleSection("Giao diện", listOf(
        ToggleSpec(Settings.APPEARANCE_DARK, "Ép chế độ tối", "Luôn dùng chủ đề tối của Facebook", false),
        ToggleSpec(
            Settings.APPEARANCE_AMOLED,
            "Chế độ đen AMOLED",
            "Nền đen tuyền trong chủ đề tối. Cần bật chủ đề tối",
            false,
        ),
        ToggleSpec(
            Settings.APPEARANCE_NO_HDR,
            "Tắt HDR",
            "Giữ độ sáng bình thường và chế độ bảo vệ mắt khi được hỗ trợ; kiểm tra Chẩn đoán nếu HDR vẫn còn",
            false,
        ),
        ToggleSpec(
            Settings.APPEARANCE_ACCENT,
            "Màu nhấn Material You",
            "Nút, link và điểm nhấn dùng màu nhấn hệ thống thay cho màu xanh Facebook. Android 12 trở lên",
            false,
        ),
    )),
    ToggleSection("Quyền riêng tư", listOf(
        ToggleSpec(Settings.PRIVACY_ALLOW_CAPTURE, "Cho phép chụp & quay màn hình", "Cho phép chụp và quay màn hình ở mọi nơi trong app", false),
        ToggleSpec(Settings.PRIVACY_BLOCK_DETECTION, "Chặn nhận biết chụp màn hình", "Facebook sẽ không biết khi bạn chụp màn hình", false),
    )),
    ToggleSection("Thanh điều hướng", listOf(
        ToggleSpec(
            Settings.NAV_HIDE_REELS_TAB,
            "Ẩn tab Reels",
            "Xoá nút Reels khỏi thanh tab. Reels vẫn mở được từ link và menu",
            false,
        ),
        ToggleSpec(
            Settings.NAV_HIDE_MARKETPLACE_TAB,
            "Ẩn tab Marketplace",
            "Xoá nút Marketplace khỏi thanh tab. Vẫn vào được từ menu",
            false,
        ),
        ToggleSpec(
            Settings.NAV_HIDE_GAMES_TAB,
            "Ẩn tab Game",
            "Xoá nút Game khỏi thanh tab. Vẫn vào được từ menu",
            false,
        ),
    )),
    ToggleSection("Menu", listOf(
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1606854132932955", "Ẩn Marketplace", "Xoá Marketplace khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1120393419403920", "Ẩn Meta AI", "Xoá Meta AI khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "113779435978566", "Ẩn Ảnh đại diện", "Xoá Ảnh đại diện khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "204127677323356", "Ẩn Gợi ý mua sắm", "Xoá Gợi ý mua sắm (gợi ý mua sắm) khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "2392950137", "Ẩn Reels", "Xoá Reels khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "513746992167374", "Ẩn Game", "Xoá Game khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "183217215062060", "Ẩn Chọc ghẹo", "Xoá Chọc ghẹo khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1450761518367453", "Ẩn Sinh nhật", "Xoá Sinh nhật khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "303257506544370", "Ẩn Kỷ niệm", "Xoá Kỷ niệm khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "586254444758776", "Ẩn Đã lưu", "Xoá Đã lưu khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "2361831622", "Ẩn Nhóm", "Xoá Nhóm khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "608920319153834", "Ẩn Bảng feed", "Xoá Bảng feed khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "2344061033", "Ẩn Sự kiện", "Xoá Sự kiện khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "250100865708545", "Ẩn Trang", "Xoá Trang khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "102784766491910", "Ẩn Tìm bạn bè", "Xoá Tìm bạn bè khỏi menu", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_EXPAND, "Hiện mọi mục",
            "Mở menu ở trạng thái mở rộng hoàn toàn và xoá nút Xem thêm", false, MENU_MAIN),
        ToggleSpec(Settings.MENU_SECTION_PREFIX + "shortcut", "Ẩn Lối tắt của bạn",
            "Xoá toàn bộ khối Lối tắt của bạn", false, MENU_SHORTCUTS),
        ToggleSpec(Settings.MENU_SECTION_PREFIX + "settings", "Ẩn toàn bộ mục này",
            "Xoá Cài đặt & quyền riêng tư cùng mọi thứ trong đó. Cài đặt vẫn vào được từ trang cá nhân", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "295535957817803", "Ẩn Cài đặt", "Xoá Cài đặt khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "413854060266105", "Ẩn Trung tâm quyền riêng tư", "Xoá Trung tâm quyền riêng tư khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "528216224033913", "Ẩn Yêu cầu thiết bị", "Xoá Yêu cầu thiết bị khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "280033845760645", "Ẩn Hoạt động quảng cáo của bạn", "Xoá Hoạt động quảng cáo của bạn khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "2805739562851096", "Ẩn Đơn hàng và thanh toán", "Xoá Đơn hàng và thanh toán khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "938806990723633", "Ẩn Lịch sử liên kết", "Xoá Lịch sử liên kết khỏi Cài đặt & quyền riêng tư", false, MENU_SETTINGS),
        ToggleSpec(Settings.MENU_SECTION_PREFIX + "help", "Ẩn toàn bộ mục này",
            "Xoá Trợ giúp & hỗ trợ cùng mọi thứ trong đó", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1188298679798386", "Ẩn Trợ lý hỗ trợ Meta AI", "Xoá Trợ lý hỗ trợ Meta AI khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "847392651283475", "Ẩn Trung tâm chống lừa đảo", "Xoá Trung tâm chống lừa đảo khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "580614790498088", "Ẩn Hỗ trợ", "Xoá Hỗ trợ khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "528235453869350", "Ẩn Báo cáo sự cố", "Xoá Báo cáo sự cố khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "943638756156161", "Ẩn An toàn", "Xoá An toàn khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1407107379423635", "Ẩn Điều khoản & chính sách", "Xoá Điều khoản & chính sách khỏi Trợ giúp & hỗ trợ", false, MENU_HELP),
        ToggleSpec(Settings.MENU_SECTION_PREFIX + "apps_from_facebook", "Ẩn toàn bộ mục này",
            "Xoá Sản phẩm khác của Meta cùng mọi thứ trong đó", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "401948974882678", "Ẩn Meta AI", "Xoá Meta AI khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "342556368906156", "Ẩn Edits", "Xoá Edits khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "1546306509211461", "Ẩn Threads", "Xoá Threads khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "124024574287414", "Ẩn Instagram", "Xoá Instagram khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "217974574879787", "Ẩn Messenger", "Xoá Messenger khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_HIDE_PREFIX + "603734381593708", "Ẩn WhatsApp", "Xoá WhatsApp khỏi Sản phẩm khác của Meta", false, MENU_APPS),
        ToggleSpec(Settings.MENU_SECTION_PREFIX + "upsell", "Ẩn Cập nhật",
            "Xoá mục Cập nhật cùng các thẻ quảng bá", false, MENU_UPDATES),
    )),
    ToggleSection("Liên kết", listOf(
        ToggleSpec(
            Settings.LINKS_EXTERNAL_BROWSER,
            "Mở link bằng trình duyệt ngoài",
            "Mở link web bằng trình duyệt mặc định. Trang Facebook và đăng nhập vẫn ở trong app",
            true,
        ),
        ToggleSpec(
            Settings.LINKS_CLEAN_URL,
            "Xoá theo dõi link",
            "Mở địa chỉ thật thay cho link chuyển hướng theo dõi của Facebook",
            false,
        ),
    )),
    ToggleSection("Tải xuống", listOf(
        ToggleSpec(Settings.DOWNLOAD_USE_BROWSER, "Tải qua trình duyệt", "Chuyển lượt tải cho trình duyệt. Tắt để lưu file trực tiếp bằng AppPatcher", true),
        ToggleSpec(
            Settings.DOWNLOAD_SHOW_ICON,
            "Hiện nút tải xuống",
            "Thêm nút Tải xuống cho Reels và tuỳ chọn Lưu cho Stories",
            true,
        ),
        ToggleSpec(
            Settings.DOWNLOAD_CLIPBOARD,
            "Tải nhanh từ link đã sao chép",
            "Khi bạn sao chép link video hoặc Reel, hộp thoại tải xuống sẽ hiện",
            false,
        ),
    )),
    ToggleSection("Video", listOf(
        ToggleSpec(Settings.VIDEO_RESUME, "Tiếp tục vị trí video", "Xem tiếp video từ chỗ bạn đã dừng", false),
        ToggleSpec(Settings.VIDEO_BACKGROUND, "Phát nền", "Video hiện tại tiếp tục phát khi tắt màn hình hoặc ở app khác", false),
    )),
    ToggleSection("Tài khoản", listOf(
        ToggleSpec(
            Settings.ACCOUNT_SESSION_TRACKING,
            "Theo dõi phiên đăng nhập (xuất phiên)",
            "Mặc định tắt để chuyển tài khoản nhanh hoạt động. Bật rồi khởi động lại Facebook nếu cần xuất/nhập phiên hoặc Đăng lại",
            false,
        ),
    ), SectionExtra.SESSION),
)
