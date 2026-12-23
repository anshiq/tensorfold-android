package com.thinkoff.tensorfold;

public final class TermuxCoreTest {
    private static int n;

    private static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError(what);
    }

    private static String call(String c) {
        return "<tool_call>\n<function=run_command>\n<parameter=command>\n" + c + "\n</parameter>\n</function>\n</tool_call>";
    }

    public static void main(String[] a) {
        check("ls -la ~".equals(TermuxCore.command(call("ls -la ~"))), "plain");
        check("ls".equals(TermuxCore.command("function=run_command>\n<parameter=command>\nls\n</parameter>\n</function>")), "engine drops the tag");
        String html = "echo \"<b>hi</b>\" > a.html && cat < a.html | grep 'b' \nwc -l a.html";
        check(html.equals(TermuxCore.command(call(html))), "quotes, tags and two lines stay as they are");
        // Cut short, every way: never a command.
        String whole = call("rm -rf /tmp/x");
        for (int i = 0; i < whole.indexOf("</function>") + "</function>".length(); i++)
            check(TermuxCore.command(whole.substring(0, i)) == null, "cut at " + i);
        check(TermuxCore.command(call("ls") + call("pwd")) == null, "two calls");
        check(TermuxCore.command(call("")) == null && TermuxCore.command("no call") == null, "empty");
        check(TermuxCore.command("<function=run_command>\n<parameter=command>\nrm -rf /\n<parameter=x>\n1\n</parameter>\n</function>") == null, "open parameter");
        check(TermuxCore.refusal("ls\n\tpwd # é 日本 🙂") == null, "normal text");
        for (String bad : new String[]{"ls \u202e#", "ls\u200b", "ls\rrm", "ls\u0000", "a\u2028b", "\u001b[8mrm"})
            check(TermuxCore.refusal(bad) != null, "hidden character");
        check(TermuxCore.refusal(new String(new char[2001]).replace('\0', 'a')) != null, "too long");
        String big = "START" + new String(new char[50000]).replace('\0', 'x') + "END";
        String t = TermuxCore.trim(big);
        check(t.length() < 1300 && t.startsWith("START") && t.endsWith("END") && t.contains("left out"), "long output");
        check("red".equals(TermuxCore.trim("\u001b[31mred\u001b[0m\r\n")), "colours");
        check(TermuxCore.trim(null).isEmpty(), "null output");
        check(TermuxCore.forModel(0, "", "").contains("No output"), "no output");
        check(TermuxCore.forModel(2, "", "bad").contains("Errors:\nbad"), "errors");
        check(TermuxCore.forModel(124, "", "").contains("stopped after 60"), "time limit");
        check(TermuxCore.shown("ls", 0).equals("💻 ls ✓") && TermuxCore.shown("a\nb", 1).equals("💻 a … (exit code 1)"), "chat line");
        System.out.println("TermuxCoreTest: " + n + " checks passed");
    }
}
