package tn.loukious.facebookappadsremover.hooks

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import org.luckypray.dexkit.query.enums.StringMatchType
import tn.loukious.facebookappadsremover.core.Discovery
import tn.loukious.facebookappadsremover.core.HookTarget
import tn.loukious.facebookappadsremover.core.L
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * Xoá quảng cáo và bài AI khỏi bài viết trên trang cá nhân
 * (lấy chọn lọc từ FacebookAppAdsRemover gốc, commit 2cf1d73, v1.4.5).
 *
 * Trang cá nhân tải bài riêng, bộ lọc bảng tin không thấy chúng. Một
 * component vẽ từng bài ở đó; nó vốn đã vẽ trống cho bài không hiện được,
 * và làm vậy ở đây cho bài cần ẩn.
 *
 * Các bộ lọc bảng tin khác không dùng: chúng nói về thứ Facebook gợi ý,
 * còn trang cá nhân là do người dùng chủ động mở.
 */
internal object ProfilePostsHook {
    private const val TAG = "FBAR.Profile"
    const val CACHE_KEY = "profile.renderPost"
    private const val STORY = "com.facebook.graphql.model.GraphQLStory"

    /** F1: lỗi/trùng = retry; thiếu site = incomplete, hẹn quét lại. */
    @Volatile var lastDiscoveryFailed = false
    @Volatile var lastDiscoveryIncomplete = false

    private val targets = listOf(
        HookTarget(
            key = CACHE_KEY,
            description = "Posts on a profile (component vẽ bài trang cá nhân)",
        ) { bridge ->
            bridge.findMethod {
                matcher {
                    paramCount = 1
                    addUsingString("sponsored_timeline_stories_test_key", StringMatchType.Equals)
                }
            }.filter { !Modifier.isStatic(it.modifiers) && it.returnTypeName != "void" }
        },
    )

    private val signals = object : FeedItemSignals {
        override fun category(item: Any): String? = null
        override fun sponsored(item: Any): Boolean = AiTransparencyInspector.isSponsoredStory(item)
        override fun aiContent(item: Any): Boolean = AiTransparencyInspector.isAiContent(item)
        override fun searchableText(item: Any): String? = null
    }

    /** Đường DexKit: dò và hook component vẽ bài; trả methods cho cache. */
    fun install(module: XposedInterface, bridge: org.luckypray.dexkit.DexKitBridge,
                classLoader: ClassLoader): List<Method>? {
        lastDiscoveryFailed = false
        lastDiscoveryIncomplete = false
        val reports = try {
            Discovery().discover(bridge, classLoader, targets)
        } catch (t: Throwable) {
            lastDiscoveryFailed = true
            lastDiscoveryIncomplete = true
            L.w(TAG, "DexKit query failed for profile posts", t)
            return null
        }
        val methods = ArrayList<Method>()
        for (report in reports) {
            if (report.status != Discovery.Status.FOUND) {
                lastDiscoveryIncomplete = true
                if (report.status != Discovery.Status.NOT_FOUND) lastDiscoveryFailed = true
                L.w(TAG, "${report.status} profile posts site: ${report.key}")
                continue
            }
            val render = report.methods.singleOrNull()
            if (render == null) {
                lastDiscoveryFailed = true
                lastDiscoveryIncomplete = true
                L.w(TAG, "profile posts site not unique: ${report.methods.size} methods")
                continue
            }
            if (hookSite(module, render)) methods.add(render) else {
                lastDiscoveryFailed = true
                lastDiscoveryIncomplete = true
            }
        }
        return if (methods.isEmpty()) null else methods
    }

    /** Đường cache-hit: hook site đã dò trước đó. */
    fun installCached(module: XposedInterface, methods: List<Method>): Boolean {
        val render = methods.singleOrNull() ?: return false
        return hookSite(module, render)
    }

    private fun hookSite(module: XposedInterface, render: Method): Boolean {
        if (AdFilterHook.isStringDispatchTable(render)) {
            L.w(TAG, "skipping string-table method: ${render.declaringClass.name}.${render.name}")
            return false
        }
        return try {
            module.hook(render).intercept(HidePost)
            FeedFilterDiagnostics.installed(FeedPipeline.PROFILE)
            L.i(TAG, "hooked posts on profiles: ${render.declaringClass.name}.${render.name}")
            true
        } catch (t: Throwable) {
            L.w(TAG, "hook failed on ${render.declaringClass.name}.${render.name}", t)
            false
        }
    }

    private object HidePost : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            FeedFilterDiagnostics.invoked(FeedPipeline.PROFILE)
            val config = FeedContentRules.config()
                .copy(enabledCategories = emptySet(), keywords = emptyList())
            val filter = FeedContentRules.engine(FeedPipeline.PROFILE, signals, config)
            val story = chain.thisObject?.takeIf { filter.active }?.let(::storyOf)
                ?: return chain.proceed()
            val decision = filter.decide(story)
            FeedFilterDiagnostics.renderInspected(FeedPipeline.PROFILE, decision, config.aiContent)
            if (!decision.remove) return chain.proceed()
            FeedFilterDiagnostics.blocked(FeedPipeline.PROFILE, decision)
            return null
        }
    }

    private val fields = ConcurrentHashMap<Class<*>, List<Field>>()

    /** Bài viết component đang vẽ; trường khai kiểu interface tên đổi theo bản. */
    internal fun storyOf(component: Any): Any? = fields.getOrPut(component.javaClass) {
        component.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
            .onEach { it.isAccessible = true }
    }.firstNotNullOfOrNull { field ->
        runCatching { field.get(component) }.getOrNull()
            ?.takeIf { it.javaClass.name == STORY }
    }
}
