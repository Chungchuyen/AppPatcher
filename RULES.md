# Quy tắc AppPatcher

- Mỗi lần sửa/gửi lại đều **tăng version** (`versionName` + `versionCode` trong
  `app/build.gradle.kts`), không giữ số cũ kể cả khi bản trước chưa build xong.
  Workflow GitHub tự ra Release theo `versionName`; tăng version là có Release mới.
- Thay version có mục tiêu: chỉ sửa đúng dòng `versionName`/`versionCode`,
  không thay chuỗi hàng loạt (tránh đổi nhầm version dependency).
- Tên app là **AppPatcher** (không dấu cách). Chỉ vá Facebook, TikTok,
  Messenger, Zalo, Google Photos và Gmail; phạm vi LSPosed đúng 7 gói:
  `com.facebook.katana`, `com.zhiliaoapp.musically`,
  `com.ss.android.ugc.trill`, `com.zing.zalo`, `com.facebook.orca`,
  `com.google.android.apps.photos`, `com.google.android.gm`.
- Giao diện đồng bộ **Coogle/COUI 2.0.0** như OnePlus Ace3V (v1.3.1, demo
  Nguyễn duyệt): shell `com.apppatcher.module.ui.AppPatcherShellActivity`
  2 tab Trang chính/Cài đặt (v1.3.2 gộp Trang chính/Module trùng nhau, không nối lại tab Module), component gốc COUI (Card/CardListGroup/
  SwitchPreference/FloatingNavigationBar), kiểu COUI/Material 3, chủ đề
  Tự động/Sáng/Tối/AMOLED, màu nổi bật qua `ui/UiPrefs` cùng khóa với Coogle.
  Icon và tên module trong app dùng chung màu nổi bật. Lớp giao diện tách
  khỏi lõi hook để sau này gộp vào OnePlus Ace3V; không đổi cơ chế
  hook/entry/prefs khi sửa giao diện. Giao diện chỉ tiếng Việt.
- Cài đặt TikTok vẫn mở trong TikTok như gốc, prefs nằm trong dữ liệu TikTok
  (giữ cài đặt cũ); không nhúng công tắc TikTok vào màn hình chính.
- Phần chặn quảng cáo Facebook làm đúng app gốc: không sửa lệch discovery/
  DexKit, `AdTargets`/`AdSurfacePolicy`, mặc định công tắc, thứ tự cài hook.
  Cache dò hook (`MethodCache`, banner, FeedGuard, Marketplace) **không khoá
  theo version AppPatcher** — chỉ theo version Facebook + schema; khi ngữ
  nghĩa resolver đổi thì bump `CACHE_SCHEMA`/`BANNER_SCHEMA`. Lệch khoá giữa
  các cache từng làm mất hook banner vĩnh viễn (sửa ở v1.0.6).
- Chẩn đoán Facebook phải trung thực (v1.0.7): trạng thái hook/mục tiêu ghi
  đúng kết quả quét thật (không ghi đè thành công giả), nhật ký lấy từ bộ
  đệm trong tiến trình (`L.snapshot`) qua sanitizer trước logcat. Quét chưa
  hoàn tất (không mục tiêu quảng cáo nào resolve được hoặc có lỗi truy vấn)
  thì **không ghi cache**; anchor quan trọng (bảng tin/nút tải) ghi "absent"
  phải kèm hạn thử lại (`absentRetryAt`, 6 giờ) để quét lại, không khoá
  vĩnh viễn. Lỗi quét/cài của từng guard là "retry", chỉ quét xong rỗng mới
  là "absent".
- Thư viện native của module (`libdexkit.so`, `libzalo_recorder_guard.so`)
  phải đóng gói **không nén** như hai module gốc:
  `packaging.jniLibs.useLegacyPackaging = false` + manifest
  `android:extractNativeLibs="false"`. Bật legacy packaging từng làm
  `System.loadLibrary("dexkit")` ném UnsatisfiedLinkError trong tiến trình
  Facebook (báo cáo v1.0.7) và discovery chết im lặng. Nạp native trong
  tiến trình host đi qua `com.apppatcher.module.ModuleNativeLoader`
  (loadLibrary → findLibrary → nativeLibraryDir/APK module → trích xuất
  codeCache), ghi nhật ký từng cách thử. Workflow phải kiểm tra .so arm64
  có mặt + không nén và verify chữ ký APK trước khi ra Release.
