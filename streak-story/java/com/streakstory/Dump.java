package com.streakstory;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Collects TikTok's own streak artwork from inside TikTok: resources whose names mention a
 * streak, every text about a streak, matching files in the APK and in the files TikTok
 * downloaded for itself. Everything goes into one zip in Downloads, with contact sheets of all
 * the pictures inside it, so they can be looked at and the card rebuilt from them.
 *
 * Nothing is sent anywhere: the files stay on the phone until the user shares them.
 */
final class Dump {
    /** Words in resource and file names. "huohua" (火花, "spark") is what Douyin calls a streak. */
    private static final String[] NAME_KEYS = {"streak", "flame", "spark", "huohua", "huoyan", "xuhuo", "milestone", "fire"};
    private static final String[] NAME_SKIP = {"firebase", "streak.story", "streak-story", "streakstory", "spark_ar", "sparkle_ar"};
    /** Words in texts, in the languages the user is likely to see. */
    private static final String[] TEXT_KEYS = {"streak", "серия", "серии", "серию", "серией", "огон", "racha"};

    private static final long MAX_FILE = 8L << 20, MAX_DEX = 64L << 20, MAX_TOTAL = 220L << 20;
    /**
     * Names the code that lays out the streak story must mention: TikTok's code is in its dex
     * files, and only the ones that contain these are taken, to be decompiled off the phone.
     */
    private static final String[] CODE_MARKS = {"story_streaks_post", "post_pattern_level", "storystreak_", "social_storystreak", "streak_milestone_story"};
    private static final int MAX_THUMBS = 288, MAX_SCANNED = 400_000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private final Context c;
    private final Host host;
    private ZipOutputStream zip;
    private long total;
    private int saved, resourcesSeen, scanned;
    private final Set<String> entries = new HashSet<String>();
    private final StringBuilder index = new StringBuilder();
    private final StringBuilder ids = new StringBuilder();
    private final StringBuilder dirs = new StringBuilder();
    private final List<String> texts = new ArrayList<String>();
    private final List<Thumb> thumbs = new ArrayList<Thumb>();

    private static final class Thumb {
        final String label;
        final Bitmap image;

        Thumb(String label, Bitmap image) {
            this.label = label;
            this.image = image;
        }
    }

    private Dump(Context c, Host host) {
        this.c = c;
        this.host = host;
    }

    static void run(final Activity a, final Host host) {
        host.toast(T.DUMP_STARTED);
        host.away("dump", new Runnable() {
            @Override public void run() {
                try {
                    final String report = new Dump(a.getApplicationContext(), host).collect();
                    host.log("dump: " + report.replace('\n', ' '));
                    host.onMain(new Runnable() {
                        @Override public void run() {
                            host.showWindow(T.DUMP_DONE, report);
                        }
                    });
                } catch (Throwable t) {
                    host.log("dump: " + t);
                    host.toast(T.FAILED);
                } finally {
                    host.progressGone();
                }
            }
        });
    }

    private String collect() throws IOException {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        Media.Download download = Media.download(c, "tiktok-streak-" + stamp + ".zip", "application/zip");
        zip = new ZipOutputStream(new BufferedOutputStream(download.out));
        try {
            index.append("TikTok ").append(version()).append(", Android ").append(Build.VERSION.SDK_INT)
                    .append(", ").append(Locale.getDefault()).append('\n');
            progress(1);
            resources();
            progress(45);
            apks();
            progress(60);
            File data = new File(c.getApplicationInfo().dataDir);
            walk(data, data, "data/", 0);
            File external = c.getExternalFilesDir(null);
            if (external != null && external.getParentFile() != null) {
                walk(external.getParentFile(), external.getParentFile(), "external/", 0);
            }
            progress(85);
            sheets();
            put("index.txt", index.toString().getBytes(UTF8));
            put("ids.txt", ids.toString().getBytes(UTF8));
            put("dirs.txt", dirs.toString().getBytes(UTF8));
            put("texts.txt", TextUtils.join("\n", texts).getBytes(UTF8));
        } finally {
            zip.close();
            download.finish(c);
        }
        progress(100);
        return T.dumpReport(saved, texts.size(), thumbs.size(), download.where);
    }

