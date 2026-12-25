# AppPatcher

Một module LSPosed duy nhất để vá **Facebook, TikTok, Zalo, Messenger,
Google Photos và Gmail**: 6 module, 7 gói — chặn quảng cáo, tải media,
quyền riêng tư và nhiều tuỳ chọn khác. Chỉ tiếng Việt.

- Facebook (`com.facebook.katana`)
- TikTok (`com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`)
- Zalo (`com.zing.zalo`)
- Messenger (`com.facebook.orca`)
- Google Photos (`com.google.android.apps.photos`)
- Gmail (`com.google.android.gm`)

## Quy tắc áp dụng cài đặt — cả 6 module

Từ Đợt B/C: **mỗi module chỉ đọc cài đặt một lần lúc khởi động tiến trình
app đích, không còn vòng refresh/polling định kỳ** để cập nhật cài đặt.
Đổi công tắc trong AppPatcher thì **buộc dừng app đích rồi mở lại mới áp
dụng**, cho cả 6 module (Facebook, TikTok, Zalo, Messenger, Google Photos,
Gmail). Buộc dừng: vào Cài đặt hệ thống → Ứng dụng → app đích → Buộc dừng,
hoặc dùng nút khởi động lại trong màn hình cài đặt của từng module (nếu có).

Lưu ý:
- Facebook: hook đã cài vẫn đọc công tắc mỗi lần gọi (cache snapshot 1 giây),
  nên tắt một tính năng giữa phiên vẫn có tác dụng cho tới khi khởi động lại;
  nhưng hook chỉ được cài khi công tắc bật lúc khởi động.
- Messenger: số liệu chẩn đoán chỉ gửi một lần lúc khởi động Messenger,
  không cập nhật theo thời gian thực nữa.
- Zalo: số hit SelfCheck chỉ đếm trong bộ nhớ, không ghi prefs định kỳ;
  trạng thái cài đặt/lỗi vẫn báo ngay khi sự kiện xảy ra.
- TikTok: AutoScroll, Overlay chống burn-in và ResumePosition vẫn dùng timer
  vì đó là bản chất của tính năng (tự cuộn / di chuyển overlay / lấy mẫu vị
  trí), không phải vòng refresh cài đặt; cả ba đều dừng khi TikTok vào nền
  hoặc khi công tắc tắt.
- Kill-switch: tắt một module bằng cách bỏ tick phạm vi của nó trong LSPosed
  rồi khởi động lại máy (hoặc buộc dừng app đích); không có công tắc tổng
  trong app.

Giao diện lấy **app TikTok Patch gốc làm nền**: mở AppPatcher là vào màn hình
chính đúng cấu trúc/phong cách giao diện cài đặt gốc của TikTok Patch (tiêu đề
lớn thu gọn, dòng trạng thái, thẻ bo 16dp, bảng màu đơn sắc), từ đó vào cài
đặt Facebook, TikTok và Zalo. Cài đặt TikTok vẫn mở ngay trong TikTok như bản
gốc và giữ nguyên cài đặt cũ; màn hình Facebook/Zalo dùng cùng bảng màu đơn
sắc đó.

## Nguồn gộp

