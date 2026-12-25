package com.apppatcher.module;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Nạp thư viện native của module (libdexkit.so, libzalo_recorder_guard.so)
 * từ trong tiến trình app đích (Facebook/Zalo).
 *
 * <p>Bối cảnh v1.0.8: báo cáo chẩn đoán thật của v1.0.7 cho thấy
 * {@code System.loadLibrary("dexkit")} ném UnsatisfiedLinkError trong tiến
 * trình Facebook, nên DexKit không mở được nguồn dex nào và không hook
 * quảng cáo/nút tải nào được cài. Bản gộp từng bật
 * {@code packaging.jniLibs.useLegacyPackaging=true} (cả hai module gốc đều
 * không bật): .so bị nén trong APK và chỉ trích ra thư mục native của
 * module khi cài, trong khi đường tìm thư viện của tiến trình host trỏ vào
 * APK module theo kiểu nạp trực tiếp từ zip — .so nén không nạp được theo
 * đường đó, còn thư mục đã trích của module không nằm trong đường tìm của
 * host. v1.0.8 bỏ legacy packaging (như gốc) và nạp theo nhiều lớp dự
 * phòng dưới đây để một lớp hỏng không làm chết discovery im lặng nữa:
 *
 * <ol>
 *   <li>{@code System.loadLibrary(name)} — đường gốc, hoạt động khi .so
 *       được đóng gói không nén/căn trang trong APK module.</li>
 *   <li>{@code ClassLoader.findLibrary(name)} của classloader module.</li>
 *   <li>Đường dẫn tuyệt đối trong {@code nativeLibraryDir} của module
 *       (ApplicationInfo từ libxposed {@code getModuleApplicationInfo()}).</li>
 *   <li>Nạp trực tiếp từ APK module: {@code sourceDir!/lib/<abi>/lib<name>.so}
 *       (kể cả split APK).</li>
 *   <li>ApplicationInfo của {@code com.apppatcher.module} qua PackageManager
 *       của host (nếu package visibility cho phép), lặp lại các đường trên.</li>
 *   <li>Trích xuất .so từ APK module vào codeCache của host (ghi nguyên tử,
 *       kiểm tra kích thước, đặt quyền thực thi, chỉ đọc) rồi
 *       {@code System.load} đường dẫn đó.</li>
 * </ol>
 *
 * <p>Mỗi cách thử đều được ghi nhật ký kèm loại exception + thông điệp ngắn
 * đã lọc đường dẫn riêng tư, để báo cáo chẩn đoán phân biệt được "không tìm
 * thấy file" với "thiếu dependency" với "sai ABI". libdexkit.so của DexKit
 * 2.2.0 chỉ phụ thuộc thư viện hệ thống (libz/liblog/libm/libdl/libc) nên
 * không cần nạp .so phụ trước.
 */
public final class ModuleNativeLoader {

    public interface Logger {
        void log(String message);
    }

    public static final class Result {
        public final boolean ok;
        /** Cách nạp thành công, hoặc "thất bại" nếu mọi lớp đều hỏng. */
        public final String method;
        /** Tóm tắt từng cách thử + lỗi, dùng cho chẩn đoán. */
        public final String detail;

        Result(boolean ok, String method, String detail) {
            this.ok = ok;
            this.method = method;
            this.detail = detail;
        }
    }

    private static final String MODULE_PACKAGE = "com.apppatcher.module";
    private static final Set<String> LOADED = new HashSet<>();
    private static volatile ApplicationInfo rememberedModuleInfo;

    private ModuleNativeLoader() {
    }

    /** Entry Zalo/Facebook gọi sớm để các lớp sau có ApplicationInfo module. */
    public static void rememberModuleInfo(ApplicationInfo info) {
        if (info != null) rememberedModuleInfo = info;
    }

