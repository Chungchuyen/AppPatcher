import groovy.json.JsonSlurper
import java.math.BigDecimal
import java.util.Base64
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Hash nguồn phần Zalo: đổi code Zalo là cache DexKit của Zalo mất hiệu lực, quét lại một lần
// (giữ nguyên cơ chế của zalo-patch gốc).
val dexkitBuild = MessageDigest.getInstance("SHA-256").run {
    val sources = fileTree("src/main/java/com/ez/zalopatch") { include("**/*.java") }
    (sources.files + project.buildFile).sortedBy { it.relativeTo(projectDir).path }.forEach {
        update(it.relativeTo(projectDir).invariantSeparatorsPath.toByteArray())
        update(0.toByte())
        update(MessageDigest.getInstance("SHA-256").digest(it.readBytes()))
    }
    digest().joinToString("") { "%02x".format(it) }
}

android {
    namespace = "com.apppatcher.module"
    compileSdk = 37
    // NDK: workflow GitHub truyền -PappPatcherNdkVersion=<bản NDK có sẵn trên runner>
    // kèm ndk.dir trong local.properties, để dùng ngay bản có sẵn thay vì tải thêm vài GB.
    // AGP bắt ndk.dir và ndkVersion phải khớp nhau (CXX1104), nên không để mặc định.
    ndkVersion = providers.gradleProperty("appPatcherNdkVersion").orElse("28.2.13676358").get()

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    defaultConfig {
        applicationId = "com.apppatcher.module"
        minSdk = 29
        targetSdk = 35
        versionCode = 61
        versionName = "1.6.1"
        // Máy đích arm64: chỉ đóng gói .so arm64-v8a (DexKit + recorder guard của Zalo).
        ndk { abiFilters += "arm64-v8a" }
        // Trường BuildConfig phần Zalo cần (giữ tên/giá trị như bản gốc, trừ LSPATCH=false
        // vì AppPatcher chỉ chạy LSPosed, không có bản no-root).
        buildConfigField("String", "DEXKIT_BUILD", "\"$dexkitBuild\"")
        buildConfigField("boolean", "LSPATCH", "false")
        buildConfigField("String", "DIAGNOSTIC_INTAKE_URL", "\"https://reports.eza.dpdns.org/v1/reports\"")
        buildConfigField("String", "SYMBOL_CATALOG_URL", "\"https://catalog.eza.dpdns.org/v1/resolve\"")
        buildConfigField("String", "MODULE_UPDATE_URL", "\"https://api.github.com/repos/amarinne/zalo-patch/releases/latest\"")
    }

    signingConfigs {
        // Keystore va mat khau ky nam trong GitHub Actions Secrets, khong nam trong repo.
        // Workflow giai ma KEYSTORE_BASE64 thanh app/keystore/apppatcher.p12 truoc khi build.
        create("apppatcher") {
            storeFile = file("keystore/apppatcher.p12")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("KEY_ALIAS") ?: ""
            keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            storeType = "PKCS12"
        }
    }

    buildTypes {
        release {
            // Bật R8 (minify + thu gọn tài nguyên) từ v1.4.2, kèm luật giữ trong
            // proguard-rules.pro cho: 6 entry point Xposed trong java_init.list,
            // toàn bộ code 6 module (Zalo/Facebook/TikTok/Messenger/Photos/Gmail),
            // DexKit + libxposed, class cấu hình đọc qua reflection, và hàm
            // native JNI. Không giữ là R8 cắt/đổi tên là gãy hook trong app đích.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("apppatcher")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            signingConfig = signingConfigs.getByName("apppatcher")
        }
    }

    lint {
        checkReleaseBuilds = false
        disable += "MissingTranslation"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        // Chỉ tiếng Việt.
        localeFilters += listOf("vi")
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // KHÔNG dùng legacy packaging (v1.0.8): cả hai module gốc đều đóng
        // gói .so không nén/căn trang trong APK để tiến trình app đích nạp
        // trực tiếp qua đường tìm thư viện của classloader module.
        // useLegacyPackaging=true từng làm libdexkit.so bị nén + chỉ trích
        // ra thư mục của module, host không nạp được (UnsatisfiedLinkError
        // trong báo cáo chẩn đoán v1.0.7) và discovery chết im lặng.
        // Lớp dự phòng nạp theo đường dẫn tuyệt đối/trích xuất nằm ở
        // com.apppatcher.module.ModuleNativeLoader.
        jniLibs { useLegacyPackaging = false }
        // v1.3.2 tối ưu dung lượng: nén dex trong APK (dex không nén từng
        // chiếm 44,86 MB, APK 46,7 MB). Chỉ nén dex, native .so vẫn không
        // nén/căn trang như trên để tiến trình app đích nạp trực tiếp.
        dex { useLegacyPackaging = true }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        getByName("main") {
            java.srcDir(layout.buildDirectory.dir("generated/source/symbolSchema/main").get().asFile)
        }
    }
}

