# AppPatcher — luật giữ R8 cho bản release (bật từ v1.4.2).
# Nền: file trên main @162a9351 (chỉ giữ sẵn cho "bật R8 sau này", kèm
# -dontobfuscate) nay mở rộng cho đủ 6 module + native + cấu hình, và BỎ
# -dontobfuscate để minify làm đủ (shrink + obfuscate + optimize).
# Nguyên tắc: chỗ nào không chắc thì giữ rộng cả class — thà APK nặng hơn
# một chút còn hơn gãy hook trong tiến trình app đích. Folder local là
# snapshot thiếu file (vd. ModuleNativeLoader.java, Hooks.java, các hook
# Facebook, ZpApplication chỉ có trên main), nên giữ theo package thay vì
# liệt kê từng file — file nào main có thêm sau này vẫn nằm trong luật.
#
# PR #4 (nhánh thử R8 cũ từ v1.3.3): không đọc được nội dung (cần quyền
# write-capable để gọi tool đọc PR); luật dưới đây đối chiếu trực tiếp
# code trên main @162a9351 + folder local, không copy mù từ PR.

# --- Thuộc tính cần giữ cho reflection/Kotlin (DexKit, libxposed, Compose) ---
# Giữ annotation + chữ ký generic + inner class: DexKit/libxposed và code
# Kotlin (ModuleMain, Settings) soi các thứ này lúc chạy.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# --- (a) Entry point Xposed: 6 module trong META-INF/xposed/java_init.list ---
# LSPosed nạp các class này theo tên chuỗi trong java_init.list; đổi tên
# hay cắt mất là module không chạy, không báo lỗi rõ ràng.
-keep class * extends io.github.libxposed.api.XposedModule { *; }
-keep class tn.loukious.facebookappadsremover.ModuleMain { *; }
-keep class com.golda.patchertiktok.ModuleMain { *; }
-keep class com.ez.zalopatch.ZaloPatchModule { *; }
-keep class ymg.pwcca.facebookgoodies.MessengerModule { *; }
-keep class com.kinginu.pixelmask.PhotosModule { *; }
-keep class my.MrxSiN.gmailhideads.GmailModule { *; }
# Đổi tên class trong java_init.list theo đúng tên đã obfuscate (dự phòng
# khi entry point bị đổi tên; hiện các entry đã được -keep tên ở trên).
-adaptresourcefilecontents META-INF/xposed/java_init.list

# --- (a, tiếp) Hạ tầng nạp native + Application/màn chính ---
# ModuleNativeLoader: ZaloPatchModule/PhotosModule/ModuleMain gọi
# load("dexkit"/"photos_build"/...) theo tên chuỗi; cắt mất là DexKit
# không nạp được libdexkit.so trong tiến trình host (lỗi v1.0.7).
-keep class com.apppatcher.module.ModuleNativeLoader { *; }
# ZpApplication (android:name trong AndroidManifest) + màn chính
# AppPatcherShellActivity: entry của app, R8 tự giữ theo manifest nhưng
# giữ tường minh cho chắc.
-keep class com.ez.zalopatch.ZpApplication { *; }
-keep class com.apppatcher.module.** { *; }

# --- (b) Hook / DexKit: giữ cả tên class lẫn tên method bị hook ---
# Zalo: bộ quét DexKit theo tên lúc chạy — resolver + transport + registry.
-keep class com.ez.zalopatch.xposed.core.DexKitFamilyResolver { *; }
-keep class com.ez.zalopatch.xposed.core.DexKitZinstantResolver { *; }
-keep class com.ez.zalopatch.xposed.core.DexKitScanTransport { *; }
-keep class com.ez.zalopatch.xposed.core.SelfCheckRegistry { *; }
# Zalo: toàn bộ code module (Tweaks + các hook theo tên method/class mục
# tiêu của Zalo; tên mục tiêu nằm trong chuỗi, R8 không thấy được).
-keep class com.ez.zalopatch.** { *; }
# Facebook: hook lọc quảng cáo + discovery theo tên; các hook con
# (AdsOptOutHook, DownloadHook, ContextualDownloadHook, StoryFeedViewerHook)
# chỉ có trên main, giữ theo package cho đủ.
-keep class tn.loukious.facebookappadsremover.** { *; }
# Facebook: MethodCache — loadClass theo khóa chuỗi CACHE_KEY của từng hook.
-keep class tn.loukious.facebookappadsremover.core.MethodCache { *; }
# TikTok: Module.load() cài hàng chục hook (Hooks, Discovery, RegionSpoof,
# Overlay, Downloads, SettingsEntry, Recommendation, RefreshRate...); nhiều
# class chỉ có trên main, giữ theo package.
-keep class com.golda.patchertiktok.** { *; }
# Messenger: MessengerModule hook Instrumentation.callApplicationOnCreate +
# MessengerAiFabHooks/MessengerPrivacyHooks (chỉ có trên main).
-keep class ymg.pwcca.facebookgoodies.** { *; }
# Photos: hook Build.* / PackageManager.hasSystemFeature /
# SystemProperties theo tên method lúc chạy (getDeclaredMethod).
-keep class com.kinginu.pixelmask.** { *; }
# Gmail: hook onFinishInflate/addView theo tên method lúc chạy.
-keep class my.MrxSiN.gmailhideads.** { *; }

