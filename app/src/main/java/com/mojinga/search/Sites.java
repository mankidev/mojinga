package com.mojinga.search;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class Sites {
    public enum Kind { FORUM, BLOG, WIKI, SMALL, REFERENCE, NEWS, PLATFORM, GOOGLE, SEO }

    private static final Set<String> PLATFORM = set(
            "pinterest.com", "pinterest.co.uk", "tr.pinterest.com", "quora.com", "facebook.com",
            "instagram.com", "tiktok.com", "linkedin.com", "x.com", "twitter.com", "threads.net",
            "amazon.com", "amazon.com.tr", "ebay.com", "msn.com", "yahoo.com", "fandom.com",
            "scribd.com", "slideshare.net", "issuu.com", "trendyol.com", "hepsiburada.com",
            "aliexpress.com", "temu.com", "etsy.com", "walmart.com", "tumblr.com");

    private static final Set<String> HEAVY = set(
            "netflix.com", "imdb.com", "xbox.com", "playstation.com", "store.steampowered.com", "g2a.com",
            "notion.so", "spotify.com", "apple.com", "microsoft.com", "epicgames.com", "nintendo.com",
            "primevideo.com", "disneyplus.com", "twitch.tv", "vimeo.com", "dailymotion.com", "kinguin.net",
            "reddit.com");

    private static final Set<String> GOOGLE = set(
            "youtube.com", "youtu.be", "blogspot.com", "blogger.com", "sites.google.com",
            "books.google.com", "google.com", "google.com.tr", "support.google.com",
            "play.google.com", "developers.google.com", "news.google.com");

    private static final Set<String> SEO = set(
            "wikihow.com", "ehow.com", "answers.com", "thespruce.com", "thesprucepets.com",
            "thespruceeats.com", "verywellhealth.com", "verywellfit.com", "verywellmind.com",
            "livestrong.com", "healthline.com", "investopedia.com", "retailmenot.com",
            "couponfollow.com", "knoji.com", "dealspotr.com", "techradar.com", "tomsguide.com",
            "bestreviews.com", "consumersearch.com", "bustle.com", "buzzfeed.com",
            "brainly.com", "chegg.com", "coursehero.com", "geeksforgeeks.org", "w3schools.com",
            "softonic.com", "uptodown.com", "filehippo.com", "onedio.com", "hurriyet.com.tr",
            "sabah.com.tr", "milliyet.com.tr", "haberturk.com", "ensonhaber.com");

    private static final Set<String> FORUM_HOSTS = set(
            "news.ycombinator.com", "lobste.rs", "stackoverflow.com", "stackexchange.com",
            "superuser.com", "serverfault.com", "askubuntu.com", "reddit.com", "old.reddit.com",
            "eksisozluk.com", "r10.net", "technopat.net", "forum.donanimhaber.com",
            "tildes.net", "lemmy.world", "lemmy.ml", "kbin.social", "sh.itjust.works",
            "discuss.python.org", "community.frame.work", "forum.xda-developers.com",
            "xdaforums.com", "forums.anandtech.com", "linustechtips.com", "head-fi.org",
            "metafilter.com", "slashdot.org", "somethingawful.com", "resetera.com");

    private static final Set<String> BLOG_HOSTS = set(
            "substack.com", "wordpress.com", "bearblog.dev", "write.as", "mataroa.blog",
            "neocities.org", "github.io", "medium.com", "dev.to", "hashnode.dev", "ghost.io",
            "micro.blog", "prose.sh", "tilde.club", "tilde.team", "sdf.org", "nekoweb.org");

    private static final Set<String> NEWS = set(
            "bbc.com", "bbc.co.uk", "cnn.com", "nytimes.com", "theguardian.com", "reuters.com",
            "apnews.com", "washingtonpost.com", "forbes.com", "bloomberg.com", "wsj.com",
            "foxnews.com", "nbcnews.com", "usatoday.com", "dailymail.co.uk", "independent.co.uk",
            "businessinsider.com", "cnbc.com", "theverge.com", "wired.com", "ntv.com.tr",
            "cnnturk.com", "sozcu.com.tr", "bbc.com.tr");

    private static final Set<String> BIG_REFERENCE = set(
            "wikipedia.org", "wikimedia.org", "wiktionary.org", "github.com", "gitlab.com",
            "apple.com", "microsoft.com", "mozilla.org", "imdb.com", "spotify.com", "netflix.com",
            "archive.org", "britannica.com", "merriam-webster.com", "cambridge.org");

    private static final Pattern FORUM_PATH = Pattern.compile(
            "/(forum|forums|thread|threads|topic|topics|t|post|comments|discussion|discussions|board|boards|konu|entry)/"
                    + "|viewtopic\\.php|showthread\\.php|index\\.php\\?topic=|/questions/\\d");
    private static final Pattern FORUM_HOST = Pattern.compile(
            "^(forum|forums|community|discuss|discourse|board|boards|bbs|talk|lemmy|kbin)\\.");
    private static final Pattern BLOG_PATH = Pattern.compile(
            "/(blog|blogs|posts|post|journal|notes|weblog|yazi|yazilar|p)/|/\\d{4}/\\d{2}/");
    private static final Pattern BLOG_HOST = Pattern.compile("^(blog|blogs|notes|journal)\\.");
    private static final Pattern SEO_TITLE = Pattern.compile(
            "(?i)\\b(best|top \\d+|\\d+ best|en iyi \\d+|\\d+ en iyi)\\b.*\\b(20\\d\\d|reviews?|tested|picks|of the year|for you)\\b"
                    + "|\\b(coupon|promo code|discount code|kupon kodu|indirim kodu)\\b"
                    + "|\\b(vs\\.?|versus)\\b.*\\b(which is better|hangisi daha iyi)\\b");

    private Sites() {
    }

    private static Set<String> set(String... items) {
        return new HashSet<>(Arrays.asList(items));
    }

    private static final int MEMO_MAX = 20_000;
    private static final java.util.concurrent.ConcurrentHashMap<String, String> HOSTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, String> KEYS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Kind> KINDS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern GOOGLE_HOST = java.util.regex.Pattern.compile("^(books\\.)?google\\.[a-z.]+$");
    private static final java.util.regex.Pattern SPAM_HOST = java.util.regex.Pattern.compile("[a-z]{3,}\\d{4,}\\..+");

    private static <V> V memo(java.util.concurrent.ConcurrentHashMap<String, V> map, String k, java.util.function.Function<String, V> make) {
        V v = map.get(k);
        if (v != null) return v;
        if (map.size() > MEMO_MAX) map.clear();
        v = make.apply(k);
        map.put(k, v);
        return v;
    }

    public static String host(String url) {
        return url == null ? "" : memo(HOSTS, url, Sites::parseHost);
    }

    private static String parseHost(String url) {
        try {
            String h = URI.create(url).getHost();
            if (h == null) return "";
            h = h.toLowerCase(Locale.ROOT);
            if (h.startsWith("www.")) h = h.substring(4);
            if (h.startsWith("m.") || h.startsWith("mobile.")) h = h.substring(h.indexOf('.') + 1);
            return h;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    public static String key(String url) {
        return memo(KEYS, url, Sites::parseKey);
    }

    private static String parseKey(String url) {
        try {
            URI u = URI.create(url);
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            if (path.endsWith("/index.html") || path.endsWith("/index.php")) {
                path = path.substring(0, path.lastIndexOf('/'));
            }
            String query = u.getRawQuery();
            StringBuilder kept = new StringBuilder();
            if (query != null) {
                for (String part : query.split("&")) {
                    String name = part.split("=", 2)[0].toLowerCase(Locale.ROOT);
                    if (name.startsWith("utm_") || name.equals("ref") || name.equals("fbclid")
                            || name.equals("gclid") || name.equals("srsltid")) continue;
                    if (kept.length() > 0) kept.append('&');
                    kept.append(part);
                }
            }
            String frag = u.getRawFragment();
            return host(url) + path.toLowerCase(Locale.ROOT) + (kept.length() > 0 ? "?" + kept : "")
                    + (frag != null && frag.startsWith("mjg-") ? "#" + frag : "");
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    static boolean inSet(String host, Set<String> set) {
        String h = host;
        while (true) {
            if (set.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false;
            h = h.substring(dot + 1);
        }
    }

    public static boolean heavy(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT).replaceFirst("^(www|m)\\.", "");
        return inSet(h, HEAVY) || inSet(h, PLATFORM) || googleOwned(h);
    }

    static boolean googleOwned(String host) {
        if (inSet(host, GOOGLE)) return true;
        return GOOGLE_HOST.matcher(host).matches();
    }

    public static Kind classify(String url, String title) {
        return memo(KINDS, url + "\n" + (title == null ? "\u0000" : title), k -> parseKind(url, title));
    }

    private static Kind parseKind(String url, String title) {
        String host = host(url);
        String lower = url.toLowerCase(Locale.ROOT);
        String path = lower.substring(Math.min(lower.length(), lower.indexOf(host) + host.length()));
        if (googleOwned(host)) return Kind.GOOGLE;
        if (inSet(host, SEO) || SPAM_HOST.matcher(host).matches()) return Kind.SEO;
        if (inSet(host, FORUM_HOSTS) || FORUM_HOST.matcher(host).find()) {
            return Kind.FORUM;
        }
        if (inSet(host, PLATFORM)) return Kind.PLATFORM;
        if (title != null && SEO_TITLE.matcher(title).find()) return Kind.SEO;
        if (inSet(host, NEWS)) return Kind.NEWS;
        if (host.endsWith("wikipedia.org") || host.startsWith("wiki.") || path.startsWith("/wiki/")) {
            return Kind.WIKI;
        }
        if (FORUM_PATH.matcher(path).find() && !inSet(host, BIG_REFERENCE)) return Kind.FORUM;
        if (inSet(host, BLOG_HOSTS) || BLOG_HOST.matcher(host).find() || BLOG_PATH.matcher(path).find()) {
            return Kind.BLOG;
        }
        if (inSet(host, BIG_REFERENCE)) return Kind.REFERENCE;
        return Kind.SMALL;
    }

    public static boolean forumLike(String url) {
        return classify(url, null) == Kind.FORUM || host(url).endsWith("reddit.com");
    }
}