base.archivesName.set("AppPatcher-v${android.defaultConfig.versionName}")

// Sinh BundledSymbolSchemaJson.java từ assets/symbol-schema.json (cơ chế của zalo-patch gốc,
// rút gọn phần kiểm tra nhưng giữ các ràng buộc chính).
val generateBundledSymbolSchema by tasks.registering {
    val input = layout.projectDirectory.file("src/main/assets/symbol-schema.json")
    val output = layout.buildDirectory.file(
        "generated/source/symbolSchema/main/com/ez/zalopatch/BundledSymbolSchemaJson.java"
    )
    inputs.file(input)
    outputs.file(output)

    doLast {
        val json = input.asFile.readText()
        fun fail(constraint: String): Nothing =
            throw GradleException("symbol-schema.json validation failed: $constraint")
        fun objectAt(value: Any?, path: String): Map<*, *> =
            value as? Map<*, *> ?: fail("$path must be an object")
        fun isOne(value: Any?): Boolean =
            value is Number && value.toString().toBigDecimal().compareTo(BigDecimal.ONE) == 0

        val bundle = try {
            objectAt(JsonSlurper().parseText(json), "top level")
        } catch (error: GradleException) {
            throw error
        } catch (error: Exception) {
            fail("invalid JSON (${error.message ?: error.javaClass.simpleName})")
        }
        if (!isOne(bundle["bundle_version"])) fail("top-level bundle_version must equal 1")
        if (bundle["zalo_package"] != "com.zing.zalo") fail("top-level zalo_package must equal com.zing.zalo")
        val profiles = bundle["profiles"] as? List<*> ?: fail("top-level profiles must be an array")
        if (profiles.isEmpty()) fail("top-level profiles must be non-empty")
        val sha256 = Regex("^[0-9a-f]{64}$")
        val allowedVerification = setOf("static-verified", "instrumented", "device-smoke-tested", "device-verified")
        val versionProfiles = mutableMapOf<BigDecimal, Int>()
        profiles.forEachIndexed { index, value ->
            val profile = objectAt(value, "profile[$index]")
            if (!isOne(profile["schema_version"])) fail("profile[$index].schema_version must equal 1")
            if (profile["schema_revision"] !is Number) fail("profile[$index].schema_revision must be a number")
            if (profile["zalo_package"] != "com.zing.zalo") fail("profile[$index].zalo_package must equal com.zing.zalo")
            val zaloVersion = objectAt(profile["zalo_version"], "profile[$index].zalo_version")
            val minCode = zaloVersion["min_code"] as? Number ?: fail("profile[$index].zalo_version.min_code must be a number")
            val maxCode = zaloVersion["max_code"] as? Number ?: fail("profile[$index].zalo_version.max_code must be a number")
            val numericMinCode = minCode.toString().toBigDecimal()
            val numericMaxCode = maxCode.toString().toBigDecimal()
            if (numericMinCode.signum() <= 0) fail("profile[$index].zalo_version.min_code must be greater than 0")
            if (numericMinCode.compareTo(numericMaxCode) != 0) fail("profile[$index].zalo_version min_code must equal max_code")
            val previousIndex = versionProfiles.put(numericMinCode, index)
            if (previousIndex != null) fail("zalo_version.min_code $minCode is duplicated")
            val artifact = objectAt(profile["artifact"], "profile[$index].artifact")
            val baseSha256 = artifact["base_apk_sha256"] as? String
            if (baseSha256 == null || !sha256.matches(baseSha256)) fail("profile[$index].artifact.base_apk_sha256 invalid")
            val signerSha256 = artifact["signer_sha256"] as? String
            if (signerSha256 == null || !sha256.matches(signerSha256)) fail("profile[$index].artifact.signer_sha256 invalid")
            if (artifact["hook_code_apk"] != "base") fail("profile[$index].artifact.hook_code_apk must equal base")
            if (artifact["verification"] !in allowedVerification) fail("profile[$index].artifact.verification invalid")
            val symbols = objectAt(profile["symbols"], "profile[$index].symbols")
            val bottomTabs = objectAt(symbols["bottom_tabs"], "profile[$index].symbols.bottom_tabs")
            objectAt(bottomTabs["current_methods"], "profile[$index].symbols.bottom_tabs.current_methods")
        }

        val escapedChunks = json.chunked(16_000).joinToString(",\n        ") { chunk ->
            "\"" + chunk
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n\" +\n        \"") + "\""
        }
        val outputFile = output.get().asFile
        outputFile.parentFile.mkdirs()
        outputFile.writeText(
            """
            package com.ez.zalopatch;

            // Generated from src/main/assets/symbol-schema.json. Do not edit.
            final class BundledSymbolSchemaJson {
                private BundledSymbolSchemaJson() {
                }

                static String json() {
                    return String.join("", $escapedChunks);
                }
            }
            """.trimIndent()
        )
    }
}

