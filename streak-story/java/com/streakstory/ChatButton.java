package com.streakstory;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * A "🔥 Story" button in the header of an open chat, next to TikTok's own icons on the right.
 *
 * It is the plugin's own view, laid over the chat screen (the mod's documentation allows a
 * plugin its own views on an existing screen); TikTok's layout is not touched. Where it goes is
 * read off the screen each time the screen changes: the friend's name is the biggest text at the
 * top, TikTok's icons are the small squares on the right of the same row.
 *
 * TikTok may open a chat inside its main screen rather than as a screen of its own, so every
 * screen is watched and a chat is told by what is on it: a wide message box in the lower part,
 * a name at the top, and one of: a view of TikTok's messaging code (".im."), a box whose hint
 * speaks of a message, or a screen known to be the chat. What it decides is written to the mod's
 * log each time it changes, so a missing button can be explained.
 */
final class ChatButton {
    private static final String TAG = "streak.story.chat-button";

    private final Activity a;
    private final StreakStory plugin;
    private final ViewGroup content;
    private final float dp;
    private LinearLayout chip;
    private int misses;
    private boolean offered, shown;
    private String lastReport;
    private final boolean chatScreen;

    private final Runnable place = new Runnable() {
        @Override public void run() {
            try {
                place();
            } catch (Throwable t) {
                plugin.host.log("chat button: " + t);
            }
        }
    };

    private ChatButton(Activity a, StreakStory plugin, ViewGroup content, boolean chatScreen) {
        this.a = a;
        this.plugin = plugin;
        this.content = content;
        this.chatScreen = chatScreen;
        this.dp = a.getResources().getDisplayMetrics().density;
    }

    /** One button per chat screen; the screens are TikTok's, so they are only weakly held. */
    private static final java.util.Map<Activity, ChatButton> SCREENS = new java.util.WeakHashMap<Activity, ChatButton>();

