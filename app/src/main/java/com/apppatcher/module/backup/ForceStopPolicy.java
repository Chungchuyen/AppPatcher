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
