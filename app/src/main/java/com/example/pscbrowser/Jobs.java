package com.example.pscbrowser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reads the latest job posts of geosialeduland.in (a WordPress site). JSON API and RSS feed run together; the faster good one wins. */
final class Jobs {
    static final String BASE = "https://geosialeduland.in";
    private static int catId = -1;

    private Jobs() {}

    private static String get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) PSCThulasi");
        c.setRequestProperty("Accept", "application/json, application/rss+xml, */*");
        if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }

    private static String clean(String s) {
        return android.text.Html.fromHtml(s, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();
    }

    private static String day(String d) {
        return d != null && d.length() >= 10 ? d.substring(0, 10) : "";
    }

    private static JSONArray rest() throws Exception {
        if (catId < 0) {
            catId = new JSONArray(get(BASE + "/wp-json/wp/v2/categories?slug=latest-jobs&_fields=id"))
                .getJSONObject(0).getInt("id");
        }
        JSONArray p = new JSONArray(get(BASE + "/wp-json/wp/v2/posts?per_page=30&categories=" + catId
            + "&_fields=title,link,date"));
        JSONArray out = new JSONArray();
        for (int i = 0; i < p.length(); i++) {
            JSONObject x = p.getJSONObject(i);
            out.put(new JSONObject().put("t", clean(x.getJSONObject("title").getString("rendered")))
                .put("u", x.getString("link")).put("d", day(x.optString("date"))));
        }
        if (out.length() == 0) throw new Exception("No posts");
        return out;
    }

    private static JSONArray feed() throws Exception {
        String xml = get(BASE + "/category/latest-jobs/feed/");
        Matcher m = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL).matcher(xml);
        Pattern tp = Pattern.compile("<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>", Pattern.DOTALL);
        Pattern lp = Pattern.compile("<link>\\s*(.*?)\\s*</link>", Pattern.DOTALL);
        Pattern dp = Pattern.compile("<pubDate>\\s*(.*?)\\s*</pubDate>", Pattern.DOTALL);
        SimpleDateFormat in = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US);
        SimpleDateFormat outf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        JSONArray out = new JSONArray();
        while (m.find()) {
            Matcher t = tp.matcher(m.group(1)), l = lp.matcher(m.group(1)), d = dp.matcher(m.group(1));
            if (t.find() && l.find()) {
                String date = "";
                try {
                    if (d.find()) date = outf.format(in.parse(d.group(1)));
                } catch (Exception ignored) {
                }
                out.put(new JSONObject().put("t", clean(t.group(1))).put("u", l.group(1).trim()).put("d", date));
            }
        }
        if (out.length() == 0) throw new Exception("No posts found");
        return out;
    }

    static JSONArray fetch() throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(2);
        try {
            Future<JSONArray> fr = ex.submit(Jobs::rest);
            Future<JSONArray> ff = ex.submit(Jobs::feed);
            try {
                return fr.get(7, TimeUnit.SECONDS);
            } catch (Exception e) {
                return ff.get(8, TimeUnit.SECONDS);
            }
        } finally {
            ex.shutdownNow();
        }
    }
}
