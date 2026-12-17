package io.github.shizhenio.zonenan;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;

public final class CampusActivity extends Ui implements SchoolSync.Listener {
    private SchoolSync engine;
    private TextView host, status, go;
    private FrameLayout frame;
    private ProgressBar bar, steps;
    private TextView counter, operation;
    private View panel;
    private int scope;
    private boolean done;
    private AlertDialog decision;

    static Intent launch(Context c, int scope) {
        return new Intent(c, CampusActivity.class).putExtra("scope", scope);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        interceptBack(true);
        scope = getIntent().getIntExtra("scope", 0);
        if (scope < -1 || scope > SchoolData.COUNT) {
            finish();
            return;
        }
        getWindow()
                .setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root = stack();
        root.setBackgroundColor(WHITE);
        root.setOnApplyWindowInsetsListener(
                (v, in) -> {
                    v.setPadding(
                            in.getSystemWindowInsetLeft(),
                            in.getSystemWindowInsetTop(),
                            in.getSystemWindowInsetRight(),
                            in.getSystemWindowInsetBottom());
                    return in;
                });
        LinearLayout head = add(root, line());
        pad(head, 6, 4, 12, 4);
        add(head, tool("close", "取消并返回", this::close), 44, 44);
        add(head, icon("lock", TEAL, 16), 18, 34);
        gap(head, 5);
        host = add(head, one("连接学校", 15, INK, true), 0, WRAP, 1);
        go = add(head, chip("个人中心", BLUE, SOFT), WRAP, 36);
        tap(
                go,
                15,
                () -> {
                    if (engine != null) engine.center();
                });
        status = add(root, text("正在打开中南大学…", 13, TEXT, false));
        pad(status, 16, 10);
        status.setBackgroundColor(BG);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        add(root, bar, MATCH, 3);
        frame = add(root, new FrameLayout(this), MATCH, 0, 1);
        setContentView(root);
        begin();
    }

    private void begin() {
        SchoolSync.stopBackground();
        done = false;
        panel = null;
        frame.removeAllViews();
        bar.setVisibility(View.VISIBLE);
        go.setVisibility(View.VISIBLE);
        engine = new SchoolSync(this, scope, false, this);
        engine.start();
    }

    @Override
    public void attached(WebView view) {
        layer(frame, view, MATCH, MATCH, 0);
    }

    @Override
    public void progress(String name, String label) {
        host.setText(name.isEmpty() ? "连接学校" : name);
        status.setText(label);
        boolean working = engine != null && (engine.reading || engine.committing || engine.asked);
        go.setVisibility(working ? View.GONE : View.VISIBLE);
        if (working && engine.wanted != null) showProgress(label);
    }

