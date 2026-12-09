package com.mojinga.ui;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;

import com.mojinga.block.Filters;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class Blocker {
    private volatile Filters filters;
    private final String name;
    private final String key;
    private final String script;
    private final Map<String, Boolean> allowedPages = new ConcurrentHashMap<>();
    private final Map<String, Boolean> plainPages = new ConcurrentHashMap<>();
    volatile long loadMs = -1;
    volatile String loadError;

    Blocker(Context ctx) {
        Context app = ctx.getApplicationContext();
        SecureRandom rnd = new SecureRandom();
        name = "_" + Long.toHexString(rnd.nextLong() & Long.MAX_VALUE);
        key = Long.toHexString(rnd.nextLong()) + Long.toHexString(rnd.nextLong());
        String js = "";
        try {
            js = read(app.getAssets().open("shield.js"));
        } catch (IOException e) {
            js = "";
        }
        script = js.replace("__NAME__", name).replace("__KEY__", key);
        Thread t = new Thread(() -> {
            long start = android.os.SystemClock.uptimeMillis();
            Filters f = new Filters();
            try {
                f.loadNetwork(app.getAssets().open("block/network.txt"));
                f.loadCosmetic(app.getAssets().open("block/cosmetic.txt"));
                f.loadScriptlets(app.getAssets().open("block/scriptlets.txt"));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                loadError = e.toString();
                return;
            }
            filters = f;
            loadMs = android.os.SystemClock.uptimeMillis() - start;
        }, "mojinga-blocklists");
        t.setDaemon(true);
        t.start();
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    String name() {
        return name;
    }

    String script() {
        return script;
    }

    boolean key(String k) {
        return key.equals(k);
    }

    boolean blocks(String host, String pageHost, boolean adsOn, boolean trackersOn) {
        Filters f = filters;
        if (f == null || host == null || !adsOn && !trackersOn) return false;
        if (pageHost != null && base(host).equals(base(pageHost))) return false;
        return f.match("https://" + host + "/", host, pageHost, Filters.UNKNOWN, adsOn, trackersOn) == Filters.BLOCK;
    }

    static int type(WebResourceRequest req) {
        Uri u = req.getUrl();
        Map<String, String> headers = req.getRequestHeaders();
        String accept = null;
        boolean range = false;
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if ("accept".equalsIgnoreCase(e.getKey())) accept = e.getValue();
                else if ("range".equalsIgnoreCase(e.getKey())) range = true;
            }
        }
        return Filters.guessType(u.getPath(), accept, range);
    }

    boolean request(WebResourceRequest req, int type, String pageHost, boolean adsOn, boolean trackersOn) {
        Filters f = filters;
        if (f == null || !adsOn && !trackersOn) return false;
        Uri u = req.getUrl();
        String host = u.getHost();
        if (host == null) return false;
        if (pageHost != null && pageAllowed(pageHost)) return false;
        return f.match(u.toString(), host, pageHost, type, adsOn, trackersOn) == Filters.BLOCK;
    }

    String explain(String url, String pageHost, int type) {
        Filters f = filters;
        String host = Uri.parse(url).getHost();
        if (f == null || host == null) return "";
        return f.explain(url, host, pageHost, type, true, true);
    }

    String status() {
        Filters f = filters;
        if (f == null) return "filters not loaded" + (loadError == null ? "" : ": " + loadError);
        return "filters " + f.networkRules + " network, " + f.cosmeticRules + " cosmetic, " + f.scriptletRules + " scriptlet, loaded in " + loadMs + " ms, script " + script.length() + " chars";
    }

    boolean allowedPage(String host) {
        return host != null && pageAllowed(host);
    }

    boolean document(String url, String host) {
        Filters f = filters;
        if (f == null || host == null || pageAllowed(host)) return false;
        return f.match(url, host, host, Filters.DOCUMENT, true, true) == Filters.BLOCK;
    }

    boolean popup(String url, String pageHost) {
        Filters f = filters;
        if (f == null || url == null) return false;
        String host = Uri.parse(url).getHost();
        if (host == null) return false;
        if (f.match(url, host, pageHost, Filters.POPUP, true, true) == Filters.BLOCK) return true;
        return f.match(url, host, pageHost, Filters.FRAME | Filters.SCRIPT, true, false) == Filters.BLOCK
                && (pageHost == null || !base(host).equals(base(pageHost)));
    }

    private boolean pageAllowed(String host) {
        Filters f = filters;
        if (f == null) return false;
        Boolean b = allowedPages.get(host);
        if (b == null) {
            if (allowedPages.size() > 512) allowedPages.clear();
            b = f.pageAllowed("https://" + host + "/", host);
            allowedPages.put(host, b);
        }
        return b;
    }

    private boolean plain(String host) {
        Filters f = filters;
        if (f == null) return false;
        Boolean b = plainPages.get(host);
        if (b == null) {
            if (plainPages.size() > 512) plainPages.clear();
            b = f.genericHidden("https://" + host + "/", host);
            plainPages.put(host, b);
        }
        return b;
    }

    String init(String href, boolean adsOn) {
        Filters f = filters;
        Uri u;
        try {
            u = Uri.parse(href);
        } catch (RuntimeException e) {
            return "null";
        }
        String host = u.getHost();
        if (host == null || Local.owns(u)) return "null";
        StringBuilder sb = new StringBuilder("{\"t\":1");
        if (f != null && adsOn && !pageAllowed(host)) {
            boolean generic = !plain(host);
            sb.append(",\"g\":").append(generic ? 1 : 0);
            sb.append(",\"c\":").append(quote(f.css(host, generic)));
            sb.append(",\"s\":").append(f.scriptlets(host));
        }
        return sb.append('}').toString();
    }

    String generic(String host, String names) {
        Filters f = filters;
        if (f == null || host == null) return "";
        return f.generic(host, names);
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    static String base(String host) {
        return Filters.base(host);
    }
}
