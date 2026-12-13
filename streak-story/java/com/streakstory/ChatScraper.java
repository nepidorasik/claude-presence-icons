package com.streakstory;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the friend's name, avatar and current streak off the header of an open chat.
 *
 * TikTok's code is obfuscated and renamed every release, so nothing here looks for TikTok's
 * classes or ids: it looks at what is on screen. The name is the biggest text at the top, the
 * avatar is the square at the top that looks like a photo rather than an icon, the streak is a
 * number next to 🔥. Whatever is not found the user types or picks by hand.
 */
final class ChatScraper {
    interface Done {
        void found(Found f);
    }

    static final class Found {
        String name;
        Bitmap avatar;
        long streak = -1;
        final StringBuilder report = new StringBuilder();
    }

    private static final Pattern FIRE = Pattern.compile("🔥\\s*(\\d{1,7})");
    private static final Pattern DIGITS = Pattern.compile("\\d{1,7}");

    /** Scans the activity's header; done runs on the main thread. */
    static void scan(final Activity a, final Done done) {
        final Window window = a.getWindow();
        final View root = window.getDecorView();
        final float dp = a.getResources().getDisplayMetrics().density;
        final int limit = (int) Math.min(root.getHeight() * 0.22f, 190 * dp);
        final List<TextView> texts = new ArrayList<TextView>();
        final List<View> squares = new ArrayList<View>();
        collect(root, limit, dp, texts, squares);

        final Found f = new Found();
        f.report.append(a.getClass().getName());
        readTexts(texts, f);

        if (squares.isEmpty() || root.getWidth() == 0 || limit <= 0) {
            finish(f, done);
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            // What is really on screen, whatever draws it and whether its bitmaps live on the GPU.
            final Bitmap strip = Bitmap.createBitmap(root.getWidth(), limit, Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(window, new Rect(0, 0, root.getWidth(), limit), strip,
                        new PixelCopy.OnPixelCopyFinishedListener() {
                            @Override public void onPixelCopyFinished(int result) {
                                pickAvatar(squares, result == PixelCopy.SUCCESS ? strip : null, dp, f);
                                finish(f, done);
                            }
                        }, new Handler(Looper.getMainLooper()));
                return;
            } catch (RuntimeException e) {
                f.report.append("; pixelcopy: ").append(e.getMessage());
            }
        }
        pickAvatar(squares, null, dp, f);
        finish(f, done);
    }

    private static void finish(Found f, Done done) {
        f.report.append("; name: ").append(f.name == null ? "-" : f.name)
                .append("; avatar: ").append(f.avatar == null ? "-" : f.avatar.getWidth() + "px")
                .append("; streak: ").append(f.streak < 0 ? "-" : String.valueOf(f.streak));
        done.found(f);
    }

