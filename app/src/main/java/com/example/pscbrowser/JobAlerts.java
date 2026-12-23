package com.example.pscbrowser;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.Html;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds new government jobs on freejobalert.com that match the user's choices and notifies. */
class JobAlerts {
    static final String BASE = "https://www.freejobalert.com";
    static final String CHANNEL = "jobs";
    static final int JOB_ID = 1;
    static final String UA =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    static final String[] QUAL_KEYS = {"8th", "10th", "12th", "iti", "diploma", "graduate"};
    static final String[] QUAL_SLUG = {"8th-pass-government-jobs", "10th-pass-government-jobs",
        "12th-pass-government-jobs", "iti-government-jobs", "diploma-government-jobs", "any-graduate-government-jobs"};

    static final Pattern CENTRAL = Pattern.compile(
        "\\b(rrb|rrc|railway|ssc|upsc|ibps|sbi|bank|post office|india post|gds|esic|aiims|fci|nta|isro|drdo|epfo|central)\\b",
        Pattern.CASE_INSENSITIVE);
    static final Pattern UNIFORM = Pattern.compile(
        "\\b(police|army|navy|air ?force|agniveer|bsf|crpf|cisf|itbp|ssb|assam rifles|coast guard|fire|constable|defen[cs]e|military|nda|cds|home guard|excise|forest guard|airmen|sailor|jawan)\\b",
        Pattern.CASE_INSENSITIVE);

    static class Job {
        String title, url;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("psc_alerts", Context.MODE_PRIVATE);
    }

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml");
        int code = c.getResponseCode();
        if (code != 200) throw new IOException("HTTP " + code + " from " + url);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static final Pattern ANCHOR = Pattern.compile(
        "<a\\s[^>]*?href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    /** url -> best title, for every link to an /articles/ page. */
    static Map<String, String> articles(String html) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = ANCHOR.matcher(html);
        while (m.find()) {
            String href = m.group(1);
            if (!href.contains("/articles/")) continue;
            if (href.startsWith("/")) href = BASE + href;
            int q = href.indexOf('?');
            if (q > 0) href = href.substring(0, q);
            int h = href.indexOf('#');
            if (h > 0) href = href.substring(0, h);
            String text = Html.fromHtml(m.group(2).replaceAll("<[^>]+>", " ")).toString()
                .replaceAll("\\s+", " ").trim();
            if (text.length() < 15) continue;
            String old = out.get(href);
            if (old == null || text.length() > old.length()) out.put(href, text);
        }
        return out;
    }

    /** Current matching jobs, according to the saved choices. Throws if a page cannot be read. */
    static List<Job> fetch(Context ctx) throws IOException {
        SharedPreferences p = prefs(ctx);
        boolean kerala = p.getBoolean("kerala", true);
        boolean central = p.getBoolean("central", false);
        boolean uniform = p.getBoolean("uniform", false);
        String quals = p.getString("quals", "");

        Map<String, String> candidates = new LinkedHashMap<>();
        if (kerala) candidates.putAll(articles(get(BASE + "/kerala-government-jobs/")));
        if (central || uniform) {
            Map<String, String> latest = articles(get(BASE + "/latest-notifications/"));
            for (Map.Entry<String, String> e : latest.entrySet()) {
                String t = e.getValue();
                if ((central && CENTRAL.matcher(t).find()) || (uniform && UNIFORM.matcher(t).find())) {
                    if (!candidates.containsKey(e.getKey())) candidates.put(e.getKey(), t);
                }
            }
        }

        Set<String> allowed = null;
        for (int i = 0; i < QUAL_KEYS.length; i++) {
            if (!("," + quals + ",").contains("," + QUAL_KEYS[i] + ",")) continue;
            if (allowed == null) allowed = new HashSet<>();
            allowed.addAll(articles(get(BASE + "/search-jobs/" + QUAL_SLUG[i] + "/")).keySet());
        }

        List<Job> jobs = new ArrayList<>();
        for (Map.Entry<String, String> e : candidates.entrySet()) {
            if (allowed != null && !allowed.contains(e.getKey())) continue;
            Job j = new Job();
            j.url = e.getKey();
            j.title = e.getValue();
            jobs.add(j);
        }
        return jobs;
    }

    static void schedule(Context ctx) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(ctx, JobAlertService.class))
            .setPeriodic(3L * 60 * 60 * 1000)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build());
    }

    static void cancel(Context ctx) {
        ((JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB_ID);
    }

    /** Notify about jobs not seen before. The very first run only records what already exists. */
    static void notifyNew(Context ctx, List<Job> jobs) {
        SharedPreferences p = prefs(ctx);
        Set<String> seen = p.getStringSet("seen", null);
        Set<String> now = new HashSet<>(seen == null ? new HashSet<String>() : seen);
        List<Job> fresh = new ArrayList<>();
        for (Job j : jobs) if (seen != null && !seen.contains(j.url)) fresh.add(j);
        if (!fresh.isEmpty() && !canNotify(ctx)) return;
        for (Job j : jobs) now.add(j.url);
        if (now.size() > 1500) now = new HashSet<>(now);
        p.edit().putStringSet("seen", now).apply();

        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Job alerts", NotificationManager.IMPORTANCE_DEFAULT));
        }
        int shown = 0;
        for (Job j : fresh) {
            if (shown++ >= 6) break;
            Intent i = new Intent(ctx, MainActivity.class).putExtra("open_url", j.url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, j.url.hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
            b.setSmallIcon(R.drawable.ic_notify).setContentTitle("New job").setContentText(j.title)
                .setStyle(new Notification.BigTextStyle().bigText(j.title))
                .setContentIntent(pi).setAutoCancel(true);
            nm.notify(j.url.hashCode(), b.build());
        }
    }

    static boolean canNotify(Context ctx) {
        return Build.VERSION.SDK_INT < 33
            || ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
            == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    public static class JobAlertService extends JobService {
        @Override
        public boolean onStartJob(final JobParameters params) {
            new Thread(() -> {
                try {
                    notifyNew(getApplicationContext(), fetch(getApplicationContext()));
                } catch (Exception ignored) {
                }
                jobFinished(params, false);
            }).start();
            return true;
        }

        @Override
        public boolean onStopJob(JobParameters params) {
            return true;
        }
    }
}
