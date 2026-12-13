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
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * The story picture: 1080×1920, two avatars, the names, a flame with the number of days, the
 * caption under it and, if given, the number of messages and days as friends. Everything is
 * drawn here, so this is the one file to change to match the template TikTok itself offers.
 *
 * Like TikTok's streak badge, the flame changes colour with the streak: orange, then pink from
 * 100 days, purple from 200 and blue from 300.
 */
final class StreakCard {
    static final int W = 1080, H = 1920;

    long days;
    long messages = -1, friendDays = -1; // -1: not shown
    String me = "", friend = "";
    Bitmap meAvatar, friendAvatar;
    /** TikTok's own streak story artwork on this phone; without it the card is drawn by hand. */
    TikTokArt art;

    /** The colours of one streak level: flame from light to deep, the glow and the sky. */
    static final class Tier {
        static final Tier ORANGE = new Tier(0xFFFFC93C, 0xFFFF7A1A, 0xFFFE2C55, 0xFFFF5A1F, 0xFF2A0915);
        static final Tier PINK = new Tier(0xFFFFC2E2, 0xFFFF5CAD, 0xFFE81F7A, 0xFFFF4FA3, 0xFF2D0A22);
        static final Tier PURPLE = new Tier(0xFFE4C6FF, 0xFFAE5CFF, 0xFF6E2BF2, 0xFF9B4DFF, 0xFF1C0B33);
        static final Tier BLUE = new Tier(0xFFC4EEFF, 0xFF3EB6FF, 0xFF2559F5, 0xFF3D8BFF, 0xFF081A33);

        final int light, mid, deep, glow, sky;

        private Tier(int light, int mid, int deep, int glow, int sky) {
            this.light = light;
            this.mid = mid;
            this.deep = deep;
            this.glow = glow;
            this.sky = sky;
        }

        static Tier of(long days) {
            if (days >= 300) return BLUE;
            if (days >= 200) return PURPLE;
            if (days >= 100) return PINK;
            return ORANGE;
        }

