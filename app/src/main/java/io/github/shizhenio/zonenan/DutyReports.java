package io.github.shizhenio.zonenan;

import android.app.*;
import android.content.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Only predefined status codes reach storage and notifications. No page content, GPS or account
 * data.
 */
final class DutyReports {
    static final String RESULT = "duty-result-v1", PROGRESS = "duty-running-v1";
    static final int RESULT_ID = 28511, RUNNING_ID = 28512, TEST_ID = 28513;

    enum Outcome {
        SUCCESS("自动打卡成功", "学校已确认今日校内住宿打卡。"),
        ALREADY("今日已打卡", "学校已记录今天的打卡，本次没有重复提交。"),
        EXEMPT("今日无需打卡", "学校显示今日免打卡，已跳过。"),
        PROXY("学校已代确认", "学校统计已显示代确认，本次没有提交。"),
        LEAVE("今日有请假记录", "请在月度统计核对学校要求，本次没有提交。"),
        ABNORMAL("自动打卡未完成", "今日记录异常，请打开学校页面核对。"),
        AUTH("请重新登录学校，再核对今日打卡记录。"),
        NETWORK("网络或学校服务暂时不可用，请联网后手动打卡。"),
        CERT("无法验证学校网页，已停止。请检查时间和网络。"),
        DISABLED_LOCATION("定位服务已关闭，请打开手机定位后手动打卡。"),
        LOCATION("未取得可用位置，请检查精确定位和网络，再手动打卡。"),
        PERMISSION("缺少精确定位或后台定位权限，请检查权限并手动打卡。"),
        NOTIFICATIONS("通知权限或自动打卡通知已关闭，当次任务没有执行。"),
        EXACT("闹钟权限已关闭，请重新允许「闹钟和提醒」并手动打卡。"),
        OUTSIDE("学校提示不在打卡范围，请核对当前位置。"),
        WINDOW("当前不在学校公布的打卡时段，请检查打卡时间。"),
        BUSY("学校页面正在使用，请在页面上核对并完成打卡。"),
        PAGE("未能确认今天的校内住宿打卡项目，请在学校页面核对。"),
        WEBVIEW("无法打开学校网页，请启用或更新 Android System WebView。"),
        DENIED("学校未接受本次打卡，请点「月度统计」核对后再处理。"),
        TIMEOUT("学校响应超时，请检查网络并手动打卡。"),
        INTERRUPTED("系统中断了定时任务，请及时检查今日打卡记录。"),
        MISSED("错过定时时间，为避免过晚提交，请手动打卡。"),
        SYSTEM("系统未能启动任务，请检查闹钟、后台运行及自启动权限。"),
        UNCERTAIN("自动打卡结果待核实", "没有收到学校确认。为避免重复已停止提交，请先查月度统计。"),
        STOPPED("自动打卡已停止", "已按你的操作取消本次任务。"),
        TEST("自动打卡通知测试", "结果通知可用。这条测试没有联网或提交打卡。");
        final String title, detail;

        Outcome(String message) {
            this("自动打卡失败", message);
        }

        Outcome(String title, String message) {
            this.title = title;
            this.detail = message;
        }

        boolean good() {
            return this == SUCCESS || this == ALREADY || this == EXEMPT || this == PROXY;
        }
    }

    static boolean available(Context c) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (n == null || !DutyReminder.permission(c) || !n.areNotificationsEnabled()) return false;
        NotificationChannel ch = n.getNotificationChannel(RESULT);
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void channels(Context c) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (n == null) return;
        if (n.getNotificationChannel(RESULT) == null) {
            NotificationChannel ch =
                    new NotificationChannel(RESULT, "自动打卡结果", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("每日打卡成功、失败、跳过或结果待核实的通知。");
            ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            n.createNotificationChannel(ch);
        }
        if (n.getNotificationChannel(PROGRESS) == null) {
            NotificationChannel ch =
                    new NotificationChannel(PROGRESS, "正在自动打卡", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("执行期间显示，可随时停止当次任务。");
            ch.setShowBadge(false);
            n.createNotificationChannel(ch);
        }
    }

    private static PendingIntent open(Context c) {
        return PendingIntent.getActivity(
                c,
                RESULT_ID,
                new Intent(c, MainActivity.class)
                        .setAction("io.github.shizhenio.zonenan.CHECKIN")
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                DutyReminder.FLAG);
    }

    static Notification progress(Context c, long stamp) {
        channels(c);
        PendingIntent stop =
                PendingIntent.getBroadcast(
                        c,
                        RUNNING_ID,
                        new Intent(c, Tick.class).setAction(AutoDuty.CANCEL).putExtra("at", stamp),
                        DutyReminder.FLAG);
        Notification.Builder b =
                new Notification.Builder(c, PROGRESS)
                        .setSmallIcon(R.drawable.duty_notice)
                        .setContentTitle("正在自动打卡")
                        .setContentText("正在核对学校记录，打卡时使用本机真实位置。")
                        .setColor(Ui.BLUE)
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setOnlyAlertOnce(true)
                        .setOngoing(true)
                        .setCategory(Notification.CATEGORY_SERVICE)
                        .setContentIntent(open(c))
                        .addAction(
                                new Notification.Action.Builder(
                                                android.graphics.drawable.Icon.createWithResource(
                                                        c, R.drawable.duty_notice),
                                                "停止本次",
                                                stop)
                                        .build());
        if (android.os.Build.VERSION.SDK_INT >= 31)
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    static String stamp(long when) {
        return Instant.ofEpochMilli(when)
                .atZone(Plan.ZONE)
                .format(DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.ROOT));
    }

    static boolean post(Context c, Outcome result, long when) {
        try {
            channels(c);
            if (!available(c)) return false;
            Notification n =
                    new Notification.Builder(c, RESULT)
                            .setSmallIcon(R.drawable.duty_notice)
                            .setContentIntent(open(c))
                            .setAutoCancel(true)
                            .setVisibility(Notification.VISIBILITY_PRIVATE)
                            .setCategory(Notification.CATEGORY_STATUS)
                            .setContentTitle(result.title)
                            .setWhen(when)
                            .setShowWhen(true)
                            .setContentText(result.detail)
                            .setStyle(new Notification.BigTextStyle().bigText(result.detail))
                            .setColor(
                                    result.good()
                                            ? Ui.TEAL
                                            : result == Outcome.TEST ? Ui.BLUE : Ui.ERROR)
                            .build();
            c.getSystemService(NotificationManager.class)
                    .notify(result == Outcome.TEST ? TEST_ID : RESULT_ID, n);
            return true;
        } catch (RuntimeException error) {
            return false;
        }
    }

    static Outcome last(Context c) {
        try {
            return Outcome.valueOf(AutoDuty.prefs(c).getString("outcome", ""));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static void flush(Context c) {
        SharedPreferences p = AutoDuty.prefs(c);
        if (!p.getBoolean("undelivered", false)) return;
        Outcome last = last(c);
        if (last != null && post(c, last, p.getLong("finished", 0)))
            p.edit().putBoolean("undelivered", false).apply();
    }

    static void clear(Context c) {
        NotificationManager n = c.getSystemService(NotificationManager.class);
        if (n != null) {
            n.cancel(RESULT_ID);
            n.cancel(TEST_ID);
            n.cancel(RUNNING_ID);
        }
    }
}