- Nút tải story/reel (v1.1.0): absent/stale của riêng phần nút tải không
  được chặn đường cache-hit (quảng cáo phải cài ngay từ cache); quét
  targeted riêng `ContextualDownloadHook` chạy nền rồi cập nhật hai mục
  cache qua `MethodCache.updateContextual`. Absent nút tải khoá tối đa
  30 phút kèm mốc thử lại (v1.1.3); khi đổi thuật toán discovery nút tải phải bump
  schema/prefix của nó (`STORY_CACHE_VERSION`, `REEL_*_PREFIX`) để bản mới
  quét lại ngay thay vì chờ hết hạn absent cũ (reel absent trên Facebook
  590 từng khoá 72 giờ làm nút Tải xuống không bao giờ hiện). Discovery
  reel xếp hạng candidate + kiểm chứng đầy đủ từng candidate, không đòi
  duy nhất ở từng giai đoạn; mọi giai đoạn ghi nhật ký chẩn đoán.
- Chuyển tài khoản Facebook (v1.1.1): hook chạm session/menu/click phải
  fail-open. `ViewerContext.equals` chỉ là tín hiệu đánh thức — proceed
  trước, lấy mẫu authentication store ở thread nền của module, không bao
  giờ đọc store/ghi prefs đồng bộ trên thread Facebook (bấm chuyển tài
  khoản từng không phản ứng và văng sau khi chuyển). Khi không bật công
  tắc ẩn mục menu nào, `MenuHideHook`/`MenuResponseHook` phải trơ hoàn
  toàn (không sửa layout menu, không sửa payload Bloks); đổi tài khoản/
  đăng xuất phải reset cache menu (Litho tái dùng host/listener). Nhật ký
  chỉ ghi đã đổi tài khoản/id mục menu bị ẩn, tuyệt đối không ghi
  userId/token/cookie.
- Một listener XposedService duy nhất qua `XposedServiceHub`;
  module con không tự gọi `XposedServiceHelper.registerListener`.
- Entry của từng module phải tự lọc package đích trước khi cài hook
  (scope chung gồm cả 3 app).
- Giữ nguyên Java package gốc của từng module; `R`/`BuildConfig` trỏ về
  `com.apppatcher.module`. Hằng `MODULE_PACKAGE`/`setPackage` phải là
  `com.apppatcher.module`.
- Build nhanh: không bật lint/minify/R8, chỉ `arm64-v8a`, không ghim
  `ndkVersion`/cmake version (workflow dùng bản có sẵn trên runner).
- Khi giải nén bản mới để đẩy GitHub: xoá sạch thư mục project cũ trước,
  không giải nén đè (file đã bỏ sẽ sót lại và gây lỗi biên dịch).

- Nhật ký bền + fail-open launch (v1.1.3): discovery nút tải, sự kiện đổi
  tài khoản và activity launch bị chặn phải ghi vào `PersistentDiagLog`
  (prefs riêng, commit, giới hạn dòng) và báo cáo chẩn đoán luôn in lại —
  log trong tiến trình chết theo Facebook từng làm mất toàn bộ bằng chứng
  lần quét targeted v1.1.2. Hook nằm trên đường startActivity/framework
  nóng phải fail-open tuyệt đối (lỗi của module không được nuốt cú bấm,
  nhất là chuyển tài khoản) và công tắc tắt thì không armed (ActivityList/
  CleanUrl). `clear()` lúc init không tính là đổi tài khoản.

