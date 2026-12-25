package tn.loukious.facebookappadsremover.hooks

import android.content.Context
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldData
import org.luckypray.dexkit.result.MethodData
import tn.loukious.facebookappadsremover.core.L
import tn.loukious.facebookappadsremover.core.Settings
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/** Native Facebook download entry points modelled after Morphe's patches. */
object ContextualDownloadHook {

    private const val TAG = "FBAR.ContextDownload"

    const val STORY_CACHE_KEY = "download.context.story"
    const val REEL_CACHE_KEY = "download.context.reel"
    // v1.1.3: bump cả hai schema (story native-v4 -> v5, reel native-v7 -> v8)
    // để cache absent của v1.1.2 bị coi là stale và quét lại ngay lần mở
    // Facebook đầu tiên sau khi cài, với lớp discovery rộng hơn + log bền.
    const val STORY_CACHE_VERSION = "native-v6"
    // This schema is independent of the module's versionCode: old negatives
    // must not silently suppress a revised discovery algorithm on an update.
    private const val STORY_ABSENT_PREFIX = "absent-native-v6|"
    private const val REEL_ABSENT_PREFIX = "absent-native-v10|"
    private const val REEL_META_PREFIX = "native-v10|"
    // Absent của nút tải chỉ khoá tối đa 30 phút (v1.1.3): quét targeted
    // chạy nền sau khi hook quảng cáo đã cài từ cache nên thử lại sớm là an
    // toàn; khoá hàng giờ chỉ làm vòng thử trên máy thật bị chậm oan.
    private const val NEGATIVE_RETRY_MS = 30L * 60 * 1000

    private const val STORY_MORE_MENU =
        "com.facebook.stories.viewer.ui.buckets.regular.topbar.menu.StoryViewerMoreButtonCallback"
    private const val STORY_CARD = "com.facebook.stories.model.StoryCard"
    private const val VIDEO_PLAYER_PARAMS = "com.facebook.video.engine.api.VideoPlayerParams"
    private const val FB_USER_SESSION = "com.facebook.auth.usersession.FbUserSession"
    private const val SAVE_STORY_ATTEMPTED = "save_story_attempted"
    private const val REEL_SIDEBAR = "UDDSideBarComponent"
    private const val DOWNLOAD_ROW = "fds_control_download_video"
    private const val FUNCTION1 = "kotlin.jvm.functions.Function1"
    private const val LABEL = "Tải xuống"
    private const val REPOST_LABEL = "Đăng lại"
    private const val TEST_ID = "download_button"
    private const val REPOST_TEST_ID = "repost_button"
    private const val CAPTION = ""
    private const val REEL_REPOST_ICON_NAME = "RESHARE"
    private const val STORY_REPOST_ICON_NAME = "RESHARE"

    data class Result(
        val storyMethods: List<Method>?,
        val reelMethods: List<Method>?,
        val reelMetadata: String?,
    )

    private data class ReelMetadata(
        val iconOwner: String,
        val iconField: String,
        val iconWrapper: String,
        val playerField: String,
        val contextField: String,
        // v1.1.3: sidebar có thể nhận thêm tham số; ghi rõ arg nào chứa
        // scoped object có Context field thay vì giả định arg 0.
        val contextArgIndex: Int = 0,
        // v1.1.4: layout factory suy luận (slot nhãn/icon/test-id/Function1/
        // int/boolean) — mẫu cứng 578/587 không còn khớp Facebook 590.
        val factoryLayout: ReelFactoryLayout? = null,
    ) {
        fun encode(): String = REEL_META_PREFIX + listOf(
            iconOwner,
            iconField,
            iconWrapper,
            playerField,
            contextField,
            contextArgIndex.toString(),
            factoryLayout?.encode() ?: "",
        ).joinToString("|")

        companion object {
            fun decode(raw: String?): ReelMetadata? {
                if (raw == null || !raw.startsWith(REEL_META_PREFIX)) return null
                val parts = raw.removePrefix(REEL_META_PREFIX).split('|')
                if (parts.size != 7 || parts.take(6).any { it.isBlank() }) return null
                return ReelMetadata(
                    iconOwner = parts[0],
                    iconField = parts[1],
                    iconWrapper = parts[2],
                    playerField = parts[3],
                    contextField = parts[4],
                    contextArgIndex = parts[5].toIntOrNull() ?: return null,
                    factoryLayout = ReelFactoryLayout.decode(parts[6]) ?: return null,
                )
            }
        }
    }

    private data class ReelRuntime(
        val builder: Method,
        val factory: Method,
        val assembly: Method,
        val marker: Method,
        val iconField: Field,
        val iconWrapper: Class<*>,
        val playerField: Field,
        val contextField: Field,
        val contextArgIndex: Int = 0,
        val factoryLayout: ReelFactoryLayout? = null,
    )

    private data class StoryRuntime(
        val builder: Method,
        val contextField: Field,
        val storyField: Field,
        val menuItemCtor: Constructor<*>,
        val handlerType: Class<*>,
        val iconType: Class<*>,
    )

    private enum class ReelAction { DOWNLOAD, REPOST }

    private data class ReelCall(
        val owner: Any,
        val scoped: Any?,
        var factoryTemplate: Array<Any?>? = null,
        var injected: Boolean = false,
    )

    private val hookedStoryBuilders: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val hookedStoryCapabilities: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val hookedStoryHandlers: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val reelAppendCount = java.util.concurrent.atomic.AtomicInteger()
    private val reelHandlerFires = ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
    private val hookedReelBuilders: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val hookedReelFactories: MutableSet<Method> = ConcurrentHashMap.newKeySet()
    private val hookedReelAssemblies: MutableSet<Method> = ConcurrentHashMap.newKeySet()

    private val storyMenuDepth = ThreadLocal.withInitial { 0 }
    private val reelCall = ThreadLocal<ReelCall?>()

    // Log vài lần kích hoạt đầu của mỗi hook nút tải: phân biệt "hook cài
    // nhưng Facebook không gọi tới" với "gọi tới mà chèn nút thất bại".
    private val storyBuilderFires = java.util.concurrent.atomic.AtomicInteger(0)
    private val storyCapabilityFires = java.util.concurrent.atomic.AtomicInteger(0)
    private val reelBuilderFires = java.util.concurrent.atomic.AtomicInteger(0)
    private val reelAssemblyFires = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile private var reelRuntime: ReelRuntime? = null
    @Volatile private var storyRuntime: StoryRuntime? = null

    /** Retry unsuccessful discovery periodically even if FB's version is unchanged. */
    fun reelCacheNeedsRescan(raw: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (ReelMetadata.decode(raw) != null) return false
        val failedAt = raw?.takeIf { it.startsWith(REEL_ABSENT_PREFIX) }
            ?.removePrefix(REEL_ABSENT_PREFIX)?.toLongOrNull() ?: return true
        return failedAt <= 0L || failedAt > now || now - failedAt >= NEGATIVE_RETRY_MS
    }

    /** Nhận cả absent của schema cũ để chẩn đoán nói đúng "absent" thay vì "có". */
    fun isReelAbsent(raw: String?): Boolean = raw?.startsWith("absent-") == true

    fun reelDiscoveryFailedEntry(): String = REEL_ABSENT_PREFIX + System.currentTimeMillis()

    /**
     * Story cache stale khi: chưa có, schema cũ (native-v3 trở xuống, kể cả
     * "absent" trần của bản trước), hoặc absent đã quá hạn thử lại 2 giờ.
     */
    fun storyCacheNeedsRescan(raw: String?, now: Long = System.currentTimeMillis()): Boolean {
        if (raw == STORY_CACHE_VERSION) return false
        val failedAt = raw?.takeIf { it.startsWith(STORY_ABSENT_PREFIX) }
            ?.removePrefix(STORY_ABSENT_PREFIX)?.toLongOrNull() ?: return true
        return failedAt <= 0L || failedAt > now || now - failedAt >= NEGATIVE_RETRY_MS
    }

