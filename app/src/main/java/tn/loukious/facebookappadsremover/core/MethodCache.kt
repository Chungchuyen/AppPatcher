package tn.loukious.facebookappadsremover.core

import android.content.Context
import android.os.Build
import com.apppatcher.module.BuildConfig
import java.lang.reflect.Method

/**
 * Persistent discovery cache — the same trick the original mod used:
 * a DexKit/dexplore scan over Facebook's ~148MB secondary-dex archive takes
 * minutes on every cold start, and during that window NO hooks are installed
 * (ads slip straight through). The mod cached its dex-search results in
 * SharedPreferences and re-scanned only when the app version changed; this
 * does the same, so after the first launch of a given FB build all hooks
 * install within ~1s of the secondary dexes attaching to the classloader.
 */
object MethodCache {

    private const val PREFS = "fbar_discovery_cache"
    private const val KEY_VERSION = "version"
    /** Bump when resolver semantics/serialized cache contracts change, even
     * if the developer keeps the module's public versionCode unchanged.
     */
    private const val KEY_SCHEMA = "schema"
    private const val KEY_MODULE_VERSION = "moduleVersion"
    // 5 (AppPatcher v1.0.6): ép quét sạch một lần, bỏ cache/sentinel "absent"
    // tích từ các bản gộp trước (banner cache từng lệch khoá moduleVersion nên
    // có thể mất hook banner vĩnh viễn — xem AdFilterHook.installBannerScan).
    // Từ nay CACHE_SCHEMA là khoá duy nhất khi ngữ nghĩa resolver thay đổi;
    // tăng version AppPatcher không còn xoá cache.
    // 6 (AppPatcher v1.1.4): ép xoá cache discovery một lần, quét sạch từ
    // đầu như gốc mỗi bản module. Cache giữ qua version + archive dex cũ là
    // nghi phạm làm method sai tồn tại qua mọi bản sửa chuyển tài khoản/
    // nút tải; vòng này loại hẳn nghi phạm đó. Quảng cáo có thể lọt trong
    // lúc quét đầu sau khi cài v1.1.4.
    // 7 (AppPatcher v1.1.6): quét lại target Reels sau khi thu hẹp banner
    // generic + guard ngữ cảnh tài khoản cho hook chứa REELS (bật Reels
    // từng làm mất chuyển tài khoản nhanh trên Facebook 590).
    // 8 (AppPatcher v1.1.8): guard stack không ổn định (v1.1.7 lại kẹt,
    // tắt Reels thì được) nên loại lớp mơ hồ khỏi điều kiện Reels:
    // AdsOptOut spoof tắt hẳn, banner sweep chứa REELS bỏ hẳn, target
    // state-machine/launch-params mơ hồ bị skip, sponsoredPoolAdd phải
    // có bằng chứng sponsored. Bump để cache cũ bị loại và quét lại.
    private const val CACHE_SCHEMA = 9 // v1.4.5: bai viet tren trang ca nhan (ProfilePostsHook)
    private const val KEY_TARGETS = "targets" // "key=Class#m:p,p;Class#m:p;\n..." per line
    private const val KEY_CLASS_PREFIX = "class:"
    /**
     * v1.0.7: epoch-ms when a cache containing "absent" sentinels for
     * critical anchors (feed ads / download button) must be re-scanned.
     * An absent anchor can be a genuine Facebook-build change OR a scan
     * that ran against a partial/stale dex; locking it forever (the old
     * behaviour) meant one bad scan disabled ads blocking permanently.
     * 0/absent = no retry scheduled (complete scan, everything found).
     */
    private const val KEY_ABSENT_RETRY_AT = "absentRetryAt"