- Quyết định v1.1.4 (chuyển tài khoản + nút tải): công tắc
  `account.sessionTracking` **mặc định tắt** — tắt thì không cài
  AccountHook equals/getString/factory observer chút nào; xuất/nhập phiên
  và Đăng lại cần bật công tắc rồi khởi động lại Facebook. Cache discovery
  bị ép xoá một lần bằng `CACHE_SCHEMA` 6 + `BANNER_SCHEMA` 4, nguồn dex
  chỉ archive mới + APK như gốc (không archive cũ). Factory nút Reels
  không còn khớp mẫu cứng 578/587 trên Facebook 590: xếp hạng candidate
  theo điểm bằng chứng, suy luận layout slot từ liên kết wrapper icon,
  chỉ hook khi đủ wrapper/icon/marker/assembly/player/context; log bền
  ghi điểm từng tiêu chí + chữ ký call của candidate neo bị loại.

- Nút tải Reels + native guard (v1.1.5): wrapper nhãn factory là
  [primary, (extra primary=null), label, label] trước icon; tap handler
  nằm ở label đầu tiên của cặp label cuối — lấy thiếu wrapper (v1.1.4
  take(3) trên Facebook 590 có 4 wrapper) làm nút hiện nhưng ấn không
  phản hồi. Mọi handler nút tải được gọi đều log bền vài lần đầu theo
  slot, tap không mở được phải toast rõ, log "appended" chỉ vài lần
  đầu + mốc 50. `native_init.list` áp toàn scope nên
  `libzalo_recorder_guard.so` phải tự gate theo tên tiến trình
  `com.zing.zalo` trong `native_init` (tiến trình khác trả nullptr,
  không đăng ký callback); không bỏ native_init vì hook API LSPosed
  chỉ đến qua đó, nạp Java thuần làm recorder guard Zalo chết.
  `block-null fired` lưu bền để đối chiếu lúc bấm chuyển tài khoản.

- Chặn quảng cáo Reels + chuyển tài khoản (v1.1.6): bằng chứng máy thật
  cho thấy bật công tắc Reels là mất chuyển tài khoản nhanh (tắt Reels,
  giữ 5 công tắc còn lại thì chuyển được). Mọi hook chứa bề mặt REELS
  (target REELS/STORIES+REELS/NEWS_FEED+REELS, banner generic cả 3 bề
  mặt, AdsOptOut spoof) phải qua guard ngữ cảnh tài khoản trong
  `AdFilterHook.isAccountContext`: stack ở đường account/menu/bookmark/
  auth/viewercontext/profile/login/logout thì proceed, không chặn.
  Banner generic chỉ quét boolean method tự nhận diện quảng cáo qua tên.
  Log bền ghi `reels hook skipped/blocked` kèm target key để đối chiếu.
  Đổi ngữ nghĩa này phải bump `CACHE_SCHEMA` + `BANNER_SCHEMA`.

- Bản dùng lâu dài (v1.1.7): sau khi nút tải + chuyển tài khoản xác nhận
  chạy trên máy thật, nhật ký bền qua tiến trình đã gỡ — `PersistentDiagLog`
  chỉ xoá dữ liệu log cũ một lần, không ghi prefs từng sự kiện; `L.i`
  tắt hẳn, chỉ giữ cảnh báo/lỗi trong bộ đệm tiến trình (120 dòng) và
  header chẩn đoán gọn, không dump logcat. Không bump schema/cache khi
  chỉ gỡ nhật ký. Cần debug sâu lại thì khôi phục log từ backup v1.1.6.

- Chặn quảng cáo Reels + chuyển tài khoản (v1.1.8): guard stack v1.1.6
  không ổn định trên FB590 (v1.1.6 chuyển được một lần, v1.1.7 lại kẹt
  khi Reels bật, tắt Reels thì được) nên không dựa vào stack nữa. Lớp mơ
  hồ nhất bị loại khỏi điều kiện Reels: AdsOptOut spoof tắt hẳn (sentinel
  `absent-disabled`, không cài từ cache cũ), banner boolean sweep bỏ mọi
  lớp chứa bề mặt REELS, target state-machine/launch-params mơ hồ
  (`ads.adBreakController`, `ads.reelsAdParams`, `ads.reelsPostLoopBanner`)
  bị skip khi cài, `ads.sponsoredPoolAdd` chỉ chặn khi có bằng chứng
  sponsored trong arg/this. Giữ target neo quảng cáo rõ (fetch/query/
  render Reels, instream fetch/render, sponsored-checked). Đánh đổi:
  quảng cáo Stories tray/server-side, banner generic/instream phụ,
  post-loop/affiliate có thể lọt. `CACHE_SCHEMA` 8 + `BANNER_SCHEMA` 6.

