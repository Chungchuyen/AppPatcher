# AppPatcher – rà soát tối ưu tổng thể (02/01/2027)

## Phạm vi và giới hạn

- Repository: `Chungchuyen/AppPatcher`
- Baseline: nhánh `main`, phiên bản `v1.6.5` (versionCode 65).
- Nhánh rà soát: `audit/optimization-review-2027-01-02`.
- Đây là rà soát tĩnh mã nguồn/cấu hình qua GitHub. Chưa chạy benchmark trên thiết bị, chưa chạy test/build và chưa thay đổi logic ứng dụng. Không kết luận về mức tăng tốc khi chưa đo thực tế.

## Kết luận nhanh

Kiến trúc hiện tại đã có một số nền tảng tốt: DexKit cache có ràng buộc theo phiên bản/digest/query/resolver/module; cache ghi qua AtomicFile và khóa đồng bộ; DexKit bridge dùng session có vòng đời rõ ràng; native loader có các lớp dự phòng và hàm load đồng bộ; XposedServiceHub dùng một listener trung tâm; release bật R8/resource shrinking và chỉ đóng gói arm64-v8a.

Vì vậy, không nên viết lại kiến trúc hoặc thay đổi resolver/hook hàng loạt. Ưu tiên đo và xử lý những điểm có bằng chứng.

## Phát hiện đã xác minh

### P1 – Tài liệu build sai so với cấu hình thực tế

- `README.md` phần Building ghi “no minification/R8”.
- `app/build.gradle.kts` đang bật `isMinifyEnabled = true` và `isShrinkResources = true`.
- Đây là sai lệch tài liệu rõ ràng; cần cập nhật README để tránh hướng dẫn sai. Không thay đổi cấu hình build chỉ để khớp README.

### P1 – Cần đo chi phí khởi tạo hook trên main thread

- `ModuleBootstrap.startFeatures()` dùng `Handler(Looper.getMainLooper()).post(...)` để gọi `MainFeatures.start(...)`.
- Điều này bảo đảm khởi tạo được chuyển sang main thread, nhưng bản thân nó không chứng minh có giật/ANR. Cần trace thời gian từng nhóm hook, DexKit scan và startup trước khi quyết định chuyển tác vụ nào sang worker; không tự ý chuyển hook registration sang background vì có thể làm thay đổi timing/behavior.

### P2 – Giao diện chính là điểm cần kiểm tra recomposition

- `AppPatcherShellActivity.kt` là file lớn và chứa nhiều state/UI/điều hướng.
- Nên profiling Compose recomposition và frame time ở màn chính, danh sách module, dialog và thao tác chuyển tab trước khi tách file. Tách file đơn thuần không tự làm UI nhanh hơn.

### P2 – Cần kiểm tra vòng đời native và DexKit trên thiết bị

- `DexKitBridgeRunner.Session` có cache theo session và đóng bridge trong `close()`; đây là hướng quản lý tài nguyên tốt.
- `ModuleNativeLoader.load()` được đồng bộ hóa và ghi nhận thư viện đã nạp.
- Cần kiểm tra thực tế thời gian nạp native, thời gian mở bridge, peak memory, số lần scan, và đường fallback được dùng trên Facebook/Zalo. Không bỏ các fallback hiện tại nếu chưa có số liệu tương thích trên nhiều môi trường.

### P2 – Mở rộng kiểm thử hồi quy theo rủi ro

Hiện có test JVM cho một số policy/codec quan trọng (ví dụ DexKit cache, backup, force-stop, notification classifier, Messenger policy). Nên bổ sung các test thuần JVM cho policy dễ kiểm thử và bộ smoke/regression trên thiết bị cho hook phụ thuộc framework/ứng dụng đích. Không nên giả lập rằng unit test JVM có thể xác nhận hook hoạt động thật.

### P3 – Kiểm tra workflow và thời gian build

