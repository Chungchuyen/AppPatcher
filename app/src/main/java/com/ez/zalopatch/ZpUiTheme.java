package com.ez.zalopatch;

import com.apppatcher.module.R;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.Toolbar;

/**
 * Đồng bộ thị giác màn hình Zalo (View-based) theo Coogle/COUI của shell
 * AppPatcher: đọc cùng prefs {@code ap_ui_shared} với {@code UiPrefs}
 * (theme auto|light|dark|amoled, accent hex 6 ký tự) lúc tạo màn hình rồi
 * áp nền/toolbar/switch/màu nổi bật. Chỉ là lớp trình bày: không đổi khóa
 * prefs Zalo, mặc định, hành vi hay cơ chế hook. Màu nền/thẻ khớp
 * AppPatcherCoogleTheme (tối #0F1012, thẻ trắng mờ 10% quy về màu đặc
 * #28282A; AMOLED nền đen tuyền, thẻ giữ #28282A xấp xỉ trắng mờ 14%).
 */
final class ZpUiTheme {
    private static final String UI_PREFS = "ap_ui_shared";
    private static final int DEFAULT_ACCENT = 0xFF1A8CFF;

    final boolean dark;
    final boolean amoled;
    final int accent;
    private final String accentHex;
    private final int pageBackground;
    private final int chromeSurface;
    private final int trackOff;
    private final int thumbOff;

    private ZpUiTheme(boolean dark, boolean amoled, int accent, String accentHex) {
        this.dark = dark;
        this.amoled = amoled;
        this.accent = accent;
        this.accentHex = accentHex;
        if (amoled) {
            pageBackground = 0xFF000000;
            chromeSurface = 0xFF000000;
        } else if (dark) {
            pageBackground = 0xFF0F1012;
            chromeSurface = 0xFF28282A;
        } else {
            pageBackground = 0xFFF5F6F8;
            chromeSurface = 0xFFFFFFFF;
        }
        trackOff = dark ? 0xFF3A3B3E : 0xFFDCDDE1;
        thumbOff = dark ? 0xFF8A8F98 : 0xFFFFFFFF;
    }

    static ZpUiTheme read(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE);
        String theme = prefs.getString("theme", "auto");
        boolean systemDark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = "light".equals(theme) ? false
                : "dark".equals(theme) || "amoled".equals(theme) || systemDark;
        String hex = prefs.getString("accent", "");
        int accent = DEFAULT_ACCENT;
        String normalized = "";
        if (hex != null && hex.length() == 6) {
            try {
                accent = 0xFF000000 | Integer.parseInt(hex, 16);
                normalized = hex.toUpperCase(java.util.Locale.ROOT);
            } catch (NumberFormatException ignored) {
                accent = DEFAULT_ACCENT;
            }
        }
        return new ZpUiTheme(dark, "amoled".equals(theme), accent, normalized);
    }

    /** Ép sáng/tối theo UiPrefs thay vì chỉ theo hệ thống; gọi trước super.onCreate. */
    void applyNightMode(AppCompatActivity activity) {
        activity.getDelegate().setLocalNightMode(
                dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    /**
     * Theme overlay cho các màu nổi bật có sẵn trong shell, để dialog/nút/radio
     * (vẽ theo colorPrimary) cũng theo accent. Accent tùy chỉnh ngoài danh sách
     * vẫn áp đúng vào toolbar/switch/nút áp dụng bằng màu trực tiếp bên dưới.
     */
    int accentOverlay() {
        switch (accentHex) {
            case "00A86B": return R.style.ThemeOverlay_ZaloPatch_Accent_00A86B;
            case "FF7A00": return R.style.ThemeOverlay_ZaloPatch_Accent_FF7A00;
            case "FF2E7E": return R.style.ThemeOverlay_ZaloPatch_Accent_FF2E7E;
            case "7C4DFF": return R.style.ThemeOverlay_ZaloPatch_Accent_7C4DFF;
            case "E53935": return R.style.ThemeOverlay_ZaloPatch_Accent_E53935;
            case "00ACC1": return R.style.ThemeOverlay_ZaloPatch_Accent_00ACC1;
            default: return 0;
        }
    }

    /** Nền trang/cửa sổ, toolbar và thanh áp dụng; gọi sau setContentView. */
    void applyChrome(Activity activity) {
        Window window = activity.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(pageBackground));
        window.setStatusBarColor(pageBackground);
        window.setNavigationBarColor(pageBackground);
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(!dark);
        controller.setAppearanceLightNavigationBars(!dark);

        View contentRoot = ((ViewGroup) activity.findViewById(android.R.id.content))
                .getChildAt(0);
        if (contentRoot != null) contentRoot.setBackgroundColor(pageBackground);

        Toolbar toolbar = activity.findViewById(R.id.zp_toolbar);
        if (toolbar != null) {
            toolbar.setBackgroundColor(chromeSurface);
            if (toolbar.getParent() instanceof View) {
                ((View) toolbar.getParent()).setBackgroundColor(chromeSurface);
            }
            // Như màn hình chi tiết module của shell: tên module + nút quay lại
            // mang màu nổi bật.
            toolbar.setTitleTextColor(accent);
            // Không tô màu icon điều hướng ở đây: toolbar này không bao giờ có
            // icon điều hướng (không bật home-as-up, không setNavigationIcon),
            // nên setNavigationIconTint của MaterialToolbar trước đây cũng là
            // no-op; AppCompat Toolbar không có phương thức đó. Icon quay lại
            // chỉ xuất hiện sau, khi StatusActivity.updateChrome() bật
            // home-as-up ở màn con, và được tô màu accent ở đó.
        }
        View applyBar = activity.findViewById(R.id.zp_apply_bar);
        if (applyBar != null) applyBar.setBackgroundColor(chromeSurface);
        AppCompatButton applyButton = activity.findViewById(R.id.zp_apply_button);
        if (applyButton != null) applyButton.setTextColor(accent);
    }

    /** Nhuộm mọi SwitchCompat trong hàng theo accent hiện tại (đọc lại mỗi lần bind). */
    static void tintSwitches(View root) {
        ZpUiTheme theme = read(root.getContext());
        theme.tintSwitchesIn(root);
    }

    private void tintSwitchesIn(View view) {
        if (view instanceof SwitchCompat) {
            SwitchCompat toggle = (SwitchCompat) view;
            int[][] states = {
                    {android.R.attr.state_checked},
                    {-android.R.attr.state_enabled},
                    {},
            };
            toggle.setTrackTintList(new ColorStateList(states,
                    new int[]{accent, trackOff, trackOff}));
            toggle.setThumbTintList(new ColorStateList(states,
                    new int[]{0xFFFFFFFF, thumbOff, thumbOff}));
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintSwitchesIn(group.getChildAt(i));
            }
        }
    }
}