- Messenger (v1.1.9): chỉ lấy phần Messenger của FacebookGoodies
  (YMGPwcca, Apache-2.0, `LICENSE-FacebookGoodies.txt`), không lấy phần
  Facebook của nó để tránh xung đột hook quảng cáo/tải video hiện có.
  Upstream dùng Xposed API 82 nên phần này chạy qua lớp đệm tối thiểu
  `de.robv.android.xposed` trên libxposed 102 (kèm bypass theo thread cho
  `invokeOriginalMethod`); cài đặt đọc từ remote preferences
  `messenger_settings` thay ContentProvider gốc, bộ đếm chẩn đoán chỉ ghi
  log. Chỉ hỗ trợ đúng bản dựng Messenger 584.1–590.0 đã kiểm chứng của
  upstream (`MessengerBuild.identify` khớp versionName+versionCode),
  bản khác hook tự tắt — Messenger cập nhật thì phải cập nhật bindings.

- Icon AppPatcher (v1.2.0): lấy nguyên bộ icon launcher của
  FacebookGoodies (YMGPwcca, Apache-2.0) từ repo upstream —
  `drawable-nodpi/ic_launcher_goodies.png`,
  `drawable/ic_launcher_foreground.xml`,
  `drawable/ic_launcher_monochrome.xml`, `mipmap-anydpi/ic_launcher.xml`
  và màu `icon_background` #1877F2. Không cắt/ghép/vẽ lại từ ảnh preview;
  cập nhật icon thì tải lại file gốc và so hash. PNG nhị phân không đẩy qua
  GitHub connector được (chỉ UTF-8) nên bản trên repo là base64 của icon;
  task `fetchLauncherIcon` trong `app/build.gradle.kts` giải mã thành PNG
  thật trước mọi task resource và dừng build nếu không phải PNG.
- Kiểm tra biên dịch Java trước khi đẩy (v1.2.0): phải biên dịch **toàn bộ**
  file Java mới/sửa cùng nhau bằng javac với classpath thật (android.jar +
  libxposed api/service), gồm cả lớp đệm `de.robv.android.xposed` — kiểm tra
  từng phần từng bỏ sót lỗi `Constructor.newInstance` ném
  `InstantiationException` mà `XposedBridge.invokeOriginalMethod` chưa khai
  báo, làm build GitHub đỏ sau khi các lỗi trước đã sửa. Reflection checked
  exception (`InstantiationException`, `IllegalAccessException`,
  `InvocationTargetException`) phải khai báo đủ ở shim và caller phải bắt
  được (caller Messenger bắt `Throwable` nên khai báo thêm là an toàn).
- Tràn thanh trạng thái + khởi động lại Messenger (v1.2.1): targetSdk 35
  vẽ tràn viền nên mọi màn hình cài đặt phải tự chừa insets thanh hệ
  thống (màn hình chính/Facebook đã có; Zalo áp ở `ZpSettingsActivity`
  cho toàn bộ màn hình con, Messenger áp trên ScrollView gốc). Thêm màn
  hình mới mà không áp insets sẽ đè tiêu đề lên thanh trạng thái. Nút
  “Khởi động lại Messenger” dùng cùng cơ chế root như Zalo (resolve
  launcher, `am force-stop`, `am start`), chạy thread nền, báo toast
  kết quả, lỗi thì hướng dẫn buộc dừng thủ công.
- Cổng bản dựng Messenger (v1.2.2): FacebookGoodies khớp đúng
  versionName + versionCode, nhưng Google Play phát hành cùng versionName
  với versionCode lệch vài đơn vị theo biến thể split (Messenger
  589.0.0.118.98: mã gốc 347826165, mã Play trên máy Nguyễn 347826170) —
  khớp tuyệt đối làm hook tự tắt im lặng, mọi công tắc bật mà không tác
  dụng. `MessengerBuild.identify` chấp nhận cùng versionName + mã lệch
  tối đa 9 (hai bản 586 cách nhau 70 nên không nhập nhằng), lệch hơn vẫn
  fail-closed. Màn hình Messenger hiển thị chẩn đoán: phiên bản đang cài,
  được hỗ trợ hay không, đã tick phạm vi LSPosed chưa.
