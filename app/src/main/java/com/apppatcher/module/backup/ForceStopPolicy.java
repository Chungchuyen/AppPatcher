package com.apppatcher.module.backup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Luật chọn app buộc dừng (v1.4.6): chỉ 7 gói phạm vi, Zalo dừng cuối. */
public final class ForceStopPolicy {
    public static final List<String> ALLOWED_PACKAGES = List.of(
            "com.facebook.katana",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.facebook.orca",
            "com.google.android.apps.photos",
            "com.google.android.gm",
            "com.zing.zalo");

    private ForceStopPolicy() {}

    public record Candidate(String moduleId, String name, String packageName,
                            boolean installed, boolean scopeTicked,
                            Boolean masterOn, Boolean running) {
        public boolean eligible() {
            return installed && scopeTicked && Boolean.TRUE.equals(masterOn)
                    && Boolean.TRUE.equals(running)
                    && ALLOWED_PACKAGES.contains(packageName);
        }

        public String reason() {
            if (!ALLOWED_PACKAGES.contains(packageName)) return "Ngoài danh sách phạm vi";
            if (!installed) return "Chưa cài";
            if (!scopeTicked) return "Chưa tick phạm vi LSPosed";
            if (masterOn == null) return "Chưa rõ công tắc tổng";
            if (!masterOn) return "Công tắc tổng đang tắt";
            if (running == null) return "Chưa rõ đang chạy hay không";
            if (!running) return "Chưa chạy";
            return "Đang chạy";
        }
    }

    public record ProcessInfo(int pid, String name) {}

    /** Tiến trình chính + phụ của đúng gói (tên "pkg" hoặc "pkg:..."). */
    public static boolean belongsTo(String processName, String packageName) {
        return processName != null && packageName != null
                && (processName.equals(packageName)
                    || processName.startsWith(packageName + ":"));
    }

    /**
     * Phân tích đầu ra `ps -A -o PID,NAME` (v1.4.9): lấy mọi tiến trình
     * chính/phụ của gói, bỏ dòng tiêu đề và tiến trình gói khác. pidof chỉ
     * thấy tiến trình chính nên Zalo/TikTok còn tiến trình phụ giữ cấu hình cũ.
     */
    public static List<ProcessInfo> parseProcesses(String psOutput, String packageName) {
        List<ProcessInfo> out = new ArrayList<>();
        if (psOutput == null || !ALLOWED_PACKAGES.contains(packageName)) return out;
        for (String line : psOutput.split("\n")) {
            String[] parts = line.trim().split("\s+");
            if (parts.length < 2) continue;
            final int pid;
            try {
                pid = Integer.parseInt(parts[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            // v1.5.1: ps PID,USER,NAME — chỉ user chính (u0_*), tiến trình
            // clone/user khác không giữ vòng buộc dừng chạy mãi.
            if (parts.length >= 3 && parts[1].matches("u\\d+_.*")
                    && !parts[1].startsWith("u0_")) continue;
            String name = parts[parts.length - 1];
            if (pid > 1 && belongsTo(name, packageName)) {
                out.add(new ProcessInfo(pid, name));
            }
        }
        return out;
    }

    /** Tiến trình chính (không có hậu tố :phụ). */
    public static boolean isMain(ProcessInfo process, String packageName) {
        return process != null && packageName != null && packageName.equals(process.name());
    }

    /** Lọc gói ngoài danh sách, khử trùng, Zalo luôn cuối. */
    public static List<String> orderSelected(List<String> packages) {
        Set<String> unique = new LinkedHashSet<>();
        if (packages != null) {
            for (String pkg : packages) {
                if (ALLOWED_PACKAGES.contains(pkg)) unique.add(pkg);
            }
        }
        List<String> out = new ArrayList<>(unique);
        out.sort(Comparator.comparingInt(ALLOWED_PACKAGES::indexOf));
        return out;
    }
}
