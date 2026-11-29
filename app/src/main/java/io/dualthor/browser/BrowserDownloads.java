package io.dualthor.browser;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.webkit.URLUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class BrowserDownloads {
    record Entry(long id, String name, int status, long bytes, long total) {
        boolean active() {
            return status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_RUNNING
                    || status == DownloadManager.STATUS_PAUSED;
        }
    }

    private final Context context;
    private final BrowserData data;
    private final DownloadManager manager;

    BrowserDownloads(Context context, BrowserData data) {
        this.context = context;
        this.data = data;
        manager = context.getSystemService(DownloadManager.class);
    }

    void enqueue(String url, String agent, String disposition, String mime) {
        if (!BookmarkLibrary.isWebUrl(url) || manager == null) throw new IllegalArgumentException();
        String name = URLUtil.guessFileName(url, disposition, mime).replaceAll("[/\\\\\\p{Cntrl}]", "_");
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "download";
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setTitle(name);
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        if (agent != null && !agent.isEmpty()) request.addRequestHeader("User-Agent", agent);
        if (mime != null && !mime.isEmpty()) request.setMimeType(mime);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
        } else {
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name);
        }
        long id = manager.enqueue(request);
        if (id < 0) throw new IllegalStateException();
        data.recordDownload(id);
    }

    List<Entry> entries() {
        ArrayList<Entry> entries = new ArrayList<>();
        long[] ids = data.downloadIds();
        if (manager == null || ids.length == 0) return entries;
        try (Cursor rows = manager.query(new DownloadManager.Query().setFilterById(ids))) {
            if (rows == null) return entries;
            int id = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_ID);
            int name = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE);
            int status = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS);
            int bytes = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR);
            int total = rows.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
            while (rows.moveToNext()) {
                entries.add(new Entry(rows.getLong(id), rows.getString(name), rows.getInt(status),
                        rows.getLong(bytes), rows.getLong(total)));
            }
        }
        entries.sort(Comparator.comparingLong(Entry::id).reversed());
        return entries;
    }

    void cancel(long id) {
        manager.remove(id);
        data.forgetDownload(id);
    }

    Intent fileIntent(long id) {
        Uri file = manager.getUriForDownloadedFile(id);
        if (file == null) return null;
        String mime = manager.getMimeTypeForDownloadedFile(id);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(file, mime == null ? "*/*" : mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
