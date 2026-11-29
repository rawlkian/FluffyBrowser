package io.dualthor.browser;

import java.net.URI;
import java.util.Locale;

final class AppLinkPolicy {
    private AppLinkPolicy() { }

    static boolean canOpenApp(String link, boolean typed) {
        try {
            URI uri = URI.create(link);
            String scheme = uri.getScheme();
            String target = uri.getRawSchemeSpecificPart();
            if (scheme == null || target == null || target.isEmpty()) return false;
            scheme = scheme.toLowerCase(Locale.ROOT);
            boolean internal = switch (scheme) {
                case "http", "https", "fluffybrowser", "dualbrowser", "intent", "android-app", "android.resource",
                        "about", "javascript", "vbscript", "blob", "data", "file", "content", "jar",
                        "chrome", "chrome-native", "chrome-extension", "view-source" -> true;
                default -> false;
            };
            if (internal) return false;
            if (target.startsWith("//") && target.length() <= 2) return false;
            if (!typed || target.startsWith("//")) return true;
            return switch (scheme) {
                case "mailto", "tel", "sms", "geo", "market" -> true;
                default -> false;
            };
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