- Chẩn đoán hook Messenger (v1.2.3): bộ đếm gốc FacebookGoodies (hooks/reads/
  typing/stories/presence/inboxAds/aiFab/aiSummary/chatMenu/errors) phải
  hiện trên màn hình Messenger qua `MessengerDiagnosticsProvider`
  (chỉ tiến trình Messenger được báo), không chỉ ghi log — ẩn đã xem/đang
  nhập/story chỉ phía bên kia thấy, quảng cáo hộp thư/Meta AI/Instant ở
  danh sách chat, nên không có số liệu thì không phân biệt được hook chưa
  bắn với hook hỏng. Số 0 = chưa có sự kiện kích hoạt.
- Ngoại lệ đã xem từng đoạn chat Messenger (v1.2.5): mục menu “Gửi đã
  xem cho đoạn chat này: Bật” nghĩa là đoạn chat đó được gửi đã xem bất
  chấp Ẩn đã xem toàn cục. Bật ngoại lệ phải gửi ngay đã xem đang chờ
  (pending) của đoạn chat — mở lại đoạn chat không chắc phát sinh lần
  gửi mới vì trạng thái chưa đọc trên máy đã bị đánh dấu tại chỗ. Khóa
  thread ở menu (A0f trên 589/590), khóa ThreadKey hook tra được và sdk id
  có thể khác dạng chuỗi nên ngoại lệ phải khớp cả ba dạng (alias map).
  Chẩn đoán hiện thêm readsAllowed/manualSeen để xác minh đã gửi thật.
- Bản ổn định Messenger (v1.2.5): văng thỉnh thoảng khi chuyển tài khoản
  là trong Messenger, không phải Facebook (Facebook giữ nguyên v1.1.8).
  Lớp đệm `XposedBridge.hookMethod` phải fail-open như Xposed gốc:
  callback before ném lỗi thì chạy gốc với arg gốc, after ném lỗi thì giữ
  nguyên kết quả/lỗi gốc — session null/thread key tài khoản cũ lúc
  chuyển tài khoản không được làm văng Messenger. Ẩn trạng thái hoạt
  động chỉ chặn `onAppActive`/`onDeviceActive`, không chặn
  paused/stopped để presence dọn phiên cũ. Không ghi nhật ký chi tiết
  Messenger vào logcat (`XposedBridge.log` là no-op); chỉ giữ bộ đếm
  chẩn đoán số nguyên, và chỉ gửi bộ đếm khi số liệu đổi (không IPC/ghi
  prefs mỗi 2 giây; refresh cài đặt trong tiến trình vẫn 2 giây).
  Nhật ký chi tiết Facebook đã gỡ từ v1.1.7, không thêm lại.
