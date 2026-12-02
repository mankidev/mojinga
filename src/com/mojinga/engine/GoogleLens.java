package com.mojinga.engine;

import com.mojinga.search.Query;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class GoogleLens extends GoogleImages {
    GoogleLens() {
        super("googlelens", "Google Lens");
    }

    @Override
    public Vertical vertical() {
        return Vertical.SIMILAR;
    }

    @Override
    public String ready() {
        return "#rso img, #islrg img, #result-stats";
    }

    @Override
    public String verifyUrl(Query q) {
        return "https://lens.google.com/uploadbyurl?url=" + URLEncoder.encode(q.text.trim(), StandardCharsets.UTF_8)
                + "&hl=" + (q.turkish() ? "tr" : "en") + "&ucbcb=1";
    }
}