    static void collect(View v, int limit, float dp, List<TextView> texts, List<View> squares) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.1f) return;
        int[] at = new int[2];
        v.getLocationInWindow(at);
        if (at[1] >= limit || v.getWidth() == 0 || v.getHeight() == 0) return;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), limit, dp, texts, squares);
            return;
        }
        if (v instanceof TextView) {
            if (!(v instanceof EditText)) texts.add((TextView) v);
            return;
        }
        float w = v.getWidth(), h = v.getHeight();
        float ratio = w / h;
        if (ratio > 0.8f && ratio < 1.25f && w >= 26 * dp && w <= 96 * dp && at[1] + h <= limit + 8 * dp) {
            squares.add(v);
        }
    }

    /** The friend's name in a chat header: the biggest text with letters in it. */
    static TextView nameView(List<TextView> texts) {
        TextView best = null;
        for (TextView t : texts) {
            CharSequence cs = t.getText();
            if (cs == null) continue;
            String s = cs.toString().trim();
            if (s.isEmpty() || s.length() > 60 || DIGITS.matcher(s).matches() || !hasLetter(s)) continue;
            if (best == null || t.getTextSize() > best.getTextSize()) best = t;
        }
        return best;
    }

    private static void readTexts(List<TextView> texts, Found f) {
        TextView best = null;
        long digitsOnly = -1;
        int digitViews = 0;
        for (TextView t : texts) {
            CharSequence cs = t.getText();
            if (cs == null) continue;
            String s = cs.toString().trim();
            if (s.isEmpty() || s.length() > 60) continue;
            Matcher fire = FIRE.matcher(s);
            if (fire.find()) f.streak = parse(fire.group(1));
            if (DIGITS.matcher(s).matches()) {
                digitViews++;
                digitsOnly = parse(s);
                continue;
            }
            if (!hasLetter(s)) continue;
            if (best == null || t.getTextSize() > best.getTextSize()) best = t;
        }
        if (f.streak < 0 && digitViews == 1) f.streak = digitsOnly;
        if (best != null) {
            String name = best.getText().toString();
            int fire = name.indexOf("🔥");
            if (fire >= 0) name = name.substring(0, fire);
            name = name.trim();
            if (!name.isEmpty()) f.name = name;
        }
    }

    private static void pickAvatar(List<View> squares, Bitmap strip, float dp, Found f) {
        View best = null;
        Bitmap bestPicture = null;
        float bestScore = 0;
        int[] at = new int[2];
        for (View v : squares) {
            Bitmap picture = null;
            if (strip != null) {
                v.getLocationInWindow(at);
                Rect r = new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
                if (!r.intersect(0, 0, strip.getWidth(), strip.getHeight()) || r.width() < 8 || r.height() < 8) continue;
                picture = Bitmap.createBitmap(strip, r.left, r.top, r.width(), r.height());
            } else {
                picture = drawView(v);
                if (picture == null) continue;
            }
            float score = Looks.photoScore(picture) + (hintsAvatar(v) ? 0.3f : 0f);
            if (score > bestScore) {
                bestScore = score;
                best = v;
                bestPicture = picture;
            }
        }
        f.report.append("; squares: ").append(squares.size()).append(String.format(Locale.ROOT, " best %.2f", bestScore));
        if (best == null || bestScore < 0.25f) return;
        Bitmap raw = best instanceof ImageView ? biggestBitmap(((ImageView) best).getDrawable()) : null;
        if (raw != null && Math.min(raw.getWidth(), raw.getHeight()) >= 0.9f * Math.min(best.getWidth(), best.getHeight())
                && raw.getWidth() < raw.getHeight() * 1.25f && raw.getHeight() < raw.getWidth() * 1.25f) {
            f.avatar = Media.square(raw, 720);
        } else {
            f.avatar = Media.square(bestPicture, 720);
        }
    }

    private static boolean hintsAvatar(View v) {
        if (v.getClass().getName().toLowerCase(Locale.ROOT).contains("avatar")) return true;
        if (v.getId() == View.NO_ID) return false;
        try {
            return v.getResources().getResourceEntryName(v.getId()).toLowerCase(Locale.ROOT).contains("avatar");
        } catch (Resources.NotFoundException e) {
            return false;
        }
    }

    private static Bitmap drawView(View v) {
        try {
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        } catch (RuntimeException e) {
            return null; // e.g. a hardware bitmap that a software canvas cannot draw
        }
    }

    /**
     * The largest bitmap behind a drawable, for a sharper avatar than the on-screen pixels.
     * Image libraries wrap their bitmaps in their own drawables; those are searched by field
     * type, never by name, so renaming does not matter.
     */
    static Bitmap biggestBitmap(Drawable d) {
        return bigger(null, search(d, 0, new IdentityHashMap<Object, Boolean>()));
    }

    private static Bitmap search(Object o, int depth, Map<Object, Boolean> seen) {
        if (o == null || depth > 6 || seen.put(o, Boolean.TRUE) != null) return null;
        if (o instanceof Bitmap) return (Bitmap) o;
        if (!(o instanceof Drawable)) return null;
        Bitmap best = null;
        if (o instanceof BitmapDrawable) best = ((BitmapDrawable) o).getBitmap();
        if (o instanceof LayerDrawable) {
            LayerDrawable l = (LayerDrawable) o;
            for (int i = 0; i < l.getNumberOfLayers(); i++) best = bigger(best, search(l.getDrawable(i), depth + 1, seen));
        }
        if (Build.VERSION.SDK_INT >= 23 && o instanceof DrawableWrapper) {
            best = bigger(best, search(((DrawableWrapper) o).getDrawable(), depth + 1, seen));
        }
        for (Class<?> k = o.getClass(); k != null && k != Drawable.class && !k.getName().startsWith("android."); k = k.getSuperclass()) {
            Field[] fields;
            try {
                fields = k.getDeclaredFields();
            } catch (Throwable t) {
                break;
            }
            for (Field field : fields) {
                Class<?> type = field.getType();
                boolean single = Drawable.class.isAssignableFrom(type) || type == Bitmap.class;
                boolean many = type == Drawable[].class;
                if (!single && !many) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(o);
                    if (single) {
                        best = bigger(best, search(value, depth + 1, seen));
                    } else if (value != null) {
                        for (Drawable each : (Drawable[]) value) best = bigger(best, search(each, depth + 1, seen));
                    }
                } catch (Throwable ignored) {
                    // a field we may not read
                }
            }
        }
        return best;
    }

    private static Bitmap bigger(Bitmap a, Bitmap b) {
        if (b == null || b.isRecycled()) return a;
        if (a == null || a.isRecycled()) return b;
        return (long) b.getWidth() * b.getHeight() > (long) a.getWidth() * a.getHeight() ? b : a;
    }

    private static boolean hasLetter(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static long parse(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private ChatScraper() {}
}
