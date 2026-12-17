package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;

import java.time.*;

/** One local user-authorized alarm. Persist the attempt before the OS or the web page can act. */
final class AutoDuty {
    static final String FIRE = "io.github.shizhenio.zonenan.AUTO_DUTY",
            SAFETY = "io.github.shizhenio.zonenan.AUTO_DUTY_CHECK",
            CANCEL = "io.github.shizhenio.zonenan.AUTO_DUTY_CANCEL";
    static final int ALARM = 28521, GUARD = 28522;
    static final long LATE = 15 * 60000L, WATCH = 180000L;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("duty-auto-v1", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return prefs(c).getBoolean("enabled", false);
    }

    static int minute(Context c) {
        int m = prefs(c).getInt("minute", 1260);
        return m >= 0 && m < 1440 ? m : 1260;
    }

    static long planned(Context c) {
        return prefs(c).getLong("planned", 0);
    }

    static long active(Context c) {
        return prefs(c).getLong("active", 0);
    }

    static boolean busy(Context c) {
        return active(c) > 0;
    }

    static LocalDate date(long time) {
        return Instant.ofEpochMilli(time).atZone(Plan.ZONE).toLocalDate();
    }

    static boolean sent(Context c, long token) {
        return date(token).toString().equals(prefs(c).getString("sentDay", ""));
    }

    static boolean permission(Context c, String s) {
        return c.checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean fine(Context c) {
        return permission(c, Manifest.permission.ACCESS_FINE_LOCATION);
    }

    static boolean background(Context c) {
        return Build.VERSION.SDK_INT < 29
                || permission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION);
    }

    static boolean exact(Context c) {
        AlarmManager m = c.getSystemService(AlarmManager.class);
        return m != null && (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms());
    }

