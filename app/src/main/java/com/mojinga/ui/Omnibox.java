package com.mojinga.ui;

import java.util.Locale;
import java.util.regex.Pattern;

final class Omnibox {
    private static final Pattern SCHEME = Pattern.compile("^(https?|about|data):.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOSTLIKE = Pattern.compile(
            "^([a-z0-9-]+\\.)+[a-z][a-z0-9-]{1,62}(:\\d{1,5})?([/?#].*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern IP = Pattern.compile(
            "^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d{1,5})?([/?#].*)?$", Pattern.CASE_INSENSITIVE);

    private Omnibox() {
    }

    static String resolve(String input) {
        String t = input.trim();
        if (t.isEmpty()) return null;
        if (t.contains(" ")) return Local.searchUrl(t, null);
        if (SCHEME.matcher(t).matches()) return t;
        if (IP.matcher(t).matches()) return "http://" + t;
        if (HOSTLIKE.matcher(t).matches() && !t.toLowerCase(Locale.ROOT).endsWith(".")) return "https://" + t;
        return Local.searchUrl(t, null);
    }
}
