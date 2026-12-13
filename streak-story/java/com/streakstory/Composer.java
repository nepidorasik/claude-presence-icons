package com.streakstory;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** The editor: a live preview of the card and the fields that change it. */
final class Composer {
    private static final long MAX_DAYS = 999_999_999L;

    private final Activity a;
    private final StreakStory plugin;
    private final Host host;
    private final SharedPreferences prefs;
    private final File dir;
    private final ChatScraper.Found chat;
    private final StreakCard card = new StreakCard();
    private final float dp;

    private Context themed;
    private AlertDialog dialog;
    private ImageView preview, meView, friendView;
    private EditText daysEdit, meEdit, friendEdit, messagesEdit, friendDaysEdit;

    private final Runnable redraw = new Runnable() {
        @Override public void run() {
            if (preview == null) return;
            preview.setImageBitmap(card.render(preview.getLayoutParams().width));
        }
    };

    private Composer(Activity a, StreakStory plugin, ChatScraper.Found chat) {
        this.a = a;
        this.plugin = plugin;
        this.host = plugin.host;
        this.prefs = plugin.prefs();
        this.dir = new File(a.getFilesDir(), "plugin-streak-story");
        this.chat = chat;
        this.dp = a.getResources().getDisplayMetrics().density;
    }

    static Composer open(Activity a, StreakStory plugin, ChatScraper.Found chat) {
        Composer c = new Composer(a, plugin, chat);
        c.load();
        c.show();
        return c;
    }

    static int dialogTheme(Activity a) {
        boolean night = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return night ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
    }

    void dismiss() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    /** What was used last time, then whatever the open chat shows. */
    private void load() {
        card.me = prefs.getString("me", "");
        card.friend = prefs.getString("friend", "");
        card.days = prefs.getLong("days", 100);
        card.messages = prefs.getLong("messages", -1);
        card.friendDays = prefs.getLong("friend_days", -1);
        card.art = TikTokArt.find(a);
        if (card.art == null) host.log("TikTok's streak story artwork is not on this phone yet; drawing the card by hand");
        card.meAvatar = Media.read(new File(dir, "me.png"));
        card.friendAvatar = Media.read(new File(dir, "friend.png"));
        if (chat == null) return;
        if (chat.name != null && !chat.name.equals(card.friend)) {
            card.friend = chat.name;
            card.friendAvatar = null; // someone else's photo from last time
        }
        if (chat.avatar != null) card.friendAvatar = chat.avatar;
        if (chat.streak > 0) card.days = chat.streak;
    }

