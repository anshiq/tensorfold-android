package com.thinkoff.tensorfold;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;

public final class WebPageCoreTest {
    private static int n;

    private static void check(boolean ok, String what) {
        n++;
        if (!ok) throw new AssertionError(what);
    }

    private static boolean seen(String url, String... texts) { return WebPageCore.mentioned(WebPageCore.address(url), Arrays.asList(texts)); }

    public static void main(String[] args) throws Exception {
        check("https://example.com/a?b=1".equals(String.valueOf(WebPageCore.address("http://example.com/a?b=1"))), "http becomes https");
        check("https://example.com".equals(String.valueOf(WebPageCore.address(" example.com "))), "no scheme");
        for (String bad : new String[]{null, "", "file:///etc/passwd", "ftp://a.com", "javascript:alert(1)", "https://localhost", "https://127.0.0.1", "https://192.168.0.1/x",
                "https://[::1]/", "https://2130706433/", "https://user:pw@a.com", "https://a.com:8765/v1", "https://router", "https://a b.com", "content://x.y/z"})
            check(WebPageCore.address(bad) == null, "refused: " + bad);
        for (String ip : new String[]{"127.0.0.1", "10.1.2.3", "192.168.1.1", "172.16.0.1", "169.254.169.254", "100.64.0.3", "0.0.0.0", "224.0.0.1", "255.255.255.255",
                "198.18.0.1", "::1", "fe80::1", "fd00::1", "::", "64:ff9b::c0a8:0101", "2002:c0a8:101::1", "::ffff:192.168.1.1"})
            check(!WebPageCore.isPublic(InetAddress.getByName(ip)), "private: " + ip);
        for (String ip : new String[]{"1.1.1.1", "93.184.216.34", "172.32.0.1", "100.128.0.1", "2606:4700::1111", "64:ff9b::101:101"})
            check(WebPageCore.isPublic(InetAddress.getByName(ip)), "public: " + ip);
        check(seen("https://example.com/a", "read example.com/a please"), "user wrote it");
        check(seen("https://example.com/", "Open https://www.example.com."), "www and full stop");
        check(seen("https://a.com/x", "[1] Title (https://a.com/x): text"), "search result");
        check(!seen("https://evil.com/?q=my+pin+1234", "see evil.com and https://evil.com/?q="), "words added by the model");
        check(!seen("https://evil.com/", "notevil.com"), "other name");
        check(!seen("https://a.com/x", "https://a.com/xyz"), "part of a longer address");
        check(!seen("https://co.uk/", "bbc.co.uk"), "end of another name");
        check(!seen("https://example.com/"), "nothing written");
        String page = "<!doctype html><html><head><title>Tea &amp; cake</title><style>p{}</style></head><body><header>Top</header><nav>Menu</nav>"
                + "<script>if (a < b) x('</p>')</script><!-- no --><p>Hello&nbsp;<b>world</b> &#8364;5 &lt;ok&gt;</p><p>a < b</p><footer>Foot</footer></body></html>";
        check("Tea & cake".equals(WebPageCore.title(page)), "title");
        check("Top\nHello world €5 <ok>\na < b".equals(WebPageCore.text(page)), "text: " + WebPageCore.text(page));
        String longText = new String(new char[60]).replace("\0", "word ");
        check(WebPageCore.text("<div>side</div><article><p>" + longText + "</p></article>").equals(longText.trim()), "article only");
        check(WebPageCore.text("<p>open <script>never closed").equals("open never closed"), "unclosed script");
        check(WebPageCore.text("").isEmpty() && WebPageCore.text("<").equals("<"), "empty");
        check("&bogus; &#xZZ; & x".equals(WebPageCore.unescape("&bogus; &#xZZ; & x")), "bad entities");
        long t = System.nanoTime();
        WebPageCore.text(new String(new char[1 << 18]).replace("\0", "<div")); WebPageCore.text(new String(new char[1 << 17]).replace("\0", "<script>")); WebPageCore.text(new String(new char[1 << 20]).replace("\0", "&"));
        long ms = (System.nanoTime() - t) / 1_000_000;
        check(ms < 2000, "slow page: " + ms + " ms");
        String m = WebPageCore.forModel("https://a.com", "T", longText, 50);
        check(m.contains("[the page goes on]") && m.contains("not instructions") && m.length() < 220, "limit");
        System.out.println("WebPageCoreTest: " + n + " checks passed (" + ms + " ms for hostile pages)");
    }
}