    fun isStoryAbsent(raw: String?): Boolean =
        raw == "absent" || raw?.startsWith("absent-") == true

    fun storyDiscoveryFailedEntry(): String = STORY_ABSENT_PREFIX + System.currentTimeMillis()

    fun install(
        module: XposedInterface,
        bridge: DexKitBridge,
        classLoader: ClassLoader,
    ): Result {
        L.i(TAG, "contextual download discovery started (story=$STORY_CACHE_VERSION reel=$REEL_META_PREFIX)")
        val story = discoverStory(module, bridge, classLoader)
        val reel = discoverReel(module, bridge, classLoader)
        L.i(TAG, "contextual download discovery done: story=${story != null} reel=${reel != null}")
        return Result(story, reel?.first, reel?.second)
    }

    fun installStoryCached(module: XposedInterface, methods: List<Method>): Boolean =
        hookStoryMethods(module, methods)

    fun installReelsCached(
        module: XposedInterface,
        classLoader: ClassLoader,
        methods: List<Method>,
        metadata: String,
    ): Boolean {
        val meta = ReelMetadata.decode(metadata) ?: return false
        return installReelRuntime(module, classLoader, methods, meta)
    }

    // --------------------------------------------------------------- stories

    private fun discoverStory(
        module: XposedInterface,
        bridge: DexKitBridge,
        classLoader: ClassLoader,
    ): List<Method>? = runCatching {
        var path = "native"
        val methods = ContextualDiscoverySelection.withFallback(
            primary = { findNativeStoryMethods(bridge, classLoader) },
            fallback = {
                path = "legacy"
                L.w(TAG, "story discovery: native path failed, trying legacy anchor")
                findLegacyStoryMethods(bridge, classLoader)
            },
        )
        check(hookStoryMethods(module, methods)) { "No story methods were hooked" }
        L.i(TAG, "story discovery: path=$path builder=${methods[0].declaringClass.name}." +
            "${methods[0].name} capability=${methods[1].declaringClass.name}.${methods[1].name} " +
            "handler=${methods[2].declaringClass.name}.${methods[2].name}")
        L.i(TAG, "native story Save hook installed: ${methods[2].declaringClass.name}")
        L.i(TAG, "native story Repost menu injection ready")
        methods
    }.onFailure { L.w(TAG, "story contextual discovery failed: ${it.message}", it) }.getOrNull()

    private fun findNativeStoryMethods(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
    ): List<Method> {
        // 587 moved save_story_attempted behind a string-table lookup. Derive
        // the Save action from the native download-icon menu row instead of
        // treating unrelated saving analytics as the tap handler's class.
        val icon = findDownloadIcon(bridge)
        L.i(TAG, "story discovery: download icon=${icon.declaredClassName}.${icon.fieldName} " +
            "type=${icon.typeName}")
        val listBuilder = "com.google.common.collect.ImmutableList\$Builder"
        val menuMethods = bridge.findMethod {
            matcher { declaredClass(STORY_MORE_MENU) }
        }
        val builders = menuMethods.filter { method ->
            listBuilder in method.paramTypeNames && method.usingFields.any {
                it.field.declaredClassName == icon.declaredClassName &&
                    it.field.fieldName == icon.fieldName
            } && method.invokes.any {
                it.isConstructor && StoryMenuSignature.accepts(it.paramTypeNames, icon.typeName)
            }
        }
        L.i(TAG, "story discovery: ${menuMethods.size} StoryViewerMoreButtonCallback methods, " +
            "${builders.size} native Save menu builder candidate(s)")
        check(builders.size == 1) {
            "Expected 1 native story Save menu builder, found ${builders.size}"
        }
        val builderData = builders.single()
        val menuItemCtor = builderData.invokes.filter {
            it.isConstructor && StoryMenuSignature.accepts(it.paramTypeNames, icon.typeName)
        }.distinctBy(MethodData::descriptor).single()
        val actionCtors = builderData.invokes.filter { called ->
            called.isConstructor && Context::class.java.name in called.paramTypeNames &&
                STORY_CARD in called.paramTypeNames && called.declaredClass?.methods?.any {
                    it.returnTypeName == "void" &&
                        it.paramTypeNames == listOf(menuItemCtor.declaredClassName)
                } == true
        }.distinctBy { it.declaredClassName }
        L.i(TAG, "story discovery: ${actionCtors.size} native Save action candidate(s)")
        check(actionCtors.size == 1) {
            "Expected 1 native story Save action, found ${actionCtors.size}"
        }
        val actionClass = actionCtors.single().declaredClass
            ?: error("Save-story action class could not be resolved")
        val actionClassName = actionClass.name

        val handlers = actionClass.methods.filter {
            it.methodName != "<init>" && it.returnTypeName == "void" &&
                it.paramTypeNames == listOf(menuItemCtor.declaredClassName)
        }
        return resolveStoryMethods(builderData, handlers, actionClassName, classLoader)
    }

    private fun findLegacyStoryMethods(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
    ): List<Method> {
        // Older supported builds expose the Save action through this analytics
        // anchor. Keep their original discovery path if the native row cannot
        // be selected or validated; do not install anything until it validates.
        val actionHits = bridge.findMethod {
            matcher { usingStrings(SAVE_STORY_ATTEMPTED) }
        }.filter { it.returnTypeName == "void" && it.paramCount == 1 }
        L.i(TAG, "story discovery (legacy): ${actionHits.size} save_story_attempted action(s)")
        check(actionHits.size == 1) {
            "Expected 1 save-story action fingerprint, found ${actionHits.size}"
        }
        val actionClass = actionHits.single().declaredClass
            ?: error("Save-story action class could not be resolved")
        val actionClassName = actionClass.name
        val builders = bridge.findMethod {
            matcher { declaredClass(STORY_MORE_MENU) }
        }.filter { method ->
            method.invokes.any { it.isConstructor && it.declaredClassName == actionClassName }
        }
        check(builders.size == 1) {
            "Expected 1 story menu builder creating $actionClassName, found ${builders.size}"
        }
        val handlers = actionClass.methods.filter {
            it.methodName != "<init>" && it.returnTypeName == "void" && it.paramCount == 1
        }
        return resolveStoryMethods(builders.single(), handlers, actionClassName, classLoader)
    }

    private fun resolveStoryMethods(
        builderData: MethodData,
        handlers: List<MethodData>,
        actionClassName: String,
        classLoader: ClassLoader,
    ): List<Method> {
        // Same shape Morphe patches: a non-framework virtual ()Z call.
        val capabilities = builderData.invokes.filter { called ->
            called.paramCount == 0 &&
                called.returnTypeName == "boolean" &&
                !Modifier.isStatic(called.modifiers) &&
                !called.declaredClassName.startsWith("java.") &&
                !called.declaredClassName.startsWith("android.")
        }.distinctBy(MethodData::descriptor)
        L.i(TAG, "story discovery: ${capabilities.size} save capability candidate(s), " +
            "${handlers.size} tap handler(s) on $actionClassName")
        check(capabilities.size == 1) {
            "Expected 1 story save capability, found ${capabilities.size}"
        }

        check(handlers.size == 1) {
            "Expected 1 story tap handler on $actionClassName, found ${handlers.size}"
        }

        val methods = listOf(
            builderData.getMethodInstance(classLoader),
            capabilities.single().getMethodInstance(classLoader),
            handlers.single().getMethodInstance(classLoader),
        )
        // Validate without logging or installing hooks so a rejected native
        // candidate can fall back cleanly to the older analytics path.
        resolveStoryRuntime(methods[0], methods[2])
        return methods
    }

