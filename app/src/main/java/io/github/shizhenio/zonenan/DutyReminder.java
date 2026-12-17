package io.github.shizhenio.zonenan;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.*;

/** A user-enabled local reminder. The receiver has no school or location operations. */
final class DutyReminder {
    static final int NOTIF = 28503, REQUEST = 804;
    static final String CHANNEL = "campus-checkin-v1",
            ACTION = "io.github.shizhenio.zonenan.DUTY_ALERT";
    static final int FLAG = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("duty-alert", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return prefs(c).getBoolean("enabled", false);
    }

    static int minutes(Context c) {
        int n = prefs(c).getInt("minute", 21 * 60);
        return n < 0 || n > 1439 ? 21 * 60 : n;
    }

    static String display(int minutes) {
        return LocalTime.of(minutes / 60, minutes % 60).format(DutyState.HM);
    }

    static boolean permission(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED;
    }

    static boolean supported(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (!permission(c) || manager == null || !manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void channel(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        if (m == null || m.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch =
                new NotificationChannel(CHANNEL, "平安打卡提醒", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("按照你设置的时间，提醒你查看学校当天的打卡要求。");
        ch.setShowBadge(false);
        m.createNotificationChannel(ch);
    }

    static void dismiss(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTIF);
    }

    static LocalDateTime next(LocalDateTime now, int minute) {
        LocalDateTime result = now.toLocalDate().atStartOfDay().plusMinutes(minute);
        return result.isAfter(now) ? result : result.plusDays(1);
    }

    static boolean configure(Context c, boolean enable, int minute) {
        if (minute < 0 || minute > 1439) return false;
        if (enable) {
            channel(c);
            if (!supported(c)) return false;
        }
        prefs(c).edit().putBoolean("enabled", enable).putInt("minute", minute).apply();
        if (!enable) dismiss(c);
        boolean ok = schedule(c);
        if (!ok && enable) prefs(c).edit().putBoolean("enabled", false).apply();
        return ok;
    }

    static void restoreIfNeeded(Context c) {
        if (!enabled(c)) return;
        long current = System.currentTimeMillis(), planned = prefs(c).getLong("planned", 0);
        if (planned == 0
                || Math.abs(current - planned) > 26 * 3600000L
                || current - planned > 90 * 60000L) {
            if (supported(c)) schedule(c);
        }
    }

    static boolean schedule(Context c) {
        try {
            AlarmManager manager = c.getSystemService(AlarmManager.class);
            if (manager == null) return false;
            PendingIntent p =
                    PendingIntent.getBroadcast(
                            c, NOTIF, new Intent(c, Tick.class).setAction(ACTION), FLAG);
            if (!enabled(c) || !supported(c)) {
                manager.cancel(p);
                prefs(c).edit().remove("planned").apply();
                return !enabled(c);
            }
            LocalDateTime next = next(Plan.now(), minutes(c));
            long when = next.atZone(Plan.ZONE).toInstant().toEpochMilli();
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            prefs(c).edit().putLong("planned", when).apply();
            return true;
        } catch (RuntimeException ex) {
            prefs(c).edit().remove("planned").apply();
            return false;
        }
    }

    static boolean due(LocalDateTime now, int minutes, DutyState state, String last) {
        return now.getHour() * 60 + now.getMinute() >= minutes
                && !now.toLocalDate().toString().equals(last)
                && !state.complete();
    }

    static void receive(Context c) {
        try {
            if (!enabled(c) || !supported(c)) return;
            LocalDateTime now = Plan.now();
            LocalDate day = now.toLocalDate();
            DutyState state = DutyState.read(c, day);
            if (!due(now, minutes(c), state, prefs(c).getString("last", ""))) return;
            Intent show =
                    new Intent(c, MainActivity.class)
                            .setAction("io.github.shizhenio.zonenan.CHECKIN")
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent link = PendingIntent.getActivity(c, NOTIF, show, FLAG);
            channel(c);
            String line =
                    state.window.isEmpty()
                            ? "点此查看今天的打卡安排。"
                            : "学校公布的时段为 " + state.windowText() + "，点此核对记录。";
            long life = Duration.between(now, day.plusDays(1).atStartOfDay()).toMillis();
            Notification n =
                    new Notification.Builder(c, CHANNEL)
                            .setContentTitle("平安打卡提醒")
                            .setContentText(line)
                            .setSmallIcon(R.drawable.duty_notice)
                            .setColor(Ui.BLUE)
                            .setAutoCancel(true)
                            .setContentIntent(link)
                            .setVisibility(Notification.VISIBILITY_PRIVATE)
                            .setTimeoutAfter(Math.max(1000, life))
                            .setCategory(Notification.CATEGORY_REMINDER)
                            .build();
            c.getSystemService(NotificationManager.class).notify(NOTIF, n);
            prefs(c).edit().putString("last", day.toString()).apply();
        } catch (RuntimeException ignored) {
        } finally {
            schedule(c);
        }
    }
}
