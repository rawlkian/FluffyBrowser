package io.dualthor.browser;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.*;

/** Only explicitly granted content URIs can be read by other apps. No write grants. */
public final class FileShareProvider extends ContentProvider {
    static Uri uri(Context context, File file) throws IOException {
        File checked = new LocalFileAccess(StorageAccess.roots(context)).check(file);
        return new Uri.Builder().scheme("content").authority(context.getPackageName()+".files")
                .appendPath("file").appendPath(checked.getPath()).build();
    }

    private File file(Uri uri) throws IOException {
        if (!StorageAccess.granted()) throw new FileNotFoundException("所有文件访问权限未开启");
        List<String> parts = uri.getPathSegments();
        if (parts.size()!=2 || !parts.get(0).equals("file")) throw new FileNotFoundException("无效文件地址");
        return new LocalFileAccess(StorageAccess.roots(getContext())).check(new File(parts.get(1)));
    }

    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("仅支持只读分享");
        try { return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY); }
        catch (IOException error) { throw new FileNotFoundException(error.getMessage()); }
    }
    @Override public String getType(Uri uri) {
        String extension=MimeTypeMap.getFileExtensionFromUrl(uri.toString()).toLowerCase(Locale.ROOT);
        String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return mime==null?"application/octet-stream":mime;
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        try {
            File file=file(uri);
            String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor cursor=new MatrixCursor(columns);
            Object[] values=new Object[columns.length];
            for(int i=0;i<columns.length;i++) values[i]=OpenableColumns.DISPLAY_NAME.equals(columns[i])?file.getName():OpenableColumns.SIZE.equals(columns[i])?file.length():null;
            cursor.addRow(values);return cursor;
        } catch(IOException error) { throw new IllegalArgumentException(error.getMessage(),error); }
    }
    @Override public Uri insert(Uri uri,ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri,String selection,String[] args) { throw new UnsupportedOperationException(); }
}
