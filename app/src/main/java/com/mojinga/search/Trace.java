package com.mojinga.search;

public final class Trace {
    public static volatile java.util.function.Consumer<String> sink;

    private Trace() {
    }

    public static boolean on() {
        return sink != null;
    }

    public static void log(String s) {
        java.util.function.Consumer<String> c = sink;
        if (c != null) c.accept(s);
    }
}