| App | Module gốc | Phiên bản gộp | Giấy phép |
|---|---|---|---|
| Facebook | [Loukious/FacebookAppAdsRemover](https://github.com/Loukious/FacebookAppAdsRemover) | 1.27 | Không có file LICENSE trong repo gốc |
| TikTok | [hik0w/TiktokPatchXposed](https://github.com/hik0w/TiktokPatchXposed) | 4.5.0 | MIT (`LICENSE-TIKTOK.txt`) |
| Zalo | [amarinne/zalo-patch](https://github.com/amarinne/zalo-patch) | 0.6.1 | MIT (`LICENSE-ZALO.txt`) |
| Messenger | FacebookGoodies (YMGPwcca) — chỉ phần Messenger | 584.1–590.0 | Apache-2.0 (`LICENSE-FacebookGoodies.txt`) |
| Google Photos | PixelMask (kinginu) | Xem `UPSTREAM.md` | MIT (`LICENSE-PixelMask.txt`) |
| Gmail | Gmail Hide Ads (MrxSiN) | Xem `UPSTREAM.md` | GPL-3.0 (`LICENSE-GmailHideAds.txt`) |

Chi tiết nguồn, phiên bản đã gộp và lịch kiểm upstream: xem `UPSTREAM.md`.

DexKit (LGPL-3.0) đóng gói nguyên bản, xem `app/src/main/assets/dexkit-notices.txt`.
File `LICENSE` (GPL-3.0) giữ nguyên từ bản gộp trước.

Phần chặn quảng cáo Facebook giữ đúng cơ chế của app gốc (discovery/DexKit,
cache, mặc định công tắc từng bề mặt Feed/Stories/Reels/Marketplace/game).
Cache dò hook không bị xoá khi tăng phiên bản AppPatcher; chỉ quét lại khi
Facebook cập nhật hoặc khi `CACHE_SCHEMA`/`BANNER_SCHEMA` đổi.

## Cài đặt

1. Cài APK AppPatcher.
2. **Gỡ hoặc tắt các module riêng cũ** (Facebook App Ads Remover,
   TiktokPatchXposed, Zalo Patch) để tránh hai bản cùng vá một app.
3. Mở LSPosed, bật **AppPatcher**, tick phạm vi:
   - Facebook (`com.facebook.katana`)
   - TikTok (`com.zhiliaoapp.musically`, và/hoặc `com.ss.android.ugc.trill`)
   - Zalo (`com.zing.zalo`)
   - Messenger (`com.facebook.orca`)
   - Google Photos (`com.google.android.apps.photos`)
   - Gmail (`com.google.android.gm`)
4. Khởi động lại máy (hoặc buộc dừng từng app đích rồi mở lại).
5. Mở AppPatcher, bấm vào từng app để chỉnh cài đặt.
   Riêng TikTok, cài đặt mở ngay trong TikTok.

Yêu cầu: Android 10 trở lên, root, LSPosed/Vector hỗ trợ libxposed API 102, máy arm64.

Lưu ý:

- Cài đặt TikTok cũ được giữ nguyên vì nằm trong dữ liệu của TikTok.
  Cài đặt Facebook/Zalo của module riêng cũ không tự chuyển sang.
- Lần đầu mở Facebook sau khi cài (hoặc sau khi Facebook cập nhật), module
  cần vài phút quét DexKit để tìm điểm chặn quảng cáo; trong lúc quét quảng
  cáo có thể vẫn hiện và chưa có nút tải video. Hãy để Facebook mở yên
  3–5 phút, không buộc dừng giữa chừng, rồi kiểm tra lại.
- Sau mỗi lần cập nhật AppPatcher, mở app một lần rồi khởi động lại Zalo
  để cấu hình Zalo được phát lại.
- Tính năng lọc thông báo quảng cáo Zalo cần cấp quyền truy cập thông báo
  cho AppPatcher trong Cài đặt hệ thống.
- Báo cáo chẩn đoán Zalo (mục Developer) gửi lên máy chủ của tác giả gốc
  khi người dùng bấm gửi, như bản gốc. Tự cập nhật của Zalo Patch gốc không
  còn: cập nhật AppPatcher qua Release của repo này.
- Catalog Zalo tự fetch khi miss và tự upload bằng chứng symbol lên
  `catalog.eza.dpdns.org` khi catalog miss — xem `UPSTREAM.md`.
  Đây là hành vi tự động của code Zalo gốc được giữ lại, không phải
  người dùng bấm gửi thủ công.

## Khoá ký — threat model

APK build từ repo này được ký bằng khoá `app/keystore/apppatcher.p12`
nằm công khai trong repo, mật khẩu ghi trong `app/build.gradle.kts`,
debug/release dùng chung khoá. Nghĩa là ai clone repo cũng ký được APK
cài đè lên bản đang dùng, và permission mức signature **không dùng để
phân biệt bản chính thức**. Dùng bản build từ repo này nghĩa là chấp nhận
rủi ro đó. Đây là quyết định đã ghi nhận ở Đợt C, không đổi khoá trong
đợt này; nếu đổi khoá sau này thì phải gỡ/cài lại app và bật lại scope
LSPosed.

## Build

Đẩy code lên nhánh `main` trên GitHub là tự build và tự ra Release
theo `versionName` trong `app/build.gradle.kts` (xem `.github/workflows/build.yml`).

Pull request vào `main` chỉ build để kiểm tra, không tạo Release.
Tag đã tồn tại thì build release fail ngay, không ghi đè APK cũ —
cùng một version ở hai thời điểm không được là hai binary khác nhau.

Build được tối ưu cho nhanh: không lint, không minify/R8, chỉ arm64,
cache Gradle giữa các lần build, dùng SDK/NDK/CMake có sẵn trên runner.

Build thủ công:

```shell
./gradlew assembleRelease
```

APK nằm ở `app/build/outputs/apk/release/`.
