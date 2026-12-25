# AppPatcher hiện không minify (xem app/build.gradle.kts). Các rule này giữ sẵn
# cho trường hợp bật R8 sau này: entry tham chiếu bằng chuỗi trong java_init.list,
# và toàn bộ code 3 module dùng reflection/đọc resource theo tên.
-dontobfuscate
-keep class * extends io.github.libxposed.api.XposedModule { *; }
-keep class tn.loukious.facebookappadsremover.** { *; }
-keep class com.golda.patchertiktok.** { *; }
-keep class com.ez.zalopatch.** { *; }
-keep class com.apppatcher.module.** { *; }
-keep class io.github.libxposed.** { *; }
-keep class org.luckypray.dexkit.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class org.jsoup.** { *; }
-adaptresourcefilecontents META-INF/xposed/java_init.list
