package io.github.shizhenio.zonenan;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Keep a single dated summary, never a history of positions or login data. */
final class DutyState {
    static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    static final String STORE = "duty-today";
    final String result, window, when;
    final int days;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    static boolean validWindow(String text) {
        if (text == null
                || !text.matches("(?:[01]\\d|2[0-3]):[0-5]\\d-(?:[01]\\d|2[0-3]):[0-5]\\d"))
            return false;
        return text.substring(0, 5).compareTo(text.substring(6)) < 0;
    }

    static boolean known(String s) {
        return "early".equals(s)
                || "pending".equals(s)
                || "closed".equals(s)
                || "done".equals(s)
                || "unavailable".equals(s)
                || "leave".equals(s)
                || "exempt".equals(s)
                || "confirmed".equals(s)
                || "abnormal".equals(s);
    }

    DutyState(String result, String window, String when, int days) {
        this.result = known(result) ? result : "";
        this.window = validWindow(window) ? window : "";
        this.when = when == null ? "" : when;
        this.days = days >= 0 && days <= 31 ? days : -1;
    }

    static DutyState read(Context c, LocalDate day) {
        SharedPreferences p = prefs(c);
        if (!day.toString().equals(p.getString("date", ""))) return new DutyState("", "", "", -1);
        return new DutyState(
                p.getString("result", ""),
                p.getString("range", ""),
                p.getString("when", ""),
                p.getInt("days", -1));
    }

    static void clear(Context c) {
        prefs(c).edit().clear().apply();
    }

    static boolean save(Context c, LocalDate date, JSONObject value) {
        LocalDateTime now = Plan.now();
        if (!date.equals(now.toLocalDate())) return false;
        String page = value.optString("page", "");
        boolean calendar = "calendar".equals(page);
        if (!calendar && !"duty".equals(page)) return false;
        String incoming = value.optString("result", "");
        String range = value.optString("window", "");
        if (!known(incoming) && (!validWindow(range) || calendar)) return false;
        DutyState old = read(c, date);
        int count = calendar ? value.optInt("days", -1) : -1;
        if (count < 0 || count > date.lengthOfMonth()) count = old.days;
        if (!validWindow(range) || calendar) range = old.window;
        String actual = known(incoming) ? incoming : "";
        if (!calendar && "done".equals(actual) && !"done".equals(old.result)) count = -1;
        if (old.complete() && ("unavailable".equals(actual) || actual.isEmpty())) return false;
        String stamp = now.format(HM);
        if (!actual.equals(old.result)
                || count != old.days
                || !range.equals(old.window)
                || !stamp.equals(old.when)) {
            prefs(c).edit()
                    .putString("date", date.toString())
                    .putString("range", range)
                    .putString("result", actual)
                    .putInt("days", count)
                    .putString("when", stamp)
                    .apply();
            if (new DutyState(actual, range, stamp, count).complete()) DutyReminder.dismiss(c);
        }
        return true;
    }

    boolean complete() {
        return "done".equals(result) || "confirmed".equals(result) || "exempt".equals(result);
    }

    String label(LocalTime clock) {
        switch (result) {
            case "done":
                return "今日已打卡";
            case "confirmed":
                return "学校已代确认";
            case "exempt":
                return "今日无需打卡";
            case "leave":
                return "请假";
            case "abnormal":
                return "记录异常";
            case "closed":
                return "打卡时段已结束";
            case "pending":
            case "early":
                if (!window.isEmpty()) {
                    String time = clock.format(HM);
                    if (time.compareTo(window.substring(0, 5)) < 0) return "未到打卡时间";
                    if (time.compareTo(window.substring(6)) >= 0) return "请核对今日记录";
                }
                return "待打卡";
            case "unavailable":
                return "暂不可打卡";
            default:
                return "今日状态待查询";
        }
    }

    String windowText() {
        return window.isEmpty() ? "请进入学校查看今日安排" : window.replace("-", " – ");
    }
}
