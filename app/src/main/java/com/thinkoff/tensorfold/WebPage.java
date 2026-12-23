package com.thinkoff.tensorfold;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/** Opens one public web page for the model. Off until the user turns it on in Settings: it goes online. */
final class WebPage {
    private WebPage() {}

    private static final String PREF = "read_pages";
    private static final int MOST_BYTES = 1 << 20, REDIRECTS = 4;

    static boolean enabled(Context c) { return EngineSetup.prefs(c).getBoolean(PREF, false); }

    static void setEnabled(Context c, boolean on) { EngineSetup.prefs(c).edit().putBoolean(PREF, on).apply(); }

    /** The address the model asked for, or null when it is not a public web address. */
    static URI address(AgentTools.Call c) {
        String url = c.args.get("url");
        return WebPageCore.address(url != null ? url : c.args.get("_raw"));
    }

    /** Characters for the model. Qwen4 reads about 3 tokens a second on this kind of phone, the small ones over 30. */
    private static int limit(Context c) { return ModelSpec.current(c).isQwen4() ? 1500 : 4000; }

    /** Not on the main thread. */
    static AgentTools.Result run(Context c, URI first) {
        try {
            URI u = first;
            for (int hop = 0; hop <= REDIRECTS; hop++) {
                for (InetAddress a : InetAddress.getAllByName(u.getHost()))
                    if (!WebPageCore.isPublic(a)) return failed("that address is on a private network");
                HttpsURLConnection conn = (HttpsURLConnection) u.toURL().openConnection();
                try {
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(12000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) LocalFrontier");
                    conn.setRequestProperty("Accept", "text/html, text/plain, application/json;q=0.8");
                    int status = conn.getResponseCode();
                    if (status >= 300 && status < 400 && conn.getHeaderField("Location") != null) {
                        u = WebPageCore.address(u.resolve(conn.getHeaderField("Location").trim()).toString());
                        if (u == null) return failed("the page sends on to an address that cannot be opened");
                        continue;
                    }
                    if (status != 200) return failed("the page answered with error " + status);
                    String type = conn.getContentType() == null ? "text/html" : conn.getContentType().toLowerCase(Locale.ROOT);
                    if (!type.startsWith("text/") && !type.contains("json") && !type.contains("xml")) return failed("it is not a page of text");
                    String body = body(conn, type);
                    boolean html = type.contains("html") || type.contains("xml");
                    String text = html ? WebPageCore.text(body) : WebPageCore.squeeze(body);
                    if (text.isEmpty()) return failed("the page has no text to read (it may need a browser)");
                    return new AgentTools.Result(WebPageCore.forModel(u.toString(), html ? WebPageCore.title(body) : "", text, limit(c)),
                            "🌐 Read " + u.getHost(), true);
                } finally {
                    conn.disconnect();
                }
            }
            return failed("the page keeps sending on to other addresses");
        } catch (IOException | RuntimeException e) {
            return failed("the page could not be reached");
        }
    }

    private static String body(HttpsURLConnection conn, String type) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        long until = System.nanoTime() + 25_000_000_000L;
        try (InputStream in = conn.getInputStream()) {
            byte[] chunk = new byte[8192];
            int r;
            while (buf.size() < MOST_BYTES && System.nanoTime() < until && (r = in.read(chunk)) > 0) buf.write(chunk, 0, r);
        }
        Charset cs = StandardCharsets.UTF_8;
        int at = type.indexOf("charset=");
        if (at >= 0) {
            try {
                cs = Charset.forName(type.substring(at + 8).split(";")[0].replace("\"", "").trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return new String(buf.toByteArray(), cs);
    }

    static AgentTools.Result failed(String why) {
        return new AgentTools.Result("Not done: " + why + ". Tell the user.", "🌐 Page not read: " + why, true);
    }
}
