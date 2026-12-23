package com.thinkoff.tensorfold;

import java.util.Arrays;
import java.util.List;

public final class SystemTextTest {
    private static int n;
    private static void is(String got, String want, String what) { if (!want.equals(got)) throw new AssertionError(what + ": " + got); n++; }
    private static String std(String m) { return "You are " + m + " running fully offline on this phone (Fold)."; }

    public static void main(String[] a) {
        List<String> all = Arrays.asList("Qwen4-35B", "MiniCPM5-15B", "MiniCPM5-2B", "LFM3-1.7B");
        for (String now : all) {
            is(SystemText.resolve(null, now, all, SystemTextTest::std), std(now), "nothing saved");
            is(SystemText.resolve("", now, all, SystemTextTest::std), "", "emptied by the user");
            is(SystemText.resolve("Answer in Finnish.", now, all, SystemTextTest::std), "Answer in Finnish.", "own text");
            // 17 Dec 2026, Fold8: a saved default crashed every new chat and Settings.
            for (String then : all) {
                is(SystemText.resolve(std(then), now, all, SystemTextTest::std), std(now), then + " saved, " + now + " in use");
                is(SystemText.resolve("You are " + then + " and kind.", now, all, SystemTextTest::std), "You are " + now + " and kind.", "edited default");
            }
        }
        String def = "You are LFM3-1.7B running fully offline on this phone (S24) on its own GPU with the TensorFold engine."
                + SystemText.OFFLINE + " Keep replies short.";
        String web = SystemText.withSearch(def);
        is(web, "You are LFM3-1.7B running on this phone (S24) on its own GPU with the TensorFold engine."
                + SystemText.CAN_SEARCH + " Keep replies short.", "with web search");
        if (web.contains("offline") || web.contains("No internet")) throw new AssertionError("still says offline: " + web);
        is(SystemText.withSearch(web), web, "twice");
        is(SystemText.withSearch("Answer in Finnish."), "Answer in Finnish.", "own text with web search");
        is(SystemText.withSearch(""), "", "no text with web search");
        System.out.println("SystemTextTest: " + n + " checks passed");
    }
}