# --- (b, tiếp) Giữ TÊN class thư viện dùng để tra cứu trong classloader app đích ---
# R8 đổi tên class thư viện (vd. kotlin.Unit thành qk2, kotlin.Pair thành xg1)
# thì nó viết lại LUÔN cả string literal mang tên class đó trong dex của mình.
# Code hook lại dùng chính chuỗi đó để Class.forName / so sánh getName() trong
# classloader của APP ĐÍCH (Messenger/TikTok/Zalo/Facebook) — nơi class vẫn mang
# tên gốc — nên tra cứu gãy im lặng: Messenger 37→30 hook, TikTok FeedFilter /
# SettingsEntry, Facebook ContextualDownloadHook, Zalo InboxFeature cùng gãy.
# Chỉ giữ TÊN là đủ (-keepnames): giữ cả method/field (-keep) là thừa, vì code
# của mình không gọi method nào của các class này, chỉ cần tên khớp với bên đích.
-keepnames class kotlin.Unit
-keepnames class kotlin.jvm.functions.Function0
-keepnames class kotlin.jvm.functions.Function1
-keepnames class kotlin.Pair
-keepnames class androidx.recyclerview.widget.RecyclerView$Adapter
-keepnames class androidx.recyclerview.widget.RecyclerView

# --- (c) Class cấu hình/tùy chọn đọc qua reflection hoặc theo tên ---
# Zalo: Tweaks/SettingsStore/HookConfig/FrameworkConfig/ConfigSnapshot/
# TweakStore/ModulePreferences — cờ hook + snapshot đọc/ghi qua
# SharedPreferences từ cả tiến trình Zalo lẫn app AppPatcher.
-keep class com.ez.zalopatch.Tweaks { *; }
-keep class com.ez.zalopatch.SettingsStore { *; }
-keep class com.ez.zalopatch.HookConfig { *; }
-keep class com.ez.zalopatch.FrameworkConfig { *; }
-keep class com.ez.zalopatch.ConfigSnapshot { *; }
-keep class com.ez.zalopatch.TweakStore { *; }
-keep class com.ez.zalopatch.ModulePreferences { *; }
# Facebook: Settings — cờ tổng + cờ từng hook, đọc qua remote preferences.
-keep class tn.loukious.facebookappadsremover.core.Settings { *; }
# TikTok: Prefs — mọi hook đọc toggle qua Prefs.on() mỗi lần gọi.
-keep class com.golda.patchertiktok.Prefs { *; }
# Messenger: MessengerConfig — cờ tổng + cấu hình AI FAB/privacy.
-keep class ymg.pwcca.facebookgoodies.MessengerConfig { *; }

# --- (d) Reflection chung / DexKit bridge / JNI-native ---
# API libxposed: XposedModule/onPackageReady + helper hook; framework cấp
# trong tiến trình app đích, tên phải khớp tuyệt đối.
-keep class io.github.libxposed.** { *; }
# API Xposed cũ: MessengerModule còn dùng XC_MethodHook (de.robv.android.xposed).
-keep class de.robv.android.xposed.** { *; }
# DexKit bridge: DexKitBridge.create() + quét dex theo tên; .so nạp theo
# tên chuỗi "dexkit" qua ModuleNativeLoader.
-keep class org.luckypray.dexkit.** { *; }
# Thư viện Facebook dùng: OkHttp tải media, Jsoup phân tích DASH.
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
# JNI Photos: tên hàm native trong app/src/main/cpp/photos_build.cpp
# (Java_com_kinginu_pixelmask_PhotosModule_nativeSpoofBuild) suy ra từ tên
# class + tên method Java — giữ tên method native của PhotosModule.
-keepclasseswithmembernames class com.kinginu.pixelmask.PhotosModule {
    native <methods>;
}
# JNI Zalo: libzalo_recorder_guard.so trong native_init.list, nạp theo tên
# file .so (không qua tên class Java) nên không cần luật tên class; chỉ ghi
# chú: đừng đổi tên file .so / entry trong native_init.list.

# --- (e) Resource đọc theo tên ---
# Chỉ tìm thấy 2 chỗ đọc resource theo tên, và cả hai đều đọc resource của
# APP ĐÍCH (không phải của AppPatcher) nên shrinkResources của APK mình
# không ảnh hưởng: TikTok SettingsEntry getIdentifier("icon_puzzle","raw")
# và Overlay getIdentifier("tv_post_time","id") — resource của TikTok.
# Resource của chính AppPatcher chỉ dùng qua R.* trong code đã giữ/manifest
# (ZpSettingsActivity, PreferenceUi...) nên shrinkResources tự giữ theo.
# Vì vậy không thêm -keepresources ở đây; nếu sau này có code đọc resource
# của chính module theo tên thì thêm luật giữ tên đó vào mục này.
