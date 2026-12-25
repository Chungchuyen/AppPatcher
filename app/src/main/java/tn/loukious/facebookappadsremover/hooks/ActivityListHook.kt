package tn.loukious.facebookappadsremover.hooks

import android.content.Intent
import tn.loukious.facebookappadsremover.core.L
import tn.loukious.facebookappadsremover.core.Settings
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Activity list — port of the original mod's "Activity List" (installer §0 #3
 * `oRfibd$qMtURs` @1304226 "Hook Start Activity" → `O82OIP65WZnsCptcqiXh`
 * @212438, `beforeHookedMethod` @212474).
 *
 * The mod hooked `Activity.startActivityForResult(Intent,int,Bundle)` (the
 * 3-arg overload — the body reads args[0] as Intent, args[1] as Integer
 * requestCode via intValue(), args[2] as Bundle) and built a text dump of
 * every hidden activity FB starts, via the Intent getters the body resolves:
 * getAction / getDataString / getType / getPackage / getComponent /
 * getCategories (Set + Iterator walk) / getFlags / getExtras (keySet +
 * hasExtra walk), plus Thread.currentThread().getName(). Decoded labels
 * (tools/extract corpora): "Intent Information:\n\n", "Action: ",
 * "Data URI: ", "Package: ", "Component: ", "Categories: ", "Flags: ",
 * "Request Code: ", "Extras:". It finished with
 * XposedBridge.invokeOriginalMethod — a pure observer, nothing blocked.
 *
 * Deviation: the mod persisted dumps under the APKMODDONE/ActivityHook
 * directory it created at boot; this port logs a filtered one-line dump
 * via L.diag (opt-in toggle, no data URI / extras values) — the module
 * creates no sdcard dirs.
 * "Type: " (DAT_00fe1158 undecoded) is inferred from its position between
 * the Data URI and Package arms, both of which are decoded.
 */
object ActivityListHook {

    private const val TAG = "FBAR.Activity"

    /** Toggle key (mod menu: navigation.activity_list.*). */
    const val KEY = "navigation.activityList"

    private var installed = false

    /**
     * Hooks the framework method on the boot classloader. Runs from
     * onAppCreated like the mod's boot-time installer — no DexKit needed
     * (android.app.Activity is a stable name).
     */
    fun install(module: XposedInterface) {
        if (installed) return
        // v1.1.3: công tắc tắt (mặc định) thì không hook gì cả. Bản cũ armed
        // trên mọi startActivityForResult rồi mới đọc toggle trong callback —
        // một hook framework nóng không cần thiết nằm đúng đường mở màn hình
        // (kể cả chuyển tài khoản). Bật công tắc thì khởi động lại Facebook.
        if (!Settings.getBoolean(KEY, false)) {
            L.i(TAG, "activity-list toggle off — not arming startActivityForResult hook")
            return
        }
        runCatching {
            val activity = Class.forName("android.app.Activity")
            val m: Method? = activity.declaredMethods.firstOrNull {
                !Modifier.isAbstract(it.modifiers) &&
                    it.name == "startActivityForResult" &&
                    it.parameterCount == 3 &&
                    it.parameterTypes[0] == Intent::class.java
            }
            if (m == null) {
                L.w(TAG, "startActivityForResult(Intent,int,Bundle) not found — skipping")
                return
            }
            module.hook(m).intercept(DumpHook)
            installed = true
            L.i(TAG, "activity-list dump armed on Activity.startActivityForResult (mod: O82OIP65WZnsCptcqiXh)")
        }.onFailure { L.w(TAG, "activity-list hook failed", it) }
    }

    /** Observer: dumps the Intent, then proceeds — the mod blocked nothing. */
    private object DumpHook : Hooker {
        override fun intercept(chain: XposedInterface.Chain): Any? {
            runCatching { dump(chain) }
                .onFailure { L.w(TAG, "intent dump failed", it) }
            return chain.proceed()
        }
    }

    private fun dump(chain: XposedInterface.Chain) {
        if (!Settings.getBoolean(KEY, false)) return
        val args = chain.args
        val intent = args.getOrNull(0) as? Intent ?: return
        val requestCode = (args.getOrNull(1) as? Int) ?: -1
        // F5: L.i đã tắt từ v1.1.7 nên dump cũ không tới đâu cả. Ghi qua
        // L.diag (opt-in bằng chính công tắc này), một dòng đã lọc:
        // component/action/package/categories/flags/requestCode và TÊN
        // khóa extras — không data URI, không giá trị extras (dữ liệu riêng).
        val extraKeys = intent.extras?.keySet()?.sorted()?.joinToString(",") ?: "none"
        L.diag(TAG, "activity-list: component=${intent.component?.flattenToShortString()} " +
            "action=${intent.action} package=${intent.`package`} type=${intent.type} " +
            "categories=${intent.categories?.joinToString(",") ?: "none"} " +
            "flags=0x${Integer.toHexString(intent.flags)} requestCode=$requestCode " +
            "extraKeys=$extraKeys thread=${Thread.currentThread().name}")
    }
}
