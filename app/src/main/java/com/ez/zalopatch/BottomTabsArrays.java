package com.ez.zalopatch;

import java.util.HashSet;
import java.util.List;
import java.util.ArrayList;

/** Keeps host icon and preload arrays paired with retained tab enum values. */
public final class BottomTabsArrays {
    private BottomTabsArrays() {}

    public static final class Result {
        public final List<Object> tabs;
        public final int[] icons;
        public final boolean[] preloaded;
        Result(List<?> tabs, int[] icons, boolean[] preloaded) {
            this.tabs = new ArrayList<>(tabs);
            this.icons = icons;
            this.preloaded = preloaded;
        }
    }

    public static Result filter(List<?> original, List<?> retained, int[] icons,
                                boolean[] preloaded) {
        if (original == null || retained == null || icons == null || preloaded == null
                || icons.length != original.size() || preloaded.length != original.size()
                || new HashSet<>(original).size() != original.size()
                || new HashSet<>(retained).size() != retained.size()) {
            throw new IllegalArgumentException("tab arrays do not match unique tab list");
        }
        int[] filteredIcons = new int[retained.size()];
        boolean[] filteredPreloaded = new boolean[retained.size()];
        for (int i = 0; i < retained.size(); i++) {
            int source = original.indexOf(retained.get(i));
            if (source < 0) throw new IllegalArgumentException("tab has no host icon");
            filteredIcons[i] = icons[source];
            filteredPreloaded[i] = preloaded[source];
        }
        return new Result(retained, filteredIcons, filteredPreloaded);
    }

    /** Restores the native Group tab while preserving every existing host array entry. */
    public static Result configure(List<?> original, int[] icons, boolean[] preloaded,
                                   boolean hideDiscovery, boolean hideTimeline,
                                   boolean keepGroup, Object groupTab, int groupIcon) {
        List<Object> retained = new ArrayList<>(original);
        retained.removeIf(tab -> (hideDiscovery && "DISCOVERY".equals(String.valueOf(tab)))
                || (hideTimeline && "TIMELINE".equals(String.valueOf(tab))));
        Result filtered = filter(original, retained, icons, preloaded);
        if (!keepGroup || retained.stream().anyMatch(tab -> "GROUP".equals(String.valueOf(tab)))) {
            return filtered;
        }
        if (groupTab == null || !"GROUP".equals(String.valueOf(groupTab)) || groupIcon == 0) {
            throw new IllegalArgumentException("native Group tab or icon unavailable");
        }
        int position = Math.min(2, retained.size());
        retained.add(position, groupTab);
        int[] expandedIcons = new int[retained.size()];
        boolean[] expandedPreloaded = new boolean[retained.size()];
        System.arraycopy(filtered.icons, 0, expandedIcons, 0, position);
        System.arraycopy(filtered.preloaded, 0, expandedPreloaded, 0, position);
        expandedIcons[position] = groupIcon;
        // Native rebuild preloads only Messages. Group uses the host's lazy page route.
        System.arraycopy(filtered.icons, position, expandedIcons, position + 1, filtered.icons.length - position);
        System.arraycopy(filtered.preloaded, position, expandedPreloaded, position + 1, filtered.preloaded.length - position);
        return new Result(retained, expandedIcons, expandedPreloaded);
    }

    /**
     * Chỉ số an toàn cho tab đã ẩn (v1.5.1): host dùng chỉ số này để
     * truy cập danh sách/pager ngay lúc khởi động nguội; trả -1 làm
     * Zalo văng khi bật ẩn cả Khám phá lẫn Nhật ký. Tab ẩn trỏ về
     * Tin nhắn (hoặc tab đầu tiên còn lại), cờ enabled vẫn tắt riêng.
     */
    public static int safeIndex(List<?> tabs, String name, String fallbackName) {
        if (tabs == null || tabs.isEmpty()) return 0;
        for (int i = 0; i < tabs.size(); i++) {
            if (name != null && name.equals(String.valueOf(tabs.get(i)))) return i;
        }
        for (int i = 0; i < tabs.size(); i++) {
            if (fallbackName != null && fallbackName.equals(String.valueOf(tabs.get(i)))) return i;
        }
        return 0;
    }

    /**
     * v1.5.4: ViewPager ghi nhớ số trang lúc setAdapter (5). Ẩn Khám phá
     * + Nhật ký đổi danh sách còn 3 mà không notifyDataSetChanged thì
     * populate/onMeasure ném IllegalStateException expected 5 found 3.
     * Mọi thay đổi nội dung danh sách tab đều phải notify adapter đã gắn.
     */
    public static boolean shouldNotifyPager(List<?> before, List<?> after) {
        if (before == null || after == null) return false;
        return !before.equals(after);
    }

    /**
     * Không đổi danh sách tab giữa populate/onMeasure (pager đang layout)
     * hay ngoài main thread khi đã có pager gắn adapter: hoãn áp trạng
     * thái sang lượt main thread sau layout, rồi notify đồng bộ.
     */
    public static boolean shouldDeferApply(boolean onMainThread, boolean pagerInLayout,
                                           boolean hasAttachedPager) {
        return hasAttachedPager && (!onMainThread || pagerInLayout);
    }

    /** True when {@code type} declares both non-static icon ({@code int[]}) and preload ({@code boolean[]}) arrays. */
    public static boolean hasTabArrayFields(Class<?> type) {
        if (type == null) {
            return false;
        }
        boolean ints = false;
        boolean bools = false;
        for (java.lang.reflect.Field field : type.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (field.getType() == int[].class) {
                ints = true;
            } else if (field.getType() == boolean[].class) {
                bools = true;
            }
        }
        return ints && bools;
    }
}
