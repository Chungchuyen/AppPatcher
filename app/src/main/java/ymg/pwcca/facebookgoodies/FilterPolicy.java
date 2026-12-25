/*
 * Phần Messenger lấy từ FacebookGoodies của YMGPwcca
 * (https://github.com/YMGPwcca/FacebookGoodies), giấy phép Apache-2.0.
 * Chỉ giữ hàm partition mà Messenger dùng; phần lọc bảng tin Facebook của
 * upstream không mang sang để tránh xung đột với phần Facebook hiện có.
 * Bản quyền thuộc tác giả gốc; xem LICENSE-FacebookGoodies.txt ở thư mục gốc
 * của project.
 */
package ymg.pwcca.facebookgoodies;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

final class FilterPolicy {
    private FilterPolicy() {}

    static <T> List<T> partition(List<T> source, Predicate<T> isAd) {
        List<T> kept = null;
        for (int i = 0; i < source.size(); i++) {
            T item = source.get(i);
            boolean remove = safelyClassify(item, isAd);
            if (remove && kept == null) kept = new ArrayList<>(source.subList(0, i));
            if (!remove && kept != null) kept.add(item);
        }
        return kept == null ? source : kept;
    }

    private static <T> boolean safelyClassify(T item, Predicate<T> classifier) {
        if (item == null) return false;
        try { return classifier.test(item); } catch (RuntimeException failure) { return false; }
    }
}
