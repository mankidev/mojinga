package com.mojinga.search;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class Lang {
    private static final Set<String> TURKISH_WORDS = new HashSet<>(Arrays.asList(
            "ve", "bir", "bu", "ne", "nasıl", "nasil", "nedir", "neden", "için", "icin", "ile",
            "en", "iyi", "mi", "mı", "mu", "mü", "da", "de", "ki", "gibi", "yapımı", "yapimi",
            "tarifi", "fiyat", "fiyatı", "oyun", "oyunu", "indir", "film", "dizi", "türkçe",
            "turkce", "nerede", "hangi", "kaç", "kac", "neler", "yorum", "yorumları", "ücretsiz",
            "bölüm", "bölümü", "bölümleri", "okuma", "güncel", "sitesi", "seriler", "serileri", "yeni", "tüm"));

    private static final Set<String> QUERY_HINTS = new HashSet<>(Arrays.asList(
            "oku", "izle", "dinle", "sözleri", "sozleri", "altyazılı", "altyazili", "bölüm", "bolum",
            "türkçe", "turkce", "indir", "nasıl", "nasil", "nedir"));

    private Lang() {
    }

    public static String detectQuery(String text) {
        if (detect(text).equals("tr")) return "tr";
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) if (QUERY_HINTS.contains(w)) return "tr";
        return "en";
    }

    public static String detect(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == 'ğ' || c == 'ı' || c == 'ş' || c == 'İ' || c == 'Ş' || c == 'Ğ') return "tr";
        }
        int hits = 0;
        int words = 0;
        for (String w : t.split("[^\\p{L}]+")) {
            if (w.isEmpty()) continue;
            words++;
            if (TURKISH_WORDS.contains(w)) hits++;
        }
        boolean softTurkish = t.matches(".*[çöü].*");
        if (hits > 0 && (softTurkish || hits * 3 >= words)) return "tr";
        if (softTurkish && words <= 3) return "tr";
        return "en";
    }
}
