package com.mojinga.ui;

import android.app.Activity;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.mojinga.search.Http;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Scout extends Http {
    private static final long FIRST_LOOK_MS = 250;
    private static final long MARK_WAIT_MS = 300;
    private static final long LOOK_EVERY_MS = 250;
    private static final long GIVE_UP_MS = 7000;
    private static final long STALE_MS = 1200;
    private static final Pattern HEAVY = Pattern.compile(
            "\\.(css|woff2?|ttf|otf|eot|png|jpe?g|gif|webp|avif|svg|ico|mp4|webm|m4s|m3u8|mp3|ogg)(\\?|$)",
            Pattern.CASE_INSENSITIVE);
    static final String CAPTCHA =
            "/captcha|challenge|\\/sorry\\//i.test(location.pathname)"
                    + "||!!document.querySelector('.CheckboxCaptcha,#checkbox-captcha-form,.AdvancedCaptcha,#challenge-form,.cf-turnstile,#captcha-form,form[action*=sorry],.anomaly-modal,#recaptcha,.g-recaptcha,#altcha-form,.captcha-box')";

    private static final int SLOTS = 5;
    private static final long CHALLENGED_FOR_MS = 10 * 60 * 1000;
    private static final Set<String> SAME_UA = Set.of("api.yep.com", "yep.com");
    private static final Set<String> PLAIN_OK = Set.of("html.duckduckgo.com", "search.brave.com", "www.mojeek.com", "www.bing.com");
    private static final Set<String> NO_SCRIPTS = Set.of("yandex.com", "yandex.com.tr", "www.bing.com", "www.bing.com#img");

    private final Semaphore slots = new Semaphore(SLOTS, true);
    private final Activity act;
    private final FrameLayout host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, WebView> views = new HashMap<>();
    private final Map<String, Object> locks = new HashMap<>();
    private final Map<String, String> seen = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, String>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 32;
        }
    });
    private String desktopUa;
    private final Http quick = new Http(null, 1500) {
        @Override
        protected String cookie(String url) {
            return Scout.this.cookie(url);
        }

        @Override
        protected String agent(String url) {
            return Scout.this.agent(url);
        }
    };
    private volatile long challengedAt;

    private final Blocker blocker;

    Scout(Activity act, FrameLayout host, Blocker blocker) {
        super(null, 5000);
        this.act = act;
        this.host = host;
        this.blocker = blocker;
    }

    private static java.util.Map<String, String> langHeaders(String url) {
        boolean tr = url.matches(".*[?&](hl=tr|mkt=tr-TR|kl=tr-tr|lang=tr)(&.*|$)");
        java.util.Map<String, String> h = new java.util.HashMap<>();
        h.put("Accept-Language", tr ? "tr-TR,tr;q=0.9,en;q=0.5" : "en-US,en;q=0.9");
        return h;
    }

    private static final long PRECONNECT_EVERY_MS = 60_000;
    private static String preconnectJs(String origin) {
        return "(function(){var h=document.head||document.documentElement;if(!h)return;"
                + "var l=document.createElement('link');l.rel='preconnect';l.href=" + jsString(origin) + ";h.appendChild(l)})()";
    }
    private long preconnectedAt;

    void preconnect() {
        long now = System.currentTimeMillis();
        synchronized (this) {
            if (now - preconnectedAt < PRECONNECT_EVERY_MS) return;
            preconnectedAt = now;
        }
        act.runOnUiThread(() -> {
            for (Map.Entry<String, WebView> e : views.entrySet()) {
                String site = e.getKey().replaceAll("#.*$", "");
                e.getValue().evaluateJavascript(preconnectJs("https://" + site), null);
            }
        });
    }

    private static final long WARM_IDLE_MS = 4000;
    private final Set<String> busy = new java.util.HashSet<>();

    private void idleLater(String key, long ms) {
        ui.postDelayed(() -> {
            WebView v = views.get(key);
            if (v != null && !busy.contains(key)) v.onPause();
        }, ms);
    }

    void warm(Iterable<String> urls) {
        act.runOnUiThread(() -> {
            for (String url : urls) {
                String key = Uri.parse(url).getHost();
                if (key == null || views.containsKey(key)) continue;
                view(key).loadUrl(url, langHeaders(url));
                idleLater(key, WARM_IDLE_MS);
            }
        });
    }

    private WebResourceResponse filter(String key, WebResourceRequest req) {
        if (req.isForMainFrame()) return null;
        Uri u = req.getUrl();
        String host = u.getHost() == null ? "" : u.getHost();
        String accept = req.getRequestHeaders() == null ? null : req.getRequestHeaders().get("Accept");
        String path = u.getPath() == null ? "" : u.getPath();
        boolean heavy = HEAVY.matcher(path).find()
                || accept != null && (accept.startsWith("text/css") || accept.startsWith("image/")
                        || accept.startsWith("video/") || accept.startsWith("audio/") || accept.contains("font/"));
        boolean frame = accept != null && accept.startsWith("text/html");
        boolean foreign = !family(key, host);
        boolean telemetry = TELEMETRY.matcher(path).find() || host.startsWith("mc.yandex") || host.startsWith("an.yandex");
        String kind = frame ? "frame" : path.endsWith(".js") || accept != null && accept.contains("javascript") ? "script" : "other";
        boolean block = heavy || foreign || telemetry || kind.equals("script") && NO_SCRIPTS.contains(key)
                || blocker.blocks(host, key, true, true);
        tally(key, kind, host, block);
        if (block) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        return null;
    }

    private static final Pattern TELEMETRY = Pattern.compile("(/gen_204|/client_204|/log$|/log/|/clck/|/collect|/beacon|/metrika|/ads?/)");
    private static final Map<String, Set<String>> CDN = Map.of(
            "google.com", Set.of("gstatic.com", "google.com", "googleapis.com"),
            "yandex.com", Set.of("yastatic.net", "yandex.net", "yandex.com", "yandex.com.tr", "yandex.ru"),
            "yandex.com.tr", Set.of("yastatic.net", "yandex.net", "yandex.com", "yandex.com.tr", "yandex.ru"),
            "bing.com", Set.of("bing.com", "bing.net"),
            "duckduckgo.com", Set.of("duckduckgo.com"),
            "yep.com", Set.of("yep.com"),
            "mojeek.com", Set.of("mojeek.com"));

    private static String site(String host) {
        String h = host == null ? "" : host.toLowerCase(java.util.Locale.ROOT);
        String[] p = h.split("\\.");
        if (p.length <= 2) return h;
        String last2 = p[p.length - 2] + "." + p[p.length - 1];
        if (p[p.length - 1].length() == 2 && Set.of("com", "co", "org", "net", "gov", "edu").contains(p[p.length - 2]))
            return p[p.length - 3] + "." + last2;
        return last2;
    }

    private static boolean family(String key, String host) {
        String own = site(key.indexOf('#') < 0 ? key : key.substring(0, key.indexOf('#')));
        String other = site(host);
        if (own.equals(other)) return true;
        Set<String> ok = CDN.get(own);
        return ok != null && ok.contains(other);
    }

    private final Map<String, Map<String, int[]>> requests = new java.util.concurrent.ConcurrentHashMap<>();

    private void tally(String key, String kind, String host, boolean blocked) {
        Map<String, int[]> m = requests.computeIfAbsent(key, k -> new java.util.concurrent.ConcurrentHashMap<>());
        int[] c = m.computeIfAbsent(kind + (blocked ? " blocked" : " allowed") + " " + site(host), k -> new int[1]);
        synchronized (c) {
            c[0]++;
        }
    }

    @Override
    public String page(String url, String ready) throws IOException {
        return page(url, ready, null);
    }

    @Override
    public String page(String url, String ready, String extract) throws IOException {
        String site = Uri.parse(url).getHost();
        String key = site == null ? null : url.contains("udm=2") || url.contains("tbm=isch") || url.contains("bing.com/images/") ? site + "#img" : url.contains("udm=7") ? site + "#vid" : site;
        Object lock;
        synchronized (locks) {
            lock = locks.computeIfAbsent(key, k -> new Object());
        }
        boolean plainOk = PLAIN_OK.contains(site) && !("www.bing.com".equals(site) && url.contains("first="));
        IOException plainFailed = null;
        if (plainOk) {
            try {
                String body = super.page(url, ready);
                if (org.jsoup.Jsoup.parse(body).selectFirst(ready) != null) return body;
                plainFailed = new IOException("plain page had no results");
            } catch (IOException e) {
                plainFailed = e;
            }
        }
        synchronized (lock) {
            if (stopRequested()) throw new Http.Stopped();
            boolean got = false;
            try {
                long until = System.currentTimeMillis() + GIVE_UP_MS;
                while (!got && System.currentTimeMillis() < until) {
                    if (stopRequested()) throw new Http.Stopped();
                    got = slots.tryAcquire(200, TimeUnit.MILLISECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            if (!got) {
                if (plainFailed != null) throw plainFailed;
                throw new IOException("busy, no free slot for " + key);
            }
            try {
                return load(key, url, ready, extract == null ? "document.documentElement.outerHTML" : extract);
            } catch (Http.Blocked e) {
                throw e;
            } catch (IOException e) {
                if (plainFailed instanceof Http.Blocked) throw plainFailed;
                throw plainFailed == null ? e : new IOException(e.getMessage() + "; direct: " + plainFailed.getMessage());
            } finally {
                slots.release();
            }
        }
    }

    private String load(String key, String url, String ready, String extract) throws IOException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> html = new AtomicReference<>();
        long start = System.currentTimeMillis();
        String probe = "(function(){if(window.__mjOld)return null;var r=document.readyState!=='loading'&&document.querySelector(" + jsString(ready) + ");"
                + "var c=" + CAPTCHA + ";"
                + "return c?'C'+document.documentElement.outerHTML:r?'R'+" + extract + ":null})()";
        String grab = "window.__mjOld?null:'G'+" + extract;
        long[] asked = {0};
        boolean[] grabbed = {false};
        Runnable[] look = new Runnable[1];
        look[0] = () -> {
            WebView v = views.get(key);
            if (v == null || done.getCount() == 0) return;
            long now = System.currentTimeMillis();
            boolean last = now - start > GIVE_UP_MS;
            ui.postDelayed(look[0], LOOK_EVERY_MS);
            if (now - asked[0] < STALE_MS && !(last && !grabbed[0])) return;
            if (last) grabbed[0] = true;
            asked[0] = now;
            v.evaluateJavascript(last ? grab : probe, value -> {
                asked[0] = 0;
                boolean has = value != null && !value.equals("null");
                if ((has || last) && done.getCount() > 0) {
                    html.set(has ? value : null);
                    done.countDown();
                }
            });
        };
        String[] where = new String[1];
        act.runOnUiThread(() -> {
            WebView v = view(key);
            busy.add(key);
            v.onResume();
            boolean[] begun = {false};
            Runnable go = () -> {
                if (begun[0] || done.getCount() == 0) return;
                begun[0] = true;
                v.loadUrl(url, langHeaders(url));
                ui.postDelayed(look[0], FIRST_LOOK_MS);
            };
            v.evaluateJavascript("window.__mjOld=1", ignored -> go.run());
            ui.postDelayed(go, MARK_WAIT_MS);
        });
        try {
            long until = System.currentTimeMillis() + GIVE_UP_MS + 3000;
            boolean finished = false;
            while (!finished && System.currentTimeMillis() < until) {
                if (stopRequested()) {
                    seen.put(url, key + " " + (System.currentTimeMillis() - start) + " ms STOPPED " + url + "\n");
                    throw new Http.Stopped();
                }
                finished = done.await(150, TimeUnit.MILLISECONDS);
            }
            if (!finished) {
                CountDownLatch at = new CountDownLatch(1);
                act.runOnUiThread(() -> {
                    WebView v = views.get(key);
                    where[0] = v == null ? null : v.getUrl() + " progress=" + v.getProgress();
                    at.countDown();
                });
                at.await(1, TimeUnit.SECONDS);
                seen.put(url, key + " " + (System.currentTimeMillis() - start) + " ms TIMEOUT " + url + " now=" + where[0] + "\n");
                throw new IOException("timed out loading " + key);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        } finally {
            act.runOnUiThread(() -> {
                ui.removeCallbacks(look[0]);
                WebView v = views.get(key);
                busy.remove(key);
                if (v != null) {
                    v.stopLoading();
                    v.loadUrl("about:blank");
                    idleLater(key, 300);
                }
            });
        }
        String s = decode(html.get());
        seen.put(url, key + " " + (System.currentTimeMillis() - start) + " ms " + url + "\n" + (s == null ? "null" : s));
        if (s == null || s.isEmpty()) throw new IOException("empty page from " + key);
        if (s.charAt(0) == 'C') throw new Http.Blocked(202, "verification needed at " + key);
        return s.substring(1);
    }

    private WebView view(String key) {
        WebView v = views.get(key);
        if (v != null) return v;
        v = new WebView(act);
        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadsImagesAutomatically(false);
        s.setBlockNetworkImage(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSafeBrowsingEnabled(false);
        s.setUseWideViewPort(true);
        String site = key.indexOf('#') < 0 ? key : key.substring(0, key.indexOf('#'));
        if (!SAME_UA.contains(site)) s.setUserAgentString(desktopUa(s.getUserAgentString()));
        v.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return filter(key, req);
            }
        });
        v.setFocusable(false);
        v.setClickable(false);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        v.setAlpha(0f);
        android.util.DisplayMetrics dm = act.getResources().getDisplayMetrics();
        host.addView(v, 0, new FrameLayout.LayoutParams(Math.min(dm.widthPixels, dm.heightPixels),
                Math.max(dm.widthPixels, dm.heightPixels)));
        views.put(key, v);
        return v;
    }

    private String desktopUa(String mobile) {
        if (desktopUa == null) {
            Matcher m = Pattern.compile("Chrome/([\\d.]+)").matcher(mobile);
            String version = m.find() ? m.group(1) : "131.0.0.0";
            desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                    + version + " Safari/537.36";
        }
        return desktopUa;
    }

    @Override
    public String[] locate(String url, String referer, boolean cookies) throws IOException {
        if (!google(Uri.parse(url).getHost())) return super.locate(url, referer, cookies);
        if (System.currentTimeMillis() - challengedAt < CHALLENGED_FOR_MS) return new String[]{null, "skipped, google wanted verification", null};
        try {
            String[] plain = quick.locate(url, referer, cookies);
            if (plain[0] == null) challengedAt = System.currentTimeMillis();
            return plain;
        } catch (IOException e) {
            challengedAt = System.currentTimeMillis();
            throw e;
        }
    }

    private static boolean google(String host) {
        if (host == null) return false;
        return host.equals("google.com") || host.endsWith(".google.com") || host.matches("(www\\.)?google\\.[a-z.]+");
    }

    @Override
    protected String cookie(String url) {
        return android.webkit.CookieManager.getInstance().getCookie(url);
    }

    @Override
    protected String agent(String url) {
        return desktopUa != null && !SAME_UA.contains(Uri.parse(url).getHost()) ? desktopUa : super.agent(url);
    }

    String describe() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Map<String, int[]>> e : new java.util.TreeMap<>(requests).entrySet()) {
            b.append("REQUESTS ").append(e.getKey()).append(':');
            for (Map.Entry<String, int[]> c : new java.util.TreeMap<>(e.getValue()).entrySet()) b.append(' ').append(c.getKey()).append('=').append(c.getValue()[0]);
            b.append('\n');
        }
        requests.clear();
        List<Map.Entry<String, String>> all;
        synchronized (seen) {
            all = new java.util.ArrayList<>(seen.entrySet());
        }
        for (Map.Entry<String, String> e : all) {
            String v = e.getValue();
            if (v.startsWith("RESOLVE ")) {
                b.append(v).append('\n');
                continue;
            }
            int nl = v.indexOf('\n');
            String head = nl < 0 ? v : v.substring(0, nl);
            String html = nl < 0 ? "" : v.substring(nl + 1);
            org.jsoup.nodes.Document d = org.jsoup.Jsoup.parse(html);
            String text = d.body() == null ? "" : d.body().text();
            b.append("SCOUT ").append(head).append('\n')
                    .append("  kind=").append(html.isEmpty() ? "-" : html.charAt(0))
                    .append(" len=").append(html.length())
                    .append(" title=").append(d.title())
                    .append(" h3=").append(d.select("h3").size())
                    .append(" searchH3=").append(d.select("#search a h3").size())
                    .append(" b_algo=").append(d.select("li.b_algo").size())
                    .append(" serp=").append(d.select("li.serp-item").size())
                    .append(" scripts=").append(d.select("script").size()).append('\n')
                    .append("  text=").append(text.length() > 400 ? text.substring(0, 400) : text).append("\n\n");
        }
        return b.toString();
    }

    String save(String name, String text) {
        if (android.os.Build.VERSION.SDK_INT < 29) return "save needs Android 10+\n";
        android.content.ContentResolver cr = act.getContentResolver();
        android.content.ContentValues cv = new android.content.ContentValues();
        cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
        cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/mojinga");
        Uri out = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        if (out == null) return "SAVE failed " + name + "\n";
        try (java.io.OutputStream os = cr.openOutputStream(out)) {
            os.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return "SAVE " + name + "\n";
        } catch (IOException e) {
            return "SAVE failed " + name + " " + e.getMessage() + "\n";
        }
    }

    String dump() {
        if (android.os.Build.VERSION.SDK_INT < 29) return "dump needs Android 10+\n";
        List<Map.Entry<String, String>> all;
        synchronized (seen) {
            all = new java.util.ArrayList<>(seen.entrySet());
        }
        StringBuilder b = new StringBuilder();
        android.content.ContentResolver cr = act.getContentResolver();
        String stamp = new java.text.SimpleDateFormat("HHmmss", java.util.Locale.ROOT).format(new java.util.Date());
        int n = 0;
        for (Map.Entry<String, String> e : all) {
            String v = e.getValue();
            int nl = v.indexOf('\n');
            if (nl < 0) continue;
            String host = Uri.parse(e.getKey()).getHost();
            String name = "mj-" + stamp + "-" + (++n) + "-" + host + ".html";
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/html");
            cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/mojinga");
            Uri out = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (out == null) {
                b.append("DUMP failed ").append(name).append('\n');
                continue;
            }
            try (java.io.OutputStream os = cr.openOutputStream(out)) {
                os.write(("<!-- " + v.substring(0, nl) + " -->\n" + v.substring(nl + 1)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                b.append("DUMP ").append(name).append('\n');
            } catch (IOException ex) {
                b.append("DUMP failed ").append(name).append(' ').append(ex.getMessage()).append('\n');
            }
        }
        return b.toString();
    }

    void destroy() {
        for (WebView v : views.values()) {
            host.removeView(v);
            v.destroy();
        }
        views.clear();
    }

    private static String decode(String value) {
        if (value == null || value.equals("null")) return null;
        try {
            Object o = JsonParser.any().from(value);
            return o instanceof String ? (String) o : null;
        } catch (JsonParserException e) {
            return null;
        }
    }

    private static String jsString(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }
}