- Workflow có test job trước build job, Gradle cache, parallel build và chỉ build Release sau khi test thành công.
- Trigger hiện có `push` vào `main`, `pull_request` vào `main` và `workflow_dispatch`. Push vào nhánh audit này không khớp trigger push main.
- Chỉ xem xét configuration cache hoặc tách job khi có số liệu thời gian từng task; giữ nguyên test, kiểm tra chữ ký và kiểm tra native/16 KB.

## Những gì không nên thay đổi trong đợt đầu

1. Không viết lại DexKit resolver, fingerprint hoặc cache binding.
2. Không đổi thứ tự hook, process admission, scope hoặc timing khởi tạo khi chưa có trace và regression test.
3. Không thay cơ chế nạp native nhiều lớp.
4. Không chuyển Java sang Kotlin hàng loạt, không tách file chỉ để giảm số dòng.
5. Không thay dependency COUI/Compose chỉ vì có phiên bản mới hơn; cần kiểm tra API/compatibility và build thực tế.
6. Không xóa tính năng hoặc giảm kiểm tra CI để làm APK/build nhỏ hơn.

## Kế hoạch hành động sau rà soát

1. Sửa README mô tả R8/minification (thay đổi tài liệu độc lập, rủi ro thấp).
2. Thiết lập phép đo startup: thời gian `MainFeatures.start`, từng resolver/family, native load, DexKit bridge open/close, peak memory và main-thread stalls.
3. Profiling Compose trên thiết bị mục tiêu; chỉ tối ưu state/recomposition ở nơi đo được vấn đề.
4. Bổ sung test policy và checklist regression cho Facebook, Messenger, Zalo, TikTok, Photos, Gmail.
5. Sau khi có số đo, gom các sửa đổi có lợi ích xác thực thành một commit/đợt; không kích hoạt build tự động từ nhánh này.

## Đợt tối ưu gộp v1.6.6

### Đã triển khai trong source

- Màn hình chính tạo snapshot danh sách package đích đã cài; các lần recomposition dùng lại snapshot thay vì gọi PackageManager lặp lại cho từng thẻ/trạng thái. Snapshot được làm mới ở sự kiện ON_RESUME để nhận biết cài/gỡ ứng dụng.
- Tách phép tạo snapshot thành hàm thuần và bổ sung JVM test cho package trùng, package rỗng và package chưa cài.
- Sửa README và RULES để mô tả đúng R8/minify + resource shrinking đang bật trong release.
- Workflow hỗ trợ pre build thủ công trên nhánh khác main; APK được phát hành tại GitHub Pre-release tag `audit-latest`, không upload dưới dạng Actions artifact. Push nhánh audit không khớp trigger push main.
- Tăng phiên bản ứng dụng lên v1.6.6 / versionCode 66 theo quy tắc dự án.

### Giới hạn có chủ ý

- Không thay đổi ModuleBootstrap, thứ tự hook, DexKit resolver/session/cache hoặc ModuleNativeLoader: chưa có trace/benchmark trên thiết bị để chứng minh một thay đổi runtime an toàn và có lợi.
- Chưa tuyên bố tăng tốc startup, DexKit hay native load. Những phần đó cần trace trên OnePlus Ace 3V và dữ liệu trước/sau.
- Chưa chạy test hoặc build trong lúc chỉnh sửa.

### Build pre

Chọn Actions → Build APK → Run workflow trên nhánh `audit/optimization-review-2027-01-02`. Workflow chạy test trước, build một APK app chính, kiểm tra native/signature/16 KB, sau đó tạo/cập nhật GitHub Pre-release `audit-latest` kèm APK và SHA256SUMS. Không build companion.

## Trạng thái

- [x] Tạo nhánh rà soát mới từ `main`.
- [x] Rà soát tĩnh cấu hình Gradle, workflow, UI shell, DexKit cache/session, native loader, bootstrap và service hub.
- [x] Đã cập nhật UI, test, workflow và tài liệu trong một đợt.
- [ ] Chưa chạy benchmark trên OnePlus Ace 3V; các tối ưu startup/DexKit/native chờ số đo.
- [ ] Chưa xác minh test/build Release chính thức; cần chạy workflow trên main sau khi merge.