    private void showProgress(String label) {
        if (panel == null) {
            if (engine.web != null) {
                hideKeyboard(engine.web);
                engine.web.clearFocus();
                engine.web.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            FrameLayout cover = layer(frame, new FrameLayout(this), MATCH, MATCH, 0);
            panel = cover;
            cover.setClickable(true);
            cover.setBackgroundColor(BG);
            LinearLayout box = stack();
            pad(box, pad(), 18);
            FrameLayout banner = add(box, new FrameLayout(this), MATCH, narrow() ? 155 : 184);
            layer(banner, new Art.Sky(this, false), MATCH, MATCH, 0);
            LinearLayout brand = stack();
            pad(brand, 21, 14);
            add(brand, chip("中南大学    ·    " + SchoolData.TERM, WHITE, 0x33ffffff), WRAP, WRAP);
            gap(brand, 14);
            add(brand, one("正在更新课表", 25, WHITE, true));
            gap(brand, 7);
            counter = add(brand, one("", 15, 0xffedf3ff, true));
            layer(banner, brand, MATCH, WRAP, Gravity.CENTER_VERTICAL);
            gap(box, 14);
            LinearLayout card = add(box, group(18, 20));
            operation = add(card, text("", 15, INK, true));
            gap(card, 13);
            steps = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            steps.setIndeterminate(false);
            steps.setMax(engine.wanted.length * 100);
            steps.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));
            add(card, steps, MATCH, 12);
            gap(card, 10);
            add(
                    card,
                    hint(
                            engine.wanted.length > 2
                                    ? "全学期查询可能需要几分钟。请保持本页打开，全部核对后再更新课表。"
                                    : "同步完成后，日程、周课表和桌面组件会一起更新。"));
            gap(box, 15);
            add(box, pill(null, "取消本次同步", false, this::close), MATCH, 48);
            layer(cover, scroll(box), MATCH, WRAP, Gravity.CENTER);
            frame.setKeepScreenOn(true);
        }
        int done = engine.cursor, total = engine.wanted.length;
        counter.setText(getString(R.string.week_progress, done, total));
        int partial =
                engine.week != null && done < total && engine.week.index == engine.wanted[done]
                        ? (engine.entry + 1) * 90 / (engine.week.items.size() + 1)
                        : 0;
        steps.setProgress(done * 100 + partial, true);
        operation.setText(label);
        status.setText("已验证本人的教务账号，正在核对学校排课。");
    }

    @Override
    public void ask(String text, Runnable yes, Runnable no) {
        if (isFinishing() || isDestroyed()) {
            no.run();
            return;
        }
        decision =
                new AlertDialog.Builder(this)
                        .setTitle("请核对排课变动")
                        .setMessage(text)
                        .setNegativeButton("保留原表", (d, i) -> no.run())
                        .setPositiveButton("确认更新", (d, i) -> yes.run())
                        .setOnCancelListener(d -> no.run())
                        .show();
    }

    @Override
    public void complete(boolean ok, String code, String message) {
        if (isDestroyed() || isFinishing()) return;
        if ("cancel".equals(code)) {
            finish();
            return;
        }
        done = ok;
        frame.setKeepScreenOn(false);
        if (ok) setResult(RESULT_OK);
        go.setVisibility(View.GONE);
        bar.setVisibility(View.GONE);
        host.setText("中南大学 · 教务同步");
        status.setText(ok ? "已加密保存，桌面组件已刷新" : "本次未更新，离线数据仍保留");
        frame.removeAllViews();
        LinearLayout box = stack();
        pad(box, 26, 24);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        View symbol = add(box, icon(ok ? "check" : "lock", ok ? TEAL : BLUE, 36), 74, 74);
        symbol.setBackground(round(ok ? 0xffdcf6ee : SOFT, 36));
        gap(box, 18);
        add(box, mid(ok ? "课表已同步" : "同步未完成", 24, INK, true));
        gap(box, 9);
        TextView desc = add(box, text(message, 15, TEXT, false));
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(dp(5), 1);
        gap(box, 24);
        add(
                box,
                pill(
                        ok ? "day" : "switch",
                        ok ? "查看课表" : "重新打开学校",
                        true,
                        ok ? this::close : this::begin),
                MATCH,
                50);
        gap(box, 11);
        if (ok) {
            String auto = CampusJob.enabled(this) ? "已开启自动同步。学校登录过期后，请重新登录。" : "自动同步已关闭，可在「同步」页开启。";
            add(box, hint(auto));
            if (!CampusJob.scheduled(this) && CampusJob.enabled(this))
                add(box, hint("系统尚未安排后台任务，请打开同步页检查。"));
        } else {
            add(box, pill(null, "返回", false, this::close), MATCH, 46);
            gap(box, 14);
            if ("owner".equals(code) || "login".equals(code)) {
                add(
                        box,
                        pill(
                                null,
                                "清除本机登录后重试",
                                false,
                                () ->
                                        SchoolSync.clear(
                                                this,
                                                () -> {
                                                    if (!isDestroyed()) begin();
                                                })));
            }
        }
        layer(frame, scroll(box), MATCH, WRAP, Gravity.CENTER);
    }

    private void close() {
        if (engine != null) engine.stop(false);
        if (done) setResult(RESULT_OK);
        finish();
    }

    @Override
    void handleBack() {
        close();
    }

    @Override
    protected void onDestroy() {
        if (decision != null) decision.dismiss();
        if (engine != null) engine.stop(false);
        super.onDestroy();
    }
}
