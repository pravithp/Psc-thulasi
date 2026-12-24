package com.example.pscbrowser;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Looks for a newer release on GitHub and downloads its APK. */
class UpdateChecker {
    static final String REPO = "pravithp/Psc-thulasi";

    static class Info {
        int number;
        String tag, assetApi, notes = "";
        long size;
    }

    static class AuthException extends IOException {
        AuthException(String m) {
            super(m);
        }
    }

    private static HttpURLConnection open(String url, String token, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "PSC-Browser");
        c.setRequestProperty("Accept", accept);
        if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
        return c;
    }

    static Info latest(String token) throws Exception {
        HttpURLConnection c = open("https://api.github.com/repos/" + REPO + "/releases/latest",
            token, "application/vnd.github+json");
        int code = c.getResponseCode();
        if (code == 401 || code == 403 || code == 404) throw new AuthException("HTTP " + code);
        if (code != 200) throw new IOException("HTTP " + code);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        JSONObject j = new JSONObject(out.toString("UTF-8"));
        Info i = new Info();
        i.tag = j.getString("tag_name");
        i.number = Integer.parseInt(i.tag.substring(i.tag.lastIndexOf('.') + 1));
        i.notes = j.optString("body", "").trim();
        JSONArray assets = j.getJSONArray("assets");
        for (int k = 0; k < assets.length(); k++) {
            JSONObject a = assets.getJSONObject(k);
            if (a.getString("name").endsWith(".apk")) {
                i.assetApi = a.getString("url");
                i.size = a.optLong("size", 0);
            }
        }
        if (i.assetApi == null) throw new IOException("No APK in release");
        return i;
    }

    interface Progress {
        void on(int percent);
    }

    static File download(Context ctx, Info info, String token, Progress prog) throws IOException {
        HttpURLConnection c = open(info.assetApi, token, "application/octet-stream");
        c.setInstanceFollowRedirects(false);
        int code = c.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307) {
            String loc = c.getHeaderField("Location");
            c = open(loc, null, "application/octet-stream"); // redirect target must not get our token
            code = c.getResponseCode();
        }
        if (code != 200) throw new IOException("HTTP " + code);
        File f = new File(ctx.getExternalFilesDir(null), "update.apk");
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[16384];
            int n;
            long total = c.getContentLengthLong() > 0 ? c.getContentLengthLong() : info.size, done = 0;
            int last = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (prog != null && total > 0) {
                    int pc = (int) Math.min(100, done * 100 / total);
                    if (pc != last) {
                        last = pc;
                        prog.on(pc);
                    }
                }
            }
        }
        return f;
    }
}
