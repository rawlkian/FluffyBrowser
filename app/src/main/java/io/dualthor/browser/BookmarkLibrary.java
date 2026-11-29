package io.dualthor.browser;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class BookmarkLibrary {
    record Entry(String title, String url, String folder) { }

    private final SharedPreferences preferences;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final ArrayList<String> folders = new ArrayList<>();

    BookmarkLibrary(SharedPreferences preferences) {
        this.preferences = preferences;
        JSONArray savedFolders = readArray("bookmark_folders");
        for (int i = 0; i < savedFolders.length(); i++) {
            String folder = savedFolders.optString(i, "");
            if (!folder.isEmpty() && !folders.contains(folder)) folders.add(folder);
        }
        JSONArray savedEntries = readArray("bookmarks");
        for (int i = 0; i < savedEntries.length(); i++) {
            Object item = savedEntries.opt(i);
            if (item instanceof String url && isWebUrl(url) && !contains(url)) {
                entries.add(0, new Entry(titleFor("", url), url, ""));
            } else if (item instanceof JSONObject saved) {
                String url = saved.optString("url", "");
                if (!isWebUrl(url) || contains(url)) continue;
                String folder = saved.optString("folder", "");
                if (!folder.isEmpty() && !folders.contains(folder)) folders.add(folder);
                entries.add(new Entry(titleFor(saved.optString("title", ""), url), url, folder));
            }
        }
    }

    private JSONArray readArray(String key) {
        try {
            return new JSONArray(preferences.getString(key, "[]"));
        } catch (JSONException malformed) {
            return new JSONArray();
        }
    }

    List<String> folders() {
        return new ArrayList<>(folders);
    }

    List<Entry> find(String folder, String query, boolean byTitle) {
        String match = query.trim().toLowerCase(Locale.ROOT);
        ArrayList<Entry> results = new ArrayList<>();
        for (Entry entry : entries) {
            if (folder != null && !folder.equals(entry.folder())) continue;
            if (entry.title().toLowerCase(Locale.ROOT).contains(match)
                    || entry.url().toLowerCase(Locale.ROOT).contains(match)) results.add(entry);
        }
        if (byTitle) {
            Collator collator = Collator.getInstance();
            results.sort(Comparator.comparing(Entry::title, collator).thenComparing(Entry::url));
        }
        return results;
    }

    boolean contains(String url) {
        return indexOf(url) >= 0;
    }

    boolean add(String title, String url) {
        if (!isWebUrl(url) || contains(url)) return false;
        entries.add(0, new Entry(titleFor(title, url), url, ""));
        save();
        return true;
    }

    boolean remove(String url) {
        int index = indexOf(url);
        if (index < 0) return false;
        entries.remove(index);
        save();
        return true;
    }

    boolean update(String originalUrl, String title, String url, String folder) {
        int index = indexOf(originalUrl);
        if (index < 0 || !isWebUrl(url) || (!originalUrl.equals(url) && contains(url))
                || (!folder.isEmpty() && !folders.contains(folder))) return false;
        entries.set(index, new Entry(titleFor(title, url), url, folder));
        save();
        return true;
    }

    boolean saveFolder(String original, String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.equals("全部") || trimmed.equals("未分类")) return false;
        for (String folder : folders) {
            if (!folder.equals(original) && folder.equalsIgnoreCase(trimmed)) return false;
        }
        if (original == null) {
            folders.add(trimmed);
        } else {
            int index = folders.indexOf(original);
            if (index < 0) return false;
            folders.set(index, trimmed);
            moveFolderEntries(original, trimmed);
        }
        save();
        return true;
    }

    boolean deleteFolder(String folder) {
        if (!folders.remove(folder)) return false;
        moveFolderEntries(folder, "");
        save();
        return true;
    }

    private void moveFolderEntries(String from, String to) {
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.folder().equals(from)) entries.set(i, new Entry(entry.title(), entry.url(), to));
        }
    }

    private int indexOf(String url) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).url().equals(url)) return i;
        }
        return -1;
    }

    private void save() {
        JSONArray saved = new JSONArray();
        try {
            for (Entry entry : entries) {
                saved.put(new JSONObject().put("title", entry.title())
                        .put("url", entry.url()).put("folder", entry.folder()));
            }
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        preferences.edit().putString("bookmarks", saved.toString())
                .putString("bookmark_folders", new JSONArray(folders).toString()).apply();
    }

    private static String titleFor(String title, String url) {
        String trimmed = title.trim();
        return trimmed.isEmpty() ? URI.create(url).getHost() : trimmed;
    }

    static String normalizeUrl(String input) {
        String value = input.trim();
        if (isWebUrl(value)) return value;
        if (value.contains("://") || value.contains("@")) return null;
        String candidate = "https://" + value;
        return isWebUrl(candidate) ? candidate : null;
    }

    static boolean isWebUrl(String value) {
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            return ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
