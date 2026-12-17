package io.github.shizhenio.zonenan;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.*;
import java.util.*;

final class Widgets {
    static final int[] ROW = {R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5};
    static final int[] START = {
        R.id.start0, R.id.start1, R.id.start2, R.id.start3, R.id.start4, R.id.start5
    };
    static final int[] NAME = {
        R.id.title0, R.id.title1, R.id.title2, R.id.title3, R.id.title4, R.id.title5
    };
    static final int[] ROOM = {
        R.id.room0, R.id.room1, R.id.room2, R.id.room3, R.id.room4, R.id.room5
    };
    static final int[] BAR = {R.id.bar0, R.id.bar1, R.id.bar2, R.id.bar3, R.id.bar4, R.id.bar5};
    static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    static final int[] TINT = {
        0xff426cf1, 0xff029893, 0xff975ddc, 0xffeb7943, 0xff437db1, 0xffd8578d, 0xff649f35
    };

    static ComponentName component(Context c, boolean small) {
        return new ComponentName(c, small ? NextWidget.class : TodayWidget.class);
    }

    static int[] ids(Context c, boolean small) {
        return AppWidgetManager.getInstance(c).getAppWidgetIds(component(c, small));
    }

    static PendingIntent broadcast(Context c, int id, String op) {
        return PendingIntent.getBroadcast(
                c,
                id,
                new Intent(c, Tick.class)
                        .setAction("io.github.shizhenio.zonenan." + op)
                        .putExtra("id", id),
                FLAGS);
    }

