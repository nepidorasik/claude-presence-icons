package com.streakstory;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * TikTok's own artwork for the streak story, as TikTok downloads it for itself:
 * files/offlineX/…/tiktok_social_friends_interaction_res/<version>/res/story_streaks_post.
 * It holds, for each of five levels, the comic speech bubble, the flame and its shadow, the
 * TikTok Display and TikTok Text fonts and the animation of the flame holding two avatars.
 *
 * The files are read where they are, on the phone, and never copied out.
 */
final class TikTokArt {
    static final String FOLDER = "story_streaks_post";
    static final String ANIMATION = "social_storystreak_fire.json";

    final File dir;
    private final Map<String, Bitmap> bitmaps = new HashMap<String, Bitmap>();
    private Typeface display, text;
    private Lottie lottie;

    private TikTokArt(File dir) {
        this.dir = dir;
    }

    /** The newest copy on the phone, or null if TikTok has not downloaded it (yet). */
    static TikTokArt find(Context c) {
        File offline = new File(c.getFilesDir(), "offlineX");
        File best = null;
        long bestVersion = -1;
        File[] channels = offline.listFiles();
        if (channels == null) return null;
        for (File hash : channels) {
            File res = new File(hash, "tiktok_social_friends_interaction_res");
            File[] versions = res.listFiles();
            if (versions == null) continue;
            for (File v : versions) {
                File dir = new File(new File(v, "res"), FOLDER);
                if (!new File(dir, ANIMATION).isFile()) continue;
                long version;
                try {
                    version = Long.parseLong(v.getName());
                } catch (NumberFormatException e) {
                    version = v.lastModified();
                }
                if (version > bestVersion) {
                    bestVersion = version;
                    best = dir;
                }
            }
        }
        return best == null ? null : new TikTokArt(best);
    }

    /** The artwork in a given folder, for previews off the phone. */
    static TikTokArt at(File dir) {
        return new File(dir, ANIMATION).isFile() ? new TikTokArt(dir) : null;
    }

    /** TikTok's streak levels: 3, 10, 30, 100 and 200 days. */
    static int level(long days) {
        if (days >= 200) return 5;
        if (days >= 100) return 4;
        if (days >= 30) return 3;
        if (days >= 10) return 2;
        return 1;
    }

    Bitmap bubble(int level) {
        return bitmap("post_pattern_level" + level + ".png");
    }

    Bitmap flame(int level) {
        return bitmap("storystreak_fire" + level + ".png");
    }

    Bitmap shadow(int level) {
        return bitmap("storystreak_shadow" + level + ".png");
    }

    synchronized Typeface display() {
        if (display == null) display = font("TikTok-Display-Bold.otf");
        return display;
    }

    synchronized Typeface text() {
        if (text == null) text = font("TikTok-Text-Bold.otf");
        return text;
    }

    synchronized Lottie animation() throws IOException {
        if (lottie == null) {
            try {
                lottie = new Lottie(read(new File(dir, ANIMATION)));
            } catch (org.json.JSONException e) {
                throw new IOException("bad " + ANIMATION + ": " + e.getMessage());
            }
        }
        return lottie;
    }

    /** All the pieces needed for a level are there. */
    boolean complete(int level) {
        return bubble(level) != null && flame(level) != null && shadow(level) != null;
    }

    private synchronized Bitmap bitmap(String name) {
        if (!bitmaps.containsKey(name)) {
            File f = new File(dir, name);
            bitmaps.put(name, f.isFile() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null);
        }
        return bitmaps.get(name);
    }

    private Typeface font(String name) {
        File f = new File(dir, name);
        try {
            if (f.isFile()) return Typeface.createFromFile(f);
        } catch (RuntimeException ignored) {
            // an unreadable font: fall back below
        }
        return Typeface.create("sans-serif-black", Typeface.BOLD);
    }

    private static String read(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 << 10];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            in.close();
        }
    }
}
