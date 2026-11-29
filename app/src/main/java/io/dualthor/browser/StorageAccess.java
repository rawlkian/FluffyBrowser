package io.dualthor.browser;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.File;
import java.util.*;

final class StorageAccess {
    static boolean granted() {
        return Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager();
    }

    static List<File> roots(Context context) {
        LinkedHashSet<File> roots = new LinkedHashSet<>();
        roots.add(Environment.getExternalStorageDirectory());
        if (Build.VERSION.SDK_INT >= 30) {
            StorageManager manager = context.getSystemService(StorageManager.class);
            for (StorageVolume volume : manager.getStorageVolumes()) {
                File directory = volume.getDirectory();
                if (directory != null && (Environment.MEDIA_MOUNTED.equals(volume.getState())
                        || Environment.MEDIA_MOUNTED_READ_ONLY.equals(volume.getState()))) roots.add(directory);
            }
        }
        return new ArrayList<>(roots);
    }
}