        int glow(int alpha) {
            return (glow & 0xFFFFFF) | (alpha << 24);
        }
    }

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
        if (art != null && art.complete(TikTokArt.level(days))) {
            tikTok(c, art);
            return;
        }
        Tier tier = Tier.of(days);
        boolean stats = messages >= 0 || friendDays >= 0;
        float shift = stats ? -60 : 0;
        background(c, tier, 1195 + shift);
        sparkles(c, tier, shift);
        avatars(c, tier, 640 + shift);
        names(c, 905 + shift);
        numberRow(c, tier, 1195 + shift);
        caption(c, 1455 + shift);
        if (stats) stats(c, 1600);
    }

    private static void background(Canvas c, Tier tier, float glowY) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, H,
                new int[]{tier.sky, darken(tier.sky), 0xFF07070A}, new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(new RadialGradient(W / 2f, glowY, 760,
                new int[]{tier.glow(0x8C), tier.glow(0x33), tier.glow(0)}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
    }

    private static void sparkles(Canvas c, Tier tier, float shift) {
        Random r = new Random(7_341);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path star = new Path();
        for (int i = 0; i < 42; i++) {
            float x = r.nextInt(W), y = 90 + r.nextInt(H - 180);
            float s = 5 + r.nextInt(14);
            int alpha = 50 + r.nextInt(130);
            if (x > 110 && x < W - 110 && y > 980 + shift && y < 1850) continue; // keep the text clean
            p.setColor(r.nextInt(3) == 0 ? tier.light : Color.WHITE);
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

    private void avatars(Canvas c, Tier tier, float cy) {
        float r = 150, dx = 122;
        avatar(c, tier, meAvatar, me, W / 2f - dx, cy, r, ME_TINT);
        avatar(c, tier, friendAvatar, friend, W / 2f + dx, cy, r, FRIEND_TINT);
    }

    /** One avatar with its ring, as on the card, for the editor's avatar buttons. */
    static Bitmap badge(Bitmap photo, String name, boolean me, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float s = size / 330f;
        c.scale(s, s);
        avatar(c, Tier.ORANGE, photo, name, 165, 165, 150, me ? ME_TINT : FRIEND_TINT);
        return b;
    }

    StreakCard copy() {
        StreakCard c = new StreakCard();
        c.days = days;
        c.messages = messages;
        c.friendDays = friendDays;
        c.me = me;
        c.friend = friend;
        c.meAvatar = meAvatar;
        c.friendAvatar = friendAvatar;
        c.art = art;
        return c;
    }

    private static void avatar(Canvas c, Tier tier, Bitmap photo, String name, float cx, float cy, float r, int tint) {
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setShader(new LinearGradient(cx - r, cy + r, cx + r, cy - r,
                new int[]{tier.light, tier.mid, tier.deep}, null, Shader.TileMode.CLAMP));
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
    private void numberRow(Canvas c, Tier tier, float cy) {
        String number = Long.toString(Math.max(0, days));
        TextPaint t = text(Typeface.create("sans-serif-black", Typeface.BOLD), 300, Color.WHITE);
        t.setTextAlign(Paint.Align.LEFT);
        t.setShadowLayer(48, 0, 0, tier.glow(0x99));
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
        Flame.draw(c, tier, left + flameW / 2f, cy - flameH / 2f, flameH);
        Rect bounds = new Rect();
        t.getTextBounds(number, 0, number.length(), bounds);
        c.drawText(number, left + flameW + gap, cy - bounds.exactCenterY(), t);
    }

    private void caption(Canvas c, float baseline) {
        TextPaint t = text(Typeface.create("sans-serif-medium", Typeface.NORMAL), 84, 0xF2FFFFFF);
        c.drawText(T.caption(days), W / 2f, baseline, t);
    }

    // ---------------------------------------------------------------------------------------
    // TikTok's own streak story, rebuilt from TikTok 47.9.3: its code (the poster and the
    // colours of each level, StoryStreaksService and the streak sticker's ColorMetaData) and a
    // real 30-day story measured to the pixel. On a 1080×1920 picture: the level's background
    // colour; the title and "@nickname" in the level's colours top left; TikTok's flame walking
    // with both avatars below them; the level's comic bubble at the bottom, 28 dp from the left,
    // 37 dp from the right and 7 % of the height from the bottom; in it "Ongoing chat days" on
    // black and the number, outlined, in the level's colour.

    /** The frame of TikTok's animation used: both avatars up, ribbons flying. */
    static final float FRAME = 40;
    private static final float DP = 2.75f; // a 1080 px wide phone

    /** TikTok's colours per level (3, 10, 30, 100, 200, 300+ days): title, bubble, background, number. */
    static final class Palette {
        static final Palette[] LEVELS = {
                new Palette(0xFFBA9407, 0xFFF1EDDE, 0xFFF7F0D4, 0xFFFFD338, 0),
                new Palette(0xFFFF5E3B, 0xFFF6E4DD, 0xFFF7E2D4, 0xFFFF8C38, 0),
                new Palette(0xFFD50F32, 0xFFF6E0DD, 0xFFFFD1D9, 0xFFFF6288, 0),
                new Palette(0xFFD9218F, 0xFFF6DDF0, 0xFFFDCBEC, 0xFFF262C1, 0),
                new Palette(0xFFAF10FA, 0xFFF6DDF1, 0xFFEACAF2, 0xFFE558F1, 0),
                new Palette(0xFFAF10FA, 0xFFF6DDF1, 0xFFEACAF2, 0xFFFF52DC, 0xFF8F33FF),
        };
        final int title, bubble, background, number, numberEnd;

        private Palette(int title, int bubble, int background, int number, int numberEnd) {
            this.title = title;
            this.bubble = bubble;
            this.background = background;
            this.number = number;
            this.numberEnd = numberEnd;
        }

        static Palette of(long days) {
            if (days >= 300) return LEVELS[5];
            return LEVELS[TikTokArt.level(days) - 1];
        }
    }

    private void tikTok(Canvas c, TikTokArt art) {
        int level = TikTokArt.level(days);
        Palette pal = Palette.of(days);
        c.drawColor(pal.background);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        // Title and nickname, top left, in TikTok's serif.
        float left = 68, box = 840;
        TextPaint title = serif(70, pal.title);
        float y = 283;
        for (String line : wrap(T.storyTitle(days), title, box)) {
            c.drawText(line, left, y, title);
            y += 70;
        }
        String nick = friend == null ? "" : friend.trim();
        if (nick.startsWith("@")) nick = nick.substring(1);
        if (!nick.isEmpty()) {
            TextPaint n = serif(85, Color.BLACK);
            c.drawText(TextUtils.ellipsize("@" + nick, n, box, TextUtils.TruncateAt.END).toString(), left, y - 70 + 104, n);
        }

        // The flame with both avatars: TikTok's 526×270 animation, as its sticker shows it.
        character(c, art, level, 68, 535, 944f / 390f);

        Bitmap bubble = art.bubble(level);
        float bx = Math.round(28 * DP), bw = W - Math.round(37 * DP) - bx;
        float bh = bw * bubble.getHeight() / bubble.getWidth();
        float by = H - Math.round(H * 0.07f) - bh;
        c.drawBitmap(bubble, null, new RectF(bx, by, bx + bw, by + bh), filter);

        // The number in TikTok Display, outlined in black and tilted 5° clockwise; over its top
        // left corner "Ongoing chat days" on black, tilted 3°. Measured on a 30-day story; other
        // numbers keep the centre, and the label follows the number's corner.
        String number = Long.toString(Math.max(0, days));
        TextPaint fill = text(art.display(), 404, pal.number);
        fill.setTextAlign(Paint.Align.LEFT);
        float maxW = 600, w = fill.measureText(number);
        if (w > maxW) fill.setTextSize(404 * maxW / w);
        Rect g = new Rect(), ref = new Rect();
        fill.getTextBounds(number, 0, number.length(), g);
        TextPaint thirty = new TextPaint(fill);
        thirty.setTextSize(404);
        thirty.getTextBounds("30", 0, 2, ref);
        float cx = 540, cy = 1397.5f;
        float gx = cx - g.exactCenterX(), gy = cy - g.exactCenterY();
        int save = c.save();
        c.rotate(5, cx, cy);
        TextPaint outline = new TextPaint(fill);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(24 * fill.getTextSize() / 404);
        outline.setStrokeJoin(Paint.Join.ROUND);
        outline.setColor(Color.BLACK);
        c.drawText(number, gx, gy, outline);
        if (pal.numberEnd != 0) {
            float l = gx + g.left;
            fill.setShader(new LinearGradient(l, 0, l + g.width(), 0, pal.number, pal.numberEnd, Shader.TileMode.CLAMP));
        }
        c.drawText(number, gx, gy, fill);
        c.restoreToCount(save);

        float lx = 250 + (cx - g.width() / 2f) - (cx - ref.width() / 2f);
        float ly = 1167 + (cy - g.height() / 2f) - (cy - ref.height() / 2f);
        save = c.save();
        c.rotate(3, lx, ly);
        label(c, art.text(), lx, ly);
        c.restoreToCount(save);
    }

    /** TikTok's label: each line on its own black box, in cream. */
    private static void label(Canvas c, Typeface face, float x, float top) {
        TextPaint t = text(face, 42, 0xFFF6EED3);
        t.setTextAlign(Paint.Align.LEFT);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        black.setColor(Color.BLACK);
        String[] lines = T.ongoingLines();
        float y = top;
        for (String line : lines) {
            float w = t.measureText(line);
            c.drawRect(x, y, x + w + 25, y + 58, black);
            c.drawText(line, x + 12, y + 42, t);
            y += 53;
        }
    }

    private static TextPaint serif(float size, int colour) {
        Typeface face = Build.VERSION.SDK_INT >= 28
                ? Typeface.create(Typeface.SERIF, 600, false)
                : Typeface.create(Typeface.SERIF, Typeface.BOLD);
        TextPaint t = text(face, size, colour);
        t.setTextAlign(Paint.Align.LEFT);
        // Sized so that the title has TikTok's width whatever weights the phone's serif has.
        float reference = t.measureText("We've upgraded our");
        if (reference > 0) t.setTextSize(size * (699f * size / 70f) / reference);
        return t;
    }

    /** Greedy word wrap to the given width. */
    private static java.util.List<String> wrap(String text, TextPaint p, float width) {
        java.util.List<String> lines = new java.util.ArrayList<String>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (p.measureText(candidate) <= width || line.length() == 0) {
                line.setLength(0);
                line.append(candidate);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    /** TikTok's flame holding both avatars, its animation's top left corner at (x, top). */
    private float character(Canvas c, TikTokArt art, int level, float x, float top, float scale) {
        Map<String, Bitmap> images = new HashMap<String, Bitmap>();
        images.put("storystreak_fire.png", art.flame(level));
        images.put("storystreak_shadow.png", art.shadow(level));
        images.put("storystreak_avatar01.png", round(meAvatar, me, ME_TINT, art.display()));
        images.put("storystreak_avatar02.png", round(friendAvatar, friend, FRIEND_TINT, art.display()));
        try {
            Lottie l = art.animation();
            c.save();
            c.translate(x, top);
            c.scale(scale, scale);
            l.draw(c, FRAME, images);
            c.restore();
            return top + l.height * scale;
        } catch (Exception e) {
            // An animation this code cannot read: TikTok's flame alone, on its shadow.
            Bitmap flame = art.flame(level), shadow = art.shadow(level);
            float fh = 300, fw = fh * flame.getWidth() / flame.getHeight(), cx = x + 195 * scale;
            Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            c.drawBitmap(shadow, null, new RectF(cx - 150, top + fh + 10, cx + 150, top + fh + 58), filter);
            c.drawBitmap(flame, null, new RectF(cx - fw / 2, top + 40, cx + fw / 2, top + 40 + fh), filter);
            return top + fh + 60;
        }
    }

    /** An avatar as TikTok's animation expects it: 216 px, round, transparent around. */
    private static Bitmap round(Bitmap photo, String name, int tint, Typeface face) {
        int size = 216;
        float r = 106;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (photo != null && !photo.isRecycled()) {
            BitmapShader shader = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float side = Math.min(photo.getWidth(), photo.getHeight());
            Matrix m = new Matrix();
            float k = 2 * r / side;
            m.setScale(k, k);
            m.postTranslate(size / 2f - r - (photo.getWidth() - side) / 2f * k, size / 2f - r - (photo.getHeight() - side) / 2f * k);
            shader.setLocalMatrix(m);
            p.setShader(shader);
            c.drawCircle(size / 2f, size / 2f, r, p);
            return b;
        }
        p.setShader(new LinearGradient(0, size / 2f - r, 0, size / 2f + r, lighten(tint), tint, Shader.TileMode.CLAMP));
        c.drawCircle(size / 2f, size / 2f, r, p);
        String initial = initial(name);
        if (initial != null) {
            TextPaint t = text(face, 110, Color.WHITE);
            Rect bounds = new Rect();
            t.getTextBounds(initial, 0, initial.length(), bounds);
            c.drawText(initial, size / 2f, size / 2f - bounds.exactCenterY(), t);
        }
        return b;
    }

    /** Messages and days as friends, side by side on a soft plate, whichever are given. */
    private void stats(Canvas c, float top) {
        Typeface valueFace = Typeface.create("sans-serif-black", Typeface.BOLD);
        Typeface labelFace = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        String[][] items = new String[2][];
        int n = 0;
        if (messages >= 0) items[n++] = new String[]{T.number(messages), T.messagesLabel(messages)};
        if (friendDays >= 0) items[n++] = new String[]{T.number(friendDays), T.friendDaysLabel(friendDays)};
        Paint plate = new Paint(Paint.ANTI_ALIAS_FLAG);
        plate.setColor(0x1AFFFFFF);
        c.drawRoundRect(new RectF(110, top, W - 110, top + 210), 52, 52, plate);
        TextPaint value = text(valueFace, 78, Color.WHITE);
        TextPaint label = text(labelFace, 38, 0xCCFFFFFF);
        float column = (W - 220) / (float) n;
        for (int i = 0; i < n; i++) {
            float cx = 110 + column * (i + 0.5f);
            float k = Math.min(1f, (column - 40) / value.measureText(items[i][0]));
            value.setTextSize(78 * k);
            c.drawText(items[i][0], cx, top + 108, value);
            String l = TextUtils.ellipsize(items[i][1], label, column - 30, TextUtils.TruncateAt.END).toString();
            c.drawText(l, cx, top + 166, label);
            value.setTextSize(78);
        }
        if (n == 2) {
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(0x33FFFFFF);
            c.drawRect(W / 2f - 1.5f, top + 50, W / 2f + 1.5f, top + 160, line);
        }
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

    private static int darken(int c) {
        return Color.rgb(Color.red(c) / 2, Color.green(c) / 2, Color.blue(c) / 2);
    }

    private static int lighten(int c) {
        return Color.rgb(Color.red(c) + (255 - Color.red(c)) / 3,
                Color.green(c) + (255 - Color.green(c)) / 3,
                Color.blue(c) + (255 - Color.blue(c)) / 3);
    }

    /** The streak flame, drawn from a 100×130 outline. Also the plugin's icon. */
    static final class Flame {
        static final float W = 100, H = 130;

        static void draw(Canvas c, Tier tier, float cx, float top, float height) {
            float k = height / H;
            c.save();
            c.translate(cx - W / 2f * k, top);
            c.scale(k, k);

            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new LinearGradient(0, H, 0, 0,
                    new int[]{tier.light, tier.mid, tier.deep}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(outer(), glow);

            Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
            core.setShader(new LinearGradient(0, H, 0, 60,
                    new int[]{0xFFFFFAF0, tier.light}, null, Shader.TileMode.CLAMP));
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