    static PendingIntent open(Context c, int id, LocalDate d) {
        Intent i =
                new Intent(c, MainActivity.class)
                        .setAction("io.github.shizhenio.zonenan.DATE")
                        .putExtra("day", d.toString())
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, id, i, FLAGS);
    }

    static PendingIntent syncPage(Context c, int id) {
        Intent open =
                new Intent(c, MainActivity.class)
                        .setAction("io.github.shizhenio.zonenan.SYNC")
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, id, open, FLAGS);
    }

    static void put(RemoteViews v, int id, CharSequence s) {
        v.setTextViewText(id, s);
    }

    static void show(RemoteViews v, int id, boolean visible) {
        v.setViewVisibility(id, visible ? View.VISIBLE : View.GONE);
    }

    static void font(RemoteViews v, int id, int size) {
        v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, size);
    }

    static void change(Context c, int id) {
        for (int owned : ids(c, false))
            if (owned == id) {
                SharedPreferences f = Vault.prefs(c);
                String key = "tomorrow." + id, day = Plan.today().toString();
                f.edit().putString(key, day.equals(f.getString(key, "")) ? "" : day).apply();
                return;
            }
    }

    static RemoteViews make(
            Context c,
            Plan p,
            boolean small,
            int id,
            int w,
            int h,
            LocalDateTime now,
            boolean preview) {
        LocalDate today = now.toLocalDate();
        boolean tomorrow =
                !small
                        && !preview
                        && Vault.prefs(c).getString("tomorrow." + id, "").equals(today.toString());
        LocalDate date = tomorrow ? today.plusDays(1) : today;
        RemoteViews v =
                new RemoteViews(c.getPackageName(), small ? R.layout.upcoming : R.layout.today);
        float scale = c.getResources().getConfiguration().fontScale;
        Plan.Slot next = p == null ? null : p.next(now);
        if (small) {
            boolean live = next != null && next.active(now);
            String label = live ? "正在上课" : "下一节课";
            if (next != null) {
                date = next.date;
                if (!today.equals(date))
                    label = Plan.relative(date, today) + (w < 131 ? "有课" : "  ·  下节课");
            }
            if (!preview && !live && !CampusJob.notice(c).isEmpty()) label = CampusJob.notice(c);
            put(v, R.id.w_chip, label);
            put(
                    v,
                    R.id.w_time,
                    next == null ? (p == null ? "课表" : "休息") : next.start.format(Plan.CLOCK));
            put(v, R.id.w_name, next != null ? next.name : p == null ? "登录查课" : "暂无后续课程");
            put(v, R.id.w_room, next != null ? next.where() : p == null ? "ZoneNaN" : "查看周课表");
            boolean tall = h >= 188 && scale < 1.5f;
            show(v, R.id.w_building, tall);
            show(v, R.id.w_detail, tall && next != null);
            v.setBoolean(R.id.w_name, "setSingleLine", !tall);
            v.setInt(R.id.w_name, "setMaxLines", tall ? 2 : 1);
            if (tall && next != null) {
                put(
                        v,
                        R.id.w_detail,
                        (w >= 165 && scale <= 1.05f ? next.sections() + "  ·  " : "")
                                + next.end.format(Plan.CLOCK)
                                + " 下课");
                font(v, R.id.w_name, 16);
            }
            if (w < 146 || h < 115 || scale > 1.25f) {
                font(v, R.id.w_chip, 11);
                font(v, R.id.w_room, 11);
                font(v, R.id.w_name, 13);
                font(v, R.id.w_detail, 10);
            }
        } else {
            List<Plan.Slot> active = p == null ? Collections.emptyList() : p.on(date, false);
            int n = active.size();
            boolean full = h >= 183 && scale < 1.35f;
            boolean footer = full && (h >= 220 || n <= 2);
            int cap =
                    Math.max(
                            1,
                            Math.min(
                                    6,
                                    (int)
                                            ((h - 54 - (footer ? 40 : 0))
                                                    / Math.max(24, 21 * scale))));
            if (w < 252 || scale > 1.25f) {
                font(v, R.id.w_day, 14);
                font(v, R.id.w_sub, 11);
            }
            int skip = 0;
            if (!tomorrow) while (skip < n && !active.get(skip).end.isAfter(now)) skip++;
            int start = Math.min(skip, Math.max(0, n - cap));
            String summary = date.format(Plan.MD) + " " + Plan.day(date);
            if (n > cap)
                summary =
                        skip == n ? "已结束 · " + n + " 次课" : "共 " + n + " 次 · 余 " + (n - skip) + " 次";
            else if (n > 0 && w >= 286) summary += "  ·  " + (skip == n ? "已结束" : n + " 次课");
            put(v, R.id.w_day, tomorrow ? "明日课表" : "今日课表");
            String notice = preview ? "" : CampusJob.notice(c);
            boolean attention = !notice.isEmpty();
            boolean openSync = attention || !CampusJob.linked(c);
            String stamp = "";
            if (!preview && !attention && p != null && p.known(date) && p.fromSchool) {
                String latest = p.stamps[p.week(date) - 1];
                if (latest.length() == 16 && latest.startsWith(today.toString()))
                    stamp = latest.substring(11);
            }
            if (!stamp.isEmpty() && w >= 300 && scale <= 1.18f)
                summary = date.format(Plan.MD) + " " + Plan.day(date) + " · " + stamp + " 同步";
            if (!preview && SchoolSync.refreshing()) summary = "正在同步…";
            put(v, R.id.w_sub, attention ? notice : summary);
            v.setImageViewResource(R.id.w_next, tomorrow ? R.drawable.back : R.drawable.forward);
            v.setContentDescription(R.id.w_next, tomorrow ? "回到今天" : "查看明天");
            if (!preview) {
                v.setOnClickPendingIntent(R.id.w_next, broadcast(c, id, "FLIP"));
                v.setOnClickPendingIntent(
                        R.id.w_sync, openSync ? syncPage(c, id) : broadcast(c, id, "REFRESH"));
                v.setContentDescription(
                        R.id.w_sync,
                        openSync ? "打开学校同步" : stamp.isEmpty() ? "刷新学校课表" : "刷新学校课表，最近同步 " + stamp);
            }
            show(v, R.id.w_empty, n == 0);
            show(v, R.id.w_hint, footer && n > 0);
            boolean subline =
                    full && (h - 54 - (footer ? 40 : 0)) / Math.max(1, Math.min(n, cap)) >= 54;
            if (footer && n > 0) {
                int stopped = p.on(date, true).size() - n;
                Plan.Slot later = p.next(date.plusDays(1).atStartOfDay());
                String extra =
                        stopped > 0
                                ? "另有 " + stopped + " 次停课，点此核对当天安排"
                                : later == null
                                        ? "已是本学期最后一天有课的日子"
                                        : Plan.relative(later.date, date)
                                                + "  "
                                                + later.start.format(Plan.CLOCK)
                                                + "   "
                                                + later.name;
                if (tomorrow && stopped == 0)
                    extra =
                            p.mode()
                                    + "    ·    "
                                    + p.weekLabel(date)
                                    + "    ·    "
                                    + p.count(p.week(date))
                                    + " 次课";
                put(v, R.id.w_hint, extra);
            }
            if (n == 0) {
                boolean paused = p != null && !p.on(date, true).isEmpty();
                String blank = paused ? "当天课程已停课" : (tomorrow ? "明天没有课" : "今天没有课");
                Plan.Slot later = p == null ? null : p.next(date.plusDays(1).atStartOfDay());
                if (later != null)
                    blank +=
                            "\n下次 "
                                    + later.date.format(Plan.MD)
                                    + " "
                                    + later.start.format(Plan.CLOCK)
                                    + "  "
                                    + later.name;
                put(v, R.id.w_empty, p == null ? "点此登录学校同步课表" : blank);
            }
            for (int i = 0; i < 6; i++) {
                boolean visible = i < cap && i + start < n;
                show(v, ROW[i], visible);
                if (!visible) {
                    put(v, NAME[i], "");
                    put(v, START[i], "");
                    put(v, ROOM[i], "");
                    continue;
                }
                Plan.Slot s = active.get(start + i);
                boolean ended = !s.end.isAfter(now), live = s.active(now);
                put(v, START[i], s.start.format(Plan.CLOCK));
                put(v, NAME[i], s.name);
                put(v, ROOM[i], s.room.isEmpty() ? "待定" : s.room);
                v.setBoolean(NAME[i], "setSingleLine", !subline);
                v.setInt(NAME[i], "setMaxLines", subline ? 2 : 1);
                if (subline) {
                    String sub =
                            s.sections()
                                    + "  ·  "
                                    + (live
                                            ? "上课中"
                                            : ended ? "已结束" : s.end.format(Plan.CLOCK) + " 下课");
                    android.text.SpannableString txt =
                            new android.text.SpannableString(s.name + "\n" + sub);
                    txt.setSpan(
                            new android.text.style.RelativeSizeSpan(.77f),
                            s.name.length() + 1,
                            txt.length(),
                            33);
                    txt.setSpan(
                            new android.text.style.ForegroundColorSpan(0xff6882aa),
                            s.name.length() + 1,
                            txt.length(),
                            33);
                    put(v, NAME[i], txt);
                    font(v, NAME[i], 15);
                    font(v, ROOM[i], 13);
                }
                v.setInt(BAR[i], "setColorFilter", ended ? 0xffcbd5e6 : TINT[s.tint]);
                v.setTextColor(NAME[i], ended ? 0xff7c8ba5 : live ? 0xff2856d1 : 0xff142948);
                v.setTextColor(START[i], live ? 0xff2a5ed9 : 0xff516586);
                if (w < 260 || scale > 1.22f) {
                    font(v, NAME[i], 12);
                    font(v, ROOM[i], 11);
                    font(v, START[i], 11);
                }
            }
        }
        if (!preview) v.setOnClickPendingIntent(R.id.surface, open(c, id, date));
        return v;
    }

    static void refresh(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        int[] wide = ids(c, false), small = ids(c, true), weekly = Weekly.instances(c);
        AlarmManager alarms = c.getSystemService(AlarmManager.class);
        PendingIntent wake = broadcast(c, 0, "TICK");
        if (wide.length + small.length + weekly.length == 0) {
            if (alarms != null) alarms.cancel(wake);
            return;
        }
        Plan p = null;
        try {
            p = Vault.load(c);
        } catch (Exception ignored) {
        }
        LocalDateTime now = Plan.now();
        for (boolean compact : new boolean[] {false, true}) {
            for (int id : compact ? small : wide) {
                Bundle b = manager.getAppWidgetOptions(id);
                int w = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, compact ? 145 : 310);
                int h = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 146);
                int lo = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
                if (c.getResources().getConfiguration().orientation
                        == android.content.res.Configuration.ORIENTATION_LANDSCAPE) h = lo;
                try {
                    manager.updateAppWidget(id, make(c, p, compact, id, w, h, now, false));
                } catch (IllegalArgumentException ignored) {
                } // Host may have removed the instance.
            }
        }
        for (int id : weekly) {
            Bundle b = manager.getAppWidgetOptions(id);
            int w = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320);
            int h = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 340);
            if (c.getResources().getConfiguration().orientation
                    == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                h = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h);
            try {
                manager.updateAppWidget(id, Weekly.layout(c, p, id, w, h, false));
            } catch (IllegalArgumentException ignored) {
            }
        }
        LocalDateTime when = now.toLocalDate().plusDays(1).atStartOfDay();
        if (p != null)
            for (Plan.Slot s : p.on(now.toLocalDate(), false)) {
                if (s.start.isAfter(now) && s.start.isBefore(when)) when = s.start;
                if (s.end.isAfter(now) && s.end.isBefore(when)) when = s.end;
            }
        if (alarms != null)
            alarms.set(
                    AlarmManager.RTC,
                    when.plusSeconds(1).atZone(Plan.ZONE).toInstant().toEpochMilli(),
                    wake);
    }
}
