package io.dualthor.browser;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class BrowserData {
    private static final int HISTORY_LIMIT = 100;
    private static final int CLOSED_TAB_LIMIT = 8;
    private static final String HISTORY = "recent_visits";
    private static final String CLOSED_TABS = "closed_tabs";

    enum SearchEngine {
        GOOGLE("Google", "https://www.google.com/search?q="),
        BING("Bing", "https://www.bing.com/search?q="),
        DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
        BAIDU("百度", "https://www.baidu.com/s?wd=");

        final String label;
        final String searchUrl;

        SearchEngine(String label, String searchUrl) {
            this.label = label;
            this.searchUrl = searchUrl;
        }
    }

    private final SharedPreferences preferences;
    private final ArrayList<String> recent;
    private final ArrayList<String> closed;

    BrowserData(SharedPreferences preferences) {
        this.preferences = preferences;
        recent = readAddresses(HISTORY, HISTORY_LIMIT);
        closed = readAddresses(CLOSED_TABS, CLOSED_TAB_LIMIT);
    }

    private ArrayList<String> readAddresses(String key, int limit) {
        ArrayList<String> addresses = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(preferences.getString(key, "[]"));
            for (int i = 0; i < saved.length() && addresses.size() < limit; i++) {
                String url = saved.optString(i, "");
                if (BookmarkLibrary.isWebUrl(url) && !addresses.contains(url)) addresses.add(url);
            }
        } catch (JSONException invalidHistory) {
            addresses.clear();
        }
        return addresses;
    }

    SearchEngine searchEngine() {
        String saved = preferences.getString("search_engine", SearchEngine.GOOGLE.name());
        try {
            return SearchEngine.valueOf(saved);
        } catch (IllegalArgumentException invalidEngine) {
            return SearchEngine.GOOGLE;
        }
    }

    void setSearchEngine(SearchEngine engine) {
        preferences.edit().putString("search_engine", engine.name()).apply();
    }

    boolean desktopSites() {
        return preferences.getBoolean("desktop_sites", false);
    }

    void setDesktopSites(boolean enabled) {
        preferences.edit().putBoolean("desktop_sites", enabled).apply();
    }

    boolean loadImages() {
        return preferences.getBoolean("load_images", true);
    }

    void setLoadImages(boolean enabled) {
        preferences.edit().putBoolean("load_images", enabled).apply();
    }

    boolean singleScreen() {
        return preferences.getBoolean("single_screen", false);
    }

    void setSingleScreen(boolean enabled) {
        preferences.edit().putBoolean("single_screen", enabled).apply();
    }

    String homePage() {
        return preferences.getString("home_page", "");
    }

    void setHomePage(String url) {
        preferences.edit().putString("home_page", url).apply();
    }

    long[] downloadIds() {
        Set<String> ids = preferences.getStringSet("downloads", Collections.emptySet());
        return ids.stream().mapToLong(Long::parseLong).toArray();
    }

    void recordDownload(long id) {
        Set<String> ids = new HashSet<>(preferences.getStringSet("downloads", Collections.emptySet()));
        ids.add(Long.toString(id));
        preferences.edit().putStringSet("downloads", ids).apply();
    }

    void forgetDownload(long id) {
        Set<String> ids = new HashSet<>(preferences.getStringSet("downloads", Collections.emptySet()));
        ids.remove(Long.toString(id));
        preferences.edit().putStringSet("downloads", ids).apply();
    }

    List<String> recentVisits() {
        return new ArrayList<>(recent);
    }

    void recordVisit(String url) {
        recordAddress(HISTORY, recent, HISTORY_LIMIT, url);
    }

    void clearHistory() {
        recent.clear();
        preferences.edit().remove(HISTORY).apply();
    }

    List<String> closedTabs() {
        return new ArrayList<>(closed);
    }

    void recordClosedTab(String url) {
        recordAddress(CLOSED_TABS, closed, CLOSED_TAB_LIMIT, url);
    }

    boolean removeClosedTab(String url) {
        if (!closed.remove(url)) return false;
        saveAddresses(CLOSED_TABS, closed);
        return true;
    }

    private void recordAddress(String key, ArrayList<String> addresses, int limit, String url) {
        if (!BookmarkLibrary.isWebUrl(url) || (!addresses.isEmpty() && addresses.get(0).equals(url))) return;
        addresses.remove(url);
        addresses.add(0, url);
        if (addresses.size() > limit) addresses.remove(addresses.size() - 1);
        saveAddresses(key, addresses);
    }

    private void saveAddresses(String key, List<String> addresses) {
        preferences.edit().putString(key, new JSONArray(addresses).toString()).apply();
    }
}