    private void show() {
        AlertDialog.Builder b = new AlertDialog.Builder(a, dialogTheme(a));
        themed = b.getContext();
        b.setTitle(T.TITLE)
                .setView(content())
                .setPositiveButton(T.POST, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        publish(true);
                    }
                })
                .setNeutralButton(T.SAVE, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        publish(false);
                    }
                })
                .setNegativeButton(T.CLOSE, null);
        dialog = b.create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                host.main.removeCallbacks(redraw);
                remember();
            }
        });
        dialog.show();
        redraw.run();
    }

    private View content() {
        LinearLayout col = new LinearLayout(themed);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = px(20);
        col.setPadding(pad, px(8), pad, px(4));

        preview = new ImageView(themed);
        int pw = px(176);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(pw, Math.round(pw * 16f / 9f));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = px(16);
        preview.setLayoutParams(lp);
        preview.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(14));
            }
        });
        preview.setClipToOutline(true);
        col.addView(preview);

        LinearLayout faces = new LinearLayout(themed);
        faces.setGravity(Gravity.CENTER);
        meView = new ImageView(themed);
        friendView = new ImageView(themed);
        faces.addView(face(meView, T.ME, true));
        faces.addView(face(friendView, T.FRIEND, false));
        col.addView(faces);
        drawFaces();

        col.addView(label(T.DAYS));
        LinearLayout row = new LinearLayout(themed);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Button minus = button("−");
        Button plus = button("+");
        daysEdit = new EditText(themed);
        daysEdit.setInputType(InputType.TYPE_CLASS_NUMBER);
        daysEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(9)});
        daysEdit.setGravity(Gravity.CENTER);
        daysEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        daysEdit.setText(String.valueOf(card.days));
        row.addView(minus, new LinearLayout.LayoutParams(px(52), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(daysEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(plus, new LinearLayout.LayoutParams(px(52), ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(row);
        minus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setDays(card.days - 1);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setDays(card.days + 1);
            }
        });
        daysEdit.addTextChangedListener(new Changed() {
            @Override public void afterTextChanged(Editable s) {
                long n = 0;
                try {
                    if (s.length() > 0) n = Long.parseLong(s.toString());
                } catch (NumberFormatException ignored) {
                    // digits only, nine at most
                }
                card.days = Math.min(MAX_DAYS, Math.max(0, n));
                later();
            }
        });

        // TikTok's story names only the friend, by nickname, and has no counters.
        boolean tikTok = card.art != null;
        meEdit = field(T.MY_NAME, card.me);
        friendEdit = field(tikTok ? T.FRIEND_NICK : T.FRIEND_NAME, card.friend);
        if (!tikTok) col.addView(meEdit);
        col.addView(friendEdit);
        meEdit.addTextChangedListener(new Changed() {
            @Override public void afterTextChanged(Editable s) {
                card.me = s.toString();
                drawFaces();
                later();
            }
        });
        friendEdit.addTextChangedListener(new Changed() {
            @Override public void afterTextChanged(Editable s) {
                card.friend = s.toString();
                drawFaces();
                later();
            }
        });

        messagesEdit = count(T.MESSAGES, card.messages);
        friendDaysEdit = count(T.FRIEND_DAYS, card.friendDays);
        if (!tikTok) {
            col.addView(messagesEdit);
            col.addView(friendDaysEdit);
        }
        messagesEdit.addTextChangedListener(new Changed() {
            @Override public void afterTextChanged(Editable s) {
                card.messages = optional(s);
                later();
            }
        });
        friendDaysEdit.addTextChangedListener(new Changed() {
            @Override public void afterTextChanged(Editable s) {
                card.friendDays = optional(s);
                later();
            }
        });

        TextView hint = label(T.TAP_AVATAR);
        hint.setAlpha(0.7f);
        col.addView(hint);

        TextView screens = label(T.SCREENS);
        screens.setTextColor(0xFFFE2C55);
        screens.setPadding(0, px(10), 0, px(10));
        screens.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                plugin.chooseChatScreen(a);
            }
        });
        col.addView(screens);

        TextView dump = label(T.DUMP_LINK);
        dump.setTextColor(0xFFFE2C55);
        dump.setPadding(0, 0, 0, px(10));
        dump.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dump.run(a, host);
            }
        });
        col.addView(dump);

        ScrollView scroll = new ScrollView(themed);
        scroll.addView(col);
        return scroll;
    }

    private View face(ImageView img, String caption, final boolean me) {
        LinearLayout cell = new LinearLayout(themed);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(px(14), 0, px(14), px(4));
        cell.addView(img, new LinearLayout.LayoutParams(px(64), px(64)));
        TextView t = label(caption);
        t.setGravity(Gravity.CENTER);
        cell.addView(t);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                chooseAvatar(me);
            }
        });
        return cell;
    }

    private void chooseAvatar(final boolean me) {
        final boolean fromChat = !me && chat != null && chat.avatar != null;
        String[] items = fromChat
                ? new String[]{T.FROM_GALLERY, T.FROM_CHAT, T.REMOVE}
                : new String[]{T.FROM_GALLERY, T.REMOVE};
        new AlertDialog.Builder(a, dialogTheme(a))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            GalleryPicker.open(a, host, new GalleryPicker.Picked() {
                                @Override public void picked(Bitmap square) {
                                    setAvatar(me, square);
                                }
                            });
                        } else if (fromChat && which == 1) {
                            setAvatar(false, chat.avatar);
                        } else {
                            setAvatar(me, null);
                        }
                    }
                })
                .show();
    }

    private void setAvatar(boolean me, Bitmap b) {
        if (me) card.meAvatar = b; else card.friendAvatar = b;
        drawFaces();
        later();
    }

    private void setDays(long n) {
        card.days = Math.min(MAX_DAYS, Math.max(0, n));
        daysEdit.setText(String.valueOf(card.days));
        daysEdit.setSelection(daysEdit.length());
    }

    private void drawFaces() {
        if (meView == null) return;
        meView.setImageBitmap(StreakCard.badge(card.meAvatar, card.me, true, px(64)));
        friendView.setImageBitmap(StreakCard.badge(card.friendAvatar, card.friend, false, px(64)));
    }

    private void later() {
        host.main.removeCallbacks(redraw);
        host.main.postDelayed(redraw, 120);
    }

    /** Remembers names, days and photos for next time. */
    private void remember() {
        prefs.edit()
                .putString("me", card.me)
                .putString("friend", card.friend)
                .putLong("days", card.days)
                .putLong("messages", card.messages)
                .putLong("friend_days", card.friendDays)
                .apply();
        final Bitmap me = card.meAvatar, friend = card.friendAvatar;
        host.away("remember", new Runnable() {
            @Override public void run() {
                File m = new File(dir, "me.png"), f = new File(dir, "friend.png");
                if (me != null) Media.store(m, me); else m.delete();
                if (friend != null) Media.store(f, friend); else f.delete();
            }
        });
    }

    private void publish(final boolean openInTikTok) {
        if (Build.VERSION.SDK_INT < 29 && Build.VERSION.SDK_INT >= 23
                && a.checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE"}, 0x5372);
            Toast.makeText(a, T.ALLOW_PHOTOS, Toast.LENGTH_LONG).show();
            return;
        }
        final StreakCard snapshot = card.copy();
        host.away("saving", new Runnable() {
            @Override public void run() {
                final Uri saved;
                try {
                    saved = Media.save(a, snapshot.render(StreakCard.W),
                            "streak_" + snapshot.days + "_" + System.currentTimeMillis() + ".jpg");
                } catch (Exception e) {
                    host.log("saving: " + e);
                    host.toast(T.SAVE_FAILED);
                    return;
                }
                host.onMain(new Runnable() {
                    @Override public void run() {
                        if (!openInTikTok) {
                            Toast.makeText(a, T.SAVED, Toast.LENGTH_LONG).show();
                        } else if (a.isFinishing() || !Media.openInTikTok(a, saved)) {
                            host.showWindow(T.POST_BY_HAND_TITLE, T.POST_BY_HAND);
                        }
                    }
                });
            }
        });
    }

    // ---------------------------------------------------------------------------------------

    private TextView label(String text) {
        TextView t = new TextView(themed);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(0, px(8), 0, 0);
        return t;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(themed);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        e.setText(value);
        return e;
    }

    /** A number field that may stay empty; empty is -1, "not on the card". */
    private EditText count(String hint, long value) {
        EditText e = new EditText(themed);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        if (value >= 0) e.setText(String.valueOf(value));
        return e;
    }

    private static long optional(Editable s) {
        if (s.length() == 0) return -1;
        try {
            return Math.min(9_999_999_999L, Long.parseLong(s.toString()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private Button button(String text) {
        Button b = new Button(themed);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        return b;
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private abstract static class Changed implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
    }
}
