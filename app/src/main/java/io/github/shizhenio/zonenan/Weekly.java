package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.Widgets.*;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.*;
import android.text.*;
import android.text.style.*;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.util.*;

final class Weekly {
    static final int[][] CELL = {
        {R.id.cell00, R.id.cell01, R.id.cell02, R.id.cell03, R.id.cell04, R.id.cell05, R.id.cell06},
        {R.id.cell10, R.id.cell11, R.id.cell12, R.id.cell13, R.id.cell14, R.id.cell15, R.id.cell16},
        {R.id.cell20, R.id.cell21, R.id.cell22, R.id.cell23, R.id.cell24, R.id.cell25, R.id.cell26},
        {R.id.cell30, R.id.cell31, R.id.cell32, R.id.cell33, R.id.cell34, R.id.cell35, R.id.cell36},
        {R.id.cell40, R.id.cell41, R.id.cell42, R.id.cell43, R.id.cell44, R.id.cell45, R.id.cell46},
        {R.id.cell50, R.id.cell51, R.id.cell52, R.id.cell53, R.id.cell54, R.id.cell55, R.id.cell56},
        {R.id.cell60, R.id.cell61, R.id.cell62, R.id.cell63, R.id.cell64, R.id.cell65, R.id.cell66}
    };
    static final int[] BANDS = {
        R.id.band0, R.id.band1, R.id.band2, R.id.band3, R.id.band4, R.id.band5, R.id.band6
    };
    static final int[] PERIOD = {
        R.id.period0,
        R.id.period1,
        R.id.period2,
        R.id.period3,
        R.id.period4,
        R.id.period5,
        R.id.period6
    };
    static final int[] BG = {
        R.drawable.cell0,
        R.drawable.cell1,
        R.drawable.cell2,
        R.drawable.cell3,
        R.drawable.cell4,
        R.drawable.cell5,
        R.drawable.cell6
    };

    static ComponentName name(Context c) {
        return new ComponentName(c, WeekWidget.class);
    }