- Google Photos + Gmail (v1.2.6): phạm vi LSPosed tổng 7 gói, thêm
  `com.google.android.apps.photos` và `com.google.android.gm`. Nguyễn dặn
  động module khác phải báo trước: vòng này chỉ thêm hai module mới +
  scope/entry/màn hình chính tối thiểu, không sửa
  Facebook/TikTok/Zalo/Messenger. Google Photos dựa trên PixelMask
  (kinginu, MIT, `LICENSE-PixelMask.txt`): bản gốc YukiHookAPI/API 82,
  bản gộp viết lại lõi bằng libxposed 102, giữ hồ sơ Pixel (2016) mặc
  định + cờ PIXEL_2016 bật/đời sau tắt; cài đặt remote preferences
  `photos_settings`, không mang giao diện/updater/báo cáo hook gốc.
  Google quyết định quyền lợi phía máy chủ, có thể chấm dứt bất cứ lúc
  nào. Gmail dựa trên Gmail Hide Ads (MrxSiN, GPL-3.0,
  `LICENSE-GmailHideAds.txt`): bản gốc libxposed API 102 + lõi Brainfuck
  native + DexKit; bản gộp giữ quy tắc nhận diện lớp
  `*AdTeaserItemView` dưới hai package quảng cáo và cách thu gọn
  (chiều cao 0 + GONE, thu gọn lại khi attach) bằng Java thuần, không
  mang lõi native/hot reload để không động build native chung; cài đặt
  remote preferences `gmail_settings`. Gmail chỉ đưa quảng cáo vào tab
  Quảng cáo/Mạng xã hội. Màn hình cài đặt hai module dùng shell COUI
  (`PhotosCoogleActivity`/`GmailCoogleActivity` →
  `AppPatcherShellActivity`/`ModuleDetail`: insets thanh hệ thống, chẩn
  đoán phiên bản/phạm vi, nút khởi động lại bằng root như Messenger; màn
  hình cài đặt cũ không khai báo trong manifest đã xoá ở đợt dọn code
  chết kiểm toán v1.3.3); đổi công tắc phải khởi động lại app đích mới
  áp dụng.
- Google Photos không tác dụng (v1.2.7): Nguyễn thử v1.2.6, ảnh vẫn hiện
  đã sao lưu 9,6 MB chất lượng gốc chiếm dung lượng. Đối chiếu PixelMask
  gốc: hồ sơ Pixel sailfish + cờ PIXEL_2016 của bản gộp khớp gốc, lệch ở
  cách cài — bản gộp chỉ cài tiến trình chính của Photos (tiến trình sao
  lưu phụ bị loại), ghi `Build.*` muộn ở `onPackageReady` bằng reflection
  đơn lẻ (gốc `loadApp` không lọc tiến trình, ghi qua `XposedHelpers`
  framework gỡ final native; Android mới từ chối ghi static final bằng
  reflection thường). Nay cài ở mọi tiến trình `com.google.android.apps.
  photos*`, giả lập ngay `onModuleLoaded`, ghi Build bằng nhiều lớp
  (accessFlags → VarHandle → Unsafe, đọc lại xác minh), chặn thêm
  `SystemProperties.get` cho `ro.product.*`/`ro.build.fingerprint` và
  `getSystemAvailableFeatures`, báo chẩn đoán về
  `PhotosDiagnosticsProvider` hiện ở màn hình Google Photos (tiến trình,
  số trường Build ghi được, MODEL Photos thấy, số lần cờ được hỏi).
  Chỉ ảnh sao lưu mới mới miễn dung lượng; ảnh cũ đã tính không tự gỡ.
  Chưa hiện dòng sao lưu không giới hạn thì xóa cache Photos rồi mở lại.
  Chỉ động module Photos + version/RULES, không sửa module khác.
- Google Photos ghi Build 0/6 (v1.2.8): chẩn đoán máy Nguyễn ColorOS 17
  cho thấy cả ba lớp Java (accessFlags, VarHandle, Unsafe) đều thất bại —
  ART Android 17 chặn `Field.set` trên `public static final` của
  `android.os.Build`, hidden-API chặn gỡ final/Unsafe. Thêm lớp JNI
  `SetStaticObjectField` (`libphotos_build.so`, `photos_build.cpp`, chỉ nạp
  trong tiến trình Photos qua `ModuleNativeLoader`) như Pixelify Infinity
  dùng trên Android 17; CMake chỉ thêm thư viện này, không sửa module
  khác. Chẩn đoán hiện thêm dòng "Lớp ghi Build" (JNI mấy/6, lỗi Java loại
  ngoại lệ gì) để vòng sau không đoán. Kỳ vọng sau sửa: Build 6/6,
  Photos thấy máy Google Pixel, rồi mới thử ảnh mới.