    /**
     * Watches a screen for a chat and puts the button on it. chatScreen: the screen itself is
     * known to be a chat. Returns false if the screen has no content view to put it on.
     */
    static boolean attach(Activity a, StreakStory plugin, boolean chatScreen) {
        ChatButton existing = SCREENS.get(a);
        if (existing != null) {
            existing.later(150);
            return true;
        }
        View v = a.findViewById(android.R.id.content);
        if (!(v instanceof FrameLayout)) return false;
        ViewGroup content = (ViewGroup) v;
        final ChatButton b = new ChatButton(a, plugin, content, chatScreen);
        SCREENS.put(a, b);
        content.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                b.later(400);
            }
        });
        b.later(300);
        return true;
    }

    private void later(long delay) {
        content.removeCallbacks(place);
        content.postDelayed(place, delay);
    }

    private void place() {
        if (a.isFinishing()) return;
        View root = a.getWindow().getDecorView();
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0 || h == 0) return;
        int limit = (int) Math.min(h * 0.22f, 190 * dp);
        EditText box = messageBox(root, w, h);
        List<TextView> texts = new ArrayList<TextView>();
        List<View> squares = new ArrayList<View>();
        TextView name = null;
        boolean im = false, hint = false;
        if (box != null) {
            ChatScraper.collect(root, limit, dp, texts, squares);
            name = ChatScraper.nameView(texts);
            im = messagingView(root, 0);
            CharSequence h1 = box.getHint();
            hint = h1 != null && saysMessage(h1.toString());
        }
        boolean chat = box != null && name != null && (im || hint || chatScreen);
        report(box, name, im, hint, chat);
        if (!chat) {
            hide();
            // A chat screen still loading, or a page of it without a header: look again a few
            // times, then fall back to the mod's floating button.
            if (chatScreen && !shown) {
                if (++misses < 4) later(400);
                else if (!offered && misses == 4) {
                    offered = true;
                    plugin.fallbackOffer(a);
                }
            }
            return;
        }
        misses = 0;

        int[] at = new int[2], origin = new int[2];
        content.getLocationInWindow(origin);
        name.getLocationInWindow(at);
        float rowTop = at[1], rowBottom = at[1] + name.getHeight();
        float rowCenter = (rowTop + rowBottom) / 2f;
        float nameRight = at[0] + name.getPaddingLeft() + textWidth(name);

        // TikTok's icons on the right of the same row; ours goes just left of them.
        float iconsLeft = w - 12 * dp;
        for (View s : squares) {
            s.getLocationInWindow(at);
            float cx = at[0] + s.getWidth() / 2f, cy = at[1] + s.getHeight() / 2f;
            if (cx > w * 0.55f && Math.abs(cy - rowCenter) < 30 * dp) iconsLeft = Math.min(iconsLeft, at[0] - 6 * dp);
        }

        LinearLayout c = chip();
        TextView label = (TextView) c.getChildAt(1);
        boolean dark = isDark(name.getCurrentTextColor());
        style(c, dark);
        float height = 32 * dp, full = 32 * dp + label.getPaint().measureText(label.getText().toString()) + 10 * dp;
        float x, y;
        if (iconsLeft - full >= nameRight + 10 * dp) {
            label.setVisibility(View.VISIBLE);
            x = iconsLeft - full;
            y = rowCenter - height / 2f;
        } else if (iconsLeft - height >= nameRight + 8 * dp) {
            label.setVisibility(View.GONE);
            x = iconsLeft - height;
            y = rowCenter - height / 2f;
        } else { // no room in the row: just under the header, on the right
            label.setVisibility(View.VISIBLE);
            x = w - full - 12 * dp;
            y = limitBottom(squares, texts, rowBottom) + 6 * dp;
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(height), Gravity.TOP | Gravity.START);
        lp.leftMargin = Math.round(x - origin[0]);
        lp.topMargin = Math.round(y - origin[1]);
        if (c.getParent() == null) {
            content.addView(c, lp);
        } else {
            FrameLayout.LayoutParams old = (FrameLayout.LayoutParams) c.getLayoutParams();
            if (Math.abs(old.leftMargin - lp.leftMargin) > 1 || Math.abs(old.topMargin - lp.topMargin) > 1) {
                c.setLayoutParams(lp);
            }
        }
        c.setVisibility(View.VISIBLE);
        c.bringToFront();
        shown = true;
    }

    private void hide() {
        if (chip != null && chip.getVisibility() != View.GONE) chip.setVisibility(View.GONE);
    }

    /** A wide, visible text box in the lower part of the screen, or null. */
    private static EditText messageBox(View v, int w, int h) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof EditText) {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            return at[1] > h * 0.4f && v.getWidth() > w * 0.4f ? (EditText) v : null;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = messageBox(g.getChildAt(i), w, h);
                if (e != null) return e;
            }
        }
        return null;
    }

    /** A view of TikTok's messaging code on screen (its classes live under ...aweme.im...). */
    private static boolean messagingView(View v, int depth) {
        if (depth > 40 || v.getVisibility() != View.VISIBLE) return false;
        if (v.getClass().getName().contains(".im.")) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (messagingView(g.getChildAt(i), depth + 1)) return true;
        }
        return false;
    }

    /** The box's hint is about writing a message, in the languages TikTok users are likely to use. */
    static boolean saysMessage(String hint) {
        String s = hint.toLowerCase(java.util.Locale.ROOT);
        for (String k : new String[]{"messag", "сообщ", "повідом", "mensaj", "mensag", "nachricht", "mesaj", "messaggio", "wiadomo", "pesan", "tin nhắn", "رسالة"}) {
            if (s.contains(k)) return true;
        }
        return false;
    }

    /** Writes what the screen looks like to the mod's log, once per change. */
    private void report(EditText box, TextView name, boolean im, boolean hint, boolean chat) {
        String screen = a.getClass().getName();
        screen = screen.substring(screen.lastIndexOf('.') + 1);
        String r = (T.RU ? "чат? " : "chat? ") + screen
                + ": box=" + (box == null ? "-" : "\"" + (box.getHint() == null ? "" : box.getHint()) + "\"")
                + " name=" + (name == null ? "-" : "\"" + name.getText() + "\"")
                + " im=" + (im ? "yes" : "no") + " hint=" + (hint ? "yes" : "no")
                + " screen=" + (chatScreen ? "yes" : "no") + " -> " + (chat ? "BUTTON" : "no button");
        if (!r.equals(lastReport)) {
            lastReport = r;
            plugin.host.log(r);
        }
    }

    private static float limitBottom(List<View> squares, List<TextView> texts, float fallback) {
        float bottom = fallback;
        int[] at = new int[2];
        for (View v : squares) {
            v.getLocationInWindow(at);
            bottom = Math.max(bottom, at[1] + v.getHeight());
        }
        for (View v : texts) {
            v.getLocationInWindow(at);
            bottom = Math.max(bottom, at[1] + v.getHeight());
        }
        return bottom;
    }

    private static float textWidth(TextView t) {
        Layout l = t.getLayout();
        if (l != null && l.getLineCount() > 0) {
            float max = 0;
            for (int i = 0; i < l.getLineCount(); i++) max = Math.max(max, l.getLineWidth(i));
            return max;
        }
        CharSequence s = t.getText();
        return s == null ? 0 : t.getPaint().measureText(s.toString());
    }

    private static boolean isDark(int textColour) {
        return Color.red(textColour) * 0.3 + Color.green(textColour) * 0.59 + Color.blue(textColour) * 0.11 > 150;
    }

    private LinearLayout chip() {
        if (chip != null) return chip;
        chip = new LinearLayout(a);
        chip.setTag(TAG);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(6 * dp);
        chip.setPadding(pad, 0, Math.round(10 * dp), 0);
        chip.setMinimumWidth(Math.round(32 * dp));
        chip.setContentDescription(T.CHAT_BUTTON_HINT);

        ImageView icon = new ImageView(a);
        Bitmap streak = streakIcon(a.getResources(), a.getPackageName());
        if (streak != null) icon.setImageBitmap(streak);
        int size = Math.round(20 * dp);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(size, size);
        chip.addView(icon, ip);

        TextView label = new TextView(a);
        label.setText(streak != null ? T.CHAT_BUTTON : "🔥 " + T.CHAT_BUTTON);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setSingleLine(true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = Math.round(4 * dp);
        chip.addView(label, tp);
        if (streak == null) icon.setVisibility(View.GONE);

        chip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                plugin.openFromChat(a);
            }
        });
        return chip;
    }

    private void style(LinearLayout c, boolean dark) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(16 * dp);
        bg.setColor(dark ? 0xFF2F2F33 : 0xFFF1F1F2); // TikTok's light and dark greys
        c.setBackground(bg);
        ((TextView) c.getChildAt(1)).setTextColor(dark ? Color.WHITE : 0xFF161823);
    }

    /** TikTok's own streak icon from its resources, or null to fall back to the emoji. */
    private static Bitmap streakIcon(Resources res, String pkg) {
        for (String name : new String[]{"icon_color_streak_light", "icon_bitmap_streak_light_level_1"}) {
            int id = res.getIdentifier(name, "raw", pkg);
            if (id == 0) continue;
            InputStream in = null;
            try {
                in = res.openRawResource(id);
                Bitmap b = BitmapFactory.decodeStream(in);
                if (b != null) return b;
            } catch (Resources.NotFoundException ignored) {
                // try the next
            } finally {
                if (in != null) try { in.close(); } catch (java.io.IOException ignored) { }
            }
        }
        return null;
    }
}