tasks.withType<JavaCompile>().configureEach {
    dependsOn(generateBundledSymbolSchema)
}

// Icon launcher là PNG nhị phân lấy nguyên bộ FacebookGoodies; kênh đẩy file
// qua GitHub connector chỉ mang được UTF-8 nên bản trên repo là base64 của
// icon thay vì PNG thật. Trước khi build, nếu file chưa phải PNG thì giải mã
// base64 ngay tại chỗ (không cần mạng) và kiểm tra chữ ký PNG, sai là dừng
// build thay vì đóng gói icon hỏng. Máy local đã có PNG gốc thì không làm gì.
val fetchLauncherIcon by tasks.registering {
    val iconFile = layout.projectDirectory.file(
        "src/main/res/drawable-nodpi/ic_launcher_goodies.png"
    ).asFile

    doLast {
        val current = if (iconFile.isFile) iconFile.readBytes() else ByteArray(0)
        val pngSignature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        if (current.size > pngSignature.size &&
            current.copyOf(pngSignature.size).contentEquals(pngSignature)
        ) {
            return@doLast
        }
        val decoded = try {
            Base64.getMimeDecoder()
                .decode(current.toString(Charsets.UTF_8).trim())
        } catch (error: IllegalArgumentException) {
            throw GradleException("Icon launcher trên repo không phải PNG cũng không phải base64 hợp lệ")
        }
        if (decoded.size <= pngSignature.size ||
            !decoded.copyOf(pngSignature.size).contentEquals(pngSignature)
        ) {
            throw GradleException("Icon launcher giải mã xong vẫn không phải PNG")
        }
        iconFile.parentFile.mkdirs()
        iconFile.writeBytes(decoded)
    }
}

tasks.named("preBuild") {
    dependsOn(fetchLauncherIcon)
}

// AAPT đọc PNG ngay ở bước gộp/đóng gói resource, không chờ preBuild:
// khai báo phụ thuộc rõ ràng cho mọi task resource để icon được giải mã
// thành PNG thật trước khi AAPT chạm vào.
tasks.matching { it.name.contains("Resource") }
    .configureEach { dependsOn(fetchLauncherIcon) }

// Phần Facebook/hub là Kotlin: compileReleaseKotlin cũng đọc thư mục nguồn sinh
// tự động nên phải khai báo phụ thuộc rõ ràng, nếu không Gradle báo implicit dependency.
tasks.matching { it.name.startsWith("compile") && it.name.contains("Kotlin") }
    .configureEach { dependsOn(generateBundledSymbolSchema) }

dependencies {
    // Màn hình Facebook: Compose Material 3 Expressive
    // (phiên bản đã build thật với ColorOS Plus).
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.activity:activity-compose:1.12.3")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigationevent:navigationevent-compose:1.1.2")
    // Giao diện Coogle/COUI 2.0.0 đúng bản OnePlus Ace3V đang dùng.
    implementation("io.github.suqi8.coui.kmp:coui-ui-android:2.0.0")
    implementation("io.github.suqi8.coui.kmp:coui-preference-android:2.0.0")
    implementation("io.github.suqi8.coui.kmp:coui-icons-android:2.0.0")

    // Zalo đúng gốc zalo-patch 0.6.3: AppCompat + Preference + Material Views.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.preference:preference:1.2.1")
    // v1.4.2: StatusActivity dùng androidx.transition.Slide — trước đây được kéo
    // theo transitively qua Material, gỡ Material rồi thì phải khai trực tiếp.
    implementation("androidx.transition:transition:1.5.1")

    // LSPosed libxposed API 102: api do framework cấp trong tiến trình app đích,
    // service là kênh ghi remote preferences từ app AppPatcher.
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")

    // DexKit dùng chung cho Facebook/Zalo (một bản .so duy nhất), đúng bản
    // 2.2.0 cả hai module gốc dùng (bản gộp trước từng nâng 2.3.1).
    implementation("org.luckypray:dexkit:2.3.1")

    // Phần Facebook: tải media + phân tích DASH.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.17.2")

    // Annotation NullAway của phần Zalo.
    compileOnly("org.jspecify:jspecify:1.0.0")
    // Unit test JVM thuan cho lop policy (Dot C).
    testImplementation("junit:junit:4.13.2")
    // Codec sao lưu dùng org.json (Android có sẵn; JVM test cần bản thật).
    testImplementation("org.json:json:20240303")
}
