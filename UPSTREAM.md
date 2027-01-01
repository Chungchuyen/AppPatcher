# UPSTREAM.md — Nguồn gộp của AppPatcher

AppPatcher gộp 6 module gốc thành một module LSPosed duy nhất, 7 gói.
File này ghi lại nguồn nào đã gộp, ở phiên bản nào, và lịch kiểm
upstream — để người dùng mới không tick thiếu scope và để lần cập
nhật sau biết mình đang lệch gốc bao xa.

Ngày lập: 21/12/2026, theo rà soát AppPatcher v1.3.2.

## Bảng nguồn đã gộp

| App (gói) | Module gốc | Phiên bản đã gộp | Giấy phép |
|---|---|---|---|
| Facebook (`com.facebook.katana`) | Loukious/FacebookAppAdsRemover | 1.27 + chọn lọc 1.29 (v1.4.5) | Không có file LICENSE trong repo gốc |
| TikTok (`com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`) | hik0w/TiktokPatchXposed | 4.5.0 | MIT (`LICENSE-TIKTOK.txt`) |
| Zalo (`com.zing.zalo`) | amarinne/zalo-patch | 0.6.3 nguyên lõi, tag `v0.6.3` commit `6e5ee279` (v1.5.6) | MIT (`LICENSE-ZALO.txt`) |
| Messenger (`com.facebook.orca`) | FacebookGoodies (YMGPwcca) — chỉ phần Messenger | 584.1–591.1 (1.5.6 chọn lọc, v1.4.5) | Apache-2.0 (`LICENSE-FacebookGoodies.txt`) |
| Google Photos (`com.google.android.apps.photos`) | PixelMask (kinginu) | Chưa ghi phiên bản đã gộp trong repo | MIT (`LICENSE-PixelMask.txt`) |
| Gmail (`com.google.android.gm`) | Gmail Hide Ads (MrxSiN) | Chưa ghi phiên bản đã gộp trong repo | GPL-3.0 (`LICENSE-GmailHideAds.txt`) |

## Commit hash lúc gộp — chưa được ghi lại

Repo hiện không ghi commit hash upstream tại thời điểm gộp cho đủ
6 nguồn trên. Đây là thiếu sót đã biết.

Quy định từ nay: lần kiểm upstream tới phải ghi thêm vào bảng trên,
cho mỗi nguồn: commit hash (hoặc tag/release) đã gộp, ngày kiểm,
và phần nào đã sửa lệch so với gốc (nếu có). Không gộp bản upstream
mới mà không ghi lại hash/tag của bản đó.

## Cập nhật chọn lọc zalo-patch 0.6.2/0.6.3 (AppPatcher v1.3.7, 26/12/2026)

- Mốc gốc: 0.6.1 tại commit `c5860cf`; 0.6.2 tag `v0.6.2` (`fd00a19`),
  0.6.3 tag `v0.6.3` (`6e5ee27`). Đối chiếu từng mục, không chép nguyên cục.
- Lấy: bản đồ Zalo 26.12.02 (261202901/261202903/261202911, giữ nguyên
  261201901), bảo vệ thông báo cuộc gọi/cuộc gọi nhỡ khỏi lọc khuyến mãi và
  tắt tiếng theo đợt, hook thông báo một lần mỗi lần đăng + lịch sử ghi nền,
  holder thông báo 8 boolean (GroupAllMute), hàng phụ thuộc luật thông báo
  tuỳ chỉnh, Zinstant theo bản đồ + kiểm tra cấu trúc, lớp phủ khởi động lại
  theo giai đoạn, ghim adapter hộp thư sau chọn media, hàng đang hoạt động
  trong Tự kiểm tra, khai version catalog theo nền gốc 466.
- Bỏ: app nhân bản/Dual App/người dùng phụ, tiếng Trung/chọn ngôn ngữ,
  cải thiện giao diện ghi âm, danh sách độ tin cậy cuộc gọi/thông báo +
  Hoàn tác tạm dừng media (lớn, chạm đường cuộc gọi/root).
- Giữ lệch riêng: gỡ hook audio thăm dò + hoãn quét DexKit cửa sổ yên
  (v1.3.6), catalog tự động theo công tắc người dùng, giao diện COUI/tiếng
  Việt, không polling SelfCheck.

## Lịch kiểm upstream

- Kiểm release/tag mới của cả 6 nguồn trên **mỗi tuần một lần**.
- Chỉ kiểm và ghi chú, không tự động merge hay tự động nâng phiên bản.
- Khi một nguồn có bản mới: ghi vào bảng trên (phiên bản mới, ngày kiểm),
  đánh giá lệch/chênh với phần đã sửa trong AppPatcher rồi mới quyết
  định có gộp hay không. Ưu tiên giữ cách ly lỗi giữa các module:
  lỗi ở một module không được làm hỏng các module khác.

## Dependabot

- Đã có file `.github/dependabot.yml` (Đợt C): kiểm GitHub Actions và
  Gradle dependency mỗi tuần một lần, tối đa 5 PR mở.
- Dependabot **chỉ thông báo, không tự merge**. Mọi bản nâng
  dependency/action phải có người xem lại rồi merge tay,
  vì module dùng reflection/DexKit nên nâng dependency có thể
  vỡ hook mà CI hiện tại không phát hiện được.

## Hành vi tự động cần biết (code gốc giữ lại)

