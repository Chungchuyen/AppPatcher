package tn.loukious.facebookappadsremover.core

import java.net.URI

/**
 * Public reports contain discovery/configuration diagnostics, not a replay of
 * the user's activity. Unknown messages and multiline payload continuations
 * are omitted rather than trying to recognize every possible private value.
 */
internal object DiagnosticsReportSanitizer {
    // `logcat -v time`: parse the tag, never accept a line merely because its
    // message happens to mention FBAR (including logs from other applications).
    private val logLine = Regex(
        """^((?:\d{4}-)?\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+\s+[VDIWEAF]/([^\s(]+)\s*\(\s*\d+\): ?)(.*)$""",
    )
    // Một số ROM (ColorOS/Android mới) đổi định dạng mặc định của logcat -v time
    // sang threadtime: "MM-DD HH:MM:SS.mmm  pid  tid I Tag: message".
    private val threadTimeLine = Regex(
        """^((?:\d{4}-)?\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+\s+\d+\s+\d+\s+[VDIWEAF]\s+([^:\s]+)\s*: ?)(.*)$""",
    )
    private val hookTags = setOf(
        "FBAR.Account", "FBAR.Activity", "FBAR.Ads", "FBAR.AdsOptOut",
        "FBAR.Amoled", "FBAR.Background", "FBAR.Browser", "FBAR.CleanUrl",
        "FBAR.ContextDownload", "FBAR.Download", "FBAR.Feed", "FBAR.FeedGuard",
        "FBAR.GameAds", "FBAR.Hdr", "FBAR.Marketplace", "FBAR.NavTabs", "FBAR.Privacy",
        "FBAR.Refresh", "FBAR.Theme", "FBAR.Tray", "FBAR.VideoResume",
        "FBAR.Menu", "FBAR.Repost", "FBAR.ResumeStore", "FBAR.Download.Mix",
    )
    private val modulePrefixes = listOf(
        "Module loaded in process:", "Package loaded:", "Skipping background process ",
        "Facebook ready", "No onCreate declaration ", "onAppCreated failed",
        "App onCreate completed", "Settings init failed", "Failed to load dexkit ",
        "Thread contextClassLoader:", "No discovery cache", "Discovery ",
        "discovery cache ", "STABLE_CLASS ", "DexKit scanning:", "No dex source ",
        "Cache install failed", "Hooks installed from cache", "Ad filter installation failed",
        "AMOLED ", "Background-playback ", "Game-ads ", "Privacy ", "Navigation tab ",
        "Activity-list ", "Clean-URL ", "External-browser ", "Session backup ",
        "Account capture hook installed", "Dark-mode activity hook installed",
        "Video params capture hook installed", "Cached ", "Banner scan failed",
        "Newsfeed filter installation failed", "Ads opt-out installation failed",
        "Story viewer ", "Hide-seen-story ", "Dark-mode ", "Auto-refresh ",
        "Stories-tray ", "Download hook ", "Media-setup hook ", "Contextual ", "Video playback ",
        // v1.0.7: discovery trung thực — nguồn dex, thăm dò, kết quả từng phần.
        "DexKit native library ", "DexKit native load ", "Failed to load dexkit", "Probe stable classes:",
        "Secondary dex candidate ", "DexKit source ", "DexKit bridge create failed",
        "Discovery finished:", "Discovery incomplete:", "Discovery cache stored",
        "Discovery cache absent-retry", "Ad target discovery:", "Section failed: ",
        "Cache-hit install:", "Absent-retry due", "Proceeding to discovery",
    )
    // Tiền tố chẩn đoán dùng chung cho các hook (cài đặt/cache/anchor) — đều là
    // thông điệp lắp đặt của module, không chứa dữ liệu người dùng.
    private val genericHookPrefixes = listOf(
        "anchor not found", "cache saved", "cache save failed", "cached installation failed",
        "installation failed", "stale/partial cache", "health stage=", "pipeline=",
        "Ad filters:", "Ad filter:", "Banner scan:", "Banner filter:", "Banner cache ",
        "block-null fired", "Unclassified ad target", "Conflicting ad actions",
        "Discovery cache ", "Unknown Facebook version",
    )
    private val discoveryResult = Regex("""^(?:FOUND|NOT_FOUND|NOT_UNIQUE|QUERY_FAILED|RESOLVE_FAILED)\b""")
    private val hookDiagnostic = Regex(
        """^(?:hooked|hook failed|class resolve failed|stable class resolve failed|DexKit query failed|field missing|anchor not found|skipping string-table method)\b""",
        RegexOption.IGNORE_CASE,
    )
    // These prefixes come from installation messages, not user-controlled
    // Intent/media payloads. In particular, an arbitrary message containing
    // "hooked" or "installed" must never qualify as a diagnostic.
    private val hookPrefixes = mapOf(
        "FBAR.Hdr" to listOf("HDR off:", "decoder SDR request ", "surface HDR cap "),
        "FBAR.Account" to listOf(
            "no instance equals()", "authentication account changed",
            "account credentials cleared", "authentication session captured",
            "authentication store observer installed", "capture failed",
            "account-change listener failed", "account preference update failed",
        ),
        "FBAR.GameAds" to listOf(
            "blocked game ad activity launch to ", "launch blocker hook failed",
            "activity launch blocker install failed",
        ),
        "FBAR.Activity" to listOf(
            "activity-list dump armed on Activity.startActivityForResult",
            "activity-list hook failed", "startActivityForResult(Intent,int,Bundle) not found",
            "activity-list: component=",
        ),
        "FBAR.Menu" to listOf(
            "compact failed", "shorten failed", "reflow failed",
            "menu response filter failed", "menu response copy rejected",
            "menu response hook unavailable", "menu response names hidden entries",
            "menu caches reset",
        ),
        "FBAR.Repost" to listOf(
            "pref write failed", "post failed", "comment post failed",
        ),
        "FBAR.ResumeStore" to listOf(
            "store load failed", "store flush failed",
        ),
        "FBAR.Download.Mix" to listOf(
            "mix request failed", "mix error event", "local mux failed",
        ),
        "FBAR.Download" to listOf(
            "activity tracker registration failed", "params ctor hook failed",
            "no constructors hookable on ", "VideoPlayerParams ctor hook installed",
            "clipboard qualities trigger installed", "clipboard hook failed",
            "source field not unique on ", "expected 3 Uri fields on ",
            "media-setup payload fields not found on ", "media-setup capture hook installed on ",
            "capture hook installed on ",
        ),
        "FBAR.VideoResume" to listOf(
            "pause-method query failed for ", "position getter:", "tracking pair not found on ",
            "seek shape ambiguous on ", "params getter ambiguous on ",
            "player member resolution incomplete on ", "video-resume hooks installed on ",
            "no Application context", "lifecycle save registered", "lifecycle registration failed",
        ),
        "FBAR.Background" to listOf(
            "pause methods not found on ", "seek shape ambiguous on ",
            "manual-pause constant resolve failed", "member resolution incomplete on ",
            "background-playback hooks installed on ", "foreground tracker registration failed",
        ),
        "FBAR.ContextDownload" to listOf(
            "native story Save hook installed:", "native story Repost menu injection ready",
            "story contextual discovery failed", "reel discovery:",
            "native reel Download button installed via ", "reel native-button discovery failed",
            "cached reel factory signature changed:", "reel runtime metadata resolve failed",
            // v1.1.3: toàn bộ giai đoạn discovery/kích hoạt nút tải phải vào
            // được báo cáo (log bền), nếu không lại mất bằng chứng như v1.1.2.
            "story discovery", "download icon discovery:", "story hooks installed:",
            "story menu builder fired", "story save capability fired",
            "story Repost injection skipped:", "story Repost menu injection failed",
            "native Repost item appended", "native story Repost tapped",
            "reel candidate ", "reel hooks installed:", "reel sidebar builder fired",
            "reel sidebar assembly fired", "reel button injection skipped:",
            "native reel button injection failed", "native Download button appended",
            "native Repost button appended", "reel Repost icon ",
            "reel sidebar reached assembly", "reel button factory layout",
            "native reel Download tapped", "native reel Repost tapped",
            "contextual download discovery", "story native-menu runtime resolve failed",
            "reel factory/marker is no longer static", "reel builder hook failed",
            "reel factory hook failed", "reel assembly hook failed",
        ),
    )
    private val exceptionType = Regex(
        """^(?:Caused by: )?((?:[A-Za-z_$][\w$]*\.)*[A-Za-z_$][\w$]*(?:Exception|Error))(?::.*)?$""",
    )
    private val privateFields = Regex(
        """\b(?:access_?token|auth_?token|mAuthToken|FBTOKEN|FBFULLCOOKIE|cookies?|mSessionCookiesString|username|user_?id|video_?id|comment_?id|page_?id|nonce)\s*[:=]""",
        RegexOption.IGNORE_CASE,
    )
    private val urls = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://[^\s<>]+""")
    private val sessionFile = Regex("""FBAR-Session-[^\s/\\]+|(?:logged_in_|dbl_local_auth_)\d+""")
    private val longIdentifier = Regex("""(?<![\w$])\d{7,}(?:_\d+)*(?![\w$])""")
    private val privatePath = Regex("""/(?:data/(?:user(?:_de)?|data)|storage|sdcard)/[^\s,\]\)]+""")

