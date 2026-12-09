package com.mojinga.ui;

import android.webkit.WebSettings;

import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Privacy {
    static final Map<String, String> HEADERS = Collections.singletonMap("Sec-GPC", "1");
    private static final Set<String> PARAMS = new HashSet<>(Arrays.asList(
            "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "igshid",
            "ttclid", "twclid", "mc_eid", "_hsenc", "_hsmi", "srsltid"));

    private Privacy() {
    }

    static volatile String state = "not set";

    static void harden(WebSettings s) {
        StringBuilder b = new StringBuilder();
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, Collections.emptySet());
                b.append("xrw=set allow=").append(WebSettingsCompat.getRequestedWithHeaderOriginAllowList(s));
            } else {
                b.append("xrw=unsupported");
            }
        } catch (RuntimeException e) {
            b.append("xrw=error ").append(e);
        }
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ATTRIBUTION_REGISTRATION_BEHAVIOR)) {
                WebSettingsCompat.setAttributionRegistrationBehavior(s, WebSettingsCompat.ATTRIBUTION_BEHAVIOR_DISABLED);
                b.append(" attribution=").append(WebSettingsCompat.getAttributionRegistrationBehavior(s));
            } else {
                b.append(" attribution=unsupported");
            }
        } catch (RuntimeException e) {
            b.append(" attribution=error ").append(e);
        }
        state = b.toString();
    }

    static boolean tracking(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return k.startsWith("utm_") || PARAMS.contains(k);
    }

    static String clean(String url) {
        if (url == null || !url.regionMatches(true, 0, "http", 0, 4)) return url;
        int q = url.indexOf('?');
        int hash = url.indexOf('#');
        if (q < 0 || hash >= 0 && hash < q) return url;
        int end = hash < 0 ? url.length() : hash;
        StringBuilder kept = new StringBuilder();
        boolean changed = false;
        for (String part : url.substring(q + 1, end).split("&", -1)) {
            int eq = part.indexOf('=');
            String key = eq < 0 ? part : part.substring(0, eq);
            if (!key.isEmpty() && tracking(decode(key))) {
                changed = true;
                continue;
            }
            if (part.isEmpty()) continue;
            if (kept.length() > 0) kept.append('&');
            kept.append(part);
        }
        if (!changed) return url;
        String head = url.substring(0, q);
        String tail = url.substring(end);
        return kept.length() == 0 ? head + tail : head + "?" + kept + tail;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }
}