    public static synchronized Result load(
            String libraryName, Context hostContext, ApplicationInfo moduleInfo, Logger logger) {
        String prefix = "DexKit native load " + libraryName + ": ";
        if (LOADED.contains(libraryName)) {
            return new Result(true, "đã nạp trước đó", prefix + "đã nạp trước đó");
        }
        List<String> attempts = new ArrayList<>();
        Context host = hostContext != null ? hostContext : currentApplication();
        ApplicationInfo module = moduleInfo != null ? moduleInfo : rememberedModuleInfo;
        if (module != null) rememberedModuleInfo = module;

        // Lớp 1: đường gốc.
        String error = tryLoadLibrary(libraryName);
        if (error == null) return success(libraryName, "loadLibrary", attempts, logger, prefix);
        attempts.add("loadLibrary=" + error);
        log(logger, prefix + "loadLibrary thất bại (" + error + ")");

        // Lớp 2: findLibrary của classloader module + context classloader.
        Set<String> triedPaths = new HashSet<>();
        for (ClassLoader cl : classLoaders()) {
            String path = findLibrary(cl, libraryName);
            if (path == null || !triedPaths.add(path)) continue;
            error = tryLoadPath(path);
            if (error == null) {
                return success(libraryName, "findLibrary", attempts, logger, prefix);
            }
            attempts.add("findLibrary=" + error);
            log(logger, prefix + "findLibrary thất bại (" + error + ")");
        }

        // Lớp 3+4: nativeLibraryDir + nạp trực tiếp từ APK module.
        List<ApplicationInfo> infos = new ArrayList<>();
        if (module != null) infos.add(module);
        ApplicationInfo fromPm = moduleInfoFromPackageManager(host);
        if (fromPm != null && (module == null
                || !String.valueOf(fromPm.sourceDir).equals(String.valueOf(module.sourceDir)))) {
            infos.add(fromPm);
        }
        for (ApplicationInfo info : infos) {
            if (info.nativeLibraryDir != null) {
                File so = new File(info.nativeLibraryDir, "lib" + libraryName + ".so");
                if (so.isFile() && triedPaths.add(so.getAbsolutePath())) {
                    error = tryLoadPath(so.getAbsolutePath());
                    if (error == null) {
                        return success(libraryName, "nativeLibraryDir", attempts, logger, prefix);
                    }
                    attempts.add("nativeLibraryDir=" + error);
                    log(logger, prefix + "nativeLibraryDir thất bại (" + error + ")");
                } else if (!so.isFile()) {
                    attempts.add("nativeLibraryDir=không có file");
                    log(logger, prefix + "nativeLibraryDir không có lib" + libraryName + ".so");
                }
            }
            for (String apk : apkPaths(info)) {
                for (String abi : abis()) {
                    String zipPath = apk + "!/lib/" + abi + "/lib" + libraryName + ".so";
                    if (!triedPaths.add(zipPath)) continue;
                    error = tryLoadPath(zipPath);
                    if (error == null) {
                        return success(libraryName, "APK module (" + abi + ")", attempts, logger, prefix);
                    }
                    attempts.add("apk-" + abi + "=" + error);
                    log(logger, prefix + "nạp từ APK module " + abi + " thất bại (" + error + ")");
                }
            }
        }

        // Lớp 5: trích xuất vào codeCache của host rồi nạp theo đường dẫn.
        if (host != null) {
            for (ApplicationInfo info : infos) {
                for (String apk : apkPaths(info)) {
                    for (String abi : abis()) {
                        String extracted = extract(host, apk, abi, libraryName, logger, prefix);
                        if (extracted == null) continue;
                        if (!triedPaths.add(extracted)) continue;
                        error = tryLoadPath(extracted);
                        if (error == null) {
                            return success(libraryName, "trích xuất codeCache (" + abi + ")",
                                    attempts, logger, prefix);
                        }
                        attempts.add("trích xuất-" + abi + "=" + error);
                        log(logger, prefix + "nạp bản trích xuất " + abi + " thất bại (" + error + ")");
                    }
                }
            }
        } else {
            attempts.add("trích xuất=không có host context");
            log(logger, prefix + "không có host context để trích xuất");
        }

        String detail = prefix + "mọi cách đều thất bại [" + String.join("; ", attempts) + "]";
        log(logger, detail);
        return new Result(false, "thất bại", detail);
    }

    private static Result success(String libraryName, String method, List<String> attempts,
                                  Logger logger, String prefix) {
        LOADED.add(libraryName);
        String detail = prefix + "thành công bằng " + method
                + (attempts.isEmpty() ? "" : " (trước đó: " + String.join("; ", attempts) + ")");
        log(logger, detail);
        return new Result(true, method, detail);
    }

