package com.streakstory;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.Random;

/**
 * The story picture: 1080×1920, two avatars, the names, a flame with the number of days and
 * the caption under it. Everything is drawn here, so this is the one file to change to match
 * the template TikTok itself offers.
 */
final class StreakCard {
    static final int W = 1080, H = 1920;

    // TikTok's own red and the colours of the streak flame.
    private static final int RED = 0xFFFE2C55;
    private static final int ORANGE = 0xFFFF7A1A;
    private static final int YELLOW = 0xFFFFC93C;

    long days;
    String me = "", friend = "";
    Bitmap meAvatar, friendAvatar;

    /** The card at the given width, keeping 9:16. */
    Bitmap render(int width) {
        float s = width / (float) W;
        Bitmap b = Bitmap.createBitmap(width, Math.round(H * s), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(s, s);
        draw(c);
        return b;
    }

    void draw(Canvas c) {
        background(c);
        sparkles(c);
        avatars(c, 640);
        names(c, 905);
        numberRow(c, 1195);
        caption(c, 1455);
    }

    private static void background(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, H,
                new int[]{0xFF2A0915, 0xFF140610, 0xFF07070A}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(new RadialGradient(W / 2f, 1190, 760,
                new int[]{0x8CFF5A1F, 0x33FE2C55, 0x00FE2C55}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
    }

    private static void sparkles(Canvas c) {
        Random r = new Random(7_341);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path star = new Path();
        for (int i = 0; i < 42; i++) {
            float x = r.nextInt(W), y = 90 + r.nextInt(H - 180);
            float s = 5 + r.nextInt(14);
            int alpha = 50 + r.nextInt(130);
            if (x > 110 && x < W - 110 && y > 980 && y < 1520) continue; // keep the number clean
            p.setColor(r.nextInt(3) == 0 ? YELLOW : Color.WHITE);
            p.setAlpha(alpha);
            star.reset();
            star.moveTo(x, y - s);
            star.quadTo(x, y, x + s, y);
            star.quadTo(x, y, x, y + s);
            star.quadTo(x, y, x - s, y);
            star.quadTo(x, y, x, y - s);
            star.close();
            c.drawPath(star, p);
        }
    }

    private static final int ME_TINT = 0xFF5B5BF0, FRIEND_TINT = 0xFF13B5A6;

    private void avatars(Canvas c, float cy) {
        float r = 150, dx = 122;
        avatar(c, meAvatar, me, W / 2f - dx, cy, r, ME_TINT);
        avatar(c, friendAvatar, friend, W / 2f + dx, cy, r, FRIEND_TINT);
    }

    /** One avatar with its ring, as on the card, for the editor's avatar buttons. */
    static Bitmap badge(Bitmap photo, String name, boolean me, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float s = size / 330f;
        c.scale(s, s);
        avatar(c, photo, name, 165, 165, 150, me ? ME_TINT : FRIEND_TINT);
        return b;
    }

    StreakCard copy() {
        StreakCard c = new StreakCard();
        c.days = days;
        c.me = me;
        c.friend = friend;
        c.meAvatar = meAvatar;
        c.friendAvatar = friendAvatar;
        return c;
    }

    private static void avatar(Canvas c, Bitmap photo, String name, float cx, float cy, float r, int tint) {
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setShader(new LinearGradient(cx - r, cy + r, cx + r, cy - r,
                new int[]{YELLOW, ORANGE, RED}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r + 14, ring);
        Paint gap = new Paint(Paint.ANTI_ALIAS_FLAG);
        gap.setColor(0xFF1A0811);
        c.drawCircle(cx, cy, r + 4, gap);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (photo != null && !photo.isRecycled()) {
            BitmapShader shader = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float side = Math.min(photo.getWidth(), photo.getHeight());
            Matrix m = new Matrix();
            float k = 2 * r / side;
            m.setScale(k, k);
            m.postTranslate(cx - r - (photo.getWidth() - side) / 2f * k, cy - r - (photo.getHeight() - side) / 2f * k);
            shader.setLocalMatrix(m);
            p.setShader(shader);
            c.drawCircle(cx, cy, r, p);
            return;
        }
        p.setShader(new LinearGradient(cx, cy - r, cx, cy + r,
                new int[]{lighten(tint), tint}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
        String initial = initial(name);
        if (initial != null) {
            TextPaint t = text(Typeface.create("sans-serif-medium", Typeface.NORMAL), r * 0.95f, Color.WHITE);
            Rect bounds = new Rect();
            t.getTextBounds(initial, 0, initial.length(), bounds);
            c.drawText(initial, cx, cy - bounds.exactCenterY(), t);
        } else {
            Paint w = new Paint(Paint.ANTI_ALIAS_FLAG);
            w.setColor(0xE6FFFFFF);
            c.drawCircle(cx, cy - r * 0.22f, r * 0.3f, w);
            c.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            c.clipPath(clip);
            c.drawOval(new RectF(cx - r * 0.58f, cy + r * 0.2f, cx + r * 0.58f, cy + r * 1.25f), w);
            c.restore();
        }
    }

    private void names(Canvas c, float baseline) {
        String a = me == null ? "" : me.trim(), b = friend == null ? "" : friend.trim();
        if (a.isEmpty() && b.isEmpty()) return;
        TextPaint t = text(Typeface.create("sans-serif-medium", Typeface.NORMAL), 56, 0xE6FFFFFF);
        String line;
        if (a.isEmpty() || b.isEmpty()) {
            line = TextUtils.ellipsize(a.isEmpty() ? b : a, t, 860, TextUtils.TruncateAt.END).toString();
        } else {
            line = TextUtils.ellipsize(a, t, 400, TextUtils.TruncateAt.END)
                    + "  &  " + TextUtils.ellipsize(b, t, 400, TextUtils.TruncateAt.END);
        }
        c.drawText(line, W / 2f, baseline, t);
    }

    /** The flame and the number side by side, centred, as TikTok shows a streak in a chat. */
    private void numberRow(Canvas c, float cy) {
        String number = Long.toString(Math.max(0, days));
        TextPaint t = text(Typeface.create("sans-serif-black", Typeface.BOLD), 300, Color.WHITE);
        t.setTextAlign(Paint.Align.LEFT);
        t.setShadowLayer(48, 0, 0, 0x99FF5A1F);
        float flameH = 270, gap = 34;
        float flameW = flameH * Flame.W / Flame.H;
        float textW = t.measureText(number);
        float total = flameW + gap + textW, max = 940;
        float k = total > max ? max / total : 1f;
        t.setTextSize(300 * k);
        flameH *= k;
        flameW *= k;
        gap *= k;
        textW = t.measureText(number);
        total = flameW + gap + textW;

        float left = (W - total) / 2f;
        Flame.draw(c, left + flameW / 2f, cy - flameH / 2f, flameH);
        Rect bounds = new Rect();
        t.getTextBounds(number, 0, number.length(), bounds);
        c.drawText(number, left + flameW + gap, cy - bounds.exactCenterY(), t);
    }

    private void caption(Canvas c, float baseline) {
        TextPaint t = text(Typeface.create("sans-serif-medium", Typeface.NORMAL), 84, 0xF2FFFFFF);
        c.drawText(T.caption(days), W / 2f, baseline, t);
    }

    private static TextPaint text(Typeface face, float size, int colour) {
        TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTypeface(face);
        t.setTextSize(size);
        t.setColor(colour);
        t.setTextAlign(Paint.Align.CENTER);
        return t;
    }

    private static String initial(String name) {
        if (name == null) return null;
        String s = name.trim();
        if (s.isEmpty()) return null;
        int cp = s.codePointAt(0);
        if (!Character.isLetterOrDigit(cp)) return null;
        return new String(Character.toChars(cp)).toUpperCase();
    }

    private static int lighten(int c) {
        return Color.rgb(Color.red(c) + (255 - Color.red(c)) / 3,
                Color.green(c) + (255 - Color.green(c)) / 3,
                Color.blue(c) + (255 - Color.blue(c)) / 3);
    }

    /** The streak flame, drawn from a 100×130 outline. Also the plugin's icon. */
    static final class Flame {
        static final float W = 100, H = 130;

        static void draw(Canvas c, float cx, float top, float height) {
            float k = height / H;
            c.save();
            c.translate(cx - W / 2f * k, top);
            c.scale(k, k);

            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new LinearGradient(0, H, 0, 0,
                    new int[]{YELLOW, ORANGE, RED}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(outer(), glow);

            Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
            core.setShader(new LinearGradient(0, H, 0, 60,
                    new int[]{0xFFFFF8D6, YELLOW}, null, Shader.TileMode.CLAMP));
            c.drawPath(inner(), core);
            c.restore();
        }

        private static Path outer() {
            Path p = new Path();
            p.moveTo(50, 130);
            p.cubicTo(22, 130, 4, 110, 4, 84);
            p.cubicTo(4, 62, 15, 47, 26, 33);
            p.cubicTo(28, 45, 34, 53, 42, 56);
            p.cubicTo(38, 34, 46, 14, 61, 0);
            p.cubicTo(63, 18, 71, 30, 81, 43);
            p.cubicTo(92, 57, 96, 72, 96, 86);
            p.cubicTo(96, 112, 78, 130, 50, 130);
            p.close();
            return p;
        }

        private static Path inner() {
            Path p = new Path();
            p.moveTo(50, 126);
            p.cubicTo(35, 126, 27, 115, 28, 102);
            p.cubicTo(29, 90, 38, 82, 46, 68);
            p.cubicTo(50, 80, 62, 86, 70, 98);
            p.cubicTo(76, 112, 66, 126, 50, 126);
            p.close();
            return p;
        }

        private Flame() {}
    }
}