    private fun findDownloadIcon(bridge: DexKitBridge, enumType: String? = null): FieldData {
        val fields = bridge.findMethod {
            matcher { usingStrings(DOWNLOAD_ROW) }
        }.flatMap { it.usingFields }.map { it.field }.filter { field ->
            Modifier.isStatic(field.modifiers) && if (enumType == null) {
                field.declaredClassName == field.typeName
            } else {
                // Reels already establish the enum type from the native icon
                // wrapper. Older builds may expose it through a holder class.
                field.typeName == enumType
            }
        }.distinctBy { it.descriptor }
        // Facebook 590 có thể lộ thêm field holder cùng type enum; field nằm
        // ngay trên chính enum (declaredClass == type) là hằng icon thật,
        // ưu tiên nó thay vì chết vì "found 2" như điều kiện cứng cũ.
        val selfDeclared = fields.filter { it.declaredClassName == it.typeName }
        val chosen = when {
            selfDeclared.size == 1 -> selfDeclared.single()
            fields.size == 1 -> fields.single()
            else -> null
        }
        L.i(TAG, "download icon discovery: ${fields.size} candidate(s) " +
            fields.joinToString(", ") { "${it.declaredClassName}.${it.fieldName}" } +
            " -> chosen=${chosen?.let { "${it.declaredClassName}.${it.fieldName}" }}")
        check(chosen != null) { "Expected 1 native download icon, found ${fields.size}" }
        return chosen
    }

    private fun hookStoryMethods(module: XposedInterface, methods: List<Method>): Boolean {
        if (methods.size != 3) return false
        val builder = methods[0]
        val capability = methods[1]
        val handler = methods[2]
        val runtime = runCatching { resolveStoryRuntime(builder, handler) }
            .onFailure { L.w(TAG, "story native-menu runtime resolve failed", it) }
            .getOrNull() ?: return false
        storyRuntime = runtime
        // Chỉ đánh dấu "đã hook" SAU KHI hook thành công và đòi đủ cả 3:
        // bản cũ add vào set trước khi hook, cài được 1/3 cũng báo thành
        // công — cache ghi "story=có" trong khi menu không bao giờ hiện nút.
        fun hookOne(method: Method, set: MutableSet<Method>, hooker: Hooker, label: String) {
            if (set.contains(method)) return
            runCatching {
                method.isAccessible = true
                module.hook(method).intercept(hooker)
                set.add(method)
            }.onFailure { L.w(TAG, "story $label hook failed", it) }
        }
        hookOne(builder, hookedStoryBuilders, StoryMenuBuilderHook, "menu-builder")
        hookOne(capability, hookedStoryCapabilities, StoryCapabilityHook, "capability")
        hookOne(handler, hookedStoryHandlers, StoryActionHook, "action")

        val complete = hookedStoryBuilders.contains(builder) &&
            hookedStoryCapabilities.contains(capability) &&
            hookedStoryHandlers.contains(handler)
        L.i(TAG, "story hooks installed: builder=${hookedStoryBuilders.contains(builder)} " +
            "capability=${hookedStoryCapabilities.contains(capability)} " +
            "handler=${hookedStoryHandlers.contains(handler)} complete=$complete")
        return complete
    }

