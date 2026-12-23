package com.thinkoff.tensorfold;

import java.util.List;
import java.util.function.UnaryOperator;

/** Which system instruction a chat gets: the user's own text, or the default for the model in use. */
final class SystemText {
    private SystemText() {}

    /**
     * saved: what Settings stored, or null. label: the model in use. labels: every model's. standard: a model's default.
     * Settings store the default as text too, so a saved default of any model counts as "no text of one's own".
     */
    static String resolve(String saved, String label, List<String> labels, UnaryOperator<String> standard) {
        if (saved == null) return standard.apply(label);
        for (String l : labels) if (saved.equals(standard.apply(l))) return standard.apply(label);
        // A text saved while another model was in use (older versions wrote the default out) names that model.
        for (String l : labels) {
            String start = "You are " + l + " ";
            if (saved.startsWith(start)) return "You are " + label + " " + saved.substring(start.length());
        }
        return saved;
    }

    static final String OFFLINE = " No internet and no cloud are used.";
    static final String CAN_SEARCH = " You run on the phone, not in a cloud, and your web_search tool reaches the internet: "
            + "for news or anything current, call it first.";

    /**
     * The same instruction for a chat whose tools include web_search. The default says there is no internet, and
     * LFM3-1.7B took it at its word: asked for the latest news it said it had no access and never searched (S24 Ultra,
     * 23 Dec 2026). Only the default's own words change; Settings keep and show the text as it was.
     */
    static String withSearch(String text) {
        return text.replace(" running fully offline on ", " running on ").replace(OFFLINE, CAN_SEARCH);
    }
}
