package com.streakstory;

import java.util.Locale;

/** Interface and card text, Russian when the phone is in Russian, English otherwise. */
final class T {
    static final boolean RU = "ru".equals(Locale.getDefault().getLanguage());

    static final String ROW_TITLE = RU ? "История о серии" : "Streak story";
    static final String ROW_DETAIL = RU
            ? "Открыть редактор. В чате есть кнопка 🔥"
            : "Open the editor. Chats have a 🔥 button";
    static final String OFFER = RU ? "🔥 История о серии" : "🔥 Streak story";
    static final String CHAT_BUTTON = RU ? "История" : "Story";
    static final String CHAT_BUTTON_HINT = RU ? "Выложить историю с серией" : "Post a streak story";

    static final String TITLE = RU ? "История о серии" : "Streak story";
    static final String DAYS = RU ? "Дней" : "Days";
    static final String ME = RU ? "Ты" : "You";
    static final String FRIEND = RU ? "Друг" : "Friend";
    static final String MY_NAME = RU ? "Твоё имя" : "Your name";
    static final String FRIEND_NAME = RU ? "Имя друга" : "Friend's name";
    static final String FRIEND_NICK = RU ? "Ник друга (будет @ник)" : "Friend's nickname (shown as @nickname)";
    static final String MESSAGES = RU ? "Сообщений — можно не заполнять" : "Messages (optional)";
    static final String FRIEND_DAYS = RU ? "Дней дружбы — можно не заполнять" : "Days as friends (optional)";
    static final String TAP_AVATAR = RU
            ? "Нажми на аватарку, чтобы поменять фото."
            : "Tap an avatar to change the photo.";
    static final String POST = RU ? "Выложить" : "Post";
    static final String SAVE = RU ? "В галерею" : "Save";
    static final String CLOSE = RU ? "Закрыть" : "Close";

    static final String FROM_GALLERY = RU ? "Выбрать из галереи" : "Choose from gallery";
    static final String FROM_CHAT = RU ? "Взять из чата" : "Take from the chat";
    static final String REMOVE = RU ? "Убрать фото" : "Remove photo";
    static final String NO_PHOTOS = RU ? "В галерее нет фото." : "No photos in the gallery.";
    static final String ALLOW_PHOTOS = RU
            ? "Разреши TikTok доступ к фото и нажми ещё раз."
            : "Allow TikTok to access photos, then tap again.";

    static final String SAVED = RU
            ? "Сохранено в галерею: Pictures/Streaks"
            : "Saved to the gallery: Pictures/Streaks";
    static final String SAVE_FAILED = RU ? "Не удалось сохранить картинку" : "Could not save the picture";
    static final String POST_BY_HAND_TITLE = RU ? "Картинка в галерее" : "The picture is in your gallery";
    static final String POST_BY_HAND = RU
            ? "TikTok не открыл её сам. Нажми «+» → «История» → «Загрузить» и выбери её в папке Streaks."
            : "TikTok did not open it by itself. Tap + → Story → Upload and pick it from the Streaks folder.";

    static final String SCREENS = RU ? "Кнопки 🔥 в чате нет?" : "No 🔥 button in chats?";
    static final String SCREENS_TITLE = RU ? "Какой из экранов — чат?" : "Which screen is the chat?";
    static final String SCREENS_EMPTY = RU
            ? "Плагин ещё не видел экранов. Открой переписку и вернись сюда."
            : "The plugin has not seen any screens yet. Open a chat and come back.";
    static final String SCREEN_MARKED = RU
            ? "Готово: кнопка 🔥 будет на этом экране."
            : "Done: the 🔥 button will show on this screen.";
    static final String SCREEN_UNMARKED = RU ? "Экран больше не считается чатом." : "That screen is no longer treated as a chat.";
    static final String CHAT_MARK = RU ? " ← чат" : " ← chat";

    static final String DUMP_LINK = RU ? "Достать оформление серии из TikTok" : "Pull TikTok's streak artwork";
    static final String DUMP_STARTED = RU
            ? "Ищу оформление серии в файлах TikTok — это займёт до минуты"
            : "Looking through TikTok's files for streak artwork, up to a minute";
    static final String DUMP_PROGRESS = RU ? "Оформление серии" : "Streak artwork";
    static final String DUMP_DONE = RU ? "Оформление серии собрано" : "Streak artwork collected";

    static String dumpReport(int files, int texts, int pictures, String zip) {
        if (RU) {
            return "Файлов: " + files + ", картинок: " + pictures + ", текстов про серию: " + texts + ".\n\n"
                    + "Всё в одном архиве: " + zip + "\n"
                    + "Внутри сверху — листы _sheet-1.png… со всеми картинками.\n\n"
                    + "Пришли архив в чат с Claude. Ничего никуда не отправлено: файл лежит только у тебя.";
        }
        return "Files: " + files + ", pictures: " + pictures + ", streak texts: " + texts + ".\n\n"
                + "Everything is in one archive: " + zip + "\n"
                + "At the top inside: contact sheets _sheet-1.png… with every picture.\n\n"
                + "Send the archive to Claude. Nothing was uploaded: the file is only on your phone.";
    }

    static final String DISABLED = RU ? "Плагин выключен" : "The plugin is off";
    static final String FAILED = RU ? "История о серии: ошибка, подробности в журнале мода" : "Streak story failed, see the mod's log";

    /** The Russian word form for n: one ("21 день"), few ("22 дня") or many ("25 дней"). */
    static String plural(long n, String one, String few, String many) {
        long m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return one;
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
        return many;
    }

    static String daysWord(long n) {
        return plural(n, "день", "дня", "дней");
    }

    static String messagesLabel(long n) {
        return RU ? plural(n, "сообщение", "сообщения", "сообщений") : (n == 1 ? "message" : "messages");
    }

    static String friendDaysLabel(long n) {
        return RU ? daysWord(n) + " дружбы" : (n == 1 ? "day as friends" : "days as friends");
    }

    /** 108500 as "108 500" in Russian, "108,500" in English. */
    static String number(long n) {
        return java.text.NumberFormat.getIntegerInstance(RU ? Locale.forLanguageTag("ru") : Locale.US).format(n);
    }

    /** TikTok's story title: a new Streak at 3 days, an upgraded badge from 10 on. */
    static String storyTitle(long days) {
        if (RU) return days < 10 ? "Мы открыли серию" : "Мы улучшили значок серии";
        return days < 10 ? "We've unlocked a Streak" : "We've upgraded our Streak badge";
    }

    /** TikTok's label over the number, one box per line. */
    static String[] ongoingLines() {
        return RU ? new String[]{"Дней общения", "подряд"} : new String[]{"Ongoing", "chat days"};
    }

    /** The words under the number in TikTok's template ("Streak days" in TikTok itself). */
    static String streakDays(long days) {
        return RU ? plural(days, "день серии", "дня серии", "дней серии") : (days == 1 ? "Streak day" : "Streak days");
    }

    /** The line under the big number on the card. */
    static String caption(long days) {
        return RU ? daysWord(days) + " подряд" : "day streak";
    }

    private T() {}
}
