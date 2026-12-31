/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * project. Đã sửa để chạy trên libxposed API 102 của AppPatcher (lớp đệm
 * de.robv.android.xposed) và đọc cài đặt từ remote preferences thay cho
 * ContentProvider của bản gốc.
 */
package ymg.pwcca.facebookgoodies;

enum MessengerBuild {
    MESSENGER_584_1, MESSENGER_585, MESSENGER_586, MESSENGER_586_REBUILD,
    MESSENGER_588, MESSENGER_588_1, MESSENGER_589, MESSENGER_590, MESSENGER_591, UNSUPPORTED;

    // Bản dựng đã kiểm chứng của FacebookGoodies: versionName + versionCode gốc.
    private static final Object[][] KNOWN = {
            {"584.1.0.61.98", 346817021L, MESSENGER_584_1},
            {"585.0.0.53.94", 347015062L, MESSENGER_585},
            {"586.0.0.55.92", 347215273L, MESSENGER_586},
            {"586.0.0.55.92", 347215343L, MESSENGER_586_REBUILD},
            {"588.0.0.20.98", 347610371L, MESSENGER_588},
            {"588.1.0.66.98", 347617585L, MESSENGER_588_1},
            {"589.0.0.118.98", 347826165L, MESSENGER_589},
            {"590.0.0.61.199", 348023593L, MESSENGER_590},
            {"591.1.0.72.94", 348119570L, MESSENGER_591},
    };

    static MessengerBuild identify(String versionName, long versionCode) {
        // Google Play phát hành cùng một versionName với nhiều versionCode
        // lệch vài đơn vị theo biến thể split (ABI/mật độ), ví dụ Messenger
        // 589.0.0.118.98 có mã 347826165 (bản gốc kiểm chứng) và 347826170
        // (bản Play trên máy người dùng). Cùng versionName + mã lệch tối đa 9
        // là cùng một bản dựng, dùng chung bindings; lệch hơn thì vẫn tắt
        // hook (fail-closed). Hai bản 586 cách nhau 70 nên không nhập nhằng.
        MessengerBuild best = UNSUPPORTED;
        long bestDelta = Long.MAX_VALUE;
        for (Object[] known : KNOWN) {
            if (!known[0].equals(versionName)) continue;
            long delta = Math.abs(versionCode - (Long) known[1]);
            if (delta <= 9 && delta < bestDelta) {
                best = (MessengerBuild) known[2];
                bestDelta = delta;
            }
        }
        return best;
    }

    boolean is586() { return this == MESSENGER_586 || this == MESSENGER_586_REBUILD; }

    // These builds share the hook entry points introduced in 588.
    boolean is588() { return this == MESSENGER_588 || this == MESSENGER_588_1 || usesGroupedRows(); }

    boolean usesGroupedRows() {
        return this == MESSENGER_589 || this == MESSENGER_590 || this == MESSENGER_591;
    }

}
