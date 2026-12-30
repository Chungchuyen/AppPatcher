package com.golda.patchertiktok;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.TimeZone;

/** Background-only streaming into scoped storage; failed attempts remove their pending rows. */
final class MediaDownload {
    static final int PLACE_BY_TYPE = 0;
    static final int PLACE_DOWNLOAD = 1;
    static final int PLACE_DCIM = 2;

    /** Số lần thử tối đa cho một URL (lần đầu + nối tiếp). */
    private static final int MAX_ATTEMPTS = 3;
    /** Chỉ dừng tải khi quá lâu không đọc được byte nào (reset mỗi lần đọc được). */
    private static final long STALL_TIMEOUT_MS = 5 * 60_000;

    static final class Target {
        final Uri collection;
        final String path;

        Target(Uri collection, String path) {
            this.collection = collection;
            this.path = path;
        }
    }

    private MediaDownload() { }

    /** Lần save() gần nhất có URL nào bị loại vì file tải về không có track video không. */
    static volatile boolean lastNoVideo;

    static boolean save(Context context, DownloadModels.Item item, DownloadName.Info info, String batch, int index,
            int count, long now) {
        lastNoVideo = false;
        for (String url : item.urls) {
            try {
                saveUrl(context.getContentResolver(), item, url, info, batch, index, count, now);
                return true;
            } catch (Exception e) {
                // Trước đây nuốt lỗi im lặng nên tải video lớn hỏng mà log không
                // có gì. Ghi rõ loại lỗi + lý do để lần sau nhìn patcher.log là biết.
                RuntimeLog.log("download failed: " + e.getClass().getSimpleName() + ": " + e.getMessage()
                        + " (" + hostOf(url) + ")");
            }
        }
        if (lastNoVideo) RuntimeLog.log("download failed: all urls rejected, no video track");
        return false;
    }