    static int[] instances(Context c) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(name(c));
    }

    static int week(Context c, int id, Plan p) {
        int base = p.boundedWeek(Plan.today());
        SharedPreferences f = Vault.prefs(c);
        if (f.getInt("base." + id, 0) != base) return base;
        return Math.max(1, Math.min(p.weeks, f.getInt("week." + id, base)));
    }

    static void change(Context c, int id, int delta) {
        for (int real : instances(c))
            if (id == real) {
                try {
                    Plan p = Vault.load(c);
                    if (p == null) return;
                    int base = p.boundedWeek(Plan.today());
                    int w =
                            delta == 0
                                    ? base
                                    : Math.min(p.weeks, Math.max(1, week(c, id, p) + delta));
                    Vault.prefs(c)
                            .edit()
                            .putInt("base." + id, base)
                            .putInt("week." + id, w)
                            .apply();
                } catch (Exception ignored) {
                }
                return;
            }
    }

    static PendingIntent view(Context c, int id, int day, LocalDate d) {
        Intent i =
                new Intent(c, MainActivity.class)
                        .setAction(
                                day < 0
                                        ? "io.github.shizhenio.zonenan.WEEK"
                                        : "io.github.shizhenio.zonenan.DATE")
                        .setData(
                                android.net.Uri.parse(
                                        "ztimetable://local/widget/" + id + "/" + day))
                        .putExtra("day", d.toString())
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, id, i, FLAGS);
    }

    static RemoteViews layout(Context c, Plan p, int id, int w, int h, boolean preview) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.weekly);
        LocalDate today = Plan.today();
        int n = p == null ? 1 : week(c, id, p);
        LocalDate start =
                p == null ? today.minusDays(today.getDayOfWeek().getValue() - 1) : p.monday(n);
        boolean tiny = w < 300 || c.getResources().getConfiguration().fontScale > 1.2;
        put(v, R.id.w_week, p == null ? "同步课表" : "第 " + n + " 周");
        put(
                v,
                R.id.w_range,
                p == null
                        ? ""
                        : tiny
                                ? p.count(n) + " 次课"
                                : start.format(Plan.MD)
                                        + " – "
                                        + start.plusDays(6).format(Plan.MD));
        if (!preview && !CampusJob.notice(c).isEmpty()) put(v, R.id.w_range, CampusJob.notice(c));
        if (tiny) {
            font(v, R.id.w_week, 14);
            font(v, R.id.w_range, 11);
            font(v, R.id.w_curr, 11);
        }
        if (!preview) {
            v.setOnClickPendingIntent(
                    R.id.surface, view(c, id, -1, p != null && p.week(today) == n ? today : start));
            v.setOnClickPendingIntent(R.id.w_prev, broadcast(c, id, "PREV"));
            v.setOnClickPendingIntent(R.id.w_curr, broadcast(c, id, "CURRENT"));
            v.setOnClickPendingIntent(R.id.w_next, broadcast(c, id, "NEXT"));
        }
        int rows = 4;
        if (p != null)
            for (Plan.Slot s : p.all())
                if (p.week(s.date) == n) rows = Math.max(rows, (s.b + 1) / 2);
        if (h > 460) rows = 6;
        int bandSize = (h - 82) / rows;
        for (int r = 1; r <= 6; r++) {
            show(v, BANDS[r], r <= rows);
            if (p != null && r <= rows) {
                String label = (r * 2 - 1) + "–" + r * 2;
                if (bandSize > 52) label += "\n" + p.starts[(r - 1) * 2].format(Plan.CLOCK);
                put(v, PERIOD[r], label);
                font(v, PERIOD[r], tiny ? 9 : 10);
            }
        }
        for (int j = 0; j < 7; j++) {
            LocalDate d = start.plusDays(j);
            boolean current = d.equals(today);
            int column = CELL[0][j];
            put(v, column, Plan.DAYS.substring(j, j + 1) + " " + d.getDayOfMonth());
            putColor(
                    v,
                    column,
                    current ? R.drawable.celltoday : R.drawable.cellclear,
                    current ? 0xffffffff : 0xff4b628a);
            PendingIntent action = preview ? null : view(c, id, j, d);
            if (action != null) v.setOnClickPendingIntent(column, action);
            List<Plan.Slot> list = p == null ? Collections.emptyList() : p.on(d, true);
            for (int r = 1; r <= rows; r++) {
                int cell = CELL[r][j];
                Plan.Slot chosen = null;
                int overlap = 0;
                for (Plan.Slot s : list)
                    if (s.a <= 2 * r && s.b >= 2 * r - 1) {
                        if (chosen == null || chosen.stopped) chosen = s;
                        overlap++;
                    }
                if (chosen == null) {
                    put(v, cell, "");
                    v.setContentDescription(
                            cell,
                            p == null
                                    ? "请先同步课表"
                                    : Plan.day(d) + " 第 " + (r * 2 - 1) + " 至 " + (r * 2) + " 节空闲");
                    putColor(
                            v,
                            cell,
                            current ? R.drawable.cellcurrent : R.drawable.cellempty,
                            0xff627594);
                } else {
                    Plan.Slot s = chosen;
                    String note =
                            s.stopped ? "停课" : overlap > 1 ? "另 " + (overlap - 1) + " 次" : s.room;
                    if (bandSize < 42 && !s.stopped) note = "";
                    String title = Plan.fitTitle(s.name);
                    SpannableString label =
                            new SpannableString(title + (note.isEmpty() ? "" : "\n" + note));
                    if (s.stopped)
                        label.setSpan(
                                new StrikethroughSpan(),
                                0,
                                title.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    if (!note.isEmpty())
                        label.setSpan(
                                new RelativeSizeSpan(.85f),
                                title.length() + 1,
                                label.length(),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    put(v, cell, label);
                    putColor(
                            v,
                            cell,
                            s.stopped ? R.drawable.cellstop : BG[s.tint],
                            s.stopped ? 0xff747f97 : Ui.DEEP[s.tint]);
                    v.setContentDescription(
                            cell, Plan.day(d) + " " + s.sections() + " " + s.name + " " + note);
                }
                if (action != null) v.setOnClickPendingIntent(cell, action);
            }
        }
        return v;
    }

    static void putColor(RemoteViews v, int id, int bg, int ink) {
        v.setInt(id, "setBackgroundResource", bg);
        v.setTextColor(id, ink);
    }
}