- **Catalog Zalo:** khi catalog miss, module tự fetch catalog từ
  `catalog.eza.dpdns.org` và tự upload bằng chứng symbol lên đó.
  Chữ ký envelope chặn profile giả, nhưng domain là dynamic-DNS
  miễn phí — xem phân tích v1.3.2, vấn đề 7. Đợt C **chưa thêm công
  tắc tắt catalog/upload trên UI** (cần sửa `SymbolCatalogClient.java`,
  `ZaloArtifactState.reconcile()`, `CatalogFetchPolicy.shouldFetch()` và
  `CompatibilityCatalogActivity.java`); hiện fetch bị giới hạn 6 giờ/lần
  và chỉ chạy từ module job, không chạy trong tiến trình Zalo.
- **Báo cáo chẩn đoán Zalo:** chỉ gửi khi người dùng bấm gửi
  trong mục Developer, lên máy chủ của tác giả gốc.
- **Tự cập nhật của Zalo Patch gốc:** đã tắt. Cập nhật AppPatcher
  qua Release của repo này, không qua `MODULE_UPDATE_URL` của gốc.

## Quy tắc áp dụng khi mở app (Đợt B/C)

- Cả 6 module chỉ đọc cài đặt một lần lúc khởi động tiến trình app đích,
  không còn vòng refresh/polling định kỳ để cập nhật cài đặt. Đổi công tắc
  thì buộc dừng app đích rồi mở lại mới áp dụng — xem README.
- Đã bỏ hẳn: vòng refresh 2 giây của Messenger, executor mirror hit 1 giây
  của Zalo SelfCheck (hit chỉ đếm trong bộ nhớ). Hook framework-wide của
  Facebook (AMOLED/accent/ẩn tab) và quét AI fallback chỉ cài khi công tắc
  bật lúc khởi động; quét AI dedup tối đa ~1 lần/650 ms mỗi RecyclerView.
- Giữ lại timer vì là bản chất tính năng: TikTok AutoScroll (400 ms),
  Overlay burn-in (1 s), ResumePosition (1 s) — cả ba đều dừng khi TikTok
  vào nền hoặc công tắc tắt.

## Khoá ký — threat model (Đợt C, đã ghi nhận)

- Khoá ký `app/keystore/apppatcher.p12` nằm công khai trong repo, mật khẩu
  ghi trong `app/build.gradle.kts`, debug/release dùng chung khoá.
- Permission mức signature **không dùng để phân biệt bản chính thức**.
  Đợt C không đổi khoá, không chuyển sang Secrets; nếu đổi khoá sau này
  thì phải gỡ/cài lại app và bật lại scope LSPosed.

## Không làm

- Không viết lại/gộp 6 module thành kiến trúc chung: package gốc
  tách biệt giúp đồng bộ upstream và cách ly lỗi.
- Không nới cổng phiên bản Messenger để đỡ cập nhật bindings:
  fail-closed hiện tại là đúng.

## Cập nhật chọn lọc Messenger 591 + Facebook 1.29 + DexKit 2.3.1 (AppPatcher v1.4.5, 31/12/2026)

- Messenger: FacebookGoodies 1.5.6 commit `82dd10b` — chỉ lấy phần
  Messenger 591.1.0.72.94 (348119570): `Messenger591Bindings`, cổng bản
  dựng, tab AI hộp thư, `rootComponent.setAccessible`. Giữ lệch riêng:
  nhận biến thể Play lệch versionCode tối đa 9, hỗ trợ 584.1–590.0.
  Không lấy phần Facebook 592 của bản gốc.
- Facebook: FacebookAppAdsRemover 1.29 — lấy `2cf1d73` (quảng cáo/bài AI
  trang cá nhân, `ProfilePostsHook`, CACHE_SCHEMA 8→9) và `3ab4fdd`
  (chất lượng tải đúng video, `WatchPage`). Bỏ: Material You (`2f8c2b2`),
  lưu tin thoại Android 8.1/9 (`c91f70b`), mở lại xem một lần/riêng tư
  chat (`73ac705` + cụm `f329789` hơn 6.000 dòng, không gọn).
- DexKit 2.2.0 → 2.3.1 (LuckyPray/DexKit `57701b7f`).
- Giữ lệch riêng: COUI tiếng Việt, công tắc tổng, mic Zalo/hoãn quét
  DexKit, catalog theo công tắc, workflow không artifact, 7 gói.

## Cập nhật đúng zalo-patch 0.6.3 (AppPatcher v1.5.6, 01/01/2027)

- Lõi `com.ez.zalopatch` thay bằng đúng mã nguồn gốc tag `v0.6.3`
  commit `6e5ee27954083257f79904fd80e14ea8137dc3b0` (main + modern),
  kèm `symbol-schema.json`, resource còn thiếu và unit test gốc.
- Khác gốc có chủ đích, chỉ ở điểm nối AppPatcher: import
  `R`/`BuildConfig` theo package `com.apppatcher.module`; công tắc
  tổng `module.enabled` mặc định bật và cổng dừng trong
  `ZaloPatchModule`; `SettingsStore.publishSettings()` cho vỏ COUI
  và sao lưu/khôi phục; `ModuleNativeLoader.rememberModuleInfo()`.
- Không thêm FileProvider/quyền cài đặt cho tự cập nhật riêng của
  Zalo Patch gốc; cập nhật qua Release AppPatcher.