    private static void saveUrl(ContentResolver resolver, DownloadModels.Item item, String url,
            DownloadName.Info info, String batch, int index, int total, long now) throws IOException {
        DownloadFormat.Kind kind = item.kind;
        long limit = kind == DownloadFormat.Kind.PHOTO ? 64L << 20 : 2L << 30;
        Uri row = null;
        boolean published = false;
        IOException lastFailure = null;
        try {
            // Tải nối tiếp (resume): lần thử sau xin tiếp từ số byte đã ghi
            // được, thay vì tải lại từ đầu rồi lại gãy ở cùng chỗ.
            long downloaded = 0;
            long expected = -1;
            DownloadFormat.Format format = null;
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                HttpURLConnection connection = null;
                try {
                    connection = open(url, downloaded);
                    int status = connection.getResponseCode();
                    long length = connection.getContentLengthLong();
                    boolean resumed = downloaded > 0 && status == HttpURLConnection.HTTP_PARTIAL;
                    if (downloaded > 0 && !resumed) {
                        // Máy chủ không hỗ trợ Range: bỏ phần đã tải, tải lại từ đầu.
                        RuntimeLog.log("download resume failed: server ignored Range, restarting from scratch: " + hostOf(url));
                        downloaded = 0;
                        expected = -1;
                        format = null;
                        if (row != null) {
                            try { resolver.delete(row, null, null); } catch (RuntimeException ignored) { }
                            row = null;
                        }
                    }
                    if (length > 0) expected = resumed ? downloaded + length : length;
                    if (expected > limit) throw new IOException("Media too large");
                    try (BufferedInputStream input = new BufferedInputStream(connection.getInputStream(), 64 * 1024)) {
                        if (!resumed) {
                            // Đọc tới 8 KB đầu để detect() soi được box moov (xem có track video không).
                            input.mark(8192);
                            byte[] head = new byte[8192];
                            int count = 0;
                            while (count < head.length) {
                                int read = input.read(head, count, head.length - count);
                                if (read < 0) break;
                                count += read;
                            }
                            input.reset();
                            format = DownloadFormat.detect(kind, head, count);
                            if (format == null) throw new IOException("Unknown media container");
                            RuntimeLog.log("download " + kind + " " + hostOf(url) + " len=" + length
                                    + " format=" + format.mime + "/" + format.extension);
                            String name = DownloadName.file(Prefs.text(Prefs.DOWNLOAD_NAME), info, kind, quality(item), index,
                                    total, batch, format.extension, now, TimeZone.getDefault());
                            row = pending(resolver, target(kind, info, now), name, format.mime);
                            if (row == null) throw new IOException("MediaStore insert failed");
                        }
                        OutputStream output;
                        try {
                            output = resolver.openOutputStream(row, resumed ? "wa" : "w");
                        } catch (IOException e) {
                            if (!resumed) throw e;
                            // Thiết bị không cho ghi nối tiếp vào hàng MediaStore:
                            // bỏ phần đã tải, tải lại từ đầu ở lần thử sau.
                            RuntimeLog.log("download append failed, restarting from scratch: " + hostOf(url));
                            downloaded = 0;
                            expected = -1;
                            format = null;
                            if (row != null) {
                                try { resolver.delete(row, null, null); } catch (RuntimeException ignored) { }
                                row = null;
                            }
                            lastFailure = e;
                            continue;
                        }
                        if (output == null) throw new IOException("MediaStore stream unavailable");
                        try (OutputStream out = output) {
                            downloaded = copy(input, out, downloaded, expected, limit);
                        }
                    }
                    lastFailure = null;
                    break;
                } catch (IOException e) {
                    lastFailure = e;
                    if (!retryable(e) || attempt == MAX_ATTEMPTS - 1) throw e;
                    RuntimeLog.log("download attempt failed, retrying with resume from " + downloaded + " bytes: "
                            + e.getClass().getSimpleName() + ": " + e.getMessage() + " (" + hostOf(url) + ")");
                } finally {
                    if (connection != null) {
                        try { connection.disconnect(); } catch (RuntimeException ignored) { }
                    }
                }
            }
            if (lastFailure != null) throw lastFailure;
            // TikTok có thể trả stream chỉ có tiếng trong vỏ MP4 (ftyp vẫn pass
            // detect). Kiểm tra track video thật TRƯỚC KHI duyệt file: không có
            // hình thì xóa hàng chờ và thử URL tiếp theo, không bao giờ báo "Đã lưu".
            if (kind == DownloadFormat.Kind.VIDEO && !hasVideoTrack(resolver, row)) {
                lastNoVideo = true;
                RuntimeLog.log("download failed: rejected, no video track: " + hostOf(url) + " len=" + expected);
                throw new IOException("No video track");
            }
            ContentValues publish = new ContentValues();
            publish.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(row, publish, null, null) != 1) throw new IOException("MediaStore publish failed");
            published = true;
        } finally {
            if (row != null && !published) {
                try { resolver.delete(row, null, null); } catch (RuntimeException ignored) { }
            }
        }
    }

    /** Chỉ lỗi giữa chừng mới đáng thử nối tiếp: timeout, đứt kết nối, thiếu byte. */
    private static boolean retryable(IOException e) {
        if (e instanceof java.io.InterruptedIOException) return true;
        String message = e.getMessage();
        if (message == null) return false;
        return "Download interrupted".equals(message) || "Incomplete media".equals(message)
                || message.contains("Connection reset") || message.contains("Broken pipe")
                || message.contains("Software caused connection abort");
    }

    private static HttpURLConnection open(String address, long resumeFrom) throws IOException {
        String current = address;
        for (int hop = 0; hop <= 5; hop++) {
            if (!DownloadFormat.webUrl(current)) throw new IOException("Unsupported URL");
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            boolean accepted = false;
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(20_000);
                connection.setReadTimeout(60_000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (resumeFrom > 0) connection.setRequestProperty("Range", "bytes=" + resumeFrom + "-");
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK || status == HttpURLConnection.HTTP_PARTIAL) {
                    accepted = true;
                    return connection;
                }
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308)
                    throw new IOException("HTTP " + status);
                String location = connection.getHeaderField("Location");
                if (location == null) throw new IOException("Redirect without location");
                current = new URL(new URL(current), location).toExternalForm();
            } finally {
                if (!accepted) connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    /** File vừa tải trong hàng MediaStore chờ duyệt có track video thật không. */
    private static boolean hasVideoTrack(ContentResolver resolver, Uri row) {
        MediaExtractor extractor = new MediaExtractor();
        ParcelFileDescriptor fd = null;
        try {
            fd = resolver.openFileDescriptor(row, "r");
            if (fd == null) return false;
            extractor.setDataSource(fd.getFileDescriptor());
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) return true;
            }
            return false;
        } catch (Throwable ignored) {
            // Không đọc được track thì coi như không có hình: thử URL khác thay vì
            // duyệt một file chưa kiểm chứng được.
            return false;
        } finally {
            try { extractor.release(); } catch (RuntimeException ignored) { }
            if (fd != null) try { fd.close(); } catch (IOException ignored) { }
        }
    }

    /** Chỉ ghi host (không ghi full URL vì có thể chứa token) để chẩn đoán. */
    private static String hostOf(String address) {
        try {
            String host = new URI(address).getHost();
            return host != null ? host : "?";
        } catch (Exception ignored) {
            return "?";
        }
    }

    /**
     * Chép stream vào file, trả về tổng số byte đã ghi (kể cả phần tải từ lần
     * thử trước). Không còn deadline tổng 10 phút: video lớn trên mạng chậm
     * được tải bao lâu cũng được, chỉ dừng khi quá {@link #STALL_TIMEOUT_MS}
     * không đọc được byte nào (đồng hồ reset mỗi lần đọc được).
     */
    private static long copy(InputStream input, OutputStream output, long downloaded, long expected, long limit)
            throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = downloaded;
        long lastProgress = SystemClock.elapsedRealtime();
        for (int read; (read = input.read(buffer)) >= 0;) {
            if (Thread.currentThread().isInterrupted()
                    || SystemClock.elapsedRealtime() - lastProgress > STALL_TIMEOUT_MS)
                throw new IOException("Download interrupted");
            total += read;
            if (total > limit) throw new IOException("Media too large");
            output.write(buffer, 0, read);
            lastProgress = SystemClock.elapsedRealtime();
        }
        if (total == 0 || (expected >= 0 && total != expected)) throw new IOException("Incomplete media");
        return total;
    }

    private static String quality(DownloadModels.Item item) {
        if (item.width <= 0 && item.height <= 0 || item.kind == DownloadFormat.Kind.AUDIO) return "";
        if (item.kind == DownloadFormat.Kind.PHOTO) return item.width > 0 && item.height > 0 ? item.width + "x" + item.height : "";
        return DownloadFormat.resolution(item.width, item.height);
    }

    static Target target(DownloadFormat.Kind kind, DownloadName.Info info, long now) {
        long place = Prefs.number(Prefs.DOWNLOAD_PLACE);
        String folder = DownloadName.folder(Prefs.text(Prefs.DOWNLOAD_FOLDER), info, now, TimeZone.getDefault());
        if (place == PLACE_DOWNLOAD && Build.VERSION.SDK_INT >= 29) {
            return new Target(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    Environment.DIRECTORY_DOWNLOADS + "/" + folder);
        }
        String base = place == PLACE_DCIM && kind != DownloadFormat.Kind.AUDIO ? Environment.DIRECTORY_DCIM : directory(kind);
        return new Target(collection(kind), base + "/" + folder);
    }

    static Uri pending(ContentResolver resolver, Target target, String name, String mime) {
        if (Build.VERSION.SDK_INT < 29) return null;
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, target.path);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        return resolver.insert(target.collection, values);
    }

    static String directory(DownloadFormat.Kind kind) {
        if (kind == DownloadFormat.Kind.PHOTO) return Environment.DIRECTORY_PICTURES;
        if (kind == DownloadFormat.Kind.AUDIO) return Environment.DIRECTORY_MUSIC;
        return Environment.DIRECTORY_MOVIES;
    }

    private static Uri collection(DownloadFormat.Kind kind) {
        // Settings can still render the path example on Android 8.1 and 9.
        if (Build.VERSION.SDK_INT < 29) {
            if (kind == DownloadFormat.Kind.PHOTO) return MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            if (kind == DownloadFormat.Kind.AUDIO) return MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            return MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        }
        if (kind == DownloadFormat.Kind.PHOTO) return MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        if (kind == DownloadFormat.Kind.AUDIO) return MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }
}