    private String version() {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void progress(int percent) {
        host.progress(T.DUMP_PROGRESS, percent);
    }

    // ---------------------------------------------------------------------------------------
    // Resources: every id of the app is tried in turn; Android keeps their names.

    private void resources() {
        Resources res = c.getResources();
        TypedValue tv = new TypedValue();
        int emptyTypes = 0;
        for (int type = 1; type < 0x80 && emptyTypes < 6; type++) {
            int misses = 0, hits = 0;
            for (int entry = 0; entry < 0x10000 && misses < 500; entry++) {
                int id = 0x7f000000 | (type << 16) | entry;
                String full;
                try {
                    full = res.getResourceName(id);
                } catch (Resources.NotFoundException e) {
                    misses++;
                    continue;
                }
                misses = 0;
                hits++;
                resourcesSeen++;
                int colon = full.indexOf(':'), slash = full.indexOf('/');
                if (slash < 0) continue;
                String typeName = full.substring(colon + 1, slash), name = full.substring(slash + 1);
                try {
                    resource(res, id, typeName, name, tv);
                } catch (Throwable t) {
                    index.append("! ").append(typeName).append('/').append(name).append(": ").append(t).append('\n');
                }
            }
            emptyTypes = hits == 0 ? emptyTypes + 1 : 0;
            progress(1 + Math.min(44, type * 44 / 0x30));
        }
        index.append("resources seen: ").append(resourcesSeen).append('\n');
    }

    private void resource(Resources res, int id, String type, String name, TypedValue tv) throws IOException {
        String key = type + "/" + name;
        ids.append("0x").append(Integer.toHexString(id)).append(' ').append(key);
        if (type.equals("color") || type.equals("dimen") || type.equals("integer") || type.equals("bool")) {
            res.getValue(id, tv, true);
            CharSequence v = tv.coerceToString();
            if (v != null) ids.append(" = ").append(v);
        }
        ids.append('\n');

        boolean named = matches(name, NAME_KEYS);
        if (type.equals("string")) {
            CharSequence v = res.getText(id);
            if (named || matches(v, TEXT_KEYS)) texts.add(key + " = " + v);
            return;
        }
        if (type.equals("plurals")) {
            CharSequence v = res.getQuantityText(id, 5);
            if (named || matches(v, TEXT_KEYS)) {
                texts.add(key + " = 1: " + res.getQuantityText(id, 1) + " | 2: " + res.getQuantityText(id, 2) + " | 5: " + v);
            }
            return;
        }
        if (!named) return;

        res.getValue(id, tv, true);
        String path = tv.string != null ? tv.string.toString() : null;
        index.append("res ").append(key).append(" -> ").append(path != null ? path : String.valueOf(tv.coerceToString())).append('\n');
        if (path != null && path.startsWith("res/")) {
            byte[] bytes = read(res.openRawResource(id), MAX_FILE);
            if (bytes != null) {
                put("res/" + key + extension(path), bytes);
                if (isPicture(path)) thumb(key, decode(bytes));
            }
        }
        if (type.equals("drawable") || type.equals("mipmap")) {
            Bitmap b = render(res, id);
            if (b != null) {
                put("res-png/" + key + ".png", png(b));
                if (path == null || !isPicture(path)) thumb(key, b);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private Bitmap render(Resources res, int id) {
        try {
            Drawable d = Build.VERSION.SDK_INT >= 21 ? res.getDrawable(id, c.getTheme()) : res.getDrawable(id);
            if (d == null) return null;
            int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
            if (w <= 0 || h <= 0) w = h = 256;
            float k = Math.max(w, h) < 160 ? 320f / Math.max(w, h) : Math.min(1f, 1024f / Math.max(w, h));
            int bw = Math.max(1, Math.round(w * k)), bh = Math.max(1, Math.round(h * k));
            Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, bw, bh);
            d.draw(new Canvas(b));
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------
    // The APK and its splits: entries whose path mentions a streak.

    private void apks() {
        ApplicationInfo ai = c.getApplicationInfo();
        List<String> paths = new ArrayList<String>();
        paths.add(ai.sourceDir);
        if (ai.splitSourceDirs != null) for (String s : ai.splitSourceDirs) paths.add(s);
        for (String path : paths) {
            ZipFile apk = null;
            try {
                apk = new ZipFile(path);
                String base = new File(path).getName();
                index.append("apk ").append(base).append(": ").append(apk.size()).append(" entries\n");
                Enumeration<? extends ZipEntry> all = apk.entries();
                while (all.hasMoreElements()) {
                    ZipEntry e = all.nextElement();
                    if (!e.isDirectory() && e.getName().endsWith(".dex")) {
                        code(apk, e, base);
                        continue;
                    }
                    if (e.isDirectory() || !matches(e.getName(), NAME_KEYS)) continue;
                    index.append("apk ").append(base).append('/').append(e.getName()).append(" ").append(e.getSize()).append('\n');
                    if (e.getSize() > MAX_FILE) continue;
                    byte[] bytes = read(apk.getInputStream(e), MAX_FILE);
                    if (bytes == null) continue;
                    put("apk/" + base + "/" + e.getName(), bytes);
                    if (isPicture(e.getName())) thumb(e.getName(), decode(bytes));
                }
            } catch (IOException e) {
                index.append("apk ").append(path).append(": ").append(e).append('\n');
            } finally {
                if (apk != null) try { apk.close(); } catch (IOException ignored) { }
            }
        }
    }

    /** A dex file of TikTok's code, kept if it mentions the story's artwork. */
    private void code(ZipFile apk, ZipEntry e, String base) throws IOException {
        if (e.getSize() > MAX_DEX) return;
        byte[] dex = read(apk.getInputStream(e), MAX_DEX);
        if (dex == null) return;
        StringBuilder found = new StringBuilder();
        for (String mark : CODE_MARKS) {
            if (contains(dex, mark.getBytes(UTF8))) found.append(found.length() == 0 ? "" : ", ").append(mark);
        }
        if (found.length() == 0) return;
        index.append("code ").append(base).append('/').append(e.getName()).append(" ").append(dex.length)
                .append(": ").append(found).append('\n');
        put("code/" + base + "/" + e.getName(), dex);
    }

    private static boolean contains(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0, last = hay.length - needle.length; i <= last; i++) {
            if (hay[i] != needle[0]) continue;
            for (int k = 1; k < needle.length; k++) if (hay[i + k] != needle[k]) continue outer;
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------
    // TikTok's own files: what it downloaded for features, such as streak badges and pets.

    private void walk(File root, File dir, String prefix, int depth) {
        if (depth > 14 || scanned > MAX_SCANNED) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        String rel = relative(root, dir);
        if (dirs.length() < (2 << 20)) dirs.append(prefix).append(rel).append(" (").append(list.length).append(")\n");
        for (File f : list) {
            scanned++;
            if (f.isDirectory()) {
                walk(root, f, prefix, depth + 1);
                continue;
            }
            String name = relative(root, f);
            if (!matches(name, NAME_KEYS)) continue;
            index.append("file ").append(prefix).append(name).append(" ").append(f.length()).append('\n');
            if (f.length() > MAX_FILE) continue;
            try {
                byte[] bytes = read(new FileInputStream(f), MAX_FILE);
                if (bytes == null) continue;
                put(prefix + name, bytes);
                if (isPicture(name) || looksLikePicture(bytes)) thumb(name, decode(bytes));
            } catch (IOException ignored) {
                // locked or vanished
            }
        }
    }

    private static String relative(File root, File f) {
        String r = root.getAbsolutePath(), p = f.getAbsolutePath();
        return p.startsWith(r) ? p.substring(Math.min(p.length(), r.length() + 1)) : p;
    }

    // ---------------------------------------------------------------------------------------
    // Contact sheets: every picture found, labelled, 48 to a page, at the top of the zip.

    private int sheets() throws IOException {
        final int cols = 6, rows = 8, cell = 180, cellH = 226, head = 90, perPage = cols * rows;
        int pages = (thumbs.size() + perPage - 1) / perPage;
        TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        label.setTextSize(17);
        label.setColor(Color.BLACK);
        TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        title.setTextSize(34);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setColor(Color.BLACK);
        Paint light = new Paint(), dark = new Paint();
        light.setColor(0xFFE6E6E6);
        dark.setColor(0xFFBDBDBD);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        for (int page = 0; page < pages; page++) {
            int count = Math.min(perPage, thumbs.size() - page * perPage);
            int usedRows = (count + cols - 1) / cols;
            Bitmap sheet = Bitmap.createBitmap(cols * cell, head + usedRows * cellH, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(sheet);
            cv.drawColor(Color.WHITE);
            cv.drawText("TikTok " + version() + " · streak · " + (page + 1) + "/" + pages, 16, 56, title);
            for (int i = 0; i < count; i++) {
                Thumb t = thumbs.get(page * perPage + i);
                int x = (i % cols) * cell, y = head + (i / cols) * cellH;
                for (int cy = 0; cy < 160; cy += 16) {
                    for (int cx = 0; cx < 160; cx += 16) {
                        cv.drawRect(x + 10 + cx, y + cy, x + 10 + cx + 16, y + cy + 16, ((cx + cy) / 16) % 2 == 0 ? light : dark);
                    }
                }
                float k = Math.min(160f / t.image.getWidth(), 160f / t.image.getHeight());
                float w = t.image.getWidth() * k, h = t.image.getHeight() * k;
                cv.drawBitmap(t.image, null, new RectF(x + 10 + (160 - w) / 2, y + (160 - h) / 2, x + 10 + (160 + w) / 2, y + (160 + h) / 2), filter);
                String text = t.label.substring(t.label.lastIndexOf('/') + 1);
                String size = t.image.getWidth() + "×" + t.image.getHeight();
                cv.drawText(TextUtils.ellipsize(text, label, cell - 12, TextUtils.TruncateAt.MIDDLE).toString(), x + 6, y + 184, label);
                cv.drawText(size, x + 6, y + 206, label);
            }
            put("_sheet-" + (page + 1) + ".png", png(sheet));
        }
        return pages;
    }

    // ---------------------------------------------------------------------------------------

    private void put(String name, byte[] bytes) throws IOException {
        boolean always = name.endsWith(".txt") || name.startsWith("_sheet-");
        if (total + bytes.length > MAX_TOTAL && !always) return;
        String unique = name;
        for (int n = 2; !entries.add(unique); n++) unique = name + "~" + n;
        zip.putNextEntry(new ZipEntry(unique));
        zip.write(bytes);
        zip.closeEntry();
        total += bytes.length;
        saved++;
    }

    private void thumb(String label, Bitmap b) {
        if (b == null || thumbs.size() >= MAX_THUMBS) return;
        float k = Math.min(1f, 160f / Math.max(b.getWidth(), b.getHeight()));
        Bitmap small = k < 1f
                ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true)
                : b;
        thumbs.add(new Thumb(label, small));
    }

    private static Bitmap decode(byte[] bytes) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (o.outWidth <= 0) return null;
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 200) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] png(Bitmap b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    private static byte[] read(InputStream in, long max) throws IOException {
        if (in == null) return null;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 << 10];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) return null;
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static boolean matches(CharSequence s, String[] keys) {
        if (s == null) return false;
        String lower = s.toString().toLowerCase(Locale.ROOT);
        for (String skip : NAME_SKIP) if (lower.contains(skip)) return false;
        for (String k : keys) if (lower.contains(k)) return true;
        return false;
    }

    private static boolean isPicture(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        return p.endsWith(".png") || p.endsWith(".webp") || p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".gif");
    }

    /** Downloaded resources are often stored without an extension. */
    private static boolean looksLikePicture(byte[] b) {
        if (b.length < 12) return false;
        boolean png = (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean jpg = (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
        boolean webp = b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E';
        boolean gif = b[0] == 'G' && b[1] == 'I' && b[2] == 'F';
        return png || jpg || webp || gif;
    }

    private static String extension(String path) {
        int slash = path.lastIndexOf('/'), dot = path.lastIndexOf('.');
        return dot > slash ? path.substring(dot) : "";
    }
}
