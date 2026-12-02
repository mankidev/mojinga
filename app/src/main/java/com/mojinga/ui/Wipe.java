package com.mojinga.ui;

import android.content.Context;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewDatabase;

import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class Wipe {
    private Wipe() {
    }

    private static final String[] KEEP = {
        "https://www.mojeek.com/", "https://search.brave.com/", "https://yandex.com/", "https://yandex.com.tr/",
        "https://www.google.com/", "https://www.bing.com/", "https://html.duckduckgo.com/", "https://duckduckgo.com/",
        "https://api.yep.com/", "https://yep.com/"
    };

    private static final Set<String> KEEP_NAMES = new HashSet<>(java.util.Arrays.asList(
            "SOCS", "CONSENT", "SRCHHPGUSR", "BCP", "p", "kl", "kp", "ae", "safesearch"));

    private static String consentOnly(String cookies) {
        StringBuilder out = new StringBuilder();
        for (String pair : cookies.split(";\\s*")) {
            int eq = pair.indexOf('=');
            if (eq <= 0 || !KEEP_NAMES.contains(pair.substring(0, eq).trim())) continue;
            if (out.length() > 0) out.append("; ");
            out.append(pair.trim());
        }
        return out.toString();
    }

    static void all(Context ctx, WebView view) {
        all(ctx, view, null);
    }

    static void all(Context ctx, WebView view, Runnable then) {
        all(ctx, view, then, false);
    }

    static void all(Context ctx, WebView view, Runnable then, boolean keepCache) {
        CookieManager cm = CookieManager.getInstance();
        android.content.SharedPreferences sp = ctx.getSharedPreferences("mojinga", Context.MODE_PRIVATE);
        Map<String, String> saved = new LinkedHashMap<>();
        for (String line : sp.getStringSet("engine_cookies", new HashSet<>())) {
            int tab = line.indexOf('\t');
            if (tab > 0) saved.put(line.substring(0, tab), line.substring(tab + 1));
        }
        Map<String, String> keep = new LinkedHashMap<>();
        Set<String> lines = new HashSet<>();
        for (String url : KEEP) {
            String c = cm.getCookie(url);
            if (c == null || c.isEmpty()) c = saved.get(url);
            if (c == null || c.isEmpty()) continue;
            c = consentOnly(c);
            if (c.isEmpty()) continue;
            keep.put(url, c);
            lines.add(url + "\t" + c);
        }
        sp.edit().putStringSet("engine_cookies", lines).commit();
        cm.removeAllCookies(removed -> {
            for (Map.Entry<String, String> e : keep.entrySet()) {
                for (String pair : e.getValue().split(";\\s*")) {
                    if (pair.indexOf('=') <= 0) continue;
                    cm.setCookie(e.getKey(), pair + "; Path=/; Max-Age=31536000; Secure");
                }
            }
            cm.flush();
            if (then != null) then.run();
        });
        WebStorage.getInstance().deleteAllData();
        WebViewDatabase db = WebViewDatabase.getInstance(ctx);
        db.clearHttpAuthUsernamePassword();
        db.clearFormData();
        if (view != null) {
            view.clearCache(!keepCache);
            view.clearHistory();
            view.clearFormData();
            view.clearSslPreferences();
        }
        if (!keepCache) delete(ctx.getCacheDir(), false);
    }

    private static void delete(File f, boolean self) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(k, true);
        if (self) f.delete();
    }
}