    static boolean gps(Context c) {
        try {
            LocationManager m = c.getSystemService(LocationManager.class);
            if (m == null) return false;
            return Build.VERSION.SDK_INT >= 28
                    ? m.isLocationEnabled()
                    : (m.isProviderEnabled(LocationManager.GPS_PROVIDER)
                            || m.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static Outcome missing(Context c) {
        if (!DutyReports.available(c)) return Outcome.NOTIFICATIONS;
        if (!fine(c) || !background(c)) return Outcome.PERMISSION;
        if (!gps(c)) return Outcome.DISABLED_LOCATION;
        if (!exact(c)) return Outcome.EXACT;
        return null;
    }

    static boolean isToday(Context c) {
        return !DutyState.read(c, Plan.today()).when.isEmpty();
    }

    static boolean needsLogin(Context c) {
        return DutyReports.last(c) == Outcome.AUTH && !prefs(c).getBoolean("sessionRenewed", false);
    }

    static boolean checked(Context c) {
        return isToday(c) && !needsLogin(c);
    }

    static boolean due(long token, long now) {
        return token > 0 && now >= token && now - token <= LATE && date(token).equals(date(now));
    }

    static long next(LocalDateTime now, int minutes, String sentDay) {
        LocalDateTime d = DutyReminder.next(now, minutes);
        if (d.toLocalDate().toString().equals(sentDay)) d = d.plusDays(1);
        return d.atZone(Plan.ZONE).toInstant().toEpochMilli();
    }

    static String nextText(Context c) {
        long when = planned(c);
        if (busy(c)) return "正在核对当日记录…";
        if (!enabled(c) || when == 0) return "未开启";
        LocalDate day = date(when), today = Plan.today();
        String label =
                day.equals(today)
                        ? "今天"
                        : day.equals(today.plusDays(1))
                                ? "明天"
                                : day.getMonthValue() + " 月 " + day.getDayOfMonth() + " 日";
        return label + " " + DutyReminder.display(minute(c));
    }

    private static PendingIntent alarm(Context c, boolean backup, long at) {
        return PendingIntent.getBroadcast(
                c,
                backup ? GUARD : ALARM,
                new Intent(c, Tick.class).setAction(backup ? SAFETY : FIRE).putExtra("at", at),
                DutyReminder.FLAG);
    }

    private static void unschedule(Context c) {
        try {
            AlarmManager mgr = c.getSystemService(AlarmManager.class);
            if (mgr != null)
                for (boolean backup : new boolean[] {true, false}) mgr.cancel(alarm(c, backup, 0));
        } catch (RuntimeException ignored) {
        }
    }

    private static boolean arm(Context c, long at) {
        if (!enabled(c) || busy(c) || at <= 0) return false;
        try {
            AlarmManager manager = c.getSystemService(AlarmManager.class);
            if (manager == null) return false;
            // An inexact watchdog reports a killed process or revoked exact-alarm permission. It
            // cannot submit.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + WATCH, alarm(c, true, at));
            boolean precise = exact(c);
            if (precise)
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, false, at));
            else manager.cancel(alarm(c, false, 0));
            if (!prefs(c).edit().putLong("planned", at).putBoolean("precise", precise).commit())
                return false;
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static boolean scheduleNext(Context c) {
        return arm(c, next(Plan.now(), minute(c), prefs(c).getString("sentDay", "")));
    }

    static boolean set(Context c, boolean on, int minutes) {
        if (minutes < 0 || minutes >= 1440) return false;
        if (on && (busy(c) || missing(c) != null || (!enabled(c) && !checked(c)))) return false;
        if (!on && busy(c)) cancel(c);
        unschedule(c);
        SharedPreferences.Editor edit =
                prefs(c).edit()
                        .putInt("minute", minutes)
                        .putBoolean("enabled", on)
                        .remove("planned")
                        .remove("precise");
        if (!edit.commit()) return false;
        if (!on) return true;
        if (scheduleNext(c) && prefs(c).getBoolean("precise", false)) return true;
        prefs(c).edit().putBoolean("enabled", false).remove("planned").commit();
        unschedule(c);
        return false;
    }

    static void logout(Context c) {
        // Keep the duplicate-submission guard even if the school session is cleared.
        String day = prefs(c).getString("sentDay", "");
        int at = minute(c);
        prefs(c).edit().clear().putInt("minute", at).putString("sentDay", day).commit();
        AutoDutyService.stopCurrent();
        unschedule(c);
        DutyReports.clear(c);
    }

    static void restore(Context c, boolean force) {
        DutyReports.flush(c);
        if (!enabled(c)) return;
        long at = planned(c), now = System.currentTimeMillis();
        if (busy(c)) {
            long started = prefs(c).getLong("began", 0);
            if (!AutoDutyService.running() && (force || now - started >= WATCH || started > now)) {
                finish(c, active(c), sent(c, active(c)) ? Outcome.UNCERTAIN : Outcome.INTERRUPTED);
            }
            return;
        }
        if (at > 0 && now >= at + WATCH) {
            miss(c, at);
            return;
        }
        // Recreate alarms on foreground entry as Android can drop them after a force-stop.
        // Restoring the app or booting the phone never directly starts location access.
        if (at > 0 && now >= at) {
            if (force && !arm(c, at)) failedSchedule(c);
            return;
        }
        if (at == 0 || at - now > 26 * 3600000L || force) {
            if (!scheduleNext(c)) failedSchedule(c);
        } else if (!arm(c, at)) failedSchedule(c);
    }

    private static void failedSchedule(Context c) {
        prefs(c).edit().putBoolean("enabled", false).remove("planned").commit();
        unschedule(c);
        record(c, Outcome.SYSTEM);
    }

    private static void miss(Context c, long token) {
        if (token != planned(c) || !enabled(c) || busy(c)) return;
        record(
                c,
                !exact(c) || !prefs(c).getBoolean("precise", false)
                        ? Outcome.EXACT
                        : Outcome.MISSED);
        if (!scheduleNext(c)) failedSchedule(c);
    }

    static boolean handle(Context context, Intent event) {
        Context c = context.getApplicationContext();
        String action = event.getAction();
        if (AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)) {
            restore(c, true);
            return true;
        }
        if (!FIRE.equals(action) && !SAFETY.equals(action) && !CANCEL.equals(action)) return false;
        long token = event.getLongExtra("at", 0);
        if (token <= 0 || !enabled(c)) return true;
        if (CANCEL.equals(action)) {
            if (active(c) == token) cancel(c);
            return true;
        }
        if (planned(c) != token) return true;
        long now = System.currentTimeMillis();
        if (SAFETY.equals(action)) {
            if (active(c) == token) {
                if (now - prefs(c).getLong("began", 0) >= WATCH || !AutoDutyService.running()) {
                    finish(c, token, sent(c, token) ? Outcome.UNCERTAIN : Outcome.INTERRUPTED);
                    AutoDutyService.stopCurrent();
                }
            } else if (now >= token + WATCH && !busy(c)) miss(c, token);
            return true;
        }
        if (busy(c)) return true;
        if (now < token) {
            if (!arm(c, token)) failedSchedule(c);
            return true;
        }
        if (!due(token, now)) {
            miss(c, token);
            return true;
        }
        if (!prefs(c).edit().putLong("active", token).putLong("began", now).commit()) {
            finish(c, token, Outcome.SYSTEM);
            return true;
        }
        try {
            AlarmManager manager = c.getSystemService(AlarmManager.class);
            manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, now + WATCH, alarm(c, true, token));
            DutyState today = DutyState.read(c, date(token));
            if (today.complete()) {
                finish(
                        c,
                        token,
                        "done".equals(today.result)
                                ? Outcome.ALREADY
                                : "confirmed".equals(today.result)
                                        ? Outcome.PROXY
                                        : Outcome.EXEMPT);
                return true;
            }
            if (sent(c, token)) {
                finish(c, token, Outcome.UNCERTAIN);
                return true;
            }
            Outcome problem = missing(c);
            if (problem != null) {
                finish(c, token, problem);
                return true;
            }
            if (!CampusJob.connected(c)) {
                finish(c, token, Outcome.NETWORK);
                return true;
            }
            if (CheckinActivity.active) {
                finish(c, token, Outcome.BUSY);
                return true;
            }
            SchoolSync.stopBackground();
            if (SchoolSync.running()) {
                finish(c, token, Outcome.BUSY);
                return true;
            }
            if (c.startForegroundService(new Intent(c, AutoDutyService.class).putExtra("at", token))
                    == null) finish(c, token, Outcome.SYSTEM);
        } catch (RuntimeException ex) {
            finish(c, token, Outcome.SYSTEM);
        }
        return true;
    }

    static boolean claim(Context c, long token) {
        if (!enabled(c)
                || token <= 0
                || active(c) != token
                || sent(c, token)
                || missing(c) != null
                || !due(token, System.currentTimeMillis())
                || CheckinActivity.active) return false;
        // Crash-safe reservation before dispatch. Never try a second click on the same date.
        return prefs(c).edit().putString("sentDay", date(token).toString()).commit();
    }

    static void cancel(Context c) {
        long token = active(c);
        if (token == 0) return;
        finish(c, token, sent(c, token) ? Outcome.UNCERTAIN : Outcome.STOPPED);
        AutoDutyService.stopCurrent();
    }

    private static void record(Context c, Outcome outcome) {
        SharedPreferences.Editor edit =
                prefs(c).edit()
                        .putString("outcome", outcome.name())
                        .putLong("finished", System.currentTimeMillis())
                        .putBoolean("undelivered", true);
        if (outcome == Outcome.AUTH) edit.putBoolean("sessionRenewed", false);
        edit.commit();
        DutyReports.flush(c);
        CampusJob.signal();
    }

    static void finish(Context c, long token, Outcome result) {
        if (token == 0 || active(c) != token) return;
        if (sent(c, token)
                && result != Outcome.SUCCESS
                && result != Outcome.DENIED
                && result != Outcome.OUTSIDE
                && result != Outcome.LOCATION
                && result != Outcome.PERMISSION) result = Outcome.UNCERTAIN;
        prefs(c).edit().remove("active").remove("began").remove("planned").commit();
        record(c, result);
        if (enabled(c) && !scheduleNext(c)) failedSchedule(c);
    }
}
