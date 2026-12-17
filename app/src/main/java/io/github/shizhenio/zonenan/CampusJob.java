package io.github.shizhenio.zonenan;

import android.app.job.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.webkit.*;

import java.util.*;

public final class CampusJob extends JobService {
    static final int PERIODIC = 16240, ONCE = 16241;
    private SchoolSync engine;
    private int runningId = -1;

    static SharedPreferences state(Context c) {
        return c.getSharedPreferences("academic", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) {
        return state(c).getBoolean("auto", false);
    }

    static boolean linked(Context c) {
        return state(c).getBoolean("linked", false);
    }

    static boolean requiresLogin(Context c) {
        return state(c).getBoolean("reauth", false);
    }

    static String notice(Context c) {
        if (requiresLogin(c)) return "需重新登录";
        if (state(c).getBoolean("review", false)) return "待核对排课";
        return "";
    }

    static boolean ready(Context c) {
        return enabled(c)
                && linked(c)
                && !requiresLogin(c)
                && !state(c).getBoolean("review", false);
    }

    static int interval(Context c) {
        return state(c).getInt("minutes", 30);
    }

    static String message(Context c) {
        return state(c).getString("message", "尚未连接学校");
    }

    static boolean connected(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            Network current = cm.getActiveNetwork();
            NetworkCapabilities caps = cm.getNetworkCapabilities(current);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception ex) {
            return false;
        }
    }

    static boolean scheduled(Context c) {
        try {
            return c.getSystemService(JobScheduler.class).getPendingJob(PERIODIC) != null;
        } catch (Exception ignored) {
            return false;
        }
    }

    static void schedule(Context c) {
        try {
            JobScheduler sys = c.getSystemService(JobScheduler.class);
            if (!ready(c)) {
                sys.cancel(PERIODIC);
                if (!linked(c) || !notice(c).isEmpty()) sys.cancel(ONCE);
                return;
            }
            long period = interval(c) * 60000L;
            JobInfo job = sys.getPendingJob(PERIODIC);
            if (job != null && job.getIntervalMillis() == period) return;
            JobInfo info =
                    new JobInfo.Builder(PERIODIC, new ComponentName(c, CampusJob.class))
                            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                            .setPersisted(true)
                            .setPeriodic(period)
                            .build();
            sys.schedule(info);
        } catch (Exception ignored) {
        }
    }

    static void setAuto(Context c, boolean on) {
        state(c).edit().putBoolean("auto", on).apply();
        if (!on) {
            SchoolSync.stopBackground();
            try {
                c.getSystemService(JobScheduler.class).cancel(ONCE);
            } catch (Exception ignored) {
            }
        }
        schedule(c);
    }

    static void toggleInterval(Context c, int minutes) {
        if (minutes != 15 && minutes != 30 && minutes != 60 && minutes != 120) return;
        state(c).edit().putInt("minutes", minutes).apply();
        schedule(c);
    }

    static void foreground(Context c, boolean requested) {
        if (!linked(c)
                || requiresLogin(c)
                || state(c).getBoolean("review", false)
                || (!requested && !enabled(c))
                || SchoolSync.running()
                || !Vault.exists(c)) return;
        long age = System.currentTimeMillis() - state(c).getLong("attempt", 0);
        if (age >= 0 && age < (requested ? 30000 : 300000)) return;
        if (!requested && !connected(c)) return;
        try {
            JobScheduler sys = c.getSystemService(JobScheduler.class);
            if (sys.getPendingJob(ONCE) != null) return;
            JobInfo info =
                    new JobInfo.Builder(ONCE, new ComponentName(c, CampusJob.class))
                            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                            .setOverrideDeadline(requested ? 5000 : 20000)
                            .setExtras(extras(requested))
                            .build();
            sys.schedule(info);
        } catch (Exception ignored) {
        }
    }

    static PersistableBundle extras(boolean explicit) {
        PersistableBundle b = new PersistableBundle();
        b.putBoolean("widget", explicit);
        return b;
    }

