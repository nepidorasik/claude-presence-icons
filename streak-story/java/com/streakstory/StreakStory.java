package com.streakstory;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.widget.Toast;

import com.ss.android.ugc.aweme.ttp.plugin.Plugin;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A streak story with any number of days.
 *
 * TikTok offers a streak story only on its own milestones (3, 10, 30, 100... days) and builds
 * it inside its obfuscated code, which a plugin cannot call or hook. So this plugin draws the
 * same kind of picture itself and hands it to TikTok's own upload screen.
 *
 * Two ways in: the "Streak story" row on the mod's Plugins page, and a floating 🔥 button on
 * an open chat, which also takes the friend's name, avatar and current streak off the screen.
 */
public final class StreakStory extends Plugin {
    private static volatile StreakStory current;
    private static boolean rowAdded;

    Host host;
    private Context app;
    private SharedPreferences prefs;
    private Composer composer;
    private final List<String> screens = new ArrayList<String>();
    private boolean hookFailed;

    @Override
    public void onStart(Context context) {
        app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        host = Host.attach(this, app);
        current = this;
        host.log("streak.story started");
        synchronized (StreakStory.class) {
            if (rowAdded) return; // the row outlives a switch off and on, until TikTok restarts
            rowAdded = true;
        }
        final Context appContext = app;
        host.addSettingsRow(T.ROW_TITLE, T.ROW_DETAIL, new Runnable() {
            @Override public void run() {
                StreakStory p = current;
                if (p == null) {
                    Toast.makeText(appContext, T.DISABLED, Toast.LENGTH_SHORT).show();
                } else {
                    p.openFromSettings();
                }
            }
        });
    }

    @Override
    public void onActivityResumed(Activity activity) {
        if (hookFailed) return;
        try {
            String name = activity.getClass().getName();
            remember(name);
            boolean chatScreen = isChat(name);
            // Every screen is watched: TikTok may open a chat inside its main screen. The button
            // goes in the chat's header; the mod's floating button is the fallback.
            if (!ChatButton.attach(activity, this, chatScreen) && chatScreen) fallbackOffer(activity);
        } catch (Throwable t) {
            // stay quiet on every following screen rather than throw on each
            hookFailed = true;
            host.log("onActivityResumed: " + t);
        }
    }

    @Override
    public void onStop() {
        current = null;
        if (composer != null) composer.dismiss();
        composer = null;
    }

    SharedPreferences prefs() {
        if (prefs == null) prefs = host.prefs();
        return prefs;
    }

    // ---------------------------------------------------------------------------------------

    private void openFromSettings() {
        try {
            Activity a = host.screen();
            if (a != null && !a.isFinishing()) showComposer(a, null);
        } catch (Throwable t) {
            fail("settings", t);
        }
    }

    /** The mod's floating button over the chat, for screens where the header button cannot go. */
    void fallbackOffer(Activity activity) {
        final WeakReference<Activity> chat = new WeakReference<Activity>(activity);
        host.offer(T.OFFER, new Runnable() {
            @Override public void run() {
                Activity a = chat.get();
                if (a != null && !a.isFinishing()) openFromChat(a);
            }
        });
    }

    void openFromChat(final Activity a) {
        try {
            ChatScraper.scan(a, new ChatScraper.Done() {
                @Override public void found(ChatScraper.Found f) {
                    host.log("чат: " + f.report);
                    if (!a.isFinishing()) showComposer(a, f);
                }
            });
        } catch (Throwable t) {
            fail("chat", t);
            showComposer(a, null);
        }
    }

    private void showComposer(Activity a, ChatScraper.Found chat) {
        try {
            if (composer != null) composer.dismiss();
            composer = Composer.open(a, this, chat);
        } catch (Throwable t) {
            fail("editor", t);
        }
    }

    private void fail(String where, Throwable t) {
        host.log(where + ": " + t);
        host.toast(T.FAILED);
    }

    // ---------------------------------------------------------------------------------------
    // Which screen is a chat. TikTok's activity names survive obfuscation (Android looks them
    // up by name), so a name with "chat" in it is a good guess; the user can correct it.

    private static final String YES = "chat_screens", NO = "not_chat_screens";

    private boolean isChat(String name) {
        SharedPreferences p = prefs();
        if (p.getStringSet(YES, emptySet()).contains(name)) return true;
        if (p.getStringSet(NO, emptySet()).contains(name)) return false;
        return looksLikeChat(name);
    }

    static boolean looksLikeChat(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("chatroom") || n.contains("chatactivity") || n.contains("conversationdetail")
                || (n.contains(".im.") && n.contains("chat"));
    }

    private void remember(String name) {
        synchronized (screens) {
            screens.remove(name);
            screens.add(name);
            if (screens.size() > 20) screens.remove(0);
        }
    }

    /** Lists the screens seen lately, newest first; tapping one marks it as a chat or not. */
    void chooseChatScreen(final Activity a) {
        final List<String> names = new ArrayList<String>();
        synchronized (screens) {
            for (int i = screens.size() - 1; i >= 0; i--) {
                if (screens.get(i).equals(a.getClass().getName())) continue; // the settings screen itself
                names.add(screens.get(i));
            }
        }
        if (names.isEmpty()) {
            host.showWindow(T.SCREENS_TITLE, T.SCREENS_EMPTY);
            return;
        }
        String[] items = new String[names.size()];
        for (int i = 0; i < items.length; i++) {
            String n = names.get(i);
            items[i] = n.substring(n.lastIndexOf('.') + 1) + (isChat(n) ? T.CHAT_MARK : "") + "\n" + n;
        }
        new AlertDialog.Builder(a, Composer.dialogTheme(a))
                .setTitle(T.SCREENS_TITLE)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String n = names.get(which);
                        boolean nowChat = !isChat(n);
                        Set<String> yes = new HashSet<String>(prefs().getStringSet(YES, emptySet()));
                        Set<String> no = new HashSet<String>(prefs().getStringSet(NO, emptySet()));
                        if (nowChat) {
                            yes.add(n);
                            no.remove(n);
                        } else {
                            yes.remove(n);
                            no.add(n);
                        }
                        prefs().edit().putStringSet(YES, yes).putStringSet(NO, no).apply();
                        Toast.makeText(a, nowChat ? T.SCREEN_MARKED : T.SCREEN_UNMARKED, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(T.CLOSE, null)
                .show();
    }

    private static Set<String> emptySet() {
        return new HashSet<String>();
    }
}
