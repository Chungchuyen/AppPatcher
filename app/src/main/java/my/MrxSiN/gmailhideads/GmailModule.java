/*
 * Phần Gmail dựa trên Gmail Hide Ads của MrxSiN
 * (https://github.com/MrxSiN/GmailHideAds), giấy phép GPL-3.0; xem
 * LICENSE-GmailHideAds.txt ở thư mục gốc project. Bản gốc chạy libxposed
 * API 102 với lõi chính sách Brainfuck biên dịch native + DexKit dò lớp;
 * bản gộp giữ nguyên quy tắc nhận diện và cách thu gọn dòng quảng cáo của
 * bản gốc nhưng viết bằng Java thuần (không mang lõi native Brainfuck,
 * không hot reload) để không động hạ tầng build native chung của
 * AppPatcher. Cài đặt đọc từ remote preferences gmail_settings.
 *
 * Quy tắc gốc: một view là dòng quảng cáo khi lớp của nó hoặc lớp cha nằm
 * dưới com.google.android.gm.ads. hoặc
 * com.google.android.apps.gmail.libraries.ads. và tên lớp kết thúc bằng
 * AdTeaserItemView (Gmail giữ nguyên tên các lớp này vì layout XML nêu
 * tên lớp gốc). Dòng quảng cáo bị thu gọn trước khi đo: chiều cao 0 +
 * GONE, thu gọn lại khi gắn vào cửa sổ vì Gmail gán lại visibility khi
 * bind.
 */
package my.MrxSiN.gmailhideads;

import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import io.github.libxposed.api.XposedModule;

/** Entry Gmail của AppPatcher: xóa dòng quảng cáo tài trợ trong tab
 *  Quảng cáo/Mạng xã hội của Gmail. */
public final class GmailModule extends XposedModule {
    public static final String TARGET = "com.google.android.gm";
    public static final String GROUP = "gmail_settings";
    public static final String KEY_ENABLED = "gmail_hide_ads";

    private static final String[] ADS_PREFIXES = {
            "com.google.android.gm.ads.",
            "com.google.android.apps.gmail.libraries.ads."};
    // Sáu lớp dòng quảng cáo đã biết của bản gốc (Gmail 2026.08/2026.11),
    // thử hook onFinishInflate trực tiếp; lớp nào không có thì bỏ qua,
    // lớp addView dự phòng vẫn bắt được mọi dòng theo quy tắc tên lớp.
    private static final String[] KNOWN_ROWS = {
            "BasicAdTeaserItemView", "VideoAdTeaserItemView",
            "ImageCarouselAdTeaserItemView", "RichButtonChipAdTeaserItemView",
            "AppInstallButtonChipAdTeaserItemView", "EuSingleImageAdTeaserItemView"};
    private static final String[] ROW_PACKAGES = {
            "com.google.android.gm.ads.adteaser.",
            "com.google.android.apps.gmail.libraries.ads.adteaser."};