    /** Cached hook methods for the current FB version, or null on miss. */
    fun loadMethods(context: Context, classLoader: ClassLoader): Map<String, List<Method>>? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostVersion = versionCode(context)
        if (hostVersion <= 0 || prefs.getInt(KEY_VERSION, -1) != hostVersion) return null
        if (prefs.getInt(KEY_SCHEMA, -1) != CACHE_SCHEMA) return null
        // AppPatcher tăng version mỗi lần sửa: không dùng moduleVersion làm
        // khoá cache nữa, nếu không mỗi bản cập nhật lại quét DexKit vài phút
        // và quảng cáo lọt qua trong lúc quét. CACHE_SCHEMA là khoá duy nhất
        // khi ngữ nghĩa resolver thay đổi.
        val all = prefs.getString(KEY_TARGETS, null) ?: return null
        return decodeMethods(all, classLoader).also { methods ->
            if (methods == null) {
                L.w("FBAR.Cache", "Stale or malformed cached methods (forcing rediscovery)")
            }
        }
    }

    /** Empty is a valid completed scan; null means a stale or malformed snapshot. */
    internal fun decodeMethods(all: String, classLoader: ClassLoader): Map<String, List<Method>>? {
        val out = mutableMapOf<String, List<Method>>()
        for (line in all.split('\n')) {
            if (line.isBlank()) continue
            val idx = line.indexOf('=')
            if (idx <= 0) return null
            val methods = mutableListOf<Method>()
            // Object-array type names contain a semicolon too ([LType;).
            // That terminator precedes either a parameter comma or the real
            // method separator. Preserve it when reading existing caches.
            for (spec in line.substring(idx + 1).split(Regex(";(?=[^,;]|$)"))) {
                if (spec.isBlank()) continue
                val method = resolveMethod(spec, classLoader)
                if (method == null) {
                    // An obfuscated name/parameter change must not silently
                    // degrade a 4-method hook family to an unrelated subset.
                    return null
                }
                methods.add(method)
            }
            // The writer omits empty roles. A nonblank row without methods
            // is incomplete data, not a completed scan with no targets.
            if (methods.isEmpty()) return null
            out[line.substring(0, idx)] = methods
        }
        // Class-only hooks and explicit "absent" outcomes still constitute a
        // complete cache. Requiring a Method here repeats discovery forever
        // on Facebook builds where none of the method anchors resolve.
        return out
    }

    /** Cached auxiliary class name (e.g. the newsfeed filter Runnable). */
    fun loadClass(context: Context, key: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostVersion = versionCode(context)
        if (hostVersion <= 0 || prefs.getInt(KEY_VERSION, -1) != hostVersion) return null
        if (prefs.getInt(KEY_SCHEMA, -1) != CACHE_SCHEMA) return null
        // AppPatcher tăng version mỗi lần sửa: không dùng moduleVersion làm
        // khoá cache nữa, nếu không mỗi bản cập nhật lại quét DexKit vài phút
        // và quảng cáo lọt qua trong lúc quét. CACHE_SCHEMA là khoá duy nhất
        // khi ngữ nghĩa resolver thay đổi.
        return prefs.getString(KEY_CLASS_PREFIX + key, null)?.takeIf { it.isNotBlank() }
    }

    /** Drop only a failed hook's auxiliary state; keep other cached targets. */
    fun invalidateClass(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_CLASS_PREFIX + key).apply()
    }

    /**
     * Buộc lần mở Facebook sau quét DexKit lại từ đầu (chỉ dùng khi một cache
     * phụ như banner đã stale mà đường cache-hit không có bridge để quét lại,
     * tránh mất hook đó vĩnh viễn như bẫy moduleVersion trước v1.0.6).
     */
    fun invalidateAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_SCHEMA).apply()
    }

    /**
     * True when the stored cache carries absent sentinels whose retry
     * deadline has passed — the caller should re-run discovery instead of
     * trusting them (falling back to this cache if the rescan fails).
     */
    fun absentRetryDue(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostVersion = versionCode(context)
        if (hostVersion <= 0 || prefs.getInt(KEY_VERSION, -1) != hostVersion) return false
        if (prefs.getInt(KEY_SCHEMA, -1) != CACHE_SCHEMA) return false
        val retryAt = prefs.getLong(KEY_ABSENT_RETRY_AT, 0L)
        return retryAt > 0L && now >= retryAt
    }

    /** Mốc hẹn quét lại absent/retry đang lưu (0 = không hẹn). */
    fun absentRetryAt(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_ABSENT_RETRY_AT, 0L)

    /**
     * F10: đẩy mốc hẹn quét lại thêm một khoảng khi lần quét lại thất
     * bại/chưa hoàn tất, để không quét toàn bộ mỗi lần mở Facebook.
     * Chỉ áp khi cache hiện tại còn khớp version/schema; không có cache
     * thì lần mở sau vẫn quét như cũ.
     */
    fun deferAbsentRetry(context: Context, retryAt: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostVersion = versionCode(context)
        if (hostVersion <= 0 || prefs.getInt(KEY_VERSION, -1) != hostVersion) return
        if (prefs.getInt(KEY_SCHEMA, -1) != CACHE_SCHEMA) return
        prefs.edit().putLong(KEY_ABSENT_RETRY_AT, retryAt).apply()
    }

    /** Schema đang lưu trên đĩa (-1 nếu chưa có), để log cache purge. */
    fun cachedSchema(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_SCHEMA, -1)

    fun currentSchema(): Int = CACHE_SCHEMA

    /** Human-readable cache state for the diagnostics header. */
    fun describe(context: Context, now: Long = System.currentTimeMillis()): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val retryAt = prefs.getLong(KEY_ABSENT_RETRY_AT, 0L)
        val retry = when {
            retryAt <= 0L -> "không hẹn thử lại"
            now >= retryAt -> "đã tới hạn thử lại mục absent"
            else -> "thử lại mục absent sau ${(retryAt - now) / 3_600_000L} giờ"
        }
        return "bản Facebook=${prefs.getInt(KEY_VERSION, -1)}, " +
            "schema=${prefs.getInt(KEY_SCHEMA, -1)}, " +
            "mục tiêu=${prefs.getString(KEY_TARGETS, null)?.length ?: 0} ký tự, $retry"
    }

    /**
     * Stores a complete discovery snapshot. Returns false when nothing was
     * written (unknown host version or disk write failed) so the caller can
     * report it honestly instead of claiming hooks are cached.
     * [absentRetryAt] > 0 schedules a rescan for absent critical anchors.
     */
    fun store(
        context: Context,
        methods: Map<String, List<Method>>,
        classes: Map<String, String>,
        absentRetryAt: Long = 0L,
    ): Boolean {
        val hostVersion = versionCode(context)
        if (hostVersion <= 0) {
            L.w("FBAR.Cache", "Unknown Facebook version; skipping cache write")
            return false
        }
        val serialized = encodeMethods(methods)
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            // A complete discovery snapshot replaces any obsolete role keys.
            // Partial overwrites previously let retired class:* keys survive.
            .clear()
            .putInt(KEY_VERSION, hostVersion)
            .putInt(KEY_SCHEMA, CACHE_SCHEMA)
            .putInt(KEY_MODULE_VERSION, BuildConfig.VERSION_CODE)
            .putString(KEY_TARGETS, serialized)
            .putLong(KEY_ABSENT_RETRY_AT, absentRetryAt)
        for ((k, v) in classes) editor.putString(KEY_CLASS_PREFIX + k, v)
        // commit(), not apply(): this runs on the discovery thread, and a
        // silently-lost async write is exactly how a "successful" scan used
        // to leave an empty cache behind.
        val ok = runCatching { editor.commit() }.getOrDefault(false)
        if (ok) {
            L.i("FBAR.Cache", "Discovery cache stored: ${methods.size} target group(s), " +
                "${classes.size} class entr(ies), absentRetryAt=$absentRetryAt")
        } else {
            L.w("FBAR.Cache", "Discovery cache store failed (commit returned false)")
        }
        return ok
    }

    /**
     * v1.1.0: cập nhật riêng hai mục nút tải (story/reel) sau một lần quét
     * targeted chạy nền, giữ nguyên mọi mục quảng cáo đã cache. Quét lại toàn
     * bộ chỉ vì reel "absent" từng làm quảng cáo lọt qua vài phút mỗi lần.
     * Trả false nếu cache hiện tại không còn khớp version/schema Facebook.
     */
    fun updateContextual(
        context: Context,
        storyKey: String,
        storyMethods: List<Method>?,
        storyState: String,
        reelKey: String,
        reelMethods: List<Method>?,
        reelState: String,
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hostVersion = versionCode(context)
        if (hostVersion <= 0 || prefs.getInt(KEY_VERSION, -1) != hostVersion) return false
        if (prefs.getInt(KEY_SCHEMA, -1) != CACHE_SCHEMA) return false
        val existing = prefs.getString(KEY_TARGETS, null) ?: return false
        val lines = linkedMapOf<String, String>()
        for (line in existing.split('\n')) {
            if (line.isBlank()) continue
            val idx = line.indexOf('=')
            if (idx <= 0) return false
            lines[line.substring(0, idx)] = line
        }
        fun putMethods(key: String, methods: List<Method>?) {
            if (methods.isNullOrEmpty()) {
                lines.remove(key)
            } else {
                lines[key] = encodeMethods(mapOf(key to methods)).trimEnd('\n')
            }
        }
        putMethods(storyKey, storyMethods)
        putMethods(reelKey, reelMethods)
        val editor = prefs.edit()
            .putString(KEY_TARGETS, lines.values.joinToString("\n") + "\n")
            .putString(KEY_CLASS_PREFIX + storyKey, storyState)
            .putString(KEY_CLASS_PREFIX + reelKey, reelState)
        val ok = runCatching { editor.commit() }.getOrDefault(false)
        L.i("FBAR.Cache", "Contextual download cache updated: story=$storyState " +
            "reel=${reelState.take(24)} ok=$ok")
        return ok
    }

    internal fun encodeMethods(methods: Map<String, List<Method>>): String {
        val sb = StringBuilder()
        for ((key, list) in methods) {
            if (list.isEmpty()) continue
            sb.append(key).append('=')
            for (m in list) {
                sb.append(m.declaringClass.name).append('#').append(m.name)
                sb.append(':').append(m.parameterTypes.joinToString(",") { it.name })
                sb.append(';')
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    /** "Class#name:param,param" -> Method via the app classloader. */
    private fun resolveMethod(spec: String, cl: ClassLoader): Method? = runCatching {
        val hash = spec.indexOf('#')
        val colon = spec.indexOf(':', hash)
        if (hash <= 0 || colon < 0) return@runCatching null
        val cls = Class.forName(spec.substring(0, hash), false, cl)
        val name = spec.substring(hash + 1, colon)
        val paramNames = spec.substring(colon + 1).split(',').filter { it.isNotBlank() }
        val params = paramNames.mapNotNull { resolveType(it, cl) }
        if (params.size != paramNames.size) return@runCatching null
        cls.getDeclaredMethod(name, *params.toTypedArray())
    }.getOrNull()

    private fun resolveType(name: String, cl: ClassLoader): Class<*>? = when (name) {
        "void" -> java.lang.Void.TYPE
        "boolean" -> java.lang.Boolean.TYPE
        "byte" -> java.lang.Byte.TYPE
        "short" -> java.lang.Short.TYPE
        "int" -> java.lang.Integer.TYPE
        "long" -> java.lang.Long.TYPE
        "float" -> java.lang.Float.TYPE
        "double" -> java.lang.Double.TYPE
        "char" -> java.lang.Character.TYPE
        else -> runCatching { Class.forName(name, false, cl) }.getOrNull()
    }

    private fun versionCode(context: Context): Int = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt()
        else @Suppress("DEPRECATION") pi.versionCode
    }.getOrDefault(-1)
}
