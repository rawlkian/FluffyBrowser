package io.dualthor.browser;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Standalone JVM checks: javac alongside LocalFileAccess, then run this main. */
public final class LocalFileAccessTest {
    private interface Action { void run() throws Exception; }
    private static void rejects(Action action) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected access to be rejected");
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory(Paths.get(args[0]), "volume-").toFile();
        LocalFileAccess access = new LocalFileAccess(Collections.singletonList(root));
        File folder = access.create(root, "Documents", true);
        File source = access.create(folder, "hello.txt", false);
        Files.write(source.toPath(), "storage-test".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(access.children(folder).size() == 1);
        check(new String(Files.readAllBytes(access.check(source).toPath()), java.nio.charset.StandardCharsets.UTF_8).equals("storage-test"));
        File renamed = access.rename(source, "renamed.txt");
        check(renamed.exists() && !source.exists());
        rejects(() -> access.create(folder, "renamed.txt", false));
        rejects(() -> access.create(folder, "../escape", false));
        rejects(() -> access.create(folder, "..", true));
        rejects(() -> access.check(new File(root, "../outside")));
        rejects(() -> access.check(new File(root, "Android/data/private.txt")));
        rejects(() -> access.check(new File(root, "Android/obb/game.obb")));
        rejects(() -> access.delete(root));
        rejects(() -> access.rename(root, "other-volume"));
        File android = Files.createDirectory(new File(root, "Android").toPath()).toFile();
        rejects(() -> access.delete(android));
        File media = access.create(android, "media", true);
        access.create(media, "allowed.txt", false);
        check(access.children(media).size() == 1);
        access.create(folder, "nested", true);
        access.delete(folder);
        check(!folder.exists() && android.exists() && media.exists());
        System.out.println("PASS: direct read/create/rename/recursive delete, duplicate and traversal rejection, protected roots, Android data restrictions");
    }
}