- Bản tối ưu dùng lâu dài (v1.3.0): nền code là **v1.2.8** theo chốt của
  Nguyễn (v1.2.8 đã ổn trên máy, không thử thêm cơ chế Photos v1.2.9 —
  lớp đệm XposedHelpers gốc của v1.2.9 không mang vào bản này; Photos giữ
  cơ chế JNI v1.2.8). Chỉ tối ưu an toàn, không đổi hành vi tính năng:
  Facebook gỡ bộ đếm/timer chẩn đoán nóng của FeedFilterDiagnostics (giữ
  installedCount logic đang dùng), Zalo tắt log info XpLog (giữ cảnh
  báo/lỗi), TikTok RuntimeLog chỉ ghi dòng có vấn đề (FeatureStatus vẫn
  cập nhật), Messenger refresh 2 giây chỉ chạm UI khi cấu hình đổi.
  Gmail/Photos giữ nguyên. Không bật minify/R8 (reflection/resource theo
  tên), không chạy nền thêm.
- Đồng bộ toàn app + dung lượng (v1.3.2): shell còn 2 tab Trang chính/Cài
  đặt (Trang chính/Module trùng nhau đã gộp), vuốt ngắn chuyển tab bằng
  SwipeTabs gốc OnePlus Ace3V, giữ vị trí cuộn từng tab. Màu nổi bật tùy
  chọn HSV 3 thanh như OnePlus Ace3V, lưu bền `accent_custom` trong
  UiPrefs, mở lại bộ chọn khôi phục đúng vị trí thanh; icon/tên đồng bộ
  màu. UiPrefs ghi thêm remote preferences `ap_ui` để màn hình cài đặt
  TikTok trong tiến trình TikTok đọc theme/accent chung làm mặc định
  (công tắc accent/AMOLED riêng của TikTok vẫn thắng). Facebook chuyển
  lớp hiển thị sang component COUI gốc; Zalo đồng bộ theme/accent/AMOLED
  qua ZpUiTheme đọc UiPrefs (không viết lại 82 mục sang Compose). Không
  đổi hook/entry/prefs của module nào. Dung lượng: nén dex
  (`packaging.dex.useLegacyPackaging=true`) + bỏ coui-blur không dùng
  (kèm bỏ overrideLibrary minSdk); native .so vẫn không nén
  (`jniLibs.useLegacyPackaging=false`, extractNativeLibs=false) để tiến
  trình app đích nạp trực tiếp. Không bật R8 vòng này (reflection/
  resource theo tên).
- Mất tiếng Zalo (v1.3.6): thăm dò ghi âm cuộc gọi không được hook callback
  âm thanh theo gói (`onInAudioStream`/`onOutAudioStream`) — chỉ sự kiện vòng
  đời một lần mỗi cuộc gọi; nâng cấp tự tắt thăm dò một lần (prefs schema 8).
  Quét DexKit nền phải chờ cửa sổ yên (tiến trình ấm trên 2 phút + không có
  cuộc gọi, ưu tiên luồng thấp nhất, quá 20 phút thì bỏ lượt này chờ lần khởi
  động nguội sau) vì kết quả quét chỉ áp dụng ở lần khởi động lại sau; không
  quét ngay lúc Zalo vừa thức dậy bởi cuộc gọi.
- Cập nhật chọn lọc zalo-patch 0.6.2/0.6.3 (v1.3.7): thông báo cuộc gọi/
  cuộc gọi nhỡ/báo thức/đang diễn ra/toàn màn hình/kênh cuộc gọi là thông báo
  được bảo vệ — lọc khuyến mãi và tắt tiếng theo đợt không được chạm vào,
  kể cả khi luật tuỳ chỉnh khớp. Zinstant mạng/script chỉ móc theo danh sách
  phương thức trong bản đồ sau kiểm tra cấu trúc, không khôi phục danh sách
  dự phòng ghi cứng. Adapter hộp thư đã nhận diện phải được ghim; adapter
  khác (chọn media) không ghi đè trạng thái hộp thư. Catalog khai version
  theo nền gốc đã port (`CATALOG_MODULE_VERSION_CODE` trong
  `SymbolCatalogClient`, 466 = 0.6.3), không khai versionCode AppPatcher —
  lệch hệ đánh số từng làm catalog báo `module_too_old`; catalog tự động
  vẫn theo công tắc người dùng. Không lấy app nhân bản/người dùng phụ,
  tiếng Trung/chọn ngôn ngữ, giao diện ghi âm, độ tin cậy cuộc gọi/Hoàn tác
  tạm dừng media nếu Nguyễn không nói rõ.