    private object StoryMenuBuilderHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val previous = storyMenuDepth.get() ?: 0
            storyMenuDepth.set(previous + 1)
            return try {
                val result = chain.proceed()
                val showIcon = Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true)
                if (storyBuilderFires.incrementAndGet() <= 3) {
                    L.i(TAG, "story menu builder fired (#${storyBuilderFires.get()}), " +
                        "showIcon=$showIcon owner=${chain.thisObject?.javaClass?.name}")
                }
                if (showIcon) {
                    val owner = chain.thisObject
                    if (owner != null) {
                        runCatching { appendStoryRepost(chain, owner) }
                            .onFailure { L.w(TAG, "story Repost menu injection failed", it) }
                    }
                }
                result
            } finally {
                storyMenuDepth.set(previous)
            }
        }
    }

    private fun resolveStoryRuntime(builder: Method, handler: Method): StoryRuntime {
        val menuItemClass = handler.parameterTypes.singleOrNull()
            ?: error("Story action no longer takes one menu item")
        val ctor = menuItemClass.declaredConstructors.singleOrNull { constructor ->
            val p = constructor.parameterTypes
            p.size == 10 &&
                p[0].isInterface &&
                p[1].isEnum &&
                CharSequence::class.java.isAssignableFrom(p[2]) &&
                p[3] == Integer::class.java && p[4] == Integer::class.java &&
                p[5] == Integer::class.java && p[6] == String::class.java &&
                p[7] == String::class.java && p[8] == Int::class.javaPrimitiveType &&
                p[9] == Boolean::class.javaPrimitiveType
        } ?: error("Story menu item constructor changed: ${menuItemClass.name}")
        ctor.isAccessible = true

        val owner = builder.declaringClass
        val contextField = owner.declaredFields.singleOrNull {
            Context::class.java.isAssignableFrom(it.type)
        } ?: error("Story menu owner no longer has one Context field")
        val storyField = owner.declaredFields.singleOrNull { it.type.name == STORY_CARD }
            ?: error("Story menu owner no longer has one StoryCard field")
        contextField.isAccessible = true
        storyField.isAccessible = true

        return StoryRuntime(
            builder = builder,
            contextField = contextField,
            storyField = storyField,
            menuItemCtor = ctor,
            handlerType = ctor.parameterTypes[0],
            iconType = ctor.parameterTypes[1],
        )
    }

    private fun appendStoryRepost(chain: XposedInterface.Chain, owner: Any) {
        val runtime = storyRuntime ?: run {
            L.w(TAG, "story Repost injection skipped: runtime not resolved")
            return
        }
        val builderIndex = runtime.builder.parameterTypes.indexOfFirst {
            it.name == "com.google.common.collect.ImmutableList\$Builder"
        }
        if (builderIndex < 0) {
            L.w(TAG, "story Repost injection skipped: no ImmutableList.Builder parameter")
            return
        }
        val listBuilder = chain.args.getOrNull(builderIndex) ?: run {
            L.w(TAG, "story Repost injection skipped: list builder argument is null")
            return
        }
        val context = runtime.contextField.get(owner) as? Context ?: run {
            L.w(TAG, "story Repost injection skipped: owner Context field is null")
            return
        }
        val storyCard = runtime.storyField.get(owner) ?: run {
            L.w(TAG, "story Repost injection skipped: owner StoryCard field is null")
            return
        }
        val icon = enumConstant(runtime.iconType, STORY_REPOST_ICON_NAME) ?: run {
            L.w(TAG, "story Repost icon $STORY_REPOST_ICON_NAME not present")
            return
        }

        val loader = runtime.handlerType.classLoader ?: ContextualDownloadHook::class.java.classLoader
        val clickHandler = Proxy.newProxyInstance(loader, arrayOf(runtime.handlerType)) { proxy, method, args ->
            when (method.name) {
                "toString" -> "FBARStoryRepostHandler"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.getOrNull(0)
                else -> {
                    if (method.parameterCount == 1) {
                        L.i(TAG, "native story Repost tapped")
                        DownloadHook.openStoryRepost(context, storyCard)
                    }
                    null
                }
            }
        }
        val item = runtime.menuItemCtor.newInstance(
            clickHandler,
            icon,
            null,
            null,
            null,
            null,
            // Match Facebook's native Save-story layout: its visible label
            // lives in A06 (resource id). For a custom string, Wkb.A08 is the
            // direct-string fallback for that same *primary* label slot. Our
            // previous A03 placement was the secondary text slot, hence gray.
            REPOST_LABEL,
            null,
            // Save story uses menu item id 2 and enabled=false. Mirroring
            // those style flags keeps Repost on the same native row path.
            2,
            false,
        )
        val add = listBuilder.javaClass.methods.firstOrNull {
            it.name == "add" && it.parameterCount == 1
        } ?: error("ImmutableList.Builder.add(Object) not found")
        add.invoke(listBuilder, item)
        L.i(TAG, "native Repost item appended to story menu")
    }

    private object StoryCapabilityHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val depth = storyMenuDepth.get() ?: 0
            if (storyCapabilityFires.incrementAndGet() <= 5) {
                L.i(TAG, "story save capability fired (#${storyCapabilityFires.get()}), " +
                    "menuDepth=$depth showIcon=" +
                    Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true))
            }
            if (!Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true)) return chain.proceed()
            // depth>0: đang dựng menu "..." của story -> ép hiện hàng Save gốc.
            // depth==0 vẫn để Facebook tự quyết, tránh bật Save ở ngữ cảnh khác.
            return if (depth > 0) true else chain.proceed()
        }
    }

    private val storyHandlerFires = java.util.concurrent.atomic.AtomicInteger(0)

    private object StoryActionHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (storyHandlerFires.incrementAndGet() <= 5) {
                L.i(TAG, "story save handler fired (#${storyHandlerFires.get()}), " +
                    "menuDepth=${storyMenuDepth.get() ?: 0} showIcon=" +
                    Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true))
            }
            if (!Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true)) return chain.proceed()
            val owner = chain.thisObject ?: return chain.proceed()
            var context: Context? = null
            var storyCard: Any? = null

            var type: Class<*>? = owner.javaClass
            while (type != null && type != Any::class.java) {
                val current = type
                for (field in runCatching { current.declaredFields }.getOrElse { emptyArray() }) {
                    val value = runCatching {
                        field.isAccessible = true
                        field.get(owner)
                    }.getOrNull() ?: continue
                    if (context == null && field.type == Context::class.java) context = value as Context
                    if (storyCard == null && field.type.name == STORY_CARD) storyCard = value
                }
                type = current.superclass
            }

            return if (storyCard != null && DownloadHook.openStoryDownload(context, storyCard)) {
                null
            } else {
                chain.proceed()
            }
        }
    }

    // ----------------------------------------------------------------- reels

    private fun discoverReel(
        module: XposedInterface,
        bridge: DexKitBridge,
        classLoader: ClassLoader,
    ): Pair<List<Method>, String>? = runCatching {
        fun assemblyCall(method: MethodData): Boolean =
            method.paramTypeNames.count { it == "java.util.ArrayList" } == 2 &&
                "java.util.List" in method.paramTypeNames
        // Hình dạng assembly nới lỏng cho Facebook 590: ít nhất hai tham số
        // List/ArrayList (một cho nút, một cho marker). Runtime tự phân biệt
        // hai danh sách theo chỉ số, xem injectNativeReelButtons.
        fun relaxedAssemblyCall(method: MethodData): Boolean {
            val lists = method.paramTypeNames.count {
                it == "java.util.List" || it == "java.util.ArrayList"
            }
            return lists >= 2 && "java.util.ArrayList" in method.paramTypeNames
        }
        fun factoryCall(called: MethodData): Boolean =
            called.paramTypeNames.count { it == FUNCTION1 } == 4 &&
                called.paramTypeNames.firstOrNull() == FB_USER_SESSION &&
                ReelFactorySignature.accepts(called.paramTypeNames)
        // v1.1.4: điểm hình dạng factory thay cho khớp mẫu cứng. Chẩn đoán
        // v1.1.3 cho thấy mẫu 578/587 chết toàn bộ trên Facebook 590; từ
        // nay candidate neo mạnh được xếp hạng theo tổng bằng chứng
        // (factory score + assembly + neo) và kiểm chứng đầy đủ ở
        // tryReelCandidate mới quyết định hook hay không.
        fun factoryShapeScore(called: MethodData): Int {
            if (called.isConstructor || called.returnTypeName == "void") return 0
            val types = called.paramTypeNames
            if (types.size < 12) return 0
            val functions = types.count { it == FUNCTION1 }
            if (functions !in 2..6) return 0
            var score = 0
            if (Modifier.isStatic(called.modifiers)) score += 30
            if (FB_USER_SESSION in types) score += 20
            if (functions == 4) score += 20 else score += 10
            if (types.size >= 19) score += 10
            if (types.count { it == "java.lang.String" || it == "java.lang.Object" } >= 2) score += 10
            if ("java.lang.Boolean" in types) score += 5
            if ("int" in types) score += 5
            if (factoryCall(called)) score += 40
            return score
        }
        fun bestFactoryScore(calls: List<MethodData>): Int =
            calls.maxOfOrNull { factoryShapeScore(it) } ?: 0
        fun helperCalls(method: MethodData): List<MethodData> =
            method.invokes.filter {
                // 587 builds buttons in a same-class helper called by render.
                // Follow exactly one such hop, rather than widening to an
                // unrelated factory found elsewhere in the host's dexes.
                !it.isConstructor && it.declaredClassName == method.declaredClassName
            }.distinctBy(MethodData::descriptor).flatMap { it.invokes }
        fun deepHelperCalls(method: MethodData): List<MethodData> {
            // Lớp dự phòng 590: helper có thể đã chuyển sang class khác hoặc
            // sâu thêm một tầng. Chỉ đi theo các method mà sidebar gọi trực
            // tiếp (một hop bất kỳ class), rồi lấy invokes của chúng; candidate
            // vẫn phải qua đủ kiểm chứng factory/wrapper/assembly/marker/icon.
            val firstHop = method.invokes.filter { !it.isConstructor }
                .distinctBy(MethodData::descriptor)
            return firstHop.flatMap { it.invokes }
        }

        // v1.1.3 lớp discovery rộng: v1.1.2 lại absent trên Facebook 590 mà
        // log mất theo tiến trình nên không biết chết ở giai đoạn nào. Thay
        // vì chỉ nới từng điều kiện, gom mọi neo ổn định đã biết thành một
        // pool, xếp hạng, và để kiểm chứng đầy đủ ở tryReelCandidate quyết
        // định — candidate nào không qua đủ factory/wrapper/icon/assembly/
        // marker/player/context thì không hook gì cả.
        val anchorHits: List<MethodData> = bridge.findMethod {
            matcher { usingStrings(REEL_SIDEBAR) }
        }
        L.i(TAG, "reel discovery: ${anchorHits.size} UDDSideBarComponent string hits")
        val testIdHits: List<MethodData> = listOf(TEST_ID, REPOST_TEST_ID).flatMap { anchor ->
            val hits: List<MethodData> = bridge.findMethod { matcher { usingStrings(anchor) } }
            L.i(TAG, "reel discovery: ${hits.size} '$anchor' string hits")
            hits
        }.distinctBy(MethodData::descriptor)
        // Method cùng class với anchor hit: render thật có thể không còn
        // chứa chuỗi neo (chuỗi chuyển sang helper/const class khác).
        val anchorClasses: List<String> = (anchorHits + testIdHits)
            .map { it.declaredClassName }.distinct().take(6)
        val siblingHits: List<MethodData> = anchorClasses.flatMap { className ->
            val hits: List<MethodData> = bridge.findMethod {
                matcher { declaredClass(className) }
            }
            L.i(TAG, "reel discovery: ${hits.size} method(s) in anchor class $className")
            hits
        }.distinctBy(MethodData::descriptor)
        val pool: List<MethodData> = (anchorHits + testIdHits + siblingHits)
            .distinctBy(MethodData::descriptor)
        L.i(TAG, "reel discovery: pool=${pool.size} (anchor=${anchorHits.size} " +
            "testId=${testIdHits.size} sibling=${siblingHits.size})")

        // Render sidebar gốc nhận 1 scoped param; 590 có thể thêm param.
        // Nhận 1..3 param instance method, xếp hạng theo độ khớp hình dạng.
        val renderCandidates: List<MethodData> = pool.filter { method ->
            method.paramCount in 1..3 && !Modifier.isStatic(method.modifiers) &&
                !method.isConstructor
        }
        L.i(TAG, "reel discovery: ${renderCandidates.size} instance candidate(s) " +
            "1-3 params from pool=${pool.size}")
        data class Ranked(val method: MethodData, val includeHelpers: Boolean, val score: Int)
        val ranked: List<Ranked> = renderCandidates.mapNotNull { method ->
            val directCalls: List<MethodData> = method.invokes
            val helper: List<MethodData> = helperCalls(method)
            val deep: List<MethodData> = deepHelperCalls(method)
            val allCalls: List<MethodData> = directCalls + helper + deep
            val directScore = bestFactoryScore(directCalls)
            val helperScore = bestFactoryScore(helper)
            val deepScore = bestFactoryScore(deep)
            val factoryScore = maxOf(directScore, helperScore, deepScore)
            val assembly = allCalls.any(::assemblyCall)
            val relaxed = !assembly && allCalls.any(::relaxedAssemblyCall)
            val anchored = method in anchorHits || method in testIdHits
            val anchorScore = when {
                method in testIdHits -> 25
                method in anchorHits -> 20
                else -> 0
            }
            val assemblyScore = if (assembly) 25 else if (relaxed) 15 else 0
            val total = factoryScore + anchorScore + assemblyScore +
                (if (method.paramCount == 1) 5 else 0)
            // Đủ bằng chứng để thử kiểm chứng đầy đủ: factory có hình dạng
            // rõ (>=60) + assembly, hoặc neo mạnh + assembly + factory
            // yếu hơn nhưng còn nhận diện được (>=35). Không hook mù:
            // tryReelCandidate vẫn đòi wrapper/icon/marker/player/context.
            val eligible = assemblyScore > 0 &&
                (factoryScore >= 60 || (anchored && factoryScore >= 35))
            if (anchored || factoryScore >= 35) {
                L.i(TAG, "reel discovery: candidate " +
                    "${method.declaredClassName}.${method.methodName} " +
                    "factoryScore=$factoryScore (direct=$directScore helper=$helperScore deep=$deepScore) " +
                    "anchor=$anchorScore assembly=$assemblyScore total=$total eligible=$eligible")
            }
            if (!eligible) {
                if (anchored) {
                    // Log chữ ký rút gọn của các call lớn nhất để vòng sau
                    // có dữ kiện thật thay vì chỉ "no factory-shaped call".
                    val top: List<MethodData> = allCalls
                        .distinctBy(MethodData::descriptor)
                        .sortedByDescending { it.paramCount }.take(4)
                    for (call in top) {
                        L.i(TAG, "reel discovery: anchored ${method.declaredClassName}." +
                            "${method.methodName} topCall ${call.declaredClassName}." +
                            "${call.methodName} params=${call.paramCount} " +
                            "fn1=${call.paramTypeNames.count { it == FUNCTION1 }} " +
                            "session=${FB_USER_SESSION in call.paramTypeNames} " +
                            "static=${Modifier.isStatic(call.modifiers)} " +
                            "ret=${call.returnTypeName.substringAfterLast('.')} " +
                            "types=${call.paramTypeNames.joinToString(",") { it.substringAfterLast('.') }.take(220)}")
                    }
                }
                return@mapNotNull null
            }
            Ranked(method, includeHelpers = directScore < factoryScore, score = total)
        }.sortedByDescending { it.score }
        L.i(TAG, "reel discovery: ${ranked.size} ranked sidebar candidate(s): " +
            ranked.take(12).joinToString(", ") {
                "${it.method.declaredClassName}.${it.method.methodName}(score=${it.score})"
            })
        check(ranked.isNotEmpty()) {
            "No reel sidebar candidate passed factory-score+assembly checks " +
                "(anchorHits=${anchorHits.size}, testIdHits=${testIdHits.size}, pool=${pool.size})"
        }

        val iconCache = mutableMapOf<String, FieldData?>()
        fun iconFor(enumType: String): FieldData? = iconCache.getOrPut(enumType) {
            runCatching { findDownloadIcon(bridge, enumType) }
                .onFailure { L.w(TAG, "reel discovery: download icon lookup failed for $enumType: ${it.message}") }
                .getOrNull()
        }

        val failures = mutableListOf<String>()
        for ((index, candidate) in ranked.take(10).withIndex()) {
            val sidebar = candidate.method
            val label = "${sidebar.declaredClassName}.${sidebar.methodName}"
            val result = runCatching {
                tryReelCandidate(
                    module, classLoader, sidebar, candidate.includeHelpers,
                    ::assemblyCall, ::relaxedAssemblyCall, ::helperCalls,
                    ::deepHelperCalls, ::iconFor,
                )
            }.onFailure {
                failures.add("$label: ${it.message}")
                L.w(TAG, "reel discovery: candidate ${index + 1}/${ranked.size} $label rejected: ${it.message}")
            }.getOrNull()
            if (result != null) {
                L.i(TAG, "native reel Download button installed via $label " +
                    "(candidate ${index + 1}/${ranked.size})")
                return@runCatching result
            }
        }
        error("All ${ranked.size} reel sidebar candidate(s) rejected: ${failures.joinToString("; ")}")
    }.onFailure { L.w(TAG, "reel native-button discovery failed: ${it.message}", it) }.getOrNull()

    /**
     * Kiểm chứng đầy đủ một candidate sidebar trước khi hook bất cứ thứ gì:
     * factory đúng signature + static, wrapper icon, assembly, marker, icon
     * tải xuống, field player/context. Giai đoạn nào có nhiều lựa chọn thì
     * xếp hạng + ghi log thay vì đòi duy nhất như bản cũ (điểm chết khả nghi
     * nhất trên Facebook 590).
     */
    private fun tryReelCandidate(
        module: XposedInterface,
        classLoader: ClassLoader,
        sidebar: MethodData,
        includeHelpers: Boolean,
        assemblyCall: (MethodData) -> Boolean,
        relaxedAssemblyCall: (MethodData) -> Boolean,
        helperCalls: (MethodData) -> List<MethodData>,
        deepHelperCalls: (MethodData) -> List<MethodData>,
        iconFor: (String) -> FieldData?,
    ): Pair<List<Method>, String> {
        val nativeButtonCalls = sidebar.invokes +
            if (includeHelpers) helperCalls(sidebar) + deepHelperCalls(sidebar)
            else emptyList()

        // v1.1.4: tìm tổ hợp factory + wrapper icon theo liên kết thật
        // thay vì mẫu cứng. Wrapper = ctor 1 param nhận enum có RESHARE
        // và tra được icon tải xuống; factory = static, >=12 param, 2-6
        // Function1, chứa đúng type superclass của wrapper ở một slot,
        // và suy luận được layout slot đầy đủ. Tổ hợp nào thiếu một mắt
        // xích đều bị loại kèm log — không hook mù.
        val wrapperPool: List<MethodData> = nativeButtonCalls.filter { called ->
            called.isConstructor && called.paramCount == 1 &&
                called.declaredClass?.superClass != null
        }.distinctBy { it.declaredClassName }
        data class WrapperChoice(
            val ctor: MethodData,
            val icon: FieldData,
            val iconBaseType: String,
            val hasReshare: Boolean,
        )
        val wrapperChoices = mutableListOf<WrapperChoice>()
        for (wrapper in wrapperPool) {
            val enumType = wrapper.paramTypeNames.single()
            val foundIcon = iconFor(enumType) ?: continue
            val hasReshare = runCatching {
                val cls = Class.forName(enumType, false, classLoader)
                cls.isEnum && enumConstant(cls, REEL_REPOST_ICON_NAME) != null
            }.getOrDefault(false)
            val base = wrapper.declaredClass?.superClass?.name ?: continue
            L.i(TAG, "reel discovery: wrapper ${wrapper.declaredClassName} enum=$enumType " +
                "base=$base reshare=$hasReshare downloadIcon=true")
            wrapperChoices.add(WrapperChoice(wrapper, foundIcon, base, hasReshare))
        }
        L.i(TAG, "reel candidate ${sidebar.declaredClassName}.${sidebar.methodName}: " +
            "${wrapperPool.size} wrapper ctor(s), ${wrapperChoices.size} with download icon")
        check(wrapperChoices.isNotEmpty()) {
            "no icon wrapper with a resolvable download icon among ${wrapperPool.size} ctor(s)"
        }

        val factoryPool: List<MethodData> = nativeButtonCalls.filter { called ->
            !called.isConstructor && called.returnTypeName != "void" &&
                Modifier.isStatic(called.modifiers) &&
                called.paramCount >= 12 &&
                called.paramTypeNames.count { it == FUNCTION1 } in 2..6 &&
                wrapperChoices.any { it.iconBaseType in called.paramTypeNames }
        }.distinctBy(MethodData::descriptor)
        L.i(TAG, "reel discovery: ${factoryPool.size} factory candidate(s) linked to an icon wrapper")

        var factory: MethodData? = null
        var chosenWrapper: MethodData? = null
        var chosenIcon: FieldData? = null
        var chosenLayout: ReelFactoryLayout? = null
        val sortedFactories: List<MethodData> = factoryPool.sortedByDescending { called ->
            var score = 0
            if (called.declaredClassName == sidebar.declaredClassName) score += 20
            if (FB_USER_SESSION in called.paramTypeNames) score += 20
            if (called.paramTypeNames.count { it == FUNCTION1 } == 4) score += 15
            if (called.paramCount >= 19) score += 10
            if (ReelFactorySignature.accepts(called.paramTypeNames)) score += 40
            score
        }
        outer@ for (candidateFactory in sortedFactories.take(8)) {
            val factoryMethod = runCatching {
                candidateFactory.getMethodInstance(classLoader)
            }.getOrNull() ?: continue
            // Type nhãn: param có ctor(String, Function1) — xác minh thật
            // bằng reflection trên chính chữ ký factory.
            val wrapperTypes = mutableSetOf<String>()
            for (paramType in factoryMethod.parameterTypes) {
                val hasLabelCtor = runCatching {
                    paramType.declaredConstructors.any { ctor ->
                        ctor.parameterCount == 2 &&
                            ctor.parameterTypes[0] == String::class.java &&
                            ctor.parameterTypes[1].name == FUNCTION1
                    }
                }.getOrDefault(false)
                if (hasLabelCtor) wrapperTypes.add(paramType.name)
            }
            for (choice in wrapperChoices.sortedByDescending { it.hasReshare }) {
                val layout = ReelFactoryLayout.infer(
                    candidateFactory.paramTypeNames, choice.iconBaseType, wrapperTypes,
                )
                L.i(TAG, "reel discovery: factory ${candidateFactory.declaredClassName}." +
                    "${candidateFactory.methodName} params=${candidateFactory.paramCount} " +
                    "wrapper=${choice.ctor.declaredClassName} labelTypes=${wrapperTypes.size} " +
                    "layout=${layout != null}")
                if (layout != null) {
                    factory = candidateFactory
                    chosenWrapper = choice.ctor
                    chosenIcon = choice.icon
                    chosenLayout = layout
                    break@outer
                }
            }
        }
        val chosenFactory: MethodData = factory
            ?: error("no factory+wrapper combination with inferable layout among " +
                "${factoryPool.size} factory / ${wrapperChoices.size} wrapper candidate(s)")
        val wrapperData: MethodData = chosenWrapper!!
        val iconData: FieldData = chosenIcon!!
        val layoutData: ReelFactoryLayout = chosenLayout!!
        L.i(TAG, "reel discovery: chose factory ${chosenFactory.descriptor} " +
            "wrapper=${wrapperData.declaredClassName} layout=${layoutData.encode()}")
        val iconEnumType = wrapperData.paramTypeNames.single()

        // Assembly/marker có thể đã chuyển vào helper cùng/khác class ở 590:
        // tìm trong toàn bộ nativeButtonCalls, ưu tiên gọi trực tiếp từ
        // sidebar (đường gốc) trước helper.
        val exactAssemblies = (sidebar.invokes.filter(assemblyCall) +
            nativeButtonCalls.filter(assemblyCall)).distinctBy(MethodData::descriptor)
        val assemblies = exactAssemblies.ifEmpty {
            (sidebar.invokes.filter(relaxedAssemblyCall) +
                nativeButtonCalls.filter(relaxedAssemblyCall))
                .distinctBy(MethodData::descriptor)
        }
        L.i(TAG, "reel discovery: ${exactAssemblies.size} exact + " +
            "${assemblies.size - exactAssemblies.size} relaxed assembly candidate(s)")
        check(assemblies.isNotEmpty()) { "no reel sidebar assembly call" }
        val assembly = assemblies.first()

        val markers = nativeButtonCalls.filter { called ->
            called.paramCount == 1 &&
                called.paramTypeNames.single() == iconEnumType &&
                called.returnTypeName != "void" &&
                Modifier.isStatic(called.modifiers)
        }.distinctBy(MethodData::descriptor)
        L.i(TAG, "reel discovery: ${markers.size} icon marker candidate(s) for $iconEnumType")
        check(markers.isNotEmpty()) { "no reel icon marker for $iconEnumType" }
        val marker = markers.first()

        val component = sidebar.declaredClass
            ?: error("Reel sidebar class could not be resolved")
        // Player host: field chứa VideoPlayerParams (gốc), hoặc chính field
        // VideoPlayerParams, hoặc field mà type của nó chứa host một tầng nữa.
        val playerFields = component.fields.filter { field ->
            field.typeName == VIDEO_PLAYER_PARAMS ||
                field.type?.fields?.any { it.typeName == VIDEO_PLAYER_PARAMS } == true
        }
        L.i(TAG, "reel discovery: ${playerFields.size} player field candidate(s): " +
            playerFields.joinToString(", ") { "${it.fieldName}:${it.typeName}" })
        check(playerFields.isNotEmpty()) { "no reel player field on ${component.name}" }

        // Scoped object chứa Context có thể ở bất kỳ arg nào (sidebar 590
        // có thể thêm param); thử từng param type, ghi lại chỉ số arg.
        var contextArgIndex = -1
        var contextFieldName: String? = null
        for ((index, paramType) in sidebar.paramTypes.withIndex()) {
            val fields = paramType?.fields?.filter {
                it.typeName == Context::class.java.name
            }.orEmpty()
            L.i(TAG, "reel discovery: arg$index type=${paramType?.name} " +
                "contextFields=${fields.size}")
            if (fields.isNotEmpty() && contextFieldName == null) {
                contextArgIndex = index
                contextFieldName = fields.first().fieldName
            }
        }
        val chosenContextField: String = contextFieldName
            ?: error("no context field on any sidebar parameter of ${component.name}")

        val meta = ReelMetadata(
            iconOwner = iconData.declaredClassName,
            iconField = iconData.fieldName,
            iconWrapper = wrapperData.declaredClassName,
            playerField = playerFields.first().fieldName,
            contextField = chosenContextField,
            contextArgIndex = contextArgIndex,
            factoryLayout = layoutData,
        )

        val methods = listOf(
            sidebar.getMethodInstance(classLoader),
            chosenFactory.getMethodInstance(classLoader),
            assembly.getMethodInstance(classLoader),
            marker.getMethodInstance(classLoader),
        )
        check(installReelRuntime(module, classLoader, methods, meta)) {
            "native reel hooks were not installed for ${sidebar.declaredClassName}"
        }
        return methods to meta.encode()
    }

    @Synchronized
    private fun installReelRuntime(
        module: XposedInterface,
        classLoader: ClassLoader,
        methods: List<Method>,
        meta: ReelMetadata,
    ): Boolean {
        if (methods.size != 4) return false
        val builder = methods[0]
        val factory = methods[1]
        val assembly = methods[2]
        val marker = methods[3]
        if (!Modifier.isStatic(factory.modifiers) || !Modifier.isStatic(marker.modifiers)) {
            L.w(TAG, "reel factory/marker is no longer static")
            return false
        }
        val layout = meta.factoryLayout ?: run {
            L.w(TAG, "cached reel factory has no inferred layout (schema cũ): $factory")
            return false
        }
        val maxSlot = listOf(
            layout.iconSlot, layout.testIdSlot, layout.intSlot,
        ).max() 
        if (maxSlot >= factory.parameterCount ||
            layout.wrapperSlots.any { it >= factory.parameterCount } ||
            layout.functionSlots.any { it >= factory.parameterCount }
        ) {
            L.w(TAG, "cached reel factory layout out of range: $factory")
            return false
        }

        val runtime = runCatching {
            val iconOwner = Class.forName(meta.iconOwner, false, classLoader)
            val iconWrapper = Class.forName(meta.iconWrapper, false, classLoader)
            val iconField = iconOwner.getDeclaredField(meta.iconField).apply { isAccessible = true }
            val playerField = builder.declaringClass.getDeclaredField(meta.playerField).apply { isAccessible = true }
            val scopedType = builder.parameterTypes.getOrNull(meta.contextArgIndex)
                ?: error("reel context arg index out of range")
            val contextField = scopedType.getDeclaredField(meta.contextField).apply { isAccessible = true }
            ReelRuntime(
                builder = builder,
                factory = factory.apply { isAccessible = true },
                assembly = assembly.apply { isAccessible = true },
                marker = marker.apply { isAccessible = true },
                iconField = iconField,
                iconWrapper = iconWrapper,
                playerField = playerField,
                contextField = contextField,
                contextArgIndex = meta.contextArgIndex,
                factoryLayout = layout,
            )
        }.onFailure { L.w(TAG, "reel runtime metadata resolve failed", it) }.getOrNull() ?: return false

        reelRuntime = runtime
        if (!hookedReelBuilders.contains(builder)) {
            runCatching {
                module.hook(builder).intercept(ReelBuilderHook)
                hookedReelBuilders.add(builder)
            }.onFailure { L.w(TAG, "reel builder hook failed", it) }
        }
        if (!hookedReelFactories.contains(factory)) {
            runCatching {
                module.hook(factory).intercept(ReelFactoryHook)
                hookedReelFactories.add(factory)
            }.onFailure { L.w(TAG, "reel factory hook failed", it) }
        }
        if (!hookedReelAssemblies.contains(assembly)) {
            runCatching {
                module.hook(assembly).intercept(ReelAssemblyHook)
                hookedReelAssemblies.add(assembly)
            }.onFailure { L.w(TAG, "reel assembly hook failed", it) }
        }
        val complete = hookedReelBuilders.contains(builder) &&
            hookedReelFactories.contains(factory) &&
            hookedReelAssemblies.contains(assembly)
        L.i(TAG, "reel hooks installed: builder=${hookedReelBuilders.contains(builder)} " +
            "factory=${hookedReelFactories.contains(factory)} " +
            "assembly=${hookedReelAssemblies.contains(assembly)} complete=$complete")
        return complete
    }

    private object ReelBuilderHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val owner = chain.thisObject ?: return chain.proceed()
            if (reelBuilderFires.incrementAndGet() <= 3) {
                L.i(TAG, "reel sidebar builder fired (#${reelBuilderFires.get()}) " +
                    "owner=${owner.javaClass.name}")
            }
            val previous = reelCall.get()
            val argIndex = reelRuntime?.contextArgIndex ?: 0
            reelCall.set(ReelCall(owner, chain.args.getOrNull(argIndex)))
            return try {
                chain.proceed()
            } finally {
                reelCall.set(previous)
            }
        }
    }

    private object ReelAssemblyHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            if (reelAssemblyFires.incrementAndGet() <= 3) {
                L.i(TAG, "reel sidebar assembly fired (#${reelAssemblyFires.get()}), " +
                    "inBuilder=${reelCall.get() != null} showIcon=" +
                    Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true))
            }
            if (!Settings.getBoolean(Settings.DOWNLOAD_SHOW_ICON, true)) return chain.proceed()
            val call = reelCall.get() ?: return chain.proceed()
            if (!call.injected) {
                runCatching { injectNativeReelButtons(chain, call) }
                    .onFailure { L.w(TAG, "native reel button injection failed", it) }
            }
            return chain.proceed()
        }
    }

    /** Capture one real Facebook sidebar-button invocation as the template. */
    private object ReelFactoryHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            val call = reelCall.get()
            if (call != null && call.factoryTemplate == null) {
                call.factoryTemplate = chain.args.toTypedArray()
            }
            return chain.proceed()
        }
    }

    private fun injectNativeReelButtons(chain: XposedInterface.Chain, call: ReelCall) {
        val runtime = reelRuntime ?: run {
            L.w(TAG, "reel button injection skipped: runtime not resolved")
            return
        }
        val assemblyTypes = runtime.assembly.parameterTypes
        // Hình dạng gốc: một List (nút) + hai ArrayList (marker + phụ).
        // Hình dạng nới lỏng 590 có thể là hai ArrayList: khi đó danh sách
        // đầu là nút, danh sách ArrayList còn lại là marker — thứ tự này
        // khớp cách assembly gốc nhận (buttons, markers, ...).
        var buttonListIndex = assemblyTypes.indexOfFirst { it.name == "java.util.List" }
        var markerListIndex = assemblyTypes.indexOfFirst { it.name == "java.util.ArrayList" }
        if (buttonListIndex < 0) {
            val arrayLists = assemblyTypes.indices.filter {
                assemblyTypes[it].name == "java.util.ArrayList"
            }
            if (arrayLists.size >= 2) {
                buttonListIndex = arrayLists[0]
                markerListIndex = arrayLists[1]
            }
        }
        if (buttonListIndex < 0 || markerListIndex < 0 || buttonListIndex == markerListIndex) {
            L.w(TAG, "reel button injection skipped: assembly lists not identified " +
                "(${assemblyTypes.joinToString(", ") { it.name }})")
            return
        }

        @Suppress("UNCHECKED_CAST")
        val buttons = chain.args.getOrNull(buttonListIndex) as? MutableCollection<Any?> ?: run {
            L.w(TAG, "reel button injection skipped: button list argument missing")
            return
        }
        @Suppress("UNCHECKED_CAST")
        val markers = chain.args.getOrNull(markerListIndex) as? MutableCollection<Any?> ?: run {
            L.w(TAG, "reel button injection skipped: marker list argument missing")
            return
        }

        val player = runtime.playerField.get(call.owner) ?: run {
            L.w(TAG, "reel button injection skipped: player field is null")
            return
        }
        val context = call.scoped?.let { runtime.contextField.get(it) as? Context } ?: run {
            L.w(TAG, "reel button injection skipped: context field is null")
            return
        }
        val template = call.factoryTemplate ?: run {
            L.w(TAG, "reel sidebar reached assembly before any button factory call")
            return
        }
        val downloadIcon = runtime.iconField.get(null) ?: return
        val downloadButton = buildNativeButton(
            runtime, template, context, player, ReelAction.DOWNLOAD, downloadIcon) ?: return
        val downloadMarker = runtime.marker.invoke(null, downloadIcon) ?: return
        buttons.add(downloadButton)
        markers.add(downloadMarker)
        if (reelAppendCount.incrementAndGet() <= 3 || reelAppendCount.get() % 50 == 0) {
            L.i(TAG, "native Download button appended to reel sidebar (#${reelAppendCount.get()})")
        }

        val repostIcon = enumConstant(runtime.iconField.type, REEL_REPOST_ICON_NAME)
        if (repostIcon != null) {
            val repostButton = buildNativeButton(
                runtime, template, context, player, ReelAction.REPOST, repostIcon)
            val repostMarker = runtime.marker.invoke(null, repostIcon)
            if (repostButton != null && repostMarker != null) {
                buttons.add(repostButton)
                markers.add(repostMarker)
                if (reelAppendCount.get() <= 3) {
                    L.i(TAG, "native Repost button appended to reel sidebar")
                }
            }
        } else {
            L.w(TAG, "reel Repost icon $REEL_REPOST_ICON_NAME not present")
        }
        call.injected = true
    }

    private fun buildNativeButton(
        runtime: ReelRuntime,
        template: Array<Any?>,
        context: Context,
        player: Any,
        action: ReelAction,
        icon: Any,
    ): Any? {
        val p = runtime.factory.parameterTypes
        val layout = runtime.factoryLayout ?: run {
            L.w(TAG, "reel button factory layout missing")
            return null
        }
        if (template.size != p.size) {
            L.w(TAG, "reel button factory template size changed")
            return null
        }
        val functionType = p.firstOrNull { it.name == FUNCTION1 } ?: return null
        // Ngữ nghĩa gốc (578/587): wrapper = [primary, (extra primary),
        // label, label]; tap handler nằm ở label ĐẦU TIÊN của cặp label
        // cuối, extra primary để null, còn lại trơ. Facebook 590 giữ
        // nguyên 4 wrapper này (slot 2-5, icon slot 6) nhưng v1.1.4 chỉ
        // lấy 3 wrapper và đặt tap vào slot 3 (text phụ) nên nút hiện
        // mà ấn không phản hồi, slot 5 còn giữ handler của nút gốc.
        val primarySlots = layout.wrapperSlots.dropLast(2)
        val labelSlots = layout.wrapperSlots.takeLast(2)
        val handlerCount = layout.wrapperSlots.size + layout.functionSlots.size
        val tapHandlerIndex = primarySlots.size
        val handlers = (0 until handlerCount).map { index ->
            functionProxy(functionType, index, index == tapHandlerIndex, context, player, action)
        }
        val label = if (action == ReelAction.DOWNLOAD) LABEL else REPOST_LABEL
        val testId = if (action == ReelAction.DOWNLOAD) TEST_ID else REPOST_TEST_ID

        // Giữ nguyên session/mode/trạng thái mờ của nút Facebook vừa dựng
        // cho đúng reel này; chỉ thay các slot đã suy luận chắc chắn.
        val args = template.copyOf()
        layout.wrapperSlots.forEachIndexed { index, slot ->
            if (index in 1 until primarySlots.size) {
                // Extra primary text (587/590): null như gốc, tránh giữ
                // text/handler đếm của nút Facebook dùng làm template.
                args[slot] = null
            } else {
                val ctor = p[slot].getDeclaredConstructor(String::class.java, functionType)
                    .apply { isAccessible = true }
                args[slot] = ctor.newInstance(label, handlers[index])
            }
        }
        L.i(TAG, "reel button layout wrappers=${layout.wrapperSlots} " +
            "tapWrapperSlot=${labelSlots.firstOrNull()} icon=${layout.iconSlot} " +
            "bool=${layout.boolSlots} testId=${layout.testIdSlot} " +
            "functions=${layout.functionSlots}")
        val iconCtor = runtime.iconWrapper.getDeclaredConstructor(runtime.iconField.type).apply {
            isAccessible = true
        }
        args[layout.iconSlot] = iconCtor.newInstance(icon)
        layout.boolSlots.forEachIndexed { index, slot ->
            args[slot] = index == 0
        }
        args[layout.testIdSlot] = testId
        if (layout.captionSlot >= 0) args[layout.captionSlot] = CAPTION
        if (layout.nullSlot >= 0) args[layout.nullSlot] = null
        layout.functionSlots.forEachIndexed { index, slot ->
            args[slot] = handlers[layout.wrapperSlots.size + index]
        }
        args[layout.intSlot] = 0x11
        val trailing = listOf(false, true, false)
        layout.trailingBoolSlots.forEachIndexed { index, slot ->
            if (index < trailing.size) args[slot] = trailing[index]
        }
        return runtime.factory.invoke(null, *args)
    }

    private fun functionProxy(
        functionType: Class<*>,
        slot: Int,
        isTap: Boolean,
        context: Context,
        player: Any,
        action: ReelAction,
    ): Any {
        val loader = functionType.classLoader ?: ContextualDownloadHook::class.java.classLoader
        val unit = runCatching {
            Class.forName("kotlin.Unit", true, loader).getField("INSTANCE").get(null)
        }.getOrNull()
        return Proxy.newProxyInstance(loader, arrayOf(functionType)) { proxy, method, args ->
            when (method.name) {
                "invoke" -> {
                    // Log bền mọi handler được Facebook gọi (vài lần đầu
                    // mỗi slot): nếu tap rơi vào slot khác dự kiến, báo
                    // cáo sau chỉ đúng slot thật thay vì im lặng như v1.1.4.
                    val fires = reelHandlerFires
                        .getOrPut("${action.name}:$slot") {
                            java.util.concurrent.atomic.AtomicInteger()
                        }.incrementAndGet()
                    if (fires <= 3) {
                        L.i(TAG, "reel ${action.name} handler slot=$slot " +
                            "tap=$isTap fired (#$fires)")
                    }
                    if (isTap) {
                        val opened = when (action) {
                            ReelAction.DOWNLOAD -> {
                                L.i(TAG, "native reel Download tapped")
                                DownloadHook.openReelDownload(context, player)
                            }
                            ReelAction.REPOST -> {
                                L.i(TAG, "native reel Repost tapped")
                                DownloadHook.openReelRepost(context, player)
                            }
                        }
                        if (!opened) {
                            L.w(TAG, "reel ${action.name} tap did not open " +
                                "(thiếu dữ liệu video/player hoặc activity)")
                            runCatching {
                                Toast.makeText(context,
                                    "Chưa lấy được dữ liệu video này, thử lại sau vài giây",
                                    Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    unit
                }
                "toString" -> "FBARReel${action.name}Handler($slot)"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.getOrNull(0)
                else -> null
            }
        }
    }

    private fun enumConstant(type: Class<*>, name: String): Any? =
        type.enumConstants?.firstOrNull { (it as? Enum<*>)?.name == name }
}