    /**
     * ClassLoader.findLibrary là protected nên không gọi trực tiếp được
     * (lỗi biên dịch ở v1.0.8); gọi qua reflection và bỏ qua lặng lẽ nếu
     * hidden-API policy chặn — các lớp nạp sau vẫn còn.
     */
    private static String findLibrary(ClassLoader cl, String libraryName) {
        try {
            java.lang.reflect.Method method =
                    ClassLoader.class.getDeclaredMethod("findLibrary", String.class);
            method.setAccessible(true);
            Object path = method.invoke(cl, libraryName);
            return path instanceof String ? (String) path : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String tryLoadLibrary(String libraryName) {
        try {
            System.loadLibrary(libraryName);
            return null;
        } catch (Throwable t) {
            return describe(t);
        }
    }

    private static String tryLoadPath(String path) {
        try {
            System.load(path);
            return null;
        } catch (Throwable t) {
            return describe(t);
        }
    }

    /** Loại exception + thông điệp ngắn đã lọc, không kèm đường dẫn riêng tư. */
    private static String describe(Throwable t) {
        String message = t.getMessage();
        if (message == null) message = "";
        message = message.replaceAll("/data/app/[^\\s\"']+", "<module-apk>")
                .replaceAll("/data/(?:user(?:_de)?|data)/[^\\s\"']+", "<host-data>")
                .replaceAll("\\s+", " ")
                .trim();
        if (message.length() > 220) message = message.substring(0, 220) + "…";
        // Dùng " - " thay vì ": " để bộ lọc chẩn đoán không cắt mất thông điệp
        // (nó loại phần sau "UnsatisfiedLinkError:").
        return message.isEmpty()
                ? t.getClass().getSimpleName()
                : t.getClass().getSimpleName() + " - " + message;
    }

    private static List<ClassLoader> classLoaders() {
        List<ClassLoader> loaders = new ArrayList<>();
        ClassLoader own = ModuleNativeLoader.class.getClassLoader();
        if (own != null) loaders.add(own);
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        if (context != null && context != own) loaders.add(context);
        return loaders;
    }

    private static List<String> abis() {
        List<String> abis = new ArrayList<>();
        // APK chỉ đóng gói arm64-v8a; vẫn thử theo thứ tự máy hỗ trợ để
        // thông điệp lỗi phân biệt được sai ABI.
        if (Build.SUPPORTED_ABIS != null) {
            for (String abi : Build.SUPPORTED_ABIS) {
                if (!abis.contains(abi)) abis.add(abi);
            }
        }
        if (!abis.contains("arm64-v8a")) abis.add(0, "arm64-v8a");
        return abis;
    }

    private static List<String> apkPaths(ApplicationInfo info) {
        List<String> paths = new ArrayList<>();
        if (info.sourceDir != null) paths.add(info.sourceDir);
        if (info.splitSourceDirs != null) {
            for (String split : info.splitSourceDirs) {
                if (split != null && !paths.contains(split)) paths.add(split);
            }
        }
        return paths;
    }

    private static ApplicationInfo moduleInfoFromPackageManager(Context host) {
        if (host == null) return null;
        try {
            return host.getPackageManager().getApplicationInfo(MODULE_PACKAGE, 0);
        } catch (Throwable ignored) {
            // Package visibility của host có thể chặn truy vấn này; các lớp
            // dùng ApplicationInfo từ libxposed vẫn còn.
            return null;
        }
    }

    private static Context currentApplication() {
        try {
            Object app = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication")
                    .invoke(null);
            return app instanceof Context ? (Context) app : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Trích lib/&lt;abi&gt;/lib&lt;name&gt;.so từ APK module vào codeCache của
     * host. Tên file gắn kích thước + CRC của entry nên bản module mới không
     * dùng nhầm .so cũ; ghi qua file tạm rồi đổi tên nguyên tử.
     *
     * @return đường dẫn file đã trích, hoặc null nếu APK không có entry đó.
     */
    private static String extract(Context host, String apkPath, String abi,
                                  String libraryName, Logger logger, String prefix) {
        String entryName = "lib/" + abi + "/lib" + libraryName + ".so";
        try (ZipFile zip = new ZipFile(apkPath)) {
            ZipEntry entry = zip.getEntry(entryName);
            if (entry == null) return null;
            File dir = host.getCodeCacheDir();
            if (dir == null) dir = host.getCacheDir();
            if (dir == null) return null;
            File nativeDir = new File(dir, "apppatcher-native");
            if (!nativeDir.isDirectory() && !nativeDir.mkdirs()) return null;
            String fileName = "lib" + libraryName + "-" + entry.getSize()
                    + "-" + Long.toHexString(entry.getCrc()) + ".so";
            File dest = new File(nativeDir, fileName);
            if (dest.isFile() && dest.length() == entry.getSize()) {
                return dest.getAbsolutePath();
            }
            File tmp = new File(nativeDir, fileName + ".tmp-" + android.os.Process.myPid());
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long written = 0;
            try (InputStream in = zip.getInputStream(entry);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    written += read;
                }
                out.getFD().sync();
            }
            if (written != entry.getSize()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                log(logger, prefix + "trích xuất " + abi + " thiếu byte ("
                        + written + "/" + entry.getSize() + ")");
                return null;
            }
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            if (!tmp.renameTo(dest)) {
                // Tiến trình khác có thể vừa trích xong cùng file.
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                if (!(dest.isFile() && dest.length() == entry.getSize())) return null;
            }
            // codeCache là nơi Android cho phép nạp mã sinh ra lúc chạy;
            // file chỉ đọc + thực thi, không ghi được nữa (W^X).
            //noinspection ResultOfMethodCallIgnored
            dest.setReadable(true, false);
            //noinspection ResultOfMethodCallIgnored
            dest.setExecutable(true, false);
            //noinspection ResultOfMethodCallIgnored
            dest.setWritable(false, false);
            log(logger, prefix + "đã trích xuất " + abi + " (" + written + " byte, sha256 "
                    + hexPrefix(digest.digest()) + ")");
            return dest.getAbsolutePath();
        } catch (Throwable t) {
            log(logger, prefix + "trích xuất " + abi + " thất bại (" + describe(t) + ")");
            return null;
        }
    }

    private static String hexPrefix(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(6, bytes.length); i++) {
            sb.append(String.format("%02x", bytes[i]));
        }
        return sb.toString();
    }

    private static void log(Logger logger, String message) {
        if (logger == null) return;
        try {
            logger.log(message);
        } catch (Throwable ignored) {
            // Nhật ký không được làm hỏng đường nạp thư viện.
        }
    }
}