- Sao lưu/khôi phục + buộc dừng (v1.4.6): hai mục riêng trong Cài đặt.
  Sao lưu đủ 6 module + giao diện, danh sách trắng từng module, không
  phiên/cookie/cache/catalog/log/bản ghi; khóa dịch chỉ trong bản mã hoá
  mật khẩu. Thiếu service/root là dừng báo rõ, không xuất/khôi phục file
  thiếu; khôi phục không `clear()`, kiểm tra checksum/khóa/kiểu trước ghi,
  ghi từng section có commit + đọc lại, lỗi thì quay lui section đã ghi;
  không auto-backup. TikTok ghi phải buộc dừng trước + merge giữ key lạ +
  rename nguyên tử + xoá `.bak`. Buộc dừng chỉ 7 gói phạm vi, chọn từng
  app + nút riêng từng hàng, Zalo cuối, kiểm chứng tiến trình biến mất
  mới báo thành công; không dừng AppPatcher/SystemUI.
- Khôi phục TikTok + thư mục chung (v1.4.7): ghi TikTok trước các mục
  khác, ghi đè tại chỗ file hiện có giữ inode/chủ sở hữu/SELinux như
  sed -i công tắc tổng (file tạm + rename v1.4.6 bị chặn trên máy thật,
  khôi phục quay lui toàn bộ); lỗi báo theo giai đoạn kèm stderr, hỏng
  giữa chừng quay lui cả TikTok. Thư mục lưu/khôi phục là một, chọn một
  lần nhớ bền bằng SAF, đổi trong Cài đặt, không nằm trong file sao lưu.
  Hộp thoại buộc dừng giữ masterStates đã đọc khi nạp lại; danh sách buộc
  dừng chỉ tên app + trạng thái, không package; nút hộp thoại cách nhau
  12dp.
- Parser XML TikTok (v1.4.8): parser Android không hỗ trợ feature
  disallow-doctype-decl, gọi setFeature trần làm khôi phục dừng ở phân
  tích file sau ghi. Chống XXE bằng chặn thẳng DOCTYPE + tắt mở rộng
  thực thể, feature tuỳ chọn bọc try/catch từng cái (PrefsXml, có unit
  test parse XML thật gồm khóa lạ). Quay lui TikTok tuyệt đối không xoá
  file cấu hình: chưa có file trước khôi phục thì ghi XML trống tại chỗ.
- Tên lớp component Zalo (v1.6.0): lớp giữ package gốc `com.ez.zalopatch.*`,
  `MODULE_PACKAGE` (`com.apppatcher.module`) chỉ là package của app trong
  `ComponentName`. Ghép `MODULE_PACKAGE + ".TênLớp"` làm hệ thống không thấy
  component: hẹn `ZaloArtifactJobService` ném IllegalArgumentException, ấn
  module Zalo văng (v1.5.6–v1.5.9, log zalo-crash). Mọi component dựng tên
  bằng chuỗi phải dùng tên lớp gốc đầy đủ, đối chiếu manifest.

- Messenger hai tài khoản (v1.6.3): ẩn trạng thái hoạt động không được chặn
  vòng đời presence (`onAppActive`/`onDeviceActive`/paused/stopped) — chặn
  active mà cho paused/stopped dọn phiên làm hai tài khoản chuyển nhau nhắn
  tin báo "Phiên đã hết hạn". Chỉ ép cài đặt presence chính thức
  `setPresenceUserSettingEnabled=false`; vòng đời phiên giữ nguyên.

- Messenger ẩn đang nhập (v1.6.4): chỉ chặn gói MQTT chủ đề `/t_st`, không
  chặn `onCompletion` của lambda dùng chung (không kiểm tra loại hành động
  thì hoàn tất chuyển tài khoản/phiên cũng bị nuốt, báo "Phiên đã hết hạn"
  khi hai tài khoản nhắn nhau; sửa presence ở v1.6.3 chưa hết).
