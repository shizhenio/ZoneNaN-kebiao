package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import java.time.*;

/** Explicit, stepwise setup. Returning from Settings never implies consent to submit. */
public final class AutoSettingsActivity extends Ui {
    private static final int NOTIFY = 341, FOREGROUND = 342, BACKGROUND = 343;
    private LinearLayout root;
    private ScrollView list;
    private final Runnable refresh = this::draw;

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        root = stack();
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener(
                (v, i) -> {
                    int side =
                            Math.max(
                                    0,
                                    (getResources().getDisplayMetrics().widthPixels - dp(660)) / 2);
                    v.setPadding(
                            Math.max(side, i.getSystemWindowInsetLeft()),
                                    i.getSystemWindowInsetTop(),
                            Math.max(side, i.getSystemWindowInsetRight()),
                                    i.getSystemWindowInsetBottom());
                    return i;
                });
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        setContentView(root);
        DutyReports.channels(this);
    }

    @Override
    public void onResume() {
        super.onResume();
        CampusJob.watch(refresh);
        AutoDuty.restore(this, false);
        draw();
    }

    @Override
    public void onPause() {
        CampusJob.unwatch(refresh);
        super.onPause();
    }

    private void draw() {
        if (isFinishing() || isDestroyed()) return;
        int y = list == null ? 0 : list.getScrollY();
        root.removeAllViews();
        boolean on = AutoDuty.enabled(this),
                running = AutoDuty.busy(this),
                shortView = height() < 760;
        boolean logged = AutoDuty.checked(this);
        Outcome issue = AutoDuty.missing(this);
        LinearLayout top = add(root, line());
        pad(top, pad() - 4, 8, pad(), 7);
        add(top, tool("left", "返回打卡", this::finish), 40, 40);
        gap(top, 11);
        add(top, one("定时自动打卡", 20, INK, true), 0, WRAP, 1);
        add(
                top,
                chip(
                        running ? "执行中" : on ? "已开启" : "未开启",
                        on ? TEAL : MUTED,
                        on ? 0xffdef5ef : 0xffe9edf6),
                WRAP,
                WRAP);
        LinearLayout body = stack();
        pad(body, pad(), 6, pad(), 16);
        list = add(root, scroll(body), MATCH, 0, 1);
        FrameLayout clock = add(body, new FrameLayout(this), MATCH, WRAP);
        layer(clock, new Art.Dusk(this), MATCH, MATCH, 0);
        LinearLayout card = stack();
        pad(card, 20, shortView ? 13 : 17);
        add(card, one("每天  ·  北京时间", 13, 0xffdae6ff, true));
        gap(card, 2);
        LinearLayout hour = add(card, line());
        add(
                hour,
                one(DutyReminder.display(AutoDuty.minute(this)), narrow() ? 32 : 40, WHITE, true),
                WRAP,
                WRAP);
        gap(hour, 10);
        add(hour, icon("edit", WHITE, 18), 23, 26);
        gap(card, 5);
        DutyState state = DutyState.read(this, Plan.today());
        add(
                card,
                text(
                        state.window.isEmpty() ? "点时间修改" : "今日时段  " + state.windowText(),
                        13,
                        0xffe5ecff,
                        false));
        layer(clock, card, MATCH, WRAP, Gravity.CENTER_VERTICAL);
        clock.setContentDescription("修改自动打卡时间");
        tap(clock, 24, () -> pick(this, this::draw));
        if (!state.window.isEmpty()
                && !AutoFlow.inside(
                        state.window, LocalTime.ofSecondOfDay(AutoDuty.minute(this) * 60L))) {
            gap(body, 9);
            TextView t = add(body, hint("所选时间在学校今日时段外，到点将提示失败。"));
            t.setTextColor(ERROR);
        } else if (on) {
            gap(body, 10);
            add(body, hint(running ? "任务执行中，不能修改时间。" : "下次执行  ·  " + AutoDuty.nextText(this)));
        }
        gap(body, shortView ? 11 : 16);
        LinearLayout head = add(body, line());
        add(head, one("运行条件", 17, INK, true), 0, WRAP, 1);
        TextView test = add(head, chip("测试通知", BLUE, SOFT), WRAP, 34);
        tap(
                test,
                10,
                () -> {
                    if (!DutyReports.available(this)) {
                        notifications();
                        return;
                    }
                    if (!DutyReports.post(this, Outcome.TEST, System.currentTimeMillis()))
                        toast("未能发送，请检查通知设置");
                });
        gap(body, 8);
        LinearLayout grid = add(body, group(15, 3));
        row(
                grid,
                "user",
                "学校登录",
                logged ? "今日已查询" : AutoDuty.needsLogin(this) ? "重新登录" : "去查询",
                logged,
                this::school);
        divider(grid);
        row(
                grid,
                "bell",
                "结果通知",
                DutyReports.available(this) ? "已允许" : "去允许",
                DutyReports.available(this),
                this::notifications);
        divider(grid);
        row(
                grid,
                "pin",
                "精确定位",
                AutoDuty.fine(this) ? "已允许" : "去允许",
                AutoDuty.fine(this),
                this::foreground);
        if (Build.VERSION.SDK_INT >= 29) {
            divider(grid);
            row(
                    grid,
                    "phone",
                    "后台定位",
                    AutoDuty.background(this) ? "始终允许" : "去设置",
                    AutoDuty.background(this),
                    this::background);
        }
        if (!AutoDuty.gps(this)) {
            divider(grid);
            row(grid, "pin", "手机位置服务", "去开启", false, this::systemLocation);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            divider(grid);
            row(
                    grid,
                    "clock",
                    "闹钟和提醒",
                    AutoDuty.exact(this) ? "已允许" : "去允许",
                    AutoDuty.exact(this),
                    this::alarm);
        }
        gap(body, 13);
        add(body, hint("按设定时间核对当天的校内住宿打卡。仅执行时让学校页面使用手机真实位置，成功、失败或跳过都会通知。"));
        gap(body, 7);
        add(body, hint("如使用 iQOO 或 vivo，请允许应用自启动和后台运行。登录过期需重新登录，系统强行停止应用后请重新打开。"));
        if (on && issue != null) {
            gap(body, 8);
            TextView t = add(body, hint(issue.detail));
            t.setTextColor(ERROR);
        }
        LinearLayout bottom = add(root, stack());
        pad(bottom, pad(), 8, pad(), 12);
        if (on) {
            if (!running && AutoDuty.needsLogin(this))
                add(bottom, pill("user", "重新登录学校", true, this::school), MATCH, 48);
            else if (!running && issue != null)
                add(bottom, pill("switch", "检查缺失权限", true, () -> request(issue)), MATCH, 48);
            else if (running)
                add(
                        bottom,
                        pill(
                                "close",
                                "停止本次",
                                true,
                                () -> {
                                    AutoDuty.cancel(this);
                                    draw();
                                }),
                        MATCH,
                        48);
            else add(bottom, pill("check", "完成", true, this::finish), MATCH, 48);
            gap(bottom, 4);
            TextView disable = add(bottom, mid("关闭自动打卡", 14, ERROR, true), MATCH, 40);
            tap(
                    disable,
                    14,
                    () -> {
                        disable(this);
                        draw();
                    });
        } else {
            String title =
                    !logged
                            ? "查询学校状态"
                            : issue == Outcome.NOTIFICATIONS
                                    ? "允许结果通知"
                                    : !AutoDuty.fine(this)
                                            ? "允许精确定位"
                                            : !AutoDuty.background(this)
                                                    ? "设置后台定位"
                                                    : issue == Outcome.DISABLED_LOCATION
                                                            ? "开启手机定位"
                                                            : issue == Outcome.EXACT
                                                                    ? "允许闹钟和提醒"
                                                                    : "开启自动打卡";
            add(
                    bottom,
                    pill(
                            "duty",
                            title,
                            true,
                            () -> {
                                if (!AutoDuty.checked(this)) {
                                    school();
                                    return;
                                }
                                Outcome next = AutoDuty.missing(this);
                                if (next != null) {
                                    request(next);
                                    return;
                                }
                                agree();
                            }),
                    MATCH,
                    50);
        }
        ScrollView v = list;
        if (y > 0) v.post(() -> v.scrollTo(0, y));
    }

    private void row(
            LinearLayout box, String icon, String label, String value, boolean ok, Runnable open) {
        LinearLayout r = add(box, line());
        r.setMinimumHeight(dp(height() < 760 ? 46 : 51));
        add(r, icon(icon, BLUE, 19), 22, 25);
        gap(r, 9);
        add(r, text(label, narrow() ? 14 : 15, INK, false), 0, WRAP, 1);
        add(r, one(value, 13, ok ? TEAL : BLUE, true), WRAP, WRAP);
        gap(r, 4);
        add(r, icon("right", MUTED, 15), 17, 25);
        tap(r, 12, open);
    }

    static void disable(Ui a) {
        AutoDuty.set(a, false, AutoDuty.minute(a));
        a.toast("已关闭自动打卡");
    }

    static void pick(Ui a, Runnable refresh) {
        if (AutoDuty.busy(a)) {
            a.toast("任务运行中，请稍后修改");
            return;
        }
        int time = AutoDuty.minute(a);
        new TimePickerDialog(
                        a,
                        (v, h, m) -> {
                            boolean enabled = AutoDuty.enabled(a);
                            if (!AutoDuty.set(a, enabled, h * 60 + m)) {
                                a.toast("未能保存，请检查自动打卡权限");
                                return;
                            }
                            a.toast(
                                    enabled
                                            ? "下次执行  " + AutoDuty.nextText(a)
                                            : "每天 " + DutyReminder.display(h * 60 + m) + "，开启后生效");
                            refresh.run();
                        },
                        time / 60,
                        time % 60,
                        true)
                .show();
    }

    private void agree() {
        String time = DutyReminder.display(AutoDuty.minute(this));
        new AlertDialog.Builder(this)
                .setTitle("每天 " + time + " 自动打卡？")
                .setMessage(
                        "按北京时间运行，使用本应用中你本人的智慧学工登录。即使锁屏或离开应用，也会在执行期间向学校打卡页提供本机真实位置，尝试提交一次校内住宿打卡。\n\n"
                                + "学校已记录时跳过，无法确认时通知你核实，不重复提交。可随时关闭。")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                        "确认开启",
                        (d, id) -> {
                            if (AutoDuty.set(this, true, AutoDuty.minute(this))) {
                                toast("已开启，下次执行  " + AutoDuty.nextText(this));
                                finish();
                            } else {
                                toast("未能开启，请重新检查运行条件");
                                draw();
                            }
                        })
                .show();
    }

    private void request(Outcome issue) {
        if (issue == Outcome.NOTIFICATIONS) notifications();
        else if (issue == Outcome.PERMISSION) {
            if (!AutoDuty.fine(this)) foreground();
            else background();
        } else if (issue == Outcome.DISABLED_LOCATION) systemLocation();
        else if (issue == Outcome.EXACT) alarm();
    }

    private void school() {
        if (AutoDuty.busy(this) || CheckinActivity.active) {
            toast("正在核对，请稍后再试");
            return;
        }
        startActivity(CheckinActivity.launch(this, CheckinActivity.SUMMARY));
    }

    private Uri pkg() {
        return Uri.parse("package:" + getPackageName());
    }

    private void launch(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg()));
            } catch (RuntimeException x) {
                toast("请在系统设置中打开 ZoneNaN 课表权限");
            }
        }
    }

    private void systemLocation() {
        launch(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    private void details() {
        launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg()));
    }

    private void alarm() {
        if (Build.VERSION.SDK_INT >= 31)
            launch(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg()));
    }

    private boolean ask(int key, String test, String... permissions) {
        if (AutoDuty.permission(this, test)) return false;
        SharedPreferences store = AutoDuty.prefs(this);
        if (store.getBoolean("asked" + key, false) && !shouldShowRequestPermissionRationale(test))
            return false;
        store.edit().putBoolean("asked" + key, true).apply();
        requestPermissions(permissions, key);
        return true;
    }

    private void notifications() {
        if (Build.VERSION.SDK_INT >= 33
                && ask(
                        NOTIFY,
                        Manifest.permission.POST_NOTIFICATIONS,
                        Manifest.permission.POST_NOTIFICATIONS)) return;
        NotificationManager n = getSystemService(NotificationManager.class);
        if (n.areNotificationsEnabled())
            launch(
                    new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                            .putExtra(Settings.EXTRA_CHANNEL_ID, DutyReports.RESULT));
        else
            launch(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void foreground() {
        if (!ask(
                FOREGROUND,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION)) details();
    }

    private void background() {
        if (!AutoDuty.fine(this)) {
            foreground();
            return;
        }
        if (Build.VERSION.SDK_INT < 29 || AutoDuty.background(this)) {
            details();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("允许定时任务使用位置")
                .setMessage(
                        "到点后，即使应用在后台，学校页面也需要读取手机的实际位置。只在任务运行期间使用，应用不保存坐标。\n\n"
                                + "请在「权限 → 位置」选择「始终允许」，并打开精确位置。返回后还需确认开启自动打卡。")
                .setNegativeButton("暂不开启", null)
                .setPositiveButton(
                        "去设置",
                        (d, id) -> {
                            if (Build.VERSION.SDK_INT == 29
                                    && ask(
                                            BACKGROUND,
                                            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                                            Manifest.permission.ACCESS_BACKGROUND_LOCATION)) return;
                            details();
                        })
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        super.onRequestPermissionsResult(req, names, results);
        draw();
    }
}
