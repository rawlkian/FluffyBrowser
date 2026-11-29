package io.dualthor.browser;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** Direct storage operations are confined to registered shared-storage volumes. */
final class LocalFileAccess {
    private final List<File> roots;

    LocalFileAccess(List<File> roots) { this.roots = new ArrayList<>(roots); }

    File check(File file) throws IOException {
        File canonical = file.getCanonicalFile();
        for (File volume : roots) {
            File root = volume.getCanonicalFile();
            if (!canonical.toPath().startsWith(root.toPath())) continue;
            String relative = root.toPath().relativize(canonical.toPath()).toString().replace(File.separatorChar, '/');
            if (relative.equals("Android/data") || relative.startsWith("Android/data/")
                    || relative.equals("Android/obb") || relative.startsWith("Android/obb/"))
                throw new IOException("Android 限制访问此应用数据目录");
            return canonical;
        }
        throw new IOException("位置不在可访问的共享存储中");
    }

    File editable(File file) throws IOException {
        File checked = check(file);
        for (File root : roots) {
            File canonicalRoot = root.getCanonicalFile();
            if (checked.equals(canonicalRoot) || checked.equals(new File(canonicalRoot, "Android")))
                throw new IOException("不能修改存储根目录或 Android 目录本身");
        }
        return checked;
    }

    List<File> children(File directory) throws IOException {
        File[] files = check(directory).listFiles();
        if (files == null) throw new IOException("无法读取目录，请检查存储权限或 SD 卡状态");
        ArrayList<File> visible = new ArrayList<>();
        for (File file : files) {
            if (Files.isSymbolicLink(file.toPath())) continue;
            try { check(file); visible.add(file); } catch (IOException restricted) { /* Not offered for operations. */ }
        }
        return visible;
    }

    File create(File parent, String name, boolean directory) throws IOException {
        validName(name);
        File destination = editable(new File(check(parent), name));
        if (destination.exists()) throw new IOException("目标已存在：" + name);
        if (!(directory ? destination.mkdir() : destination.createNewFile())) throw new IOException("无法创建：" + name);
        return destination;
    }

    File rename(File file, String name) throws IOException {
        validName(name);
        File source = editable(file);
        File target = editable(new File(source.getParentFile(), name));
        if (target.exists()) throw new IOException("目标已存在：" + name);
        if (!source.renameTo(target)) throw new IOException("重命名失败：" + source.getName());
        return target;
    }

    void delete(File file) throws IOException {
        validateDelete(file, 0);
        deleteChecked(file);
    }

    private void validateDelete(File file, int depth) throws IOException {
        if (depth > 64) throw new IOException("文件夹层级过深");
        editable(file);
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("无法读取待删除文件夹");
            for (File child : children) validateDelete(child, depth + 1);
        }
    }

    private void deleteChecked(File file) throws IOException {
        editable(file);
        if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("无法读取待删除文件夹");
            for (File child : children) deleteChecked(child);
        }
        if (!file.delete()) throw new IOException("删除失败：" + file.getName());
    }

    static void validName(String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.contains("/") || name.contains("\\") || name.indexOf('\0') >= 0)
            throw new IOException("请输入有效名称");
    }
}
