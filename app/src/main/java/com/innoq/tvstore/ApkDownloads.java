package com.innoq.tvstore;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ApkDownloads {
    private static final String PREFERENCES = "innoq_downloads";
    private static final String DOWNLOAD_PREFIX = "download_";
    private static final String PENDING_INSTALL = "pending_install_uri";

    private ApkDownloads() {}

    public static long enqueue(
            Context context,
            String name,
            String packageName,
            String version,
            String apkUrl,
            String sha256
    ) throws IllegalArgumentException {
        Uri uri = Uri.parse(apkUrl);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            throw new IllegalArgumentException("App downloads must use a secure HTTPS URL.");
        }

        DownloadManager.Request request = new DownloadManager.Request(uri);
        request.setTitle(name);
        request.setDescription("Downloading " + version);
        request.setMimeType("application/vnd.android.package-archive");
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setAllowedOverMetered(true);
        request.setAllowedOverRoaming(false);
        request.setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "innoq-" + packageName + "-" + version + ".apk"
        );

        DownloadManager manager = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IllegalStateException("Android's download service is unavailable.");
        }

        long id = manager.enqueue(request);
        try {
            JSONObject metadata = new JSONObject();
            metadata.put("sha256", sha256.toLowerCase(Locale.ROOT));
            metadata.put("name", name);
            preferences(context).edit().putString(DOWNLOAD_PREFIX + id, metadata.toString()).apply();
        } catch (JSONException exception) {
            manager.remove(id);
            throw new IllegalStateException("Could not save download verification data.", exception);
        }
        return id;
    }

    public static List<Long> getTrackedDownloads(Context context) {
        List<Long> ids = new ArrayList<>();
        for (String key : preferences(context).getAll().keySet()) {
            if (key.startsWith(DOWNLOAD_PREFIX)) {
                try {
                    ids.add(Long.parseLong(key.substring(DOWNLOAD_PREFIX.length())));
                } catch (NumberFormatException ignored) {
                    preferences(context).edit().remove(key).apply();
                }
            }
        }
        return ids;
    }

    public static Result inspect(Context context, long id) throws IOException {
        String metadataString = preferences(context).getString(DOWNLOAD_PREFIX + id, null);
        if (metadataString == null) {
            return Result.failure("Download details are missing. Please download the app again.");
        }

        DownloadManager manager = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            return Result.failure("Android's download service is unavailable.");
        }

        DownloadManager.Query query = new DownloadManager.Query().setFilterById(id);
        try (Cursor cursor = manager.query(query)) {
            if (cursor == null || !cursor.moveToFirst()) {
                forget(context, id);
                return Result.failure("The download could not be found.");
            }

            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_PENDING ||
                    status == DownloadManager.STATUS_RUNNING ||
                    status == DownloadManager.STATUS_PAUSED) {
                return Result.pending();
            }
            if (status == DownloadManager.STATUS_FAILED) {
                int reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                forget(context, id);
                return Result.failure("Download failed (Android download error " + reason + ").");
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                return Result.failure("The download is in an unknown state.");
            }

            Uri uri = manager.getUriForDownloadedFile(id);
            if (uri == null) {
                forget(context, id);
                return Result.failure("Android could not open the downloaded APK.");
            }

            try {
                JSONObject metadata = new JSONObject(metadataString);
                String expected = metadata.getString("sha256");
                String actual = sha256(context, uri);
                if (!MessageDigest.isEqual(
                        expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                        actual.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
                    manager.remove(id);
                    forget(context, id);
                    return Result.failure("APK verification failed. The downloaded file was removed.");
                }
            } catch (JSONException exception) {
                forget(context, id);
                return Result.failure("Saved APK verification data is invalid.");
            }

            forget(context, id);
            return Result.ready(uri);
        }
    }

    public static Progress getProgress(Context context, long id) throws IOException {
        DownloadManager manager = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager == null) {
            throw new IllegalStateException("Android's download service is unavailable.");
        }

        DownloadManager.Query query = new DownloadManager.Query().setFilterById(id);
        try (Cursor cursor = manager.query(query)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return null;
            }

            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long downloadedBytes = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            );
            long totalBytes = cursor.getLong(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            );
            boolean active = status == DownloadManager.STATUS_PENDING ||
                    status == DownloadManager.STATUS_RUNNING ||
                    status == DownloadManager.STATUS_PAUSED;
            return new Progress(active, downloadedBytes, totalBytes);
        }
    }

    public static void savePendingInstall(Context context, Uri uri) {
        preferences(context).edit().putString(PENDING_INSTALL, uri.toString()).apply();
    }

    public static Uri getPendingInstall(Context context) {
        String value = preferences(context).getString(PENDING_INSTALL, null);
        return value == null ? null : Uri.parse(value);
    }

    public static void clearPendingInstall(Context context) {
        preferences(context).edit().remove(PENDING_INSTALL).apply();
    }

    private static String sha256(Context context, Uri uri) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    throw new IOException("Could not read the downloaded APK.");
                }
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder result = new StringBuilder();
            for (byte value : digest.digest()) {
                result.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available on this Android device.", exception);
        }
    }

    private static void forget(Context context, long id) {
        preferences(context).edit().remove(DOWNLOAD_PREFIX + id).apply();
    }

    private static android.content.SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }

    public static final class Result {
        public final boolean pending;
        public final Uri uri;
        public final String error;

        private Result(boolean pending, Uri uri, String error) {
            this.pending = pending;
            this.uri = uri;
            this.error = error;
        }

        private static Result pending() {
            return new Result(true, null, null);
        }

        private static Result ready(Uri uri) {
            return new Result(false, uri, null);
        }

        private static Result failure(String error) {
            return new Result(false, null, error);
        }
    }

    public static final class Progress {
        public final boolean active;
        public final long downloadedBytes;
        public final long totalBytes;

        private Progress(boolean active, long downloadedBytes, long totalBytes) {
            this.active = active;
            this.downloadedBytes = downloadedBytes;
            this.totalBytes = totalBytes;
        }
    }
}
