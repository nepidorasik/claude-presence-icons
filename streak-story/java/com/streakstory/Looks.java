package com.streakstory;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.util.HashSet;
import java.util.Set;

/** Tells an avatar from an icon by its pixels alone. */
final class Looks {
    /**
     * How much the square looks like a photo: the share of its inner circle that differs from the
     * colour around it, times how many different colours that part has. An icon on a header is
     * mostly background in one or two shades; an avatar is a full circle of many colours.
     */
    static float photoScore(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int corner = b.getPixel(1, 1);
        float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.4f;
        int step = Math.max(1, Math.min(w, h) / 40);
        int inside = 0, covered = 0;
        Set<Integer> colours = new HashSet<Integer>();
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                float dx = x - cx, dy = y - cy;
                if (dx * dx + dy * dy > r * r) continue;
                inside++;
                int p = b.getPixel(x, y);
                if (distance(p, corner) > 40 && Color.alpha(p) > 128) {
                    covered++;
                    colours.add(((Color.red(p) >> 3) << 10) | ((Color.green(p) >> 3) << 5) | (Color.blue(p) >> 3));
                }
            }
        }
        if (inside == 0) return 0;
        return covered / (float) inside * Math.min(1f, colours.size() / 60f);
    }

    private static int distance(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b))
                + Math.abs(Color.blue(a) - Color.blue(b)) + Math.abs(Color.alpha(a) - Color.alpha(b));
    }

    private Looks() {}
}
