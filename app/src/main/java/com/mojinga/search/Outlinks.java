package com.mojinga.search;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class Outlinks {
    static final String LINKS = "links";
    static final String INSITE = "insite";

    private static final int PAGES = 10;
    private static final int SAVER_PAGES = 4;
    private static final int BYTES = 500_000;
    private static final int PAGE_BYTES = 250_000;
    private static final int SAVER_BYTES = 200_000;
    private static final int CHECK = 10;
    private static final int SAVER_CHECK = 4;
    private static final int CHECK_BYTES = 64_000;
    private static final long PAGE_WAIT_MS = 6000;
    private static final long CHECK_WAIT_MS = 4000;
    private static final int SEARCH_SITES = 4;
    private static final int PER_SITE = 3;
    private static final int PER_TARGET_HOST = 2;
    private static final int SOURCE_POOL = 40;
    private static final Pattern HUB = Pattern.compile(
            "siteler|sitesi listesi|\\bsites\\b|\\blists?\\b|listesi|\\bbest\\b|en iyi|alternatif|alternatives|onerileri|oneriler"
                    + "|recommend|\\blinks\\b|baglantilar|resources|kaynaklar|directory|dizin|awesome|\\btop \\d+|\\bvs\\b|karsilastir"
                    + "|comparison|roundup|webring|blogroll|nereden|where to");
    private static final int DIR_MIN = 8;
    private static final int DIR_NAMES = 8;
    private static final int SAVER_DIR_NAMES = 4;
    private static final int DETAIL_BYTES = 120_000;
    private static final int GUESS_BYTES = 32_000;
    private static final String[] GUESS_TLDS = {"com", "net", "org", "com.tr"};
    private static final String[] SAVER_GUESS_TLDS = {"com", "net"};

    private static final String STRIP = "nav, header, footer, aside, form, script, style, noscript, template, "
            + "[role=navigation], [role=banner], [role=contentinfo], .nav, .navbar, .menu, .breadcrumb, .breadcrumbs, "
            + ".sidebar, .widget, .share, .sharing, .social, .related, .pagination, .cookie, .footer, .header, "
            + "#sidebar, #footer, #header, #nav, #menu";
    private static final String CONTENT = "article, main, .post, .entry, .entry-content, .post-content, .content, "
            + ".message, .postbody, .post-body, .comment, .comments, blockquote, .md, .prose, #content";
    private static final String BLOCK = "p, li, td, dd, dt, blockquote, h1, h2, h3, h4, figcaption, .message, .postbody";

    private static final Set<String> SHORTENERS = Set.of("bit.ly", "t.co", "goo.gl", "tinyurl.com", "amzn.to",
            "ow.ly", "buff.ly", "is.gd", "cutt.ly", "rebrand.ly", "shorturl.at", "lnkd.in", "s.id", "rb.gy");
    private static final Set<String> SHARED = Set.of("github.io", "gitlab.io", "codeberg.page", "neocities.org",
            "wordpress.com", "blogspot.com", "substack.com", "netlify.app", "vercel.app", "pages.dev", "bearblog.dev",
            "mataroa.blog", "nekoweb.org", "tumblr.com", "medium.com", "ghost.io", "micro.blog", "write.as", "itch.io",
            "fandom.com", "wixsite.com", "weebly.com", "carrd.co", "glitch.me", "srht.site", "prose.sh", "omg.lol");
    private static final Set<String> BOILER = Set.of("subscribe.wordpress.com", "wordpress.com", "wordpress.org",
            "gravatar.com", "creativecommons.org", "w3.org", "validator.w3.org", "feedburner.com", "feeds.feedburner.com",
            "disqus.com", "addtoany.com", "sharethis.com", "jetpack.com", "automattic.com", "wpengine.com", "cloudflare.com",
            "paypal.com", "paypal.me", "patreon.com", "ko-fi.com", "buymeacoffee.com", "mailchimp.com", "eepurl.com",
            "feedly.com", "statcounter.com", "matomo.org", "elementor.com", "generatepress.com", "astra.com", "wpastra.com",
            "squarespace.com", "wix.com", "shopify.com", "discord.gg", "discord.com", "t.me", "wa.me", "apps.apple.com");
    private static final Pattern FILE = Pattern.compile(
            "\\.(jpe?g|png|gif|webp|avif|svg|ico|css|js|zip|rar|7z|gz|exe|apk|dmg|msi|mp3|mp4|webm|mkv|avi|pdf|xml|rss|json)$");
    private static final Pattern NOISE = Pattern.compile(
            "/(share|sharer|intent|login|signin|signup|register|cart|checkout|wp-login|wp-admin|feed|cdn-cgi)(/|\\.|\\?|$)"
                    + "|[?&](share|replytocom|action=edit|prev|next|random|referer)(=|&|$)");
    private static final Pattern DEAD = Pattern.compile(
            "(?i)domain (is )?for sale|buy this domain|parked|this domain|coming soon|under construction|page not found"
                    + "|\\b404\\b|not found|access denied|just a moment|attention required|account suspended"
                    + "|default web page|welcome to nginx|it works!|index of /|not a bot|checking your browser|verify you are human"
                    + "|moved permanently|\\b30[1278]\\b");
    private static final Set<String> GENERIC_NAME = Set.of("link", "links", "home", "anasayfa", "ana sayfa", "more", "next",
            "previous", "read more", "devami", "tumu", "all", "about", "contact", "iletisim", "hakkinda", "blog", "forum",
            "news", "haberler", "login", "giris", "kayit", "register", "search", "ara", "menu", "top", "back", "geri", "page");
    private static final Set<String> WEAK_ANCHOR = Set.of("here", "link", "this", "source", "website", "site",
            "click here", "read more", "more", "burada", "buraya", "tikla", "kaynak", "devami");

    static final class Found {
        final List<Hit> links;
        final List<Hit> insite;
        final List<String> log;

        Found(List<Hit> links, List<Hit> insite, List<String> log) {
            this.links = links;
            this.insite = insite;
            this.log = log;
        }
    }

    private static final class Candidate {
        final String url;
        final String key;
        final String host;
        final Set<String> from = new HashSet<>();
        double score;
        String anchor = "";
        String context = "";
        double best;

        Candidate(String url) {
            this.url = url;
            this.key = Sites.key(url);
            this.host = Sites.host(url);
        }
    }

    private static final class Source {
        final List<Candidate> links = new ArrayList<>();
        final List<Hit> insite = new ArrayList<>();
        final List<String[]> dir = new ArrayList<>();
    }

    private Outlinks() {
    }

    interface Partial {
        void insite(List<Hit> hits);
    }

    static Found collect(List<Result> web, Http http, String text, boolean saving, Partial partial) {
        Ops ops = Ops.parse(text);
        String words = plain(text);
        List<String> terms = Ranker.terms(words);
        List<String> log = java.util.Collections.synchronizedList(new ArrayList<>());
        if (terms.isEmpty() || ops.url != null || !ops.sites.isEmpty()) {
            log.add("skipped: no plain words or a site: filter");
            return new Found(new ArrayList<>(), new ArrayList<>(), log);
        }
        Set<String> known = new HashSet<>();
        Set<String> labels = new HashSet<>();
        for (Result r : web) {
            known.add(root(r.host));
            labels.add(label(r.host));
        }
        List<Result> sources = sources(web, terms, saving ? SAVER_PAGES : PAGES);
        log.add("reading " + sources.size() + " of " + web.size() + " result pages" + (saving ? " (mobile data)" : ""));

        Source[] got = new Source[sources.size()];
        int[] searched = {0};
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            Result r = sources.get(i);
            int at = i;
            Thread t = new Thread(() -> got[at] = read(http, r, terms, words, saving, searched, log), "outlinks");
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            t.start();
            threads.add(t);
        }
        join(threads, PAGE_WAIT_MS);

        List<Hit> insite = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Result r : web) seen.add(r.key);
        for (int round = 0; round < PER_SITE; round++) {
            for (Source s : got) {
                if (s == null || round >= s.insite.size()) continue;
                Hit h = s.insite.get(round);
                if (seen.add(Sites.key(h.url))) insite.add(h.at(insite.size()));
            }
        }
        if (partial != null) partial.insite(insite);

        Map<String, Candidate> merged = new LinkedHashMap<>();
        for (int i = 0; i < got.length; i++) {
            if (got[i] == null) continue;
            String src = bare(sources.get(i).host);
            for (Candidate c : got[i].links) {
                if (seen.contains(c.key)) continue;
                Candidate m = merged.get(c.key);
                if (m == null) {
                    m = c;
                    merged.put(c.key, m);
                } else if (c.best > m.best) {
                    m.best = c.best;
                    m.anchor = c.anchor;
                    m.context = c.context;
                }
                if (m.from.add(src)) m.score += c.best;
            }
        }
        List<Candidate> ranked = new ArrayList<>(merged.values());
        for (Candidate c : ranked) {
            if (!known.contains(root(c.host))) c.score *= 1.3;
            c.score *= 1 + 0.5 * (c.from.size() - 1);
        }
        ranked.sort((a, b) -> Double.compare(b.score, a.score));
        List<Candidate> pick = new ArrayList<>();
        Map<String, Integer> perHost = new HashMap<>();
        for (Candidate c : ranked) {
            if (pick.size() >= (saving ? SAVER_CHECK : CHECK)) break;
            if (perHost.merge(bare(c.host), 1, Integer::sum) > 1) continue;
            pick.add(c);
        }

        List<String[]> names = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (Candidate c : pick) named.add(label(c.host));
        for (int round = 0; names.size() < (saving ? SAVER_DIR_NAMES : DIR_NAMES); round++) {
            boolean any = false;
            for (Source src : got) {
                if (src == null || round >= src.dir.size()) continue;
                any = true;
                String[] d = src.dir.get(round);
                String sq = Ranker.squash(Ranker.fold(d[0]));
                if (!sq.matches("[a-z0-9]{4,40}") || labels.contains(sq) || !named.add(sq)) continue;
                names.add(new String[] {d[0], d[1], sq, d.length > 2 ? d[2] : ""});
                if (names.size() >= (saving ? SAVER_DIR_NAMES : DIR_NAMES)) break;
            }
            if (!any) break;
        }
        if (!names.isEmpty()) log.add("directory names to look up: " + names.size());

        Hit[] fromDir = new Hit[names.size()];
        List<Thread> lookups = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String[] n = names.get(i);
            int at = i;
            Thread t = new Thread(() -> fromDir[at] = resolve(http, n[0], n[1], n[2], !n[3].isEmpty(), terms, saving, log), "outlinks-dir");
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            t.start();
            lookups.add(t);
        }
        List<Hit> links = check(http, pick, terms);
        log.add("checked " + pick.size() + " linked pages, kept " + links.size());
        join(lookups, CHECK_WAIT_MS);
        Set<String> have = new HashSet<>();
        for (Hit h : links) have.add(root(Sites.host(h.url)));
        for (Hit h : fromDir) {
            if (h != null && have.add(root(Sites.host(h.url)))) links.add(h.at(links.size()));
        }
        return new Found(links, insite, log);
    }

    private static List<Result> sources(List<Result> web, List<String> terms, int max) {
        List<Result> pool = new ArrayList<>();
        Map<Result, Double> score = new HashMap<>();
        Set<String> hosts = new HashSet<>();
        for (int i = 0; i < web.size() && pool.size() < SOURCE_POOL; i++) {
            Result r = web.get(i);
            if (r.kind == Sites.Kind.PLATFORM || r.kind == Sites.Kind.GOOGLE || r.kind == Sites.Kind.SEO) continue;
            if (Sites.heavy(r.host)) continue;
            if (r.go != null || r.url == null || !r.url.startsWith("http")) continue;
            if (cover(r.title + " " + r.snippet + " " + r.url, terms) == 0) continue;
            if (!hosts.add(bare(r.host))) continue;
            double s = -i / 15.0;
            if (HUB.matcher(Ranker.fold(r.title + " " + r.url.replaceFirst("#.*$", ""))).find()) s += 2.5;
            if (r.kind == Sites.Kind.FORUM || r.kind == Sites.Kind.BLOG || r.kind == Sites.Kind.WIKI) s += 1.2;
            if (r.kind == Sites.Kind.REFERENCE) s += 0.6;
            if (homepage(r.url)) s -= 1.5;
            pool.add(r);
            score.put(r, s);
        }
        pool.sort((a, b) -> Double.compare(score.get(b), score.get(a)));
        return new ArrayList<>(pool.subList(0, Math.min(max, pool.size())));
    }

    private static boolean homepage(String url) {
        try {
            String path = URI.create(url).getRawPath();
            return path == null || path.isEmpty() || path.equals("/") || path.matches("/(tr|en|index\\.\\w+)/?");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Source read(Http http, Result r, List<String> terms, String text, boolean saving, int[] searched, List<String> log) {
        Source out = new Source();
        long t0 = System.currentTimeMillis();
        try {
            String url = secure(r.url);
            byte[] body = http.prefix(url, saving ? SAVER_BYTES : r.kind == Sites.Kind.WIKI ? BYTES : PAGE_BYTES);
            String raw = new String(body, StandardCharsets.UTF_8);
            Document doc = Jsoup.parse(raw, url);
            if (DEAD.matcher(doc.title()).find() || adult(doc, r.url)) {
                log.add("page " + r.url + " skipped: " + doc.title());
                return out;
            }
            boolean search;
            synchronized (searched) {
                search = searched[0] < SEARCH_SITES;
            }
            if (search) {
                List<Hit> hits = siteSearch(http, doc, raw, r, text, terms);
                if (!hits.isEmpty()) {
                    synchronized (searched) {
                        searched[0]++;
                    }
                    out.insite.addAll(hits);
                }
            }
            links(doc, r, terms, out);
            List<String> topic = Fit.topic(text);
            Fit.note(r.url, topic, doc);
            double fit = Fit.of(topic, r.url);
            log.add("page " + r.url + " " + body.length / 1024 + " KB " + (System.currentTimeMillis() - t0) + " ms -> links "
                    + out.links.size() + ", directory " + out.dir.size() + ", site search " + out.insite.size()
                    + (fit < 0 ? "" : String.format(java.util.Locale.ROOT, ", topic %.0f%%", fit * 100)));
        } catch (Exception e) {
            log.add("page " + r.url + " failed: " + e.getMessage());
        }
        return out;
    }

    private static void links(Document doc, Result r, List<String> terms, Source src) {
        List<Candidate> out = src.links;
        List<String[]> dir = new ArrayList<>();
        Set<String> dirSeen = new HashSet<>();
        String self = root(Sites.host(r.url));
        String selfLabel = label(self);
        double pageRel = cover(doc.title() + " " + r.title, terms);
        doc.select(STRIP).remove();
        boolean framed = doc.selectFirst(CONTENT) != null;
        Map<String, Integer> perHost = new HashMap<>();
        Map<String, Candidate> byKey = new LinkedHashMap<>();
        for (Element a : doc.select("a[href]")) {
            String url = clean(a.absUrl("href"));
            if (url == null) continue;
            String host = Sites.host(url);
            String b = bare(host);
            if (!b.isEmpty() && label(b).equals(selfLabel) && !root(b).equals(self)) continue;
            if (!b.isEmpty() && root(b).equals(self)) {
                String name = a.text().trim();
                boolean listed = pageRel >= 0.5 && (!framed || a.closest(CONTENT) != null) && a.closest("li, td, dd") != null;
                int words = name.isEmpty() ? 0 : name.split("\\s+").length;
                if (listed && words >= 1 && words <= 4 && name.length() >= 3 && name.length() <= 40 && siteName(name)
                        && dirSeen.add(Ranker.squash(Ranker.fold(name)))) {
                    dir.add(new String[] {name, url});
                }
                continue;
            }
            if (b.isEmpty() || SHORTENERS.contains(b) || BOILER.contains(b) || BOILER.contains(root(b))) continue;
            Sites.Kind kind = Sites.classify(url, null);
            if (kind == Sites.Kind.PLATFORM || kind == Sites.Kind.GOOGLE || kind == Sites.Kind.SEO) continue;
            String anchor = (a.text() + " " + a.attr("title")).trim();
            Element block = a.closest(BLOCK);
            String context = block == null ? anchor : block.text();
            if (context.length() > 400) context = around(context, anchor, 400);
            double aHit = cover(anchor, terms);
            double uHit = cover(Ranker.squash(Ranker.fold(url)), terms);
            double cHit = cover(context, terms);
            boolean inside = framed ? a.closest(CONTENT) != null : true;
            boolean topical = inside && pageRel >= 0.5 && a.text().trim().length() >= 3
                    && !a.text().trim().matches("\\d+|\\[\\d+\\]");
            if (aHit + uHit + cHit == 0 && !topical) continue;
            if (!topical && cover(anchor + " " + context + " " + url, terms) < 0.5) continue;
            double s = 0.5 * pageRel * (topical ? 1 : 0) + 1.0 * aHit + 0.5 * cHit + 0.3 * uHit;
            if (!inside) s *= 0.4;
            if (kind == Sites.Kind.REFERENCE || kind == Sites.Kind.NEWS) s *= 0.5;
            if (WEAK_ANCHOR.contains(Ranker.fold(a.text().trim())) || a.text().trim().startsWith("http")) {
                anchor = "";
            }
            if (perHost.merge(b, 1, Integer::sum) > PER_TARGET_HOST) continue;
            Candidate c = new Candidate(url);
            Candidate prev = byKey.get(c.key);
            if (prev != null && prev.best >= s) continue;
            c.best = s;
            c.anchor = anchor;
            c.context = context;
            byKey.put(c.key, c);
        }
        out.addAll(byKey.values());
        int slugged = 0;
        for (String[] d : dir) {
            if (Ranker.squash(Ranker.fold(d[1])).contains(Ranker.squash(Ranker.fold(d[0])))) slugged++;
        }
        boolean hub = HUB.matcher(Ranker.fold(doc.title() + " " + r.title + " " + r.url)).find();
        boolean listing = r.kind != Sites.Kind.REFERENCE && r.kind != Sites.Kind.FORUM && r.kind != Sites.Kind.WIKI
                && (hub || slugged * 10 >= dir.size() * 6);
        if (dir.size() >= DIR_MIN && listing) {
            int step = Math.max(1, dir.size() / DIR_NAMES);
            for (int offset = 0; offset < step; offset++) {
                for (int i = offset; i < dir.size(); i += step) src.dir.add(new String[] {dir.get(i)[0], dir.get(i)[1], hub ? "guess" : ""});
            }
        }
    }

    private static Hit resolve(Http http, String name, String detail, String sq, boolean guessing, List<String> terms, boolean saving,
            List<String> log) {
        try {
            byte[] body = http.prefix(secure(detail), DETAIL_BYTES);
            Document doc = Jsoup.parse(new String(body, StandardCharsets.UTF_8), detail);
            String home = root(Sites.host(detail));
            doc.select(STRIP).remove();
            for (Element a : doc.select("a[href]")) {
                String url = clean(a.absUrl("href"));
                if (url == null) continue;
                String host = Sites.host(url);
                if (host.isEmpty() || root(host).equals(home) || BOILER.contains(root(host))) continue;
                String lab = label(host);
                if (lab.length() < 4 || !(lab.contains(sq) || sq.contains(lab))) continue;
                Candidate c = new Candidate(url);
                c.anchor = name;
                Hit h = verify(http, c, terms);
                if (h != null) {
                    log.add("name " + name + " -> " + url + " (from its page)");
                    return h;
                }
            }
        } catch (Exception e) {
            log.add("name " + name + " page failed: " + e.getMessage());
        }
        if (!guessing) {
            log.add("name " + name + " not linked from its page");
            return null;
        }
        for (String tld : saving ? SAVER_GUESS_TLDS : GUESS_TLDS) {
            Hit h = guess(http, "https://" + sq + "." + tld + "/", name, sq, terms);
            if (h != null) {
                log.add("name " + name + " -> " + h.url + " (guessed)");
                return h;
            }
        }
        log.add("name " + name + " not found");
        return null;
    }

    private static Hit guess(Http http, String url, String name, String sq, List<String> terms) {
        try {
            byte[] body = http.prefix(url, GUESS_BYTES);
            Document doc = Jsoup.parse(new String(body, StandardCharsets.UTF_8), url);
            String title = doc.title().trim();
            String desc = doc.select("meta[name=description], meta[property=og:description]").attr("content").trim();
            if (title.isEmpty() || DEAD.matcher(title).find() || adult(doc, url)) return null;
            if (safe() && adultText(Ranker.fold(title + " " + desc))) return null;
            boolean same = Ranker.squash(Ranker.fold(title)).contains(sq);
            double rel = cover(title + " " + desc, terms);
            if (rel == 0 || !same && !(overlap(name, title, "") && rel >= 0.5)) return null;
            return new Hit(LINKS, 0, url, title, desc.length() > 300 ? desc.substring(0, 300) : desc, null);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean siteName(String name) {
        String n = name.trim();
        if (n.contains("@") || n.contains("/") || n.startsWith(".") || n.startsWith("#")) return false;
        if (n.matches(".*\\.[A-Za-z0-9]{1,5}") && !n.matches(".*\\.(com|net|org|io|dev|app|tr|co|me|xyz|site|fun|club)")) return false;
        long digits = n.chars().filter(Character::isDigit).count();
        if (digits * 2 >= n.length()) return false;
        return !GENERIC_NAME.contains(Ranker.fold(n));
    }

    private static String label(String host) {
        String r = root(host);
        int dot = r.indexOf('.');
        return dot > 0 ? r.substring(0, dot) : r;
    }

    private static List<Hit> check(Http http, List<Candidate> pick, List<String> terms) {
        Hit[] got = new Hit[pick.size()];
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < pick.size(); i++) {
            Candidate c = pick.get(i);
            int at = i;
            Thread t = new Thread(() -> got[at] = verify(http, c, terms), "outlinks-check");
            t.setPriority(Thread.MIN_PRIORITY);
            t.setDaemon(true);
            t.start();
            threads.add(t);
        }
        join(threads, CHECK_WAIT_MS);
        List<Hit> out = new ArrayList<>();
        for (Hit h : got) if (h != null) out.add(h.at(out.size()));
        return out;
    }

    private static Hit verify(Http http, Candidate c, List<String> terms) {
        try {
            byte[] body = http.prefix(secure(c.url), CHECK_BYTES);
            Document doc = Jsoup.parse(new String(body, StandardCharsets.UTF_8), c.url);
            String title = doc.title().trim();
            String og = doc.select("meta[property=og:title]").attr("content").trim();
            if (title.isEmpty()) title = og;
            if (title.isEmpty() || DEAD.matcher(title).find() || adult(doc, c.url)) return null;
            if (doc.select("a[href], p").size() < 3 && doc.text().length() < 200) return null;
            String desc = doc.select("meta[name=description]").attr("content").trim();
            if (desc.isEmpty()) desc = doc.select("meta[property=og:description]").attr("content").trim();
            if (safe() && adultText(Ranker.fold(title + " " + desc + " " + c.context + " " + c.anchor))) return null;
            if (cover(title + " " + desc, terms) == 0 && !c.anchor.isEmpty() && !overlap(c.anchor, title, c.host)) return null;
            String snippet = desc;
            if (cover(title + " " + desc, terms) < 0.5 && cover(c.context, terms) > cover(desc, terms)) snippet = c.context;
            if (snippet.isEmpty()) snippet = c.context;
            if (snippet.replaceAll("https?://\\S+|\\|", "").trim().length() < 20) snippet = "";
            if (snippet.length() > 300) snippet = snippet.substring(0, 300);
            return new Hit(LINKS, 0, c.url, title, snippet, null);
        } catch (Exception e) {
            return null;
        }
    }

    private static List<Hit> siteSearch(Http http, Document doc, String raw, Result r, String text, List<String> terms) {
        String lower = raw.length() > 200_000 ? raw.substring(0, 200_000).toLowerCase(Locale.ROOT) : raw.toLowerCase(Locale.ROOT);
        StringBuilder gens = new StringBuilder();
        for (Element m : doc.select("meta[name=generator]")) gens.append(' ').append(m.attr("content").toLowerCase(Locale.ROOT));
        String gen = gens.toString();
        String origin = origin(r.url);
        if (origin == null) return new ArrayList<>();
        List<String> rest = beyondSite(doc, r.url, terms);
        if (rest.isEmpty()) return new ArrayList<>();
        String q = enc(keep(text, rest));
        terms = rest;
        List<Hit> out = new ArrayList<>();
        try {
            if (gen.contains(" discourse")) {
                discourse(http, origin, q, out);
            } else if (gen.contains(" mediawiki")) {
                Element edit = doc.selectFirst("link[rel=EditURI]");
                String api = edit == null ? null : edit.absUrl("href").replaceFirst("\\?.*$", "");
                if (api != null && api.endsWith("api.php")) mediawiki(http, api, q, out);
            } else if (lower.contains("flarum")) {
                flarum(http, origin, q, out);
            } else if (lower.contains("phpbb") || lower.contains("prosilver")) {
                Element s = doc.selectFirst("a[href*=search.php], form[action*=search.php]");
                String base = s == null ? null : (s.hasAttr("href") ? s.absUrl("href") : s.absUrl("action")).replaceFirst("\\?.*$", "");
                if (base != null && base.endsWith("search.php")) phpbb(http, base, q, out);
            } else if (gen.contains(" wordpress") || lower.contains("/wp-content/")) {
                Element api = doc.selectFirst("link[rel=\"https://api.w.org/\"]");
                String root = api == null ? origin + "/wp-json/" : api.absUrl("href");
                wordpress(http, root, q, out);
            }
        } catch (Exception ignored) {
        }
        List<Hit> kept = new ArrayList<>();
        String self = Sites.key(r.url);
        String name = siteName(doc);
        for (Hit h : out) {
            if (kept.size() >= PER_SITE) break;
            if (h.url.isEmpty() || h.title.isEmpty() || Sites.key(h.url).equals(self)) continue;
            if (safe() && adultText(Ranker.fold(h.title + " " + h.snippet))) continue;
            if (cover(h.title + " " + h.snippet, terms) < (terms.size() >= 2 ? 0.5 : 1)) continue;
            String title = name.isEmpty() || h.title.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))
                    ? h.title : h.title + " - " + name;
            kept.add(new Hit(INSITE, kept.size(), h.url, title, h.snippet, h.date));
        }
        return kept;
    }

    private static String siteName(Document doc) {
        String name = doc.select("meta[property=og:site_name], meta[name=application-name]").attr("content").trim();
        if (!name.isEmpty() && name.length() <= 40) return name;
        String title = doc.title();
        int cut = Math.max(title.lastIndexOf(" - "), Math.max(title.lastIndexOf(" | "), title.lastIndexOf(" \u2013 ")));
        String tail = cut > 0 ? title.substring(cut + 3).trim() : "";
        return tail.length() <= 40 ? tail : "";
    }

    private static List<String> beyondSite(Document doc, String url, List<String> terms) {
        String name = siteName(doc) + " " + Sites.host(url).replace('.', ' ').replace('-', ' ');
        List<String> rest = new ArrayList<>();
        for (String t : terms) if (cover(name, List.of(t)) == 0) rest.add(t);
        return rest;
    }

    private static String keep(String text, List<String> terms) {
        StringBuilder out = new StringBuilder();
        for (String w : text.split("\\s+")) {
            for (String t : Ranker.terms(w)) {
                if (terms.contains(t)) {
                    out.append(out.length() == 0 ? "" : " ").append(w);
                    break;
                }
            }
        }
        return out.toString();
    }

    private static void discourse(Http http, String origin, String q, List<Hit> out) throws Exception {
        JsonObject j = JsonParser.object().from(http.get(origin + "/search.json?q=" + q, json()));
        Map<Long, String> blurbs = new HashMap<>();
        JsonArray posts = j.getArray("posts");
        if (posts != null) {
            for (Object o : posts) {
                JsonObject p = (JsonObject) o;
                blurbs.putIfAbsent(p.getLong("topic_id"), p.getString("blurb", ""));
            }
        }
        JsonArray topics = j.getArray("topics");
        if (topics == null) return;
        for (Object o : topics) {
            JsonObject t = (JsonObject) o;
            long id = t.getLong("id");
            String url = origin + "/t/" + t.getString("slug", "topic") + "/" + id;
            out.add(new Hit(INSITE, out.size(), url, t.getString("title", ""), blurbs.getOrDefault(id, ""), date(t.getString("last_posted_at"))));
        }
    }

    private static void mediawiki(Http http, String api, String q, List<Hit> out) throws Exception {
        JsonObject j = JsonParser.object().from(http.get(api + "?action=query&list=search&srlimit=6&srwhat=text&format=json&utf8=1&srsearch=" + q, json()));
        JsonObject query = j.getObject("query");
        JsonArray found = query == null ? null : query.getArray("search");
        if (found == null) return;
        String index = api.substring(0, api.length() - "api.php".length()) + "index.php?title=";
        for (Object o : found) {
            JsonObject p = (JsonObject) o;
            String title = p.getString("title", "");
            String snippet = wikitext(Jsoup.parse(p.getString("snippet", "")).text());
            out.add(new Hit(INSITE, out.size(), index + enc(title.replace(' ', '_')), title, snippet, date(p.getString("timestamp"))));
        }
    }

    private static void flarum(Http http, String origin, String q, List<Hit> out) throws Exception {
        JsonObject j = JsonParser.object().from(http.get(origin + "/api/discussions?page%5Blimit%5D=6&filter%5Bq%5D=" + q, json()));
        JsonArray data = j.getArray("data");
        if (data == null) return;
        for (Object o : data) {
            JsonObject d = (JsonObject) o;
            JsonObject a = d.getObject("attributes");
            if (a == null) continue;
            String url = origin + "/d/" + d.getString("id", "") + "-" + a.getString("slug", "");
            out.add(new Hit(INSITE, out.size(), url, a.getString("title", ""), "", date(a.getString("lastPostedAt"))));
        }
    }

    private static void phpbb(Http http, String search, String q, List<Hit> out) throws Exception {
        String url = search + "?keywords=" + q + "&terms=all&sr=topics&sf=titleonly";
        Document doc = Jsoup.parse(http.get(url, null), url);
        for (Element a : doc.select("a.topictitle")) {
            Element row = a.closest("li, tr");
            Element forum = row == null ? null : row.selectFirst("a[href*=viewforum]");
            out.add(new Hit(INSITE, out.size(), a.absUrl("href"), a.text(), forum == null ? "" : forum.text(), null));
        }
    }

    private static void wordpress(Http http, String root, String q, List<Hit> out) throws Exception {
        if (!root.endsWith("/")) root += "/";
        String body = http.get(root + "wp/v2/posts?per_page=6&_fields=link,title,excerpt,date&search=" + q, json());
        JsonArray arr = JsonParser.array().from(body);
        for (Object o : arr) {
            JsonObject p = (JsonObject) o;
            JsonObject t = p.getObject("title");
            JsonObject ex = p.getObject("excerpt");
            String title = t == null ? "" : Jsoup.parse(t.getString("rendered", "")).text();
            String snippet = ex == null ? "" : Jsoup.parse(ex.getString("rendered", "")).text();
            out.add(new Hit(INSITE, out.size(), p.getString("link", ""), title, snippet, date(p.getString("date"))));
        }
    }

    private static String wikitext(String s) {
        return s.replaceAll("\\[\\[(?:[^\\]|]*\\|)?([^\\]]*)\\]\\]", "$1").replaceAll("\\{\\{[^}]*\\}\\}", " ")
                .replaceAll("\\[https?://\\S+\\s([^\\]]*)\\]", "$1").replaceAll("https?://\\S+", " ")
                .replaceAll("'{2,}|={2,}|^[*#:]+|\\s[*#]+\\s", " ").replaceAll("\\s+", " ").trim();
    }

    private static Map<String, String> json() {
        Map<String, String> h = new HashMap<>();
        h.put("Accept", "application/json");
        return h;
    }

    private static String date(String iso) {
        if (iso == null || iso.length() < 10) return null;
        return iso.substring(0, 10);
    }

    private static String clean(String url) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return null;
        int hash = url.indexOf('#');
        if (hash > 0) url = url.substring(0, hash);
        String lower = url.toLowerCase(Locale.ROOT);
        String path = lower.replaceFirst("^https?://[^/]+", "").replaceFirst("\\?.*$", "");
        if (FILE.matcher(path).find() || NOISE.matcher(lower).find()) return null;
        try {
            if (URI.create(url).getHost() == null) return null;
        } catch (IllegalArgumentException e) {
            return null;
        }
        return url;
    }

    private static boolean overlap(String anchor, String title, String host) {
        String t = Ranker.fold(title + " " + host);
        String sq = Ranker.squash(t);
        for (String w : Ranker.fold(anchor).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() >= 3 && (t.contains(w) || sq.contains(w))) return true;
        }
        return false;
    }

    private static boolean safe() {
        return !com.mojinga.engine.Engine.safeOff;
    }

    private static boolean adultText(String folded) {
        return Lex.any(folded, LexData.OUT_HEAD, LexData.OUT);
    }

    private static boolean adult(Document doc, String url) {
        if (!safe()) return false;
        if (Ranker.adultSite(Sites.host(url))) return true;
        String rating = doc.select("meta[name=rating], meta[name=RATING]").attr("content").toLowerCase(Locale.ROOT);
        if (rating.contains("adult") || rating.contains("rta-5042") || rating.contains("mature")) return true;
        String text = doc.title() + " " + doc.select("meta[name=description], meta[property=og:description], meta[name=keywords]").eachAttr("content");
        return adultText(Ranker.fold(text));
    }

    private static String secure(String url) {
        return url.startsWith("http://") ? "https://" + url.substring(7) : url;
    }

    private static String origin(String url) {
        try {
            URI u = URI.create(url);
            if (u.getHost() == null) return null;
            return u.getScheme() + "://" + u.getRawAuthority();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String around(String text, String anchor, int max) {
        int at = anchor.isEmpty() ? -1 : text.indexOf(anchor);
        if (at < 0) return text.substring(0, max);
        int from = Math.max(0, at - max / 2);
        int to = Math.min(text.length(), from + max);
        return text.substring(from, to);
    }

    static double cover(String text, List<String> terms) {
        if (terms.isEmpty()) return 0;
        String f = Ranker.fold(text);
        String sq = Ranker.squash(f);
        int hit = 0;
        for (String t : terms) {
            if (t.length() <= 3 ? Ranker.word(f, t) : f.contains(t) || t.length() >= 5 && sq.contains(t)) hit++;
        }
        return hit / (double) terms.size();
    }

    static String root(String host) {
        String[] p = bare(host).split("\\.");
        if (p.length <= 2) return bare(host);
        boolean second = p[p.length - 1].length() == 2 && p[p.length - 2].matches("com|co|org|net|gov|edu|ac|gen|bel|web|av|k12");
        int keep = second ? 3 : 2;
        if (SHARED.contains(p[p.length - 2] + "." + p[p.length - 1])) keep++;
        if (keep > p.length) return bare(host);
        StringBuilder out = new StringBuilder();
        for (int i = p.length - keep; i < p.length; i++) out.append(i == p.length - keep ? "" : ".").append(p[i]);
        return out.toString();
    }

    private static String bare(String host) {
        return host == null ? "" : host.replaceFirst("^www\\.", "");
    }

    static String plain(String text) {
        return text.replaceAll("(^|\\s)-\"[^\"]*\"?", " ").replaceAll("(^|\\s)-?site:\\S+", " ")
                .replaceAll("(^|\\s)-\\S+", " ").replace("\"", " ").replaceAll("(^|\\s)\\+", " ")
                .replaceAll("\\s+", " ").trim();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    private static void join(List<Thread> threads, long ms) {
        long end = System.currentTimeMillis() + ms;
        for (Thread t : threads) {
            try {
                t.join(Math.max(1, end - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
