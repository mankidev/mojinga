package com.mojinga.search;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public class Http {
    public static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";

    public static final class Blocked extends IOException {
        public final int code;

        public Blocked(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    public static final class Stopped extends IOException {
        public Stopped() {
            super("stopped, a newer search took over");
        }
    }

    private interface Call<T> {
        T run() throws IOException;
    }

    private static final ThreadLocal<java.util.function.BooleanSupplier> STOP = new ThreadLocal<>();

    protected static boolean stopRequested() {
        java.util.function.BooleanSupplier s = STOP.get();
        return s != null && s.getAsBoolean();
    }

    private static void checkStop() throws Stopped {
        java.util.function.BooleanSupplier s = STOP.get();
        if (s != null && s.getAsBoolean()) throw new Stopped();
    }

    public static final class Guarded extends Http {
        private final Http base;
        private final java.util.function.BooleanSupplier stop;

        public Guarded(Http base, java.util.function.BooleanSupplier stop) {
            super(base.proxy, base.timeoutMs);
            this.base = base;
            this.stop = stop;
        }

        public Http base() {
            return base;
        }

        public boolean stopped() {
            return stop.getAsBoolean();
        }

        private <T> T guard(String what, String url, Call<T> call) throws IOException {
            if (stop.getAsBoolean()) throw new Stopped();
            java.util.function.BooleanSupplier before = STOP.get();
            STOP.set(stop);
            long t0 = System.nanoTime();
            try {
                T out = call.run();
                if (Trace.on()) {
                    long size = out instanceof String ? ((String) out).length() : out instanceof byte[] ? ((byte[]) out).length : out instanceof String[] ? 0 : -1;
                    String extra = out instanceof String[] && ((String[]) out).length > 0 ? " -> " + ((String[]) out)[0] : "";
                    Trace.log("net " + what + " " + (System.nanoTime() - t0) / 1_000_000 + " ms " + size + " B " + url + extra);
                }
                return out;
            } catch (IOException | RuntimeException e) {
                if (Trace.on()) Trace.log("net " + what + " FAIL " + (System.nanoTime() - t0) / 1_000_000 + " ms " + e + " " + url);
                throw e;
            } finally {
                if (before == null) STOP.remove();
                else STOP.set(before);
            }
        }

        @Override
        public String get(String url, Map<String, String> headers) throws IOException {
            return guard("get", url, () -> base.get(url, headers));
        }

        @Override
        public String post(String url, Map<String, String> headers, String body) throws IOException {
            return guard("post", url, () -> base.post(url, headers, body));
        }

        @Override
        public byte[] bytes(String url, int limit) throws IOException {
            return guard("bytes", url, () -> base.bytes(url, limit));
        }

        @Override
        public byte[] prefix(String url, int limit) throws IOException {
            return guard("prefix", url, () -> base.prefix(url, limit));
        }

        @Override
        public String page(String url, String ready) throws IOException {
            return guard("page", url, () -> base.page(url, ready));
        }

        @Override
        public String page(String url, String ready, String extract) throws IOException {
            return guard("page", url, () -> base.page(url, ready, extract));
        }

        @Override
        public String location(String url, String referer) throws IOException {
            return guard("location", url, () -> base.location(url, referer));
        }

        @Override
        public String[] locate(String url, String referer, boolean cookies) throws IOException {
            return guard("locate", url, () -> base.locate(url, referer, cookies));
        }

        @Override
        protected String cookie(String url) {
            return base.cookie(url);
        }

        @Override
        protected String agent(String url) {
            return base.agent(url);
        }
    }

    private final Proxy proxy;
    private final int timeoutMs;

    public Http(Proxy proxy, int timeoutMs) {
        this.proxy = proxy == null ? Proxy.NO_PROXY : proxy;
        this.timeoutMs = timeoutMs;
    }

    public String get(String url, Map<String, String> headers) throws IOException {
        return new String(request("GET", url, headers, null, 0), StandardCharsets.UTF_8);
    }

    public String post(String url, Map<String, String> headers, String body) throws IOException {
        return new String(request("POST", url, headers, body, 0), StandardCharsets.UTF_8);
    }

    public byte[] bytes(String url, int limit) throws IOException {
        return request("GET", url, null, null, limit);
    }

    public String page(String url, String ready) throws IOException {
        return get(url, null);
    }

    public String page(String url, String ready, String extract) throws IOException {
        return page(url, ready);
    }

    protected String cookie(String url) {
        return null;
    }

    protected String agent(String url) {
        return USER_AGENT;
    }

    public String location(String url, String referer) throws IOException {
        return locate(url, referer, true)[0];
    }

    public String[] locate(String url, String referer, boolean cookies) throws IOException {
        checkStop();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(proxy);
        try {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", agent(url));
            c.setRequestProperty("Accept", "text/html,*/*;q=0.8");
            if (referer != null) c.setRequestProperty("Referer", referer);
            String jar = cookies ? cookie(url) : null;
            if (jar != null && !jar.isEmpty()) c.setRequestProperty("Cookie", jar);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String to = c.getHeaderField("Location");
                return new String[]{to == null ? null : new URL(new URL(url), to).toString(), to == null ? code + " no location" : String.valueOf(code)};
            }
            if (code >= 400) return new String[]{null, "http " + code};
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            for (int n; (n = in.read(chunk)) > 0 && buf.size() < 65536; ) buf.write(chunk, 0, n);
            in.close();
            String html = buf.toString("UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(?:url=|location\\.replace\\(['\"]|href=\")(https?://[^\"'<>\\s)]+)",
                    java.util.regex.Pattern.CASE_INSENSITIVE).matcher(html);
            while (m.find()) {
                String to = m.group(1).replace("&amp;", "&");
                String host = new URL(to).getHost();
                if (host != null && !host.contains("google.")) return new String[]{to, code + " page"};
            }
            String text = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ").replaceAll("<[^>]+>", " ")
                    .replaceAll("\\s+", " ").trim();
            return new String[]{null, code + " page without link", text.length() > 240 ? text.substring(0, 240) : text};
        } finally {
            c.disconnect();
        }
    }

    public byte[] prefix(String url, int limit) throws IOException {
        return request("GET", url, null, null, -limit);
    }

    protected byte[] request(String method, String url, Map<String, String> headers, String body, int limit)
            throws IOException {
        checkStop();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(proxy);
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept-Encoding", "gzip");
            c.setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8");
            if (headers != null) {
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    c.setRequestProperty(h.getKey(), h.getValue());
                }
            }
            if (body != null) {
                c.setDoOutput(true);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = c.getResponseCode();
            checkStop();
            if (code == 403 || code == 429 || code == 503) {
                throw new Blocked(code, "HTTP " + code + " from " + c.getURL().getHost());
            }
            if (code >= 400) throw new IOException("HTTP " + code + " from " + url);
            InputStream in = c.getInputStream();
            if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = in.read(chunk)) > 0; ) {
                checkStop();
                buf.write(chunk, 0, n);
                if (limit > 0 && buf.size() > limit) {
                    in.close();
                    throw new IOException("response too large from " + url);
                }
                if (limit < 0 && buf.size() >= -limit) break;
            }
            in.close();
            return buf.toByteArray();
        } finally {
            c.disconnect();
        }
    }
}