    /** Return a shareable logcat line, or null for runtime/private payloads. */
    fun sanitizeLine(line: String): String? {
        val parsed = logLine.matchEntire(line) ?: threadTimeLine.matchEntire(line) ?: return null
        val prefix = parsed.groupValues[1]
        val sanitized = sanitizeMessage(parsed.groupValues[2], parsed.groupValues[3]) ?: return null
        return prefix + sanitized
    }

    /**
     * Same allowlist/redaction for one (tag, message) pair — used for the
     * in-process log buffer (L.snapshot), which has no logcat prefix.
     * Returns the shareable message text, or null to omit the line.
     */
    fun sanitizeMessage(tag: String, message: String): String? {
        val knownTag = tag in hookTags || tag in setOf(
            "FacebookAppAdsRemover", "FBAR.Discovery", "FBAR.Settings", "FBAR.Filter",
            "FBAR.Session", "FBAR.Cache",
        )
        if (!knownTag) return null

        // Throwable messages may contain request bodies, credentials or local
        // filenames. Keep their type for diagnosis; omit all stack/payload
        // continuation lines, which do not match the diagnostic allowlist.
        exceptionType.matchEntire(message.trim())?.let {
            return it.groupValues[1] + ": <message omitted>"
        }
        if (message.firstOrNull()?.isWhitespace() == true || privateFields.containsMatchIn(message)) return null

        val diagnostic = when (tag) {
            "FacebookAppAdsRemover" -> modulePrefixes.any(message::startsWith) ||
                hookDiagnostic.containsMatchIn(message)
            "FBAR.Discovery" -> discoveryResult.containsMatchIn(message)
            "FBAR.Settings" -> message.startsWith("toggle source:") || message.startsWith("getRemotePreferences(")
            "FBAR.Filter" -> message.startsWith("pipeline=") || message.startsWith("health stage=")
            "FBAR.Session" -> message == "session backup receiver registered" ||
                message == "session backup receiver registration failed"
            "FBAR.Activity" -> hookPrefixes.getValue(tag).any(message::startsWith)
            else -> discoveryResult.containsMatchIn(message) || hookDiagnostic.containsMatchIn(message) ||
                hookPrefixes[tag].orEmpty().any(message::startsWith) ||
                genericHookPrefixes.any(message::startsWith)
        }
        if (!diagnostic) return null

        // Discovery's RESOLVE_FAILED includes Throwable.toString() inline.
        // Other accepted diagnostics may also append an exception inline.
        val withoutExceptionMessage = message.replace(
            Regex("""((?:[A-Za-z_$][\w$]*\.)*[A-Za-z_$][\w$]*(?:Exception|Error)):.*"""),
            "$1: <message omitted>",
        )
        return redactUrls(withoutExceptionMessage)
            .replace(privatePath, "<private path>")
            .replace(sessionFile, "<session file>")
            .replace(longIdentifier, "<id>")
    }

    /** URI parsing keeps only a real network host, never userinfo or a file path. */
    internal fun redactUrls(message: String): String = urls.replace(message) { match ->
        val host = runCatching { URI(match.value).host }.getOrNull()
        if (host.isNullOrBlank()) "<link>" else "<link:$host>"
    }
}
