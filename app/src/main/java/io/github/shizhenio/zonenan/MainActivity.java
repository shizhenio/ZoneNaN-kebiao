package io.github.shizhenio.zonenan;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Ui {
    private static final int SCHOOL = 24;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout root;
    private ScrollView content;
    private Plan plan;
    private LocalDate selected = Plan.today(), lastToday = Plan.today();
    private int tab = 0;
    private boolean ready, unreadable;
    private float touchX, touchY;
    private boolean gesture = false;
    private final Runnable tick =
            new Runnable() {
                @Override
                public void run() {
                    if (ready && (plan != null || tab == 4)) {
                        LocalDate now = Plan.today();
                        if (!lastToday.equals(now)) {
                            if (selected.equals(lastToday)) selected = now;
                            lastToday = now;
                        }
                        if (tab == 0 || tab == 3 || tab == 4) redraw(true);
                        CampusJob.foreground(MainActivity.this, false);
                    }
                    handler.postDelayed(this, 60000 - System.currentTimeMillis() % 60000 + 350);
                }
            };

    @Override
    public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root = stack();
        root.setBackgroundColor(BG);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        root.setOnApplyWindowInsetsListener(
                (v, ins) -> {
                    int side =
                            Math.max(
                                    0,
                                    (getResources().getDisplayMetrics().widthPixels - dp(720)) / 2);
                    v.setPadding(
                            Math.max(side, ins.getSystemWindowInsetLeft()),
                            ins.getSystemWindowInsetTop(),
                            Math.max(side, ins.getSystemWindowInsetRight()),
                            ins.getSystemWindowInsetBottom());
                    return ins;
                });
        setContentView(root);
        if (saved != null) {
            tab = saved.getInt("tab", 0);
            selected = LocalDate.ofEpochDay(saved.getLong("date", selected.toEpochDay()));
        } else readIntent(getIntent());
        add(root, mid("正在打开课表…", 16, MUTED, false), MATCH, MATCH);
        worker.execute(
                () -> {
                    try {
                        Plan p = Vault.load(getApplicationContext());
                        runOnUiThread(
                                () -> {
                                    if (isDestroyed()) return;
                                    plan = p;
                                    ready = true;
                                    redraw(false);
                                    if (plan != null) Widgets.refresh(this);
                                });
                    } catch (Exception e) {
                        runOnUiThread(
                                () -> {
                                    if (!isDestroyed()) {
                                        ready = true;
                                        unreadable = true;
                                        redraw(false);
                                    }
                                });
                    }
                });
    }

    @Override
    public void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("tab", tab);
        b.putLong("date", selected.toEpochDay());
    }

    private void readIntent(Intent intent) {
        if ("io.github.shizhenio.zonenan.CHECKIN".equals(intent.getAction())) {
            tab = 4;
            return;
        }
        if ("io.github.shizhenio.zonenan.SYNC".equals(intent.getAction())) {
            tab = 3;
            return;
        }
        boolean week = "io.github.shizhenio.zonenan.WEEK".equals(intent.getAction());
        if (!week && !"io.github.shizhenio.zonenan.DATE".equals(intent.getAction())) return;
        try {
            LocalDate d = LocalDate.parse(intent.getStringExtra("day"));
            if (d.getYear() > 2000 && d.getYear() < 2100) {
                tab = week ? 1 : 0;
                selected = d;
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        readIntent(intent);
        if (ready) redraw(false);
    }

    @Override
    public void onResume() {
        super.onResume();
        CampusJob.watch(changed);
        if (ready)
            try {
                plan = Vault.load(this);
                unreadable = false;
            } catch (Exception ignored) {
                unreadable = true;
            }
        DutyReminder.restoreIfNeeded(this);
        AutoDuty.restore(this, false);
        CampusJob.schedule(this);
        CampusJob.foreground(this, false);
        if (ready) {
            if (selected.equals(lastToday)) selected = Plan.today();
            lastToday = Plan.today();
            redraw(true);
            if (plan != null) Widgets.refresh(this);
        }
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 60000 - System.currentTimeMillis() % 60000 + 350);
    }

    @Override
    public void onPause() {
        CampusJob.unwatch(changed);
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    public void onDestroy() {
        worker.shutdown();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    void handleBack() {
        tab = 0;
        redraw(false);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = e.getX();
            touchY = e.getY();
            gesture = plan != null && tab < 2 && touchY < root.getHeight() - dp(88);
        } else if (action == MotionEvent.ACTION_MOVE && Math.abs(touchY - e.getY()) > dp(50))
            gesture = false;
        else if (action == MotionEvent.ACTION_UP
                && gesture
                && Math.abs(e.getX() - touchX) > dp(74)
                && Math.abs(touchY - e.getY()) < dp(48)) {
            gesture = false;
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            if (tab == 0) select(selected.plusDays(e.getX() < touchX ? 1 : -1), false);
            else changeWeek(e.getX() < touchX ? 1 : -1);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void welcome(LinearLayout box) {
        gap(box, 8);
        FrameLayout banner = add(box, new FrameLayout(this), MATCH, narrow() ? 173 : 202);
        layer(banner, new Art.Sky(this, false), MATCH, MATCH, 0);
        LinearLayout brand = stack();
        pad(brand, 22, 22);
        add(brand, one("ZoneNaN", 17, 0xffeef6ff, true));
        gap(brand, 8);
        add(brand, text("我的课表", 29, WHITE, true));
        gap(brand, 14);
        add(brand, chip("中南大学  ·  离线可查课", WHITE, 0x32ffffff), WRAP, WRAP);
        layer(banner, brand, MATCH, WRAP, Gravity.CENTER_VERTICAL);
        gap(box, 20);
        LinearLayout school = add(box, group(17, 17));
        add(school, text(unreadable ? "本机课表暂时无法打开" : "从学校获取课表", 19, INK, true));
        gap(school, 8);
        add(
                school,
                hint(unreadable ? "请重开应用或恢复上一次课表备份。原文件会保留。" : "首次成功同步后，课表会绑定本机的学校账号。日程、周课表和桌面小组件会一起更新。"));
        gap(school, 16);
        if (unreadable) {
            if (Vault.hasPrevious(this))
                add(school, pill("clock", "恢复上一次课表备份", true, this::restoreLocal), MATCH, 50);
            else add(school, pill("switch", "重新读取课表", true, this::recreate), MATCH, 50);
        } else add(school, pill("user", "直接登录学校查课", true, () -> syncSchool(-1)), MATCH, 50);
        gap(box, 14);
        LinearLayout duty = add(box, group(17, 17));
        LinearLayout row = add(duty, line());
        View icon = add(row, icon("duty", BLUE, 24), 45, 45);
        icon.setBackground(round(SOFT, 14));
        gap(row, 12);
        LinearLayout copy = add(row, stack(), 0, WRAP, 1);
        add(copy, one("每日打卡", 17, INK, true));
        gap(copy, 4);
        add(copy, hint("智慧学工  ·  独立使用"));
        add(row, icon("right", BLUE, 18), 24, 34);
        tap(
                duty,
                18,
                () -> {
                    tab = 4;
                    redraw(false);
                });
        gap(box, 20);
        LinearLayout msg = add(box, line());
        msg.setGravity(Gravity.CENTER);
        add(msg, icon("lock", MUTED, 15), 18, 23);
        gap(msg, 5);
        add(msg, one("学校统一认证  ·  应用不保存密码", 12, MUTED, false), WRAP, WRAP);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent reply) {
        super.onActivityResult(request, result, reply);
        if (request == SCHOOL && result == RESULT_OK) refreshData(true);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        super.onRequestPermissionsResult(req, names, results);
        if (req == DutyReminder.REQUEST && !isDestroyed()) DutyPage.permission(this);
    }

    void closeDuty() {
        tab = 0;
        redraw(false);
    }

    void repaintDuty() {
        if (ready && tab == 4 && !isDestroyed()) redraw(true);
    }

    private void redraw(boolean keepScroll) {
        if (isFinishing()) return;
        if (plan == null && tab != 4) tab = 0;
        interceptBack(tab != 0);
        int y = keepScroll && content != null ? content.getScrollY() : 0;
        root.removeAllViews();
        LinearLayout page = stack();
        int side = tab == 1 ? 6 : pad();
        pad(page, side, 11, side, 24);
        content = add(root, scroll(page), MATCH, 0, 1);
        if (tab == 4) DutyPage.render(this, page, plan == null);
        else if (plan == null) welcome(page);
        else if (tab == 0) dayPage(page);
        else if (tab == 1) weekPage(page);
        else if (tab == 2) settings(page);
        else syncPage(page);
        if (plan != null) navigation();
        if (y > 0) {
            ScrollView target = content;
            target.post(() -> target.scrollTo(0, y));
        }
    }

    private void navigation() {
        LinearLayout nav = add(root, line());
        nav.setBackgroundColor(WHITE);
        nav.setElevation(dp(5));
        pad(nav, 12, 7, 12, 6);
        String[] names = {"日程", "周课表", "桌面", "同步", "打卡"},
                icons = {"day", "week", "widget", "switch", "duty"};
        for (int i : new int[] {0, 1, 4, 2, 3}) {
            int j = i;
            boolean active = tab == i;
            LinearLayout item = add(nav, stack(), 0, WRAP, 1);
            item.setGravity(Gravity.CENTER);
            View icon =
                    add(
                            item,
                            icon(icons[i], active ? BLUE : MUTED, 23),
                            Math.min(58, (width() - 24) / 5),
                            32);
            if (active) icon.setBackground(round(SOFT, 18));
            else if (j == 3 && CampusJob.requiresLogin(this))
                icon.setBackground(round(0xfffee8d8, 18));
            add(item, mid(names[i], 12, active ? BLUE : MUTED, active), MATCH, 21);
            item.setSelected(active);
            tap(
                    item,
                    20,
                    () -> {
                        if (tab == j && j < 2) selected = Plan.today();
                        tab = j;
                        if (j == 1) selected = plan.firstVisible(selected);
                        redraw(false);
                    });
        }
    }

    private void select(LocalDate d, boolean toDay) {
        if (!plan.inTerm(d) && !d.equals(Plan.today())) {
            toast(d.isBefore(plan.first) ? "已到学期第一天" : "已到学期最后一天");
            return;
        }
        if (toDay) tab = 0;
        selected = d;
        redraw(false);
    }

    private void changeWeek(int diff) {
        int w = plan.boundedWeek(selected) + diff;
        if (w < 1 || w > plan.weeks) {
            toast(w < 1 ? "已经是第一周" : "已经是最后一周");
            return;
        }
        select(plan.monday(w).plusDays(selected.getDayOfWeek().getValue() - 1), false);
    }

    private void today() {
        if (!plan.inTerm(Plan.today())) tab = 0;
        select(Plan.today(), false);
    }

    private View modeButton() {
        LinearLayout chip = line();
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(round(SOFT, 15));
        pad(chip, 10, 6);
        add(chip, one(plan.mode(), 12, BLUE, true), WRAP, WRAP);
        gap(chip, 3);
        add(chip, icon("down", BLUE, 14), 14, 18);
        chip.setContentDescription("切换课表，当前" + plan.mode());
        tap(chip, 15, this::chooseMode);
        return chip;
    }

    private void chooseMode() {
        LinearLayout box = stack();
        pad(box, 22, 12, 22, 26);
        Dialog d = sheet(box, false);
        sheetTop(box, "显示哪张课表", d);
        gap(box, 12);
        add(box, hint("手机和桌面小组件会一起切换。"));
        gap(box, 13);
        for (boolean school : new boolean[] {false, true}) {
            boolean checked = plan.school == school;
            LinearLayout row = add(box, line());
            row.setBackground(round(checked ? SOFT : BG, 17));
            pad(row, 15, 16);
            LinearLayout col = add(row, stack(), 0, WRAP, 1);
            add(col, text(school ? "校方原表" : "个人课表", 16, checked ? BLUE : INK, true));
            gap(col, 6);
            add(col, hint(school ? "最近一次从学校读取的排课记录" : "含调课和个人停课标记，建议日常使用"));
            if (checked) add(row, icon("check", BLUE, 21), 28, 26);
            tap(
                    row,
                    16,
                    () -> {
                        Vault.prefs(this).edit().putBoolean("school", school).apply();
                        plan.school = school;
                        d.dismiss();
                        redraw(true);
                        Widgets.refresh(this);
                    });
            gap(box, 10);
        }
    }

    private LinearLayout days(boolean grid) {
        LinearLayout row = line();
        if (!grid) {
            row.setBackground(round(WHITE, 21));
            pad(row, 5, 7);
        }
        if (grid)
            add(
                    row,
                    mid(
                            plan.monday(plan.boundedWeek(selected)).getMonthValue() + "月",
                            11,
                            MUTED,
                            true),
                    40,
                    46);
        LocalDate monday =
                plan.inTerm(selected)
                        ? plan.monday(plan.week(selected))
                        : selected.minusDays(selected.getDayOfWeek().getValue() - 1);
        LocalDate current = Plan.today();
        for (int j = 0; j < 7; j++) {
            LocalDate d = monday.plusDays(j);
            boolean marked = d.equals(selected), isToday = d.equals(current);
            int color = marked ? WHITE : isToday ? BLUE : j >= 5 ? MUTED : INK;
            LinearLayout outer = add(row, stack(), 0, WRAP, 1);
            outer.setGravity(Gravity.CENTER);
            LinearLayout b = edge(outer, stack(), MATCH, WRAP, 1, 0, 1, 0);
            b.setGravity(Gravity.CENTER);
            pad(b, 0, grid ? 4 : 6);
            if (marked || isToday) b.setBackground(round(marked ? BLUE : SOFT, grid ? 12 : 15));
            add(
                    b,
                    mid(
                            isToday ? "今" : Plan.DAYS.substring(j, j + 1),
                            11,
                            marked ? 0xffdee7ff : isToday ? BLUE : MUTED,
                            false),
                    MATCH,
                    grid ? 17 : 18);
            add(
                    b,
                    mid(String.valueOf(d.getDayOfMonth()), grid ? 15 : 17, color, true),
                    MATCH,
                    grid ? 21 : 24);
            List<Plan.Slot> slots = plan.on(d, false);
            if (!grid) {
                LinearLayout dots = add(b, line(), MATCH, 10);
                dots.setGravity(Gravity.CENTER);
                for (int i = 0; i < Math.min(slots.size(), 3); i++) {
                    if (i != 0) gap(dots, 3);
                    View dot = add(dots, new View(this), 4, 4);
                    dot.setBackground(round(marked ? WHITE : Widgets.TINT[slots.get(i).tint], 4));
                }
            }
            b.setContentDescription(d.format(Plan.MMDD) + Plan.day(d) + "，" + slots.size() + " 次课");
            b.setSelected(marked);
            if (plan.inTerm(d)) tap(b, 15, () -> select(d, true));
        }
        return row;
    }

    private void dayPage(LinearLayout body) {
        LocalDateTime now = Plan.now();
        LocalDate today = now.toLocalDate();
        boolean here = selected.equals(today);
        LinearLayout top = add(body, line());
        LinearLayout title = add(top, stack(), 0, WRAP, 1);
        add(
                title,
                one(
                        selected.format(Plan.MMDD) + "  " + Plan.day(selected),
                        narrow() ? 22 : 25,
                        INK,
                        true));
        gap(title, 2);
        LinearLayout week = add(title, line(), WRAP, 25);
        add(
                week,
                one(plan.weekLabel(selected) + "  ·  " + plan.mode(), 13, MUTED, false),
                WRAP,
                WRAP);
        gap(week, 3);
        add(week, icon("down", MUTED, 15), 17, 22);
        tap(title, 14, this::weeks);
        if (!here) {
            TextView back = add(top, chip("今天", BLUE, SOFT), WRAP, 37);
            tap(back, 12, this::today);
            gap(top, 7);
        }
        add(top, tool("search", "搜索课程", this::search), 42, 42);
        gap(top, 8);
        add(top, tool("calendar", "选择教学周", this::weeks), 42, 42);
        gap(body, 15);
        add(body, days(false));
        gap(body, 16);
        List<Plan.Slot> all = plan.on(selected, true), active = plan.on(selected, false);
        Plan.Slot hero = here ? plan.next(now) : plan.firstOf(selected);
        boolean later = false;
        if (hero == null && !here) {
            hero = plan.next(selected.plusDays(1).atStartOfDay());
            later = hero != null;
        }
        add(body, hero(hero, now, here, later), MATCH, narrow() ? 158 : 170);
        gap(body, 23);
        LinearLayout head = add(body, line());
        add(head, one(here ? "今日安排" : "当日安排", 19, INK, true), WRAP, WRAP);
        gap(head, 9);
        add(head, one(active.size() + " 次课", 13, MUTED, false), 0, WRAP, 1);
        add(head, modeButton(), WRAP, WRAP);
        gap(body, 12);
        if (all.isEmpty()) {
            LinearLayout blank = add(body, group(16, 20));
            blank.setGravity(Gravity.CENTER);
            add(blank, icon("leaf", TEAL, 32), 42, 38);
            gap(blank, 6);
            add(blank, mid(plan.inTerm(selected) ? "这一天没有课" : "当前日期不在本学期", 16, INK, true));
            gap(blank, 6);
            add(blank, mid("查看整周安排  ›", 13, BLUE, false));
            tap(
                    blank,
                    20,
                    () -> {
                        tab = 1;
                        selected = plan.firstVisible(selected);
                        redraw(false);
                    });
        } else {
            for (Plan.Slot s : all) {
                add(body, agenda(s, now));
                gap(body, 10);
            }
        }
        if (plan.inTerm(selected)) {
            gap(body, 4);
            String stamp = plan.known(selected) ? plan.stamps[plan.week(selected) - 1] : "未同步";
            TextView sync =
                    add(
                            body,
                            mid(
                                    CampusJob.requiresLogin(this)
                                            ? "学校登录已过期 · 点此重新认证"
                                            : "第 "
                                                    + plan.week(selected)
                                                    + " 周校方记录  ·  "
                                                    + stamp
                                                    + "  ›",
                                    12,
                                    CampusJob.requiresLogin(this) ? ERROR : MUTED,
                                    false),
                            MATCH,
                            40);
            tap(
                    sync,
                    14,
                    () -> {
                        tab = 3;
                        redraw(false);
                    });
        }
    }

    private FrameLayout hero(Plan.Slot s, LocalDateTime at, boolean today, boolean later) {
        FrameLayout f = new FrameLayout(this);
        layer(f, new Art.Sky(this, false), MATCH, MATCH, 0);
        LinearLayout box = stack();
        int side = narrow() ? 16 : 21;
        pad(box, side, 13, side, 13);
        box.setGravity(Gravity.CENTER_VERTICAL);
        layer(f, box, MATCH, MATCH, 0);
        String tag, big, times, room;
        if (s == null) {
            tag = today ? "今日课表" : "课程安排";
            big = "暂无后续课程";
            times = "点此查看学期安排";
            room = plan.term;
        } else {
            boolean live = s.active(at);
            String rel = Plan.relative(s.date, at.toLocalDate());
            tag =
                    today
                            ? (live
                                    ? "正在上课"
                                    : s.date.equals(at.toLocalDate())
                                            ? "下一节课  ·  "
                                                    + Plan.duration(
                                                            ChronoUnit.MINUTES.between(at, s.start))
                                            : "下一节课  ·  " + rel)
                            : later ? "下次上课  ·  " + s.date.format(Plan.MD) : "当日第一节";
            big = s.name;
            times = s.time();
            room = s.where();
        }
        add(box, chip(tag, WHITE, 0x30ffffff), WRAP, WRAP);
        gap(box, 10);
        TextView name = add(box, one(big, 23, WHITE, true), MATCH, 34);
        name.setAutoSizeTextTypeUniformWithConfiguration(
                14, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        name.setPadding(0, 0, dp(narrow() ? 52 : 86), 0);
        gap(box, 6);
        LinearLayout when = add(box, line());
        add(when, icon("clock", 0xffe3ecff, 16), 17, 21);
        gap(when, 6);
        add(when, one(times, 14, WHITE, true), 0, 24, 1);
        gap(box, 3);
        LinearLayout loc = add(box, line());
        add(loc, icon("pin", 0xffe3ecff, 16), 17, 21);
        gap(loc, 6);
        TextView where = add(loc, one(room, 14, WHITE, false), 0, 23, 1);
        where.setPadding(0, 0, dp(83), 0);
        tap(
                f,
                24,
                () -> {
                    if (s != null) detail(s);
                    else weeks();
                });
        return f;
    }

    private LinearLayout agenda(Plan.Slot s, LocalDateTime at) {
        LinearLayout row = line();
        row.setBackground(round(WHITE, 19));
        pad(row, narrow() ? 12 : 16, 15);
        boolean live = s.active(at);
        int fg = s.stopped ? MUTED : INK, accent = s.stopped ? 0xffb4c1d2 : Widgets.TINT[s.tint];
        LinearLayout time = add(row, stack(), narrow() ? 54 : 62, WRAP);
        add(time, one(s.start.format(Plan.CLOCK), narrow() ? 15 : 17, live ? BLUE : fg, true));
        gap(time, 5);
        add(time, one(s.end.format(Plan.CLOCK), 13, MUTED, false));
        View marker = add(row, new View(this), 4, 46);
        marker.setBackground(round(accent, 4));
        gap(row, narrow() ? 10 : 14);
        LinearLayout metadata = add(row, stack(), 0, WRAP, 1);
        LinearLayout names = add(metadata, line());
        TextView title = add(names, one(s.name, 16, fg, true), 0, WRAP, 1);
        if (s.stopped) title.setPaintFlags(title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        String state =
                s.stopped
                        ? "停课"
                        : live
                                ? "进行中"
                                : !s.label().isEmpty()
                                        ? s.label()
                                        : !s.end.isAfter(at) ? "已结束" : "";
        if (!state.isEmpty()) {
            TextView note =
                    add(
                            names,
                            chip(
                                    state,
                                    s.stopped ? ERROR : live ? TEAL : TEXT,
                                    s.stopped ? 0xffffeef0 : live ? 0xffdbf7ef : BG),
                            WRAP,
                            WRAP);
            pad(note, 7, 3);
            note.setTextSize(11);
        }
        gap(metadata, 6);
        LinearLayout second = add(metadata, line());
        add(second, icon("pin", MUTED, 15), 15, 19);
        gap(second, 4);
        add(second, one(s.where() + "   ·   " + s.sections(), 13, MUTED, false), 0, WRAP, 1);
        tap(row, 19, () -> detail(s));
        return row;
    }

    private void weekPage(LinearLayout body) {
        selected = plan.firstVisible(selected);
        int w = plan.week(selected);
        LinearLayout top = add(body, line());
        pad(top, 8, 1);
        LinearLayout title = add(top, line(), 0, 46, 1);
        add(title, one("第 " + w + " 周", 23, INK, true), WRAP, WRAP);
        gap(title, 5);
        add(title, icon("down", INK, 18), 24, 32);
        tap(title, 15, this::weeks);
        TextView back = add(top, chip("今天", BLUE, SOFT), WRAP, 36);
        tap(back, 10, this::today);
        gap(top, 7);
        add(top, tool("left", "上一周", () -> changeWeek(-1)), 40, 40).setAlpha(w > 1 ? 1 : .35f);
        gap(top, 5);
        add(top, tool("right", "下一周", () -> changeWeek(1)), 40, 40)
                .setAlpha(w < plan.weeks ? 1 : .35f);
        gap(body, 6);
        LinearLayout meta = add(body, line());
        pad(meta, 9, 0);
        add(
                meta,
                one(
                        plan.monday(w).format(Plan.MD)
                                + " – "
                                + plan.monday(w).plusDays(6).format(Plan.MD)
                                + "  ·  "
                                + plan.count(w)
                                + " 次课",
                        13,
                        MUTED,
                        false),
                0,
                WRAP,
                1);
        add(meta, modeButton(), WRAP, WRAP);
        gap(body, 12);
        add(body, days(true));
        gap(body, 6);
        LinearLayout grid = add(body, group(0, 4));
        int cell = Math.min(135, Math.max(narrow() ? 106 : 92, (height() - 314) / 6));
        float scaled = Math.max(1, Math.min(font(), 1.35f));
        cell = (int) (cell * scaled);
        for (int k = 0; k < 6; k++) {
            int a = k * 2;
            LinearLayout row = add(grid, line());
            LinearLayout time = add(row, stack(), 40, cell);
            time.setGravity(Gravity.CENTER);
            add(time, mid(plan.starts[a].format(Plan.CLOCK), 10, MUTED, false));
            gap(time, 6);
            add(time, mid((a + 1) + "–" + (a + 2), 11, TEXT, true));
            gap(time, 6);
            add(time, mid(plan.ends[a + 1].format(Plan.CLOCK), 10, MUTED, false));
            for (int i = 0; i < 7; i++) {
                LocalDate d = plan.monday(w).plusDays(i);
                LinearLayout col = add(row, stack(), 0, WRAP, 1);
                LinearLayout slot = edge(col, stack(), MATCH, cell - 4, 1, 2, 1, 2);
                List<Plan.Slot> entries = new ArrayList<>();
                for (Plan.Slot s : plan.on(d, true))
                    if (s.a <= a + 2 && s.b >= a + 1) entries.add(s);
                if (entries.isEmpty()) {
                    slot.setBackground(round(d.equals(selected) ? 0xffedf3ff : 0xfff8faff, 9));
                    slot.setContentDescription(
                            d.format(Plan.MMDD) + " 第 " + (a + 1) + " 至 " + (a + 2) + " 节空闲");
                    tap(slot, 9, () -> select(d, true));
                } else
                    for (Plan.Slot s : entries) {
                        LinearLayout tile = add(slot, stack(), MATCH, 0, 1);
                        pad(tile, 2, 5, 2, 5);
                        tile.setGravity(Gravity.CENTER);
                        tile.setBackground(round(s.stopped ? 0xffeef1f5 : LIGHT[s.tint], 9));
                        int ink = s.stopped ? MUTED : DEEP[s.tint];
                        String extra = s.stopped ? "停课" : s.room.isEmpty() ? "待定" : s.room;
                        if (!s.stopped && s.state.equals("adjusted")) extra = "调 · " + extra;
                        TextView name =
                                add(
                                        tile,
                                        text(Plan.fitTitle(s.name), narrow() ? 11 : 12, ink, true),
                                        MATCH,
                                        0,
                                        1);
                        name.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
                        if (Build.VERSION.SDK_INT >= 29) {
                            name.setBreakStrategy(
                                    android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
                        }
                        name.setMaxLines(narrow() ? 5 : 4);
                        name.setEllipsize(TextUtils.TruncateAt.END);
                        if (s.stopped)
                            name.setPaintFlags(name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                        gap(tile, 3);
                        TextView loc =
                                add(
                                        tile,
                                        text(extra, 10, s.stopped ? ERROR : ink, false),
                                        MATCH,
                                        entries.size() > 1 ? 13 : 28);
                        loc.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
                        loc.setMaxLines(entries.size() > 1 ? 1 : 2);
                        loc.setEllipsize(TextUtils.TruncateAt.END);
                        tile.setContentDescription(
                                Plan.day(s.date) + " " + s.sections() + " " + s.name + " " + extra);
                        tap(tile, 9, () -> detail(s));
                    }
            }
        }
        gap(body, 12);
        LinearLayout footer = add(body, line());
        pad(footer, 6, 0);
        add(footer, one("左右滑动换周，点日期查看当天", 12, MUTED, false), 0, WRAP, 1);
        LinearLayout search = add(footer, line(), WRAP, 36);
        pad(search, 8, 0);
        add(search, icon("search", BLUE, 16), 20, 22);
        gap(search, 3);
        add(search, one("查课程", 13, BLUE, true), WRAP, WRAP);
        tap(search, 14, this::search);
    }

    private void weeks() {
        LinearLayout box = stack();
        pad(box, 20, 12, 20, 25);
        Dialog d = sheet(box, false);
        sheetTop(box, "选择教学周", d);
        gap(box, 6);
        add(box, hint(plan.term + "   ·   " + plan.first.format(Plan.MMDD) + " 开学"));
        gap(box, 14);
        int count = narrow() ? 3 : 4;
        for (int w = 1; w <= plan.weeks; w += count) {
            LinearLayout row = add(box, line());
            for (int j = 0; j < count; j++) {
                final int i = w + j;
                LinearLayout cell = add(row, stack(), 0, WRAP, 1);
                if (i > plan.weeks) continue;
                boolean chosen = plan.week(selected) == i, current = plan.week(Plan.today()) == i;
                LinearLayout b = edge(cell, stack(), MATCH, 62, 3, 4, 3, 4);
                b.setGravity(Gravity.CENTER);
                b.setBackground(
                        chosen
                                ? round(BLUE, 14)
                                : current ? outline(SOFT, BLUE, 14) : round(BG, 14));
                add(
                        b,
                        mid(
                                current ? "本周 · " + i : "第 " + i + " 周",
                                14,
                                chosen ? WHITE : current ? BLUE : INK,
                                true));
                gap(b, 4);
                add(
                        b,
                        mid(
                                plan.monday(i).format(Plan.MD) + " 起",
                                11,
                                chosen ? 0xffe6edff : MUTED,
                                false));
                tap(
                        b,
                        14,
                        () -> {
                            d.dismiss();
                            select(
                                    plan.monday(i).plusDays(selected.getDayOfWeek().getValue() - 1),
                                    false);
                        });
            }
        }
        gap(box, 10);
        add(
                box,
                pill(
                        "day",
                        "回到今天",
                        false,
                        () -> {
                            d.dismiss();
                            today();
                        }));
    }

    private void field(LinearLayout box, String symbol, String label, String value) {
        LinearLayout row = add(box, line());
        pad(row, 0, 11);
        add(row, icon(symbol, MUTED, 18), 20, 23);
        gap(row, 7);
        add(row, one(label, 14, MUTED, false), 65, WRAP);
        TextView v = add(row, text(value, 15, INK, true), 0, WRAP, 1);
        v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        v.setTextIsSelectable(true);
    }

    private void detail(Plan.Slot s) {
        LinearLayout box = stack();
        pad(box, 21, 13, 21, 26);
        Dialog d = sheet(box, false);
        LinearLayout top = add(box, line());
        add(top, chip(plan.mode(), DEEP[s.tint], LIGHT[s.tint]), WRAP, WRAP);
        if (!s.label().isEmpty()) {
            gap(top, 8);
            add(
                    top,
                    chip(s.label(), s.stopped ? ERROR : BLUE, s.stopped ? 0xffffeff0 : SOFT),
                    WRAP,
                    WRAP);
        }
        spring(top);
        View close = add(top, tool("close", "关闭", d::dismiss), 40, 40);
        gap(box, 8);
        add(box, text(s.name, 24, INK, true));
        gap(box, 6);
        add(
                box,
                hint(
                        s.date.getYear()
                                + " 年 "
                                + s.date.format(Plan.MMDD)
                                + "  "
                                + Plan.day(s.date)
                                + "   ·   "
                                + plan.weekLabel(s.date)));
        gap(box, 14);
        LinearLayout details = add(box, group(14, 5));
        details.setBackground(round(BG, 18));
        field(details, "clock", "时间", s.time());
        divider(details);
        field(details, "book", "节次", s.sections());
        divider(details);
        field(details, "pin", "教室", s.where());
        divider(details);
        field(details, "user", "教师", s.teacher.isEmpty() ? "未填写" : s.teacher);
        gap(box, 12);
        List<Plan.Slot> matches = new ArrayList<>();
        Set<Integer> ws = new TreeSet<>();
        for (Plan.Slot t : plan.all())
            if (s.name.equals(t.name) && !t.stopped) {
                matches.add(t);
                ws.add(plan.week(t.date));
            }
        if (!ws.isEmpty()) {
            String label = "共 " + matches.size() + " 次课    ·    第 " + weekRanges(ws) + " 周";
            add(box, hint(label));
            gap(box, 7);
        }
        if (s.school) {
            add(
                    box,
                    hint(
                            "校方读取时间  "
                                    + plan.stamps[plan.week(s.date) - 1]
                                    + (s.confirmed ? "" : "\n教师和教室参考本机记录。")));
        } else {
            add(box, hint(s.edited ? "本节课已在手机上修改。" : "停课操作只影响本次课和手机桌面。"));
        }
        gap(box, 18);
        add(
                box,
                pill(
                        "calendar",
                        "查看这一天",
                        true,
                        () -> {
                            d.dismiss();
                            select(s.date, true);
                        }));
        if (!s.school) {
            gap(box, 9);
            String action = s.stopped ? "恢复这节课" : "标记本次停课";
            add(
                    box,
                    pill(
                            s.stopped ? "check" : "edit",
                            action,
                            false,
                            () -> {
                                new AlertDialog.Builder(this)
                                        .setTitle(action + "？")
                                        .setMessage(
                                                s.date.format(Plan.MMDD)
                                                        + "  "
                                                        + s.time()
                                                        + "\n"
                                                        + s.name
                                                        + "\n\n仅修改手机个人课表，之后可以撤销。")
                                        .setNegativeButton("取消", null)
                                        .setPositiveButton(
                                                "确认",
                                                (dlg, i) -> {
                                                    SharedPreferences.Editor edit =
                                                            Vault.prefs(this).edit();
                                                    if (s.edited) edit.remove(s.key);
                                                    else edit.putBoolean(s.key, !s.stopped);
                                                    edit.apply();
                                                    d.dismiss();
                                                    reload();
                                                })
                                        .show();
                            }));
        }
    }

    private String weekRanges(Set<Integer> ints) {
        List<String> groups = new ArrayList<>();
        int start = 0, end = 0;
        for (int n : ints) {
            if (n != end + 1 && end != 0) {
                groups.add(start == end ? "" + start : start + "–" + end);
                start = n;
            }
            if (start == 0) start = n;
            end = n;
        }
        groups.add(start == end ? "" + start : start + "–" + end);
        return TextUtils.join("、", groups);
    }

    private void reload() {
        try {
            Vault.invalidate();
            plan = Vault.load(this);
            redraw(true);
            Widgets.refresh(this);
            toast("已更新个人课表和桌面组件");
        } catch (Exception e) {
            toast("未能刷新课表，请重新打开");
        }
    }

    private void search() {
        LinearLayout box = stack();
        pad(box, 20, 12, 20, 26);
        Dialog d = sheet(box, true);
        sheetTop(box, "查课程", d);
        gap(box, 12);
        EditText query = add(box, input("输入课程名、教师或教室"));
        gap(box, 10);
        TextView summary = add(box, hint(""));
        gap(box, 6);
        LinearLayout found = stack();
        add(box, scroll(found), MATCH, Math.min(390, Math.max(204, (int) (height() * .46))));
        Runnable show =
                () -> {
                    String filter = query.getText().toString().trim();
                    LocalDate now = Plan.today();
                    List<Plan.Slot> results = new ArrayList<>();
                    for (Plan.Slot s : plan.all()) if (s.contains(filter)) results.add(s);
                    results.sort(
                            Comparator.comparingInt((Plan.Slot s) -> s.date.isBefore(now) ? 1 : 0)
                                    .thenComparingLong(
                                            s -> Math.abs(ChronoUnit.DAYS.between(now, s.date))));
                    found.removeAllViews();
                    summary.setText(
                            getString(R.string.course_matches, plan.mode(), results.size()));
                    if (results.isEmpty()) {
                        gap(found, 34);
                        add(found, mid("没有匹配的课程", 15, MUTED, false));
                    }
                    for (Plan.Slot s : results) {
                        LinearLayout item = add(found, line());
                        pad(item, 0, 11);
                        TextView day =
                                add(
                                        item,
                                        mid(
                                                s.date.format(Plan.MD) + "\n" + Plan.day(s.date),
                                                13,
                                                DEEP[s.tint],
                                                true),
                                        52,
                                        48);
                        day.setSingleLine(false);
                        day.setMaxLines(2);
                        day.setBackground(round(LIGHT[s.tint], 12));
                        gap(item, 12);
                        LinearLayout meta = add(item, stack(), 0, WRAP, 1);
                        add(meta, one((s.stopped ? "[停课]  " : "") + s.name, 15, INK, true));
                        gap(meta, 4);
                        add(
                                meta,
                                one(
                                        s.start.format(Plan.CLOCK)
                                                + "   "
                                                + s.where()
                                                + "   "
                                                + s.teacher,
                                        13,
                                        MUTED,
                                        false));
                        add(item, icon("right", MUTED, 17), 23, 24);
                        divider(found);
                        tap(
                                item,
                                13,
                                () -> {
                                    hideKeyboard(query);
                                    d.dismiss();
                                    detail(s);
                                });
                    }
                    ((ScrollView) found.getParent()).scrollTo(0, 0);
                };
        query.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        handler.removeCallbacks(show);
                        handler.postDelayed(show, 115);
                    }
                });
        query.setOnEditorActionListener(
                (v, a, e) -> {
                    hideKeyboard(query);
                    return true;
                });
        show.run();
    }

    private final Runnable changed =
            () -> {
                if (plan != null) refreshData(false);
                else if (tab == 4) repaintDuty();
            };

    private void refreshData(boolean goHome) {
        if (isDestroyed() || isFinishing()) return;
        try {
            Plan p = Vault.load(this);
            if (p == null) return;
            plan = p;
            ready = true;
            if (goHome) {
                tab = 0;
                selected = Plan.today();
            }
            redraw(!goHome);
            Widgets.refresh(this);
        } catch (Exception ex) {
            toast("请重新打开课表");
        }
    }

    private void syncSchool(int scope) {
        if (AutoDuty.busy(this)) {
            toast("正在核对打卡结果，请稍后再同步");
            return;
        }
        if (!CampusJob.linked(this) && !CampusJob.state(this).getBoolean("consent", false)) {
            LinearLayout box = stack();
            pad(box, 22, 14, 22, 24);
            Dialog d = sheet(box, false);
            sheetTop(box, "登录中南大学", d);
            gap(box, 9);
            add(box, hint("使用学校统一身份认证。只在 ca.csu.edu.cn 输入账号密码。首次成功同步后，本机课表会与该账号绑定。"));
            gap(box, 14);
            LinearLayout auto = add(box, line());
            add(auto, one("登录后自动同步", 16, INK, true), 0, WRAP, 1);
            Switch sw = add(auto, new Switch(this), WRAP, 46);
            sw.setChecked(CampusJob.state(this).getBoolean("auto", true));
            sw.setContentDescription("登录后自动同步");
            add(
                    box,
                    hint(
                            "允许后，打开应用时自动检查，后台约每 "
                                    + intervalName(CampusJob.interval(this))
                                    + " 检查一次。登录过期会暂停。"));
            if (plan == null) {
                gap(box, 12);
                add(box, hint("首次查询全学期可能需要几分钟，请保持登录页打开。"));
            }
            gap(box, 20);
            add(
                    box,
                    pill(
                            "lock",
                            "前往学校登录",
                            true,
                            () -> {
                                CampusJob.state(this)
                                        .edit()
                                        .putBoolean("auto", sw.isChecked())
                                        .putBoolean("consent", true)
                                        .apply();
                                d.dismiss();
                                startActivityForResult(CampusActivity.launch(this, scope), SCHOOL);
                            }));
            return;
        }
        startActivityForResult(CampusActivity.launch(this, scope), SCHOOL);
    }

    private void syncPage(LinearLayout body) {
        SharedPreferences info = CampusJob.state(this);
        boolean linked = CampusJob.linked(this), logged = linked && !CampusJob.requiresLogin(this);
        boolean need = info.getBoolean("review", false);
        boolean auto = CampusJob.enabled(this);
        String last = info.getString("last", "");
        LinearLayout title = add(body, line());
        add(title, one("学校同步", 25, INK, true), 0, WRAP, 1);
        add(
                title,
                chip(
                        !linked ? "未连接" : !logged ? "需认证" : need ? "待核对" : "已连接",
                        logged && !need ? TEAL : BLUE,
                        logged && !need ? 0xffdcf6ee : SOFT),
                WRAP,
                WRAP);
        gap(body, 7);
        add(body, hint("中南大学  ·  本科网上服务  ·  " + plan.term));
        gap(body, 16);
        LinearLayout banner = add(body, group(18, 19));
        banner.setBackground(round(0xff315de4, 22));
        LinearLayout row = add(banner, line());
        add(row, icon("switch", 0xffdaeaff, 22), 25, 25);
        gap(row, 8);
        add(row, one("最近成功同步", 14, 0xffe0eaff, true), 0, WRAP, 1);
        if (!last.isEmpty())
            add(row, chip(info.getString("lastMode", "学校"), WHITE, 0x30ffffff), WRAP, WRAP);
        gap(banner, 10);
        add(banner, one(last.isEmpty() ? "尚未从手机同步" : last, narrow() ? 21 : 25, WHITE, true));
        gap(banner, 8);
        String report =
                last.isEmpty()
                        ? (linked ? "更新课表和桌面组件" : "登录后更新课表和桌面组件")
                        : info.getString("lastScope", "") + "  ·  " + info.getString("summary", "");
        TextView rows = add(banner, text(report, 13, 0xffedf4ff, false));
        rows.setLineSpacing(dp(4), 1);
        gap(banner, 17);
        LinearLayout go = add(banner, line(), MATCH, 48);
        go.setGravity(Gravity.CENTER);
        go.setBackground(round(WHITE, 14));
        add(go, icon(logged ? "switch" : "lock", BLUE, 20), 22, 22);
        gap(go, 7);
        add(
                go,
                one(logged ? "立即同步本周和下周" : linked ? "重新登录并同步" : "学校登录并同步", 15, BLUE, true),
                WRAP,
                WRAP);
        tap(go, 14, () -> syncSchool(0));
        gap(body, 13);
        String status = CampusJob.message(this);
        if (!CampusJob.connected(this)) status = "当前离线，正在使用上次保存的课表。";
        else if (SchoolSync.running()) status = "正在从学校查询课表…";
        if (!status.endsWith("成功") && !"尚未连接学校".equals(status)) {
            TextView warn = add(body, text(status, 13, 0xff935115, false));
            pad(warn, 13, 11);
            warn.setBackground(round(0xfffff1db, 14));
            gap(body, 13);
        }
        LinearLayout settings = add(body, group(15, 13));
        LinearLayout top = add(settings, line());
        add(top, one("自动同步", 17, INK, true), 0, WRAP, 1);
        Switch toggle = add(top, new Switch(this), WRAP, 40);
        toggle.setChecked(auto);
        toggle.setContentDescription("自动同步课表");
        toggle.setOnCheckedChangeListener(
                (v, value) -> {
                    CampusJob.setAuto(this, value);
                    if (value) CampusJob.foreground(this, true);
                    redraw(true);
                });
        String tip =
                !auto
                        ? "关闭后仍可手动同步。桌面继续按本机课表换日。"
                        : !logged
                                ? "登录后生效，登录失效时自动暂停。"
                                : need
                                        ? "请先手动核对异常周次，再恢复自动同步。"
                                        : CampusJob.scheduled(this)
                                                ? "打开应用时检查本周和下周，5 分钟内不重复。后台按系统调度，省电模式可能延迟更新。"
                                                : "系统尚未安排后台任务，点此重试。";
        TextView note = add(settings, hint(tip));
        if (auto && logged && !CampusJob.scheduled(this))
            tap(
                    note,
                    12,
                    () -> {
                        CampusJob.schedule(this);
                        redraw(true);
                    });
        gap(settings, 12);
        divider(settings);
        gap(settings, 4);
        LinearLayout timing = add(settings, line(), MATCH, 44);
        add(timing, one("后台检查间隔", 15, TEXT, false), 0, WRAP, 1);
        add(timing, one(intervalName(CampusJob.interval(this)), 14, BLUE, true), WRAP, WRAP);
        gap(timing, 4);
        add(timing, icon("right", BLUE, 17), 20, 26);
        tap(timing, 12, this::chooseInterval);
        gap(body, 19);
        add(body, one("按周更新", 18, INK, true));
        gap(body, 8);
        int selectedWeek = plan.boundedWeek(selected);
        LinearLayout options = add(body, line());
        add(
                options,
                pill(null, "第 " + selectedWeek + " 周", false, () -> syncSchool(selectedWeek)),
                0,
                46,
                1);
        gap(options, 10);
        add(options, pill(null, "全学期", false, () -> syncSchool(-1)), 0, 46, 1);
        gap(body, 8);
        add(body, hint("可在周课表切换周次后，单独同步该周。个人停课和调课记录会保留。"));
        gap(body, 17);
        LinearLayout other = add(body, group(14, 5));
        if (Vault.hasPrevious(this)) {
            syncOption(other, "clock", "恢复上一次课表备份", this::restoreLocal);
            divider(other);
        }
        syncOption(other, "user", "清除本机学校登录", this::clearSession);
        gap(body, 13);
        add(body, hint("登录和查询均在学校 HTTPS 页面进行。应用不保存学校密码，登录状态由系统 WebView 管理。"));
    }

    private void syncOption(LinearLayout group, String iconName, String label, Runnable run) {
        LinearLayout row = add(group, line(), MATCH, 51);
        add(row, icon(iconName, BLUE, 19), 23, 25);
        gap(row, 8);
        add(row, one(label, 15, TEXT, false), 0, WRAP, 1);
        add(row, icon("right", MUTED, 18), 20, 25);
        tap(row, 12, run);
    }

    private static String intervalName(int n) {
        return n >= 60 ? (n / 60) + " 小时" : n + " 分钟";
    }

    private void chooseInterval() {
        int[] values = {15, 30, 60, 120};
        String[] labels = new String[4];
        int active = 1;
        for (int i = 0; i < values.length; i++) {
            labels[i] = intervalName(values[i]);
            if (values[i] == CampusJob.interval(this)) active = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("后台检查间隔")
                .setSingleChoiceItems(
                        labels,
                        active,
                        (d, i) -> {
                            CampusJob.toggleInterval(this, values[i]);
                            d.dismiss();
                            redraw(true);
                        })
                .show();
    }

    private void restoreLocal() {
        new AlertDialog.Builder(this)
                .setTitle("恢复备份？")
                .setMessage("将恢复更新前的加密课表，并暂停自动同步。手机停课标记会保留。")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                        "确认恢复",
                        (d, i) -> {
                            CampusJob.setAuto(this, false);
                            try {
                                plan = Vault.restore(this);
                                CampusJob.state(this)
                                        .edit()
                                        .remove("last")
                                        .putString("message", "已恢复上次变动前的课表，自动同步已暂停。")
                                        .apply();
                                refreshData(false);
                                toast("已恢复课表和桌面组件");
                            } catch (Exception e) {
                                toast("恢复失败，原课表已保留");
                            }
                        })
                .show();
    }

    void clearSession() {
        new AlertDialog.Builder(this)
                .setTitle("清除本机学校登录？")
                .setMessage("会退出教务和智慧学工登录，清空打卡摘要，停止自动查课和自动打卡。保留课表、个人停课和每日提醒设置。")
                .setNegativeButton("取消", null)
                .setPositiveButton(
                        "清除登录",
                        (d, i) -> {
                            SchoolSync.clear(
                                    this,
                                    () -> {
                                        if (!isDestroyed()) {
                                            redraw(true);
                                            toast("登录状态已清除");
                                        }
                                    });
                        })
                .show();
    }

    private void settings(LinearLayout body) {
        LinearLayout title = add(body, line());
        add(title, one("桌面课表", 25, INK, true), 0, WRAP, 1);
        add(title, modeButton(), WRAP, WRAP);
        gap(body, 7);
        add(body, hint("小组件跟随所选课表。学校同步后自动更新，点今日课表的刷新图标也可查新。"));
        gap(body, 17);
        LinearLayout preview = add(body, stack());
        preview.setBackground(round(0xffdfe9ff, 24));
        pad(preview, 12, 13);
        int wide = Math.max(230, Math.min(720, width()) - pad() * 2 - 24);
        add(preview, widget(false, wide, 141), MATCH, 141);
        gap(preview, 12);
        LinearLayout mix = add(preview, line());
        int compact = narrow() ? 125 : 147;
        add(mix, widget(true, compact, 146), compact, 146);
        gap(mix, 14);
        LinearLayout tips = add(mix, stack(), 0, WRAP, 1);
        add(tips, one("下一节课", 16, INK, true));
        gap(tips, 7);
        add(tips, text("自动跳过停课，显示下一次上课时间和地点。", 13, TEXT, false));
        gap(body, 14);
        LinearLayout buttons = add(body, group(15, 3));
        weekButton(buttons);
        divider(buttons);
        widgetButton(buttons, false);
        divider(buttons);
        widgetButton(buttons, true);
        gap(body, 10);
        TextView note = add(body, hint("也可长按桌面空白处，在「小组件」或「原子组件」里搜索 ZoneNaN。长按组件可调整大小。"));
        pad(note, 3, 1);
        gap(body, 21);
        add(body, one("课表数据", 18, INK, true));
        gap(body, 10);
        LinearLayout data = add(body, group(16, 16));
        LinearLayout status = add(data, line());
        add(status, one(plan.term, 16, INK, true), 0, WRAP, 1);
        add(status, chip(plan.fromSchool ? "学校同步" : "本机快照", TEAL, 0xffdcf6ee), WRAP, WRAP);
        gap(data, 10);
        add(
                data,
                hint(
                        plan.weeks
                                + " 周    ·    个人 "
                                + plan.count(false)
                                + " 次    ·    校方 "
                                + plan.count(true)
                                + " 次"));
        gap(data, 5);
        add(data, hint((plan.fromSchool ? "学校更新于 " : "本机保存于 ") + plan.snapshot));
        gap(body, 20);
        add(body, mid("ZoneNaN 课表 · 开源版    1.3.0", 12, MUTED, false));
    }

    private View widget(boolean small, int width, int height) {
        RemoteViews rv = Widgets.make(this, plan, small, -1, width, height, Plan.now(), true);
        FrameLayout holder = new FrameLayout(this);
        View v = rv.apply(this, holder);
        layer(holder, v, MATCH, MATCH, 0);
        if (!small) {
            v.findViewById(R.id.w_next)
                    .setOnClickListener(
                            x -> {
                                LocalDate tomorrow = Plan.today().plusDays(1);
                                if (plan.inTerm(tomorrow)) select(tomorrow, true);
                                else toast("明天不在本学期内");
                            });
            v.findViewById(R.id.w_sync)
                    .setOnClickListener(
                            x -> {
                                tab = 3;
                                redraw(false);
                            });
        }
        v.setOnClickListener(x -> pin(small));
        return holder;
    }

    private void weekButton(LinearLayout box) {
        LinearLayout row = add(box, line());
        pad(row, 0, 13);
        add(row, icon("week", BLUE, 22), 29, 36);
        gap(row, 8);
        LinearLayout labels = add(row, stack(), 0, WRAP, 1);
        add(labels, one("整周课表", 15, INK, true));
        gap(labels, 3);
        int count = Weekly.instances(this).length;
        add(labels, one(count > 0 ? "桌面已添加 " + count + " 个" : "支持翻周，可调大小", 12, MUTED, false));
        TextView act = add(row, mid(count > 0 ? "再添加" : "添加", 14, WHITE, true), 72, 36);
        act.setBackground(round(BLUE, 13));
        act.setContentDescription("添加整周课表到桌面");
        tap(row, 16, () -> pin(Weekly.name(this), "整周课表"));
    }

    private void widgetButton(LinearLayout box, boolean small) {
        LinearLayout row = add(box, line());
        pad(row, 0, 13);
        add(row, icon(small ? "clock" : "day", BLUE, 22), 29, 36);
        gap(row, 8);
        LinearLayout labels = add(row, stack(), 0, WRAP, 1);
        add(labels, one((small ? "下一节课   2 × 2" : "今日课表   4 × 2"), 15, INK, true));
        gap(labels, 3);
        int count = Widgets.ids(this, small).length;
        add(
                labels,
                one(
                        count > 0 ? "桌面已添加 " + count + " 个" : small ? "小尺寸，快速看时间" : "可切换今天和明天",
                        12,
                        MUTED,
                        false));
        TextView act = add(row, mid(count > 0 ? "再添加" : "添加", 14, WHITE, true), 72, 36);
        act.setBackground(round(BLUE, 13));
        act.setContentDescription("添加" + (small ? "下一节课" : "今日课表") + "到桌面");
        tap(row, 16, () -> pin(small));
    }

    private void pin(boolean small) {
        pin(Widgets.component(this, small), small ? "下一节课" : "今日课表");
    }

    private void pin(ComponentName widget, String label) {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        try {
            if (m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(widget, null, null))
                return;
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("在桌面添加小组件")
                .setMessage("长按手机桌面空白处，打开「小组件」或「原子组件」，搜索 ZoneNaN 课表，将「" + label + "」拖到桌面。")
                .setPositiveButton("知道了", null)
                .show();
    }
}