    static boolean mayRun(Context c, boolean explicit) {
        return ready(c) || (explicit && linked(c) && notice(c).isEmpty());
    }

    // Every component lives in the same process. No receiver needs to be exported.
    private static final Set<Runnable> observers = Collections.newSetFromMap(new WeakHashMap<>());

    static void watch(Runnable observer) {
        observers.add(observer);
    }

    static void unwatch(Runnable observer) {
        observers.remove(observer);
    }

    static void signal() {
        new Handler(Looper.getMainLooper())
                .post(
                        () -> {
                            for (Runnable observer : new ArrayList<>(observers)) observer.run();
                        });
    }

    static void success(
            Context c, SchoolData.Update data, boolean automatic, int scope, boolean widget) {
        SharedPreferences f = state(c);
        String mode = widget ? "桌面" : automatic ? "自动" : "手动";
        String label = mode + "同步成功";
        SharedPreferences.Editor edit =
                f.edit()
                        .putBoolean("linked", true)
                        .putBoolean("reauth", false)
                        .putString("last", data.stamp)
                        .putString("message", label)
                        .putString("summary", data.counts() + "\n" + data.delta())
                        .putString("lastMode", mode)
                        .putLong("attempt", System.currentTimeMillis())
                        .putString(
                                "lastScope",
                                scope < 0 ? "全学期" : scope > 0 ? "第 " + scope + " 周" : "本周与下周");
        if (!f.contains("auto")) edit.putBoolean("auto", true);
        if (scope <= 0 || scope == SchoolData.current()) edit.putBoolean("review", false);
        edit.apply();
        schedule(c);
        if (!automatic) {
            Widgets.refresh(c);
            signal();
        }
    }

    static void error(Context c, String code, String message) {
        SharedPreferences.Editor edit =
                state(c).edit()
                        .putString("message", message)
                        .putLong("attempt", System.currentTimeMillis());
        if ("login".equals(code) || "owner".equals(code)) edit.putBoolean("reauth", true);
        if ("review".equals(code) || "term".equals(code)) edit.putBoolean("review", true);
        edit.apply();
        if (!SchoolSync.refreshing()) {
            signal();
            Widgets.refresh(c);
        }
        if (!ready(c)) new Handler(Looper.getMainLooper()).post(() -> schedule(c));
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Context c = getApplicationContext();
        boolean widget =
                params.getJobId() == ONCE && params.getExtras().getBoolean("widget", false);
        if (CheckinActivity.active
                || AutoDuty.busy(c)
                || !mayRun(c, widget)
                || engine != null
                || SchoolSync.running()
                || !connected(c)
                || !Vault.exists(c)) return false;
        int id = params.getJobId();
        long age = System.currentTimeMillis() - state(c).getLong("attempt", 0);
        if (id == PERIODIC && age >= 0 && age < 60000) return false;
        if (id == ONCE && age >= 0 && age < 22000) return false;
        try {
            engine =
                    new SchoolSync(
                            c,
                            0,
                            true,
                            new SchoolSync.Listener() {
                                @Override
                                public void attached(WebView v) {}

                                @Override
                                public void progress(String host, String description) {}

                                @Override
                                public void ask(String text, Runnable yes, Runnable no) {
                                    no.run();
                                }

                                @Override
                                public void complete(boolean ok, String code, String text) {
                                    engine = null;
                                    jobFinished(params, false);
                                }
                            });
            runningId = id;
            engine.widget = widget;
            final SchoolSync thisRun = engine;
            new Handler(Looper.getMainLooper())
                    .post(
                            () -> {
                                if (engine == thisRun) thisRun.start();
                            });
            return true;
        } catch (Exception ex) {
            engine = null;
            return false;
        }
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (engine != null && params.getJobId() == runningId) {
            SchoolSync job = engine;
            engine = null;
            job.stop(false);
        }
        return false;
    }
}
