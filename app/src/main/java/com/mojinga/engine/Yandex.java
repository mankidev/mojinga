package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.List;

final class Yandex extends Engine {
    Yandex() {
        super("yandex", "Yandex", 1.0, true);
    }

    @Override
    public String verifyUrl(Query q) {
        return (q.turkish() ? "https://yandex.com.tr" : "https://yandex.com") + "/search/?text=" + q.encoded()
                + (q.page > 1 ? "&p=" + (q.page - 1) : "");
    }

    @Override
    public String home(boolean turkish) {
        return turkish ? "https://yandex.com.tr/" : "https://yandex.com/";
    }

    @Override
    public String ready() {
        return ".serp-item a.OrganicTitle-Link, .Organic a.OrganicTitle-Link, .misspell, .EmptySearchResults";
    }

    @Override
    public boolean paged() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) throws IOException {
        String body = http.page(verifyUrl(q), ready(), LEAN);
        Document doc = Jsoup.parse(body, verifyUrl(q));
        if (doc.selectFirst("form.CheckboxCaptcha, .AdvancedCaptcha, #checkbox-captcha-form, .CheckboxCaptcha") != null
                || doc.location().contains("showcaptcha") || doc.title().toLowerCase().contains("captcha")) {
            throw new Http.Blocked(202, "Yandex asked for a captcha");
        }
        List<Hit> out = list();
        org.jsoup.select.Elements items = doc.select(".serp-item");
        if (items.isEmpty()) items = doc.select(".Organic");
        for (Element r : items) {
            if (r.selectFirst("[data-fast-name=direct], .Organic-Label_type_advertisement, .label_color_yellow") != null) continue;
            Element a = r.selectFirst("a.OrganicTitle-Link, h2 a[href], a.Link[href][class*=Title]");
            if (a == null) continue;
            Element t = r.selectFirst(".OrganicTitle-LinkText, h2");
            Element s = r.selectFirst(".OrganicTextContentSpan, .OrganicTextContent, .TextContainer, .Organic-ContentWrapper .text-container, .organic__content-wrapper");
            String url = a.absUrl("href");
            String host = java.net.URI.create(url.isEmpty() ? "x:" : url).getHost();
            if (host == null || host.contains("yandex.") || host.contains("ya.ru")) continue;
            add(out, url, t == null ? a.text() : t.text(), s == null ? "" : s.text(), null);
        }
        return out;
    }
}