    private static final Map<Class<?>, Boolean> CACHE = new ConcurrentHashMap<>();
    private static final View.OnAttachStateChangeListener RECOLLAPSE =
            new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View row) {
                    collapse(row, row.getLayoutParams());
                }
                @Override public void onViewDetachedFromWindow(View row) {
                }
            };
    // Gmail bind lại một dòng đang gắn sẵn (recycled view) có thể đặt lại
    // VISIBLE + chiều cao mà không phát sự kiện attach; thay đổi bounds
    // lúc layout lại là tín hiệu để thu gọn lại. Listener theo từng view
    // nên chết cùng view, không giữ view như listener của window.
    private static final View.OnLayoutChangeListener RECOLLAPSE_ON_LAYOUT =
            (row, left, top, right, bottom,
             oldLeft, oldTop, oldRight, oldBottom) -> {
                ViewGroup.LayoutParams params = row.getLayoutParams();
                if (row.getVisibility() != View.GONE
                        || (params != null && params.height != 0)) {
                    collapse(row, params);
                }
            };
    // Dòng đã gắn listener thu gọn lại (cả đường inflate lẫn addView có
    // thể chạm cùng một view): WeakHashMap để không giữ view đã bỏ và
    // không phải mượn tag của Gmail (tag có thể là dữ liệu của Gmail).
    private static final Set<View> RECOLLAPSE_ATTACHED =
            Collections.synchronizedSet(
                    Collections.newSetFromMap(new WeakHashMap<>()));

    private String processName;
    private boolean installed;
    // Trạng thái toggle đọc thành công gần nhất; null = chưa từng đọc được.
    private Boolean lastKnownEnabled;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
    }

    @Override public synchronized void onPackageReady(PackageReadyParam param) {
        if (installed) return;
        if (!param.isFirstPackage()) return;
        if (!TARGET.equals(param.getPackageName())) return;
        if (!TARGET.equals(processName)) return;
        Boolean enabled = readEnabled();
        if (enabled == null) {
            // Không đọc được cấu hình ở lần thử duy nhất này: dùng trạng
            // thái đã biết gần nhất nếu từng đọc được, chưa từng thì
            // fail-closed (không xoá quảng cáo) thay vì đoán mặc định
            // bật từng bỏ qua công tắc đã tắt. Đánh đổi: prefs lỗi thật
            // thì tiến trình Gmail này còn quảng cáo, khởi động lại Gmail
            // để thử lại; khoá chưa có thì mặc định tắt (từ v1.4.1),
            // không tự bật lại sau khi xóa dữ liệu/cài lại.
            enabled = lastKnownEnabled;
            if (enabled == null) {
                log(4, "AppPatcher Gmail",
                        "remote prefs unreadable; fail-closed, ads left as-is");
                return;
            }
        }
        if (!enabled) return;
        installed = true;
        installInflate(param.getClassLoader());
        installAddView();
    }

    /** Đọc toggle: TRUE/FALSE khi đọc được (khoá chưa có = mặc định TẮT
     *  từ v1.4.1: xóa dữ liệu/cài lại không tự bật lại), null khi không
     *  đọc được (prefs null hoặc ném lỗi). Dùng contains() để phân biệt
     *  khoá chưa có với khoá đã có = false: người đang bật (khoá = true)
     *  giữ nguyên bật, chỉ khoá chưa có mới tắt. */
    private Boolean readEnabled() {
        try {
            SharedPreferences prefs = getRemotePreferences(GROUP);
            if (prefs == null) return null;
            boolean value = prefs.contains(KEY_ENABLED)
                    ? prefs.getBoolean(KEY_ENABLED, false)
                    : false;
            lastKnownEnabled = value;
            return value;
        } catch (Throwable failure) {
            return null;
        }
    }

    private void installInflate(ClassLoader loader) {
        for (String pkg : ROW_PACKAGES) {
            for (String name : KNOWN_ROWS) {
                try {
                    Class<?> row = Class.forName(pkg + name, false, loader);
                    Method inflate = row.getDeclaredMethod("onFinishInflate");
                    hook(inflate).intercept(chain -> {
                        Object result = chain.proceed();
                        Object target = chain.getThisObject();
                        if (target instanceof View && isAd((View) target)) {
                            View view = (View) target;
                            collapse(view, view.getLayoutParams());
                            attachRecollapse(view);
                        }
                        return result;
                    });
                } catch (Throwable ignored) {
                    // Lớp không tồn tại ở bản Gmail này; addView dự phòng.
                }
            }
        }
    }

    private void installAddView() {
        try {
            Method addView = ViewGroup.class.getDeclaredMethod(
                    "addView", View.class, int.class, ViewGroup.LayoutParams.class);
            // Các overload addView ngắn đủ nhỏ để ART inline; deoptimize
            // như bản gốc để hook không bị caller đã biên dịch bỏ qua.
            try {
                deoptimize(addView);
            } catch (Throwable ignored) {
            }
            hook(addView).intercept(chain -> {
                try {
                    if (chain.getArgs().size() >= 3
                            && chain.getArgs().get(0) instanceof View
                            && isAd((View) chain.getArgs().get(0))) {
                        View child = (View) chain.getArgs().get(0);
                        Object params = chain.getArgs().get(2);
                        collapse(child, params instanceof ViewGroup.LayoutParams
                                ? (ViewGroup.LayoutParams) params
                                : child.getLayoutParams());
                        // Đường dự phòng cũng phải thu gọn lại khi Gmail
                        // bind/attach lại, như đường inflate: trước đây
                        // thiếu listener nên dòng quảng cáo bắt qua
                        // addView có thể hiện lại sau khi bind.
                        attachRecollapse(child);
                    }
                } catch (Throwable ignored) {
                    // Fail-open: lỗi module không được chặn addView gốc.
                }
                return chain.proceed();
            });
        } catch (Throwable failure) {
            log(4, "AppPatcher Gmail", "addView hook failed", failure);
        }
    }

    static boolean isAd(View candidate) {
        return candidate != null && isAdType(candidate.getClass());
    }

    static boolean isAdType(Class<?> type) {
        Boolean cached = CACHE.get(type);
        if (cached != null) return cached;
        boolean result = false;
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            String name = current.getName();
            if (!name.endsWith("AdTeaserItemView")) continue;
            for (String prefix : ADS_PREFIXES) {
                if (name.startsWith(prefix)) {
                    result = true;
                    break;
                }
            }
            if (result) break;
        }
        Boolean existing = CACHE.putIfAbsent(type, result);
        return existing == null ? result : existing;
    }

    /** Gắn listener thu gọn lại đúng một lần cho mỗi dòng quảng cáo,
     *  dù dòng bị bắt qua inflate, addView hay cả hai. */
    private static void attachRecollapse(View row) {
        if (!RECOLLAPSE_ATTACHED.add(row)) return;
        row.addOnAttachStateChangeListener(RECOLLAPSE);
        row.addOnLayoutChangeListener(RECOLLAPSE_ON_LAYOUT);
    }

    private static void collapse(View row, ViewGroup.LayoutParams params) {
        if (params != null && params.height != 0) params.height = 0;
        if (row.getVisibility() != View.GONE) row.setVisibility(View.GONE);
    }
}
