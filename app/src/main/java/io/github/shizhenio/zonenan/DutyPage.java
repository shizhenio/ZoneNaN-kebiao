package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.Ui.*;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class DutyPage {
    private static void open(MainActivity a, int mode) {
        if (AutoDuty.busy(a)) {
            a.toast("自动打卡正在执行，请稍后再查");
            return;
        }
        if (!CheckinActivity.active) a.startActivity(CheckinActivity.launch(a, mode));
    }

    private static void setup(MainActivity a) {
        a.startActivity(new Intent(a, AutoSettingsActivity.class));
    }

    private static void automatic(MainActivity a, LinearLayout body, boolean compact) {
        boolean enabled = AutoDuty.enabled(a), busy = AutoDuty.busy(a);
        boolean fix = enabled && (AutoDuty.missing(a) != null || AutoDuty.needsLogin(a));
        LinearLayout card = a.add(body, a.group(15, compact ? 10 : 13));
        LinearLayout top = a.add(card, a.line());
        a.add(top, a.icon("clock", BLUE, 21), 23, 24);
        a.gap(top, 8);
        TextView label = a.add(top, a.one("定时自动打卡", 16, INK, true), 0, WRAP, 1);
        a.tap(label, 12, () -> setup(a));
        Switch toggle = a.add(top, new Switch(a), WRAP, 42);
        toggle.setContentDescription("定时自动打卡开关");
        toggle.setChecked(enabled);
        toggle.setOnClickListener(
                v -> {
                    toggle.setChecked(AutoDuty.enabled(a));
                    if (!AutoDuty.enabled(a)) setup(a);
                    else {
                        AutoSettingsActivity.disable(a);
                        a.repaintDuty();
                    }
                });
        String summary =
                busy
                        ? "正在核对学校记录，点此查看"
                        : fix
                                ? (AutoDuty.needsLogin(a) ? "登录已过期，点此重新登录" : "权限不完整，点此检查")
                                : enabled
                                        ? "下次执行  " + AutoDuty.nextText(a) + "  ·  查看设置"
                                        : "按时使用真实定位提交，成功或失败都会通知。";
        TextView sub = a.add(card, a.hint(summary));
        sub.setTextColor(fix ? ERROR : enabled ? TEAL : MUTED);
        a.tap(
                sub,
                9,
                () -> {
                    if (fix && AutoDuty.needsLogin(a)) open(a, CheckinActivity.SUMMARY);
                    else setup(a);
                });
        a.gap(card, 11);
        a.divider(card);
        LinearLayout timing = a.add(card, a.line(), MATCH, 45);
        a.add(timing, a.one("打卡时间", 15, TEXT, false), 0, WRAP, 1);
        a.add(timing, a.one(DutyReminder.display(AutoDuty.minute(a)), 16, BLUE, true), WRAP, WRAP);
        a.gap(timing, 5);
        a.add(timing, a.icon("right", MUTED, 17), 20, 24);
        a.tap(timing, 12, () -> AutoSettingsActivity.pick(a, a::repaintDuty));
        DutyReports.Outcome last = DutyReports.last(a);
        if (last != null) {
            int color = last.good() ? TEAL : ERROR;
            LinearLayout log = a.add(card, a.stack());
            a.pad(log, 12, 10);
            log.setBackground(a.round(last.good() ? 0xffe8f8f3 : 0xfffff0e5, 13));
            LinearLayout status = a.add(log, a.line());
            a.add(status, a.text(last.title, 14, color, true), 0, WRAP, 1);
            a.add(
                    status,
                    a.one(
                            DutyReports.stamp(AutoDuty.prefs(a).getLong("finished", 0)),
                            11,
                            MUTED,
                            false),
                    WRAP,
                    WRAP);
            a.gap(log, 5);
            a.add(log, a.text(last.detail, 13, TEXT, false));
            a.tap(log, 13, () -> setup(a));
        }
    }

    static void render(MainActivity a, LinearLayout body, boolean standalone) {
        LocalDateTime now = Plan.now();
        boolean compact = a.height() < 760 || a.width() < 355;
        DutyState state = DutyState.read(a, now.toLocalDate());
        LinearLayout title = a.add(body, a.line());
        if (standalone) a.add(title, a.tool("left", "返回", a::closeDuty), 40, 40);
        a.add(title, a.one("平安打卡", 25, INK, true), 0, WRAP, 1);
        a.add(title, a.chip("智慧学工", TEAL, 0xffdcf6ee), WRAP, WRAP);
        a.gap(body, 7);
        a.add(
                body,
                a.hint(
                        "中南大学  ·  "
                                + now.format(
                                        DateTimeFormatter.ofPattern(
                                                "M 月 d 日  EEEE", Locale.CHINA))));
        a.gap(body, compact ? 12 : 16);
        FrameLayout cover = a.add(body, new FrameLayout(a), MATCH, WRAP);
        cover.setMinimumHeight(a.dp(compact ? 143 : 168));
        a.layer(cover, new Art.Dusk(a), MATCH, MATCH, 0);
        LinearLayout hero = a.stack();
        a.pad(hero, 18, compact ? 14 : 19, 13, compact ? 15 : 20);
        LinearLayout kind = a.add(hero, a.line());
        a.add(kind, a.icon("duty", 0xffd3e6ff, 19), 21, 22);
        a.gap(kind, 6);
        a.add(kind, a.one("校内住宿打卡", 14, 0xffe5eeff, true), WRAP, WRAP);
        a.gap(hero, compact ? 9 : 15);
        String label = state.label(now.toLocalTime());
        int size = a.width() < 340 ? 19 : a.narrow() ? 21 : 26;
        TextView main =
                a.add(hero, a.text(label, label.length() > 7 ? size - 3 : size, WHITE, true));
        main.setMaxWidth(a.dp(Math.max(193, a.width() - 164)));
        a.gap(hero, 9);
        String time = state.window.isEmpty() ? "打开学校页面获取今日时段" : "可打卡    " + state.windowText();
        a.add(hero, a.text(time, a.narrow() ? 13 : 14, 0xffeff3ff, false));
        if (!state.when.isEmpty()) {
            a.gap(hero, 10);
            a.add(hero, a.one("学校查询于  " + state.when, 12, 0xffcfe0ff, false));
        }
        a.layer(cover, hero, MATCH, WRAP, Gravity.CENTER_VERTICAL);
        a.gap(body, 12);
        LinearLayout go = a.add(body, a.line());
        String action = state.complete() ? "查看打卡页" : "去打卡";
        a.add(go, a.pill("pin", action, true, () -> open(a, CheckinActivity.OPEN)), 0, 51, 1.35f);
        a.gap(go, 10);
        a.add(
                go,
                a.pill(
                        "switch",
                        state.when.isEmpty() ? "查状态" : "刷新状态",
                        false,
                        () -> open(a, CheckinActivity.SUMMARY)),
                0,
                51,
                1.1f);
        a.gap(body, compact ? 10 : 16);
        automatic(a, body, compact);
        a.gap(body, compact ? 10 : 14);
        LinearLayout records = a.add(body, a.group(15, compact ? 10 : 14));
        LinearLayout row = a.add(records, a.line());
        View chart = a.add(row, a.icon("bars", BLUE, 22), 43, 43);
        chart.setBackground(a.round(SOFT, 14));
        a.gap(row, 12);
        LinearLayout copy = a.add(row, a.stack(), 0, WRAP, 1);
        a.add(copy, a.one("月度统计", 16, INK, true));
        a.gap(copy, 4);
        a.add(
                copy,
                a.text(
                        state.days >= 0 ? "本月已打卡 " + state.days + " 天  ·  查看每日记录" : "查看打卡天数和每日记录",
                        13,
                        MUTED,
                        false));
        a.add(row, a.icon("right", MUTED, 18), 20, 26);
        a.tap(records, 20, () -> open(a, CheckinActivity.HISTORY));
        a.gap(body, compact ? 10 : 14);
        LinearLayout reminder = a.add(body, a.group(15, compact ? 9 : 13));
        LinearLayout top = a.add(reminder, a.line());
        a.add(top, a.icon("bell", BLUE, 21), 23, 24);
        a.gap(top, 8);
        a.add(top, a.one("每日提醒", 16, INK, true), 0, WRAP, 1);
        boolean on = DutyReminder.enabled(a), blocked = on && !DutyReminder.supported(a);
        Switch toggle = a.add(top, new Switch(a), WRAP, 42);
        toggle.setContentDescription("每日打卡提醒");
        toggle.setChecked(on);
        toggle.setOnCheckedChangeListener(
                (v, yes) -> {
                    if (yes && !DutyReminder.permission(a)) {
                        v.setChecked(false);
                        if (DutyReminder.prefs(a).getBoolean("asked", false)
                                && !a.shouldShowRequestPermissionRationale(
                                        Manifest.permission.POST_NOTIFICATIONS)) {
                            openSettings(a);
                            return;
                        }
                        DutyReminder.prefs(a).edit().putBoolean("asked", true).apply();
                        a.requestPermissions(
                                new String[] {Manifest.permission.POST_NOTIFICATIONS},
                                DutyReminder.REQUEST);
                    } else if (yes && !DutyReminder.supported(a)) {
                        v.setChecked(false);
                        openSettings(a);
                    } else set(a, yes, DutyReminder.minutes(a));
                });
        String note =
                blocked
                        ? "系统已关闭通知，点这里重新允许。"
                        : on ? "只发送提醒，当日已完成时跳过。可与自动打卡分开设置。" : "只发送提醒，点通知进入打卡页。";
        TextView tip = a.add(reminder, a.hint(note));
        if (blocked) {
            tip.setTextColor(ERROR);
            a.tap(tip, 10, () -> openSettings(a));
        }
        a.gap(reminder, 12);
        a.divider(reminder);
        a.gap(reminder, 3);
        LinearLayout timing = a.add(reminder, a.line(), MATCH, 44);
        a.add(timing, a.one("提醒时间", 15, TEXT, false), 0, WRAP, 1);
        a.add(
                timing,
                a.one(DutyReminder.display(DutyReminder.minutes(a)), 15, BLUE, true),
                WRAP,
                WRAP);
        a.gap(timing, 6);
        a.add(timing, a.icon("right", BLUE, 17), 20, 24);
        a.tap(timing, 12, () -> pick(a));
        a.gap(body, compact ? 10 : 16);
        LinearLayout safe = a.add(body, a.line());
        safe.setGravity(Gravity.TOP);
        a.add(safe, a.icon("lock", MUTED, 15), 18, 22);
        a.gap(safe, 6);
        a.add(safe, a.hint("查状态和统计无需定位。自动打卡经你开启后，仅在执行时允许学校页面使用真实位置。应用不保存密码或坐标。"), 0, WRAP, 1);
        if (standalone) {
            a.gap(body, 16);
            a.add(body, a.pill("user", "清除本机学校登录", false, a::clearSession));
        }
    }

    private static void openSettings(MainActivity a) {
        new AlertDialog.Builder(a)
                .setTitle("允许打卡提醒")
                .setMessage("请在系统通知设置中允许「平安打卡提醒」，然后返回开启提醒。")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                        "通知设置",
                        (d, i) -> {
                            try {
                                Intent intent =
                                        new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                .putExtra(
                                                        Settings.EXTRA_APP_PACKAGE,
                                                        a.getPackageName());
                                a.startActivity(intent);
                            } catch (ActivityNotFoundException ex) {
                                try {
                                    a.startActivity(
                                            new Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:" + a.getPackageName())));
                                } catch (ActivityNotFoundException ignored) {
                                    a.toast("请前往系统设置开启通知");
                                }
                            }
                        })
                .show();
    }

    static void permission(MainActivity a) {
        if (DutyReminder.supported(a)) set(a, true, DutyReminder.minutes(a));
        else {
            a.toast("未开启通知，仍可手动查状态和打卡");
            a.repaintDuty();
        }
    }

    private static void set(MainActivity a, boolean on, int at) {
        if (!DutyReminder.configure(a, on, at)) a.toast("暂时无法设置提醒，请检查系统通知权限");
        a.repaintDuty();
    }

    private static void pick(MainActivity a) {
        int at = DutyReminder.minutes(a);
        new TimePickerDialog(
                        a,
                        (v, h, m) -> {
                            int minute = h * 60 + m;
                            set(a, DutyReminder.enabled(a), minute);
                            if (!DutyReminder.enabled(a))
                                a.toast("已设为 " + DutyReminder.display(minute) + "，请打开每日提醒");
                        },
                        at / 60,
                        at % 60,
                        true)
                .show();
    }
}
