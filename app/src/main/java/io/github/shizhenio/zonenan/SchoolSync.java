package io.github.shizhenio.zonenan;

import android.annotation.SuppressLint;
import android.content.*;
import android.graphics.Bitmap;
import android.net.*;
import android.net.http.SslError;
import android.os.*;
import android.view.*;
import android.webkit.*;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class SchoolSync {
    static final String CENTER = "https://bkwsfw.csu.edu.cn/portal/user-center";
    static final String PORTAL = "bkwsfw.csu.edu.cn", LOGIN = "ca.csu.edu.cn";
    static final String AUTH = "login", NET = "network", DATA = "data";
    static final String WEB_ERROR = "学校页面连接失败，请检查网络后重试。";
    static final String LAYOUT = "未能确认完整的个人课表，已保留本机数据。";
    static final String WRONG_ACCOUNT =
            "当前账号与本机课表不一致，已停止同步。请使用首次同步的账号登录。换账号需先在系统设置中清除应用数据，原课表和设置会一并删除。";
    static final String AUTH_ERROR = "学校登录已过期，请重新认证。";
    static final String REPORT_ERROR = "未找到课表。请打开本科网上服务的个人中心。";
    static final String CHANGE = "查询时页面变化，请重新同步。";
    static final String INVALID = "网页不在教务同步范围内，已停止访问。";
    static final String TERM_ERROR = "请在学校个人课表中选择 " + SchoolData.TERM + " 学期，再重试。";
    static final ExecutorService workers = Executors.newSingleThreadExecutor();

    interface Listener {
        void attached(WebView view);

        void progress(String host, String message);

        void ask(String text, Runnable yes, Runnable no);

        void complete(boolean success, String code, String message);
    }

    interface Reply {
        void read(JSONObject obj) throws Exception;
    }

    // The foreground activity or the background JobService owns the running instance.
    private static java.lang.ref.WeakReference<SchoolSync> current =
            new java.lang.ref.WeakReference<>(null);

    static boolean running() {
        return current.get() != null;
    }

    static void stopBackground() {
        SchoolSync sync = current.get();
        if (sync != null && sync.auto) sync.stop(true);
    }

    final Handler main = new Handler(Looper.getMainLooper());
    final Context owner, app;
    final int scope;
    final boolean auto;
    final Listener cb;
    final List<SchoolData.Week> collected = new ArrayList<>();
    int[] wanted;
    int cursor, entry, generation;
    int retrySerial;
    boolean stopped, reading, committing, asked, seenReport, started, widget;
    String host = "", student = "", source = "", accountTag = "";
    long began, lastNavigation;
    WebView web;
    Plan base;
    SchoolData.Week week;
    SchoolData.Update candidate;

    SchoolSync(Context c, int scope, boolean background, Listener callback) {
        owner = c;
        app = c.getApplicationContext();
        auto = background;
        cb = callback;
        this.scope = scope;
    }

    static String host(String url) {
        if (url == null || url.indexOf('\\') >= 0 || url.matches(".*[\\p{Cntrl}].*")) return "";
        try {
            java.net.URI u = java.net.URI.create(url);
            if (!"https".equalsIgnoreCase(u.getScheme())
                    || u.getRawUserInfo() != null
                    || u.getHost() == null
                    || (u.getPort() != -1 && u.getPort() != 443)) return "";
            String h = u.getHost().toLowerCase(Locale.ROOT);
            if (h.equals(PORTAL) || h.equals(LOGIN)) return h;
        } catch (Exception ignored) {
        }
        return "";
    }

    static boolean report(String address) {
        if (!PORTAL.equals(host(address))) return false;
        String p = Uri.parse(address).getEncodedPath();
        return "/portal/user-center".equals(p) || "/portal/user-center/".equals(p);
    }

    static String text(Context c, String name) throws Exception {
        return new String(Vault.read(c.getAssets().open(name)), StandardCharsets.UTF_8);
    }

    static boolean refreshing() {
        SchoolSync sync = current.get();
        return sync != null && sync.auto && !sync.stopped;
    }

    private boolean alive() {
        return !stopped && current.get() == this;
    }

    private long ms() {
        return SystemClock.elapsedRealtime();
    }

    private void say(String msg) {
        if (alive()) cb.progress(host, msg);
    }

    private void later(int delay, Runnable action) {
        int version = generation;
        main.postDelayed(
                () -> {
                    if (alive() && generation == version) action.run();
                },
                delay);
    }

    void start() {
        if (stopped || started) return;
        started = true;
        if (running()) {
            stopped = true;
            cb.complete(false, "busy", "已有一次同步正在进行。");
            return;
        }
        current = new java.lang.ref.WeakReference<>(this);
        began = lastNavigation = ms();
        if (!CampusJob.connected(app)) {
            fail(NET, "当前没有网络，离线课表仍可用。");
            return;
        }
        try {
            base = Vault.load(app);
            if (auto && (base == null || !CampusJob.mayRun(app, widget))) {
                stop(true);
                return;
            }
            wanted = SchoolData.targets(scope, base == null);
            source = text(app, "school.js");
            CampusJob.state(app).edit().putLong("attempt", System.currentTimeMillis()).apply();
            createBrowser();
            cb.attached(web);
            if (auto) {
                Widgets.refresh(app);
                CampusJob.signal();
            }
            say("正在打开中南大学本科网上服务…");
            web.loadUrl(CENTER);
            main.postDelayed(timeout, 3000);
        } catch (Exception | LinkageError e) {
            fail("webview", "无法启动学校窗口。请在系统设置中启用或更新 Android System WebView，再重新打开。");
        }
    }

    private final Runnable timeout =
            new Runnable() {
                @Override
                public void run() {
                    if (!alive()) return;
                    if (!committing && !asked) {
                        long age = ms() - began;
                        if ((auto && age > 108000) || (!auto && age > 900000)) {
                            fail(NET, "本次同步已超时，旧课表仍可用。");
                            return;
                        }
                        if (!reading
                                && ms() - lastNavigation > 35000
                                && (!host.equals(LOGIN) || auto)) {
                            fail(NET, host.isEmpty() ? WEB_ERROR : REPORT_ERROR);
                            return;
                        }
                    }
                    main.postDelayed(this, 2800);
                }
            };

    @SuppressLint("SetJavaScriptEnabled")
    private void createBrowser() {
        web = new WebView(owner);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setGeolocationEnabled(false);
        s.setSavePassword(false);
        s.setSaveFormData(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        web.setSaveEnabled(false);
        web.setSaveFromParentEnabled(false);
        web.setDownloadListener((url, ua, disposition, mime, size) -> say("此窗口只用于教务登录和查课。"));
        web.setWebChromeClient(
                new WebChromeClient() {
                    @Override
                    public boolean onConsoleMessage(ConsoleMessage m) {
                        return true;
                    }

                    @Override
                    public void onPermissionRequest(PermissionRequest r) {
                        r.deny();
                    }

                    @Override
                    public boolean onShowFileChooser(
                            WebView v, ValueCallback<Uri[]> result, FileChooserParams params) {
                        result.onReceiveValue(null);
                        return true;
                    }
                });
        if (auto) {
            float density = app.getResources().getDisplayMetrics().density;
            int w = Math.round(density * 1200), h = Math.round(density * 1380);
            web.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            web.layout(0, 0, w, h);
        }
        web.setWebViewClient(
                new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        String url = req.getUrl().toString();
                        if (!req.isForMainFrame())
                            return !"https".equalsIgnoreCase(req.getUrl().getScheme());
                        if (host(url).isEmpty()) {
                            main.post(() -> fail("domain", INVALID));
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public void onPageStarted(WebView v, String url, Bitmap icon) {
                        if (!alive()) return;
                        String h = host(url);
                        if (h.isEmpty()) {
                            v.stopLoading();
                            main.post(() -> fail("domain", INVALID));
                            return;
                        }
                        lastNavigation = ms();
                        generation++;
                        host = h;
                        if (asked || committing) return;
                        if (reading) {
                            main.post(
                                    () ->
                                            fail(
                                                    LOGIN.equals(h) ? AUTH : "changed",
                                                    LOGIN.equals(h) ? AUTH_ERROR : CHANGE));
                            return;
                        }
                        if (LOGIN.equals(h)) say("请在学校统一身份认证页面登录。");
                        else say("正在等待教务个人中心载入…");
                    }

                    @Override
                    public void onPageFinished(WebView v, String url) {
                        if (!alive() || asked || committing || reading) return;
                        String actual = web.getUrl();
                        if (host(actual).isEmpty()) return;
                        host = host(actual);
                        if (LOGIN.equals(host)) {
                            say("请只在 ca.csu.edu.cn 输入学校账号和密码。");
                            if (auto)
                                later(
                                        1700,
                                        () -> {
                                            if (LOGIN.equals(host(web.getUrl())))
                                                fail(AUTH, AUTH_ERROR);
                                        });
                            return;
                        }
                        if (!report(actual)) {
                            say("登录通过后，点右上角「个人中心」继续。");
                            later(
                                    2100,
                                    () -> {
                                        if (!report(web.getUrl())
                                                && PORTAL.equals(host(web.getUrl()))
                                                && !seenReport) {
                                            seenReport = true;
                                            web.loadUrl(CENTER);
                                        }
                                    });
                            if (!report(actual)) later(2700, SchoolSync.this::checkRoute);
                            return;
                        }
                        later(530, SchoolSync.this::identify);
                    }

                    @Override
                    public void onReceivedSslError(
                            WebView v, SslErrorHandler action, SslError err) {
                        action.cancel();
                        main.post(() -> fail("ssl", "无法验证学校证书，已停止连接。请检查网络、系统时间及证书。"));
                    }

                    @Override
                    public void onReceivedError(
                            WebView v, WebResourceRequest req, WebResourceError e) {
                        if (req.isForMainFrame())
                            main.post(() -> fail(NET, WEB_ERROR + " (" + e.getErrorCode() + ")"));
                    }

                    @Override
                    public void onReceivedHttpError(
                            WebView v, WebResourceRequest req, WebResourceResponse r) {
                        if (req.isForMainFrame()) {
                            int status = r.getStatusCode();
                            main.post(
                                    () ->
                                            fail(
                                                    status == 401 ? AUTH : NET,
                                                    "学校页面返回 " + status + "，本次未更新。"));
                        }
                    }

                    @Override
                    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                        main.post(() -> fail("webview", "学校窗口已关闭，请重试。"));
                        return true;
                    }
                });
    }

    void center() {
        if (alive() && !reading && !asked && !committing && web != null) {
            seenReport = false;
            web.loadUrl(CENTER);
        }
    }

    private void checkRoute() {
        if (reading || asked || committing || !alive()) return;
        if (report(web.getUrl())) identify();
        else if (PORTAL.equals(host(web.getUrl()))) later(900, this::checkRoute);
    }

    private void request(String op, JSONObject options, Reply reply) {
        if (!alive() || asked || committing) return;
        if (!report(web.getUrl())) {
            if (reading) fail("changed", CHANGE);
            return;
        }
        int version = generation;
        final int serial = ++retrySerial;
        try {
            JSONObject q = options == null ? new JSONObject() : options;
            q.put("op", op).put("term", SchoolData.TERM);
            if (!op.equals("identify")) q.put("student", student).put("week", wanted[cursor]);
            String js = source.replace("__TASK__", q.toString());
            web.evaluateJavascript(
                    js,
                    s -> {
                        if (!alive() || generation != version || serial != retrySerial) return;
                        retrySerial++;
                        if (!report(web.getUrl())) {
                            if (reading) fail("changed", CHANGE);
                            return;
                        }
                        try {
                            if (s == null || s.length() > 180000 || s.equals("null")) {
                                fail("layout", LAYOUT);
                                return;
                            }
                            JSONObject r = new JSONObject(s);
                            String state = r.getString("state");
                            if ("owner".equals(state)
                                    || (!op.equals("identify")
                                            && !"wait".equals(state)
                                            && !student.equals(r.optString("student")))) {
                                fail("owner", WRONG_ACCOUNT);
                                return;
                            }
                            if ("term".equals(state)) {
                                fail("term", TERM_ERROR);
                                return;
                            }
                            if ("layout".equals(state) || "outside".equals(state)) {
                                fail("layout", LAYOUT);
                                return;
                            }
                            if ("blocked".equals(state) || "changed".equals(state)) {
                                fail("changed", CHANGE);
                                return;
                            }
                            reply.read(r);
                        } catch (Exception e) {
                            fail(DATA, LAYOUT);
                        }
                    });
            later(
                    8700,
                    () -> {
                        if (serial == retrySerial) fail(NET, "学校网页未响应，请重新打开。");
                    });
        } catch (Exception ex) {
            fail(DATA, LAYOUT);
        }
    }

    private void identify() {
        if (!alive() || reading || committing || asked) return;
        say("正在核对本人学号…");
        request(
                "identify",
                null,
                answer -> {
                    if (!"ok".equals(answer.getString("state"))) {
                        if (ms() - lastNavigation > 27500) {
                            fail("layout", REPORT_ERROR);
                            return;
                        }
                        later(450, this::identify);
                        return;
                    }
                    if (reading) return;
                    final String account = answer.getString("student");
                    final int nav = generation;
                    reading = true;
                    workers.execute(
                            () -> {
                                try {
                                    String tag = Vault.accountTag(account);
                                    boolean ok = base == null || base.accountTag.equals(tag);
                                    main.post(
                                            () -> {
                                                if (!alive() || nav != generation) return;
                                                if (!ok) {
                                                    fail("owner", WRONG_ACCOUNT);
                                                    return;
                                                }
                                                student = account;
                                                accountTag = tag;
                                                try {
                                                    CookieManager.getInstance().flush();
                                                } catch (Exception ignored) {
                                                }
                                                readNext();
                                            });
                                } catch (Exception e) {
                                    main.post(
                                            () ->
                                                    fail(
                                                            "verify",
                                                            "无法核对账号，请确认教务页已显示本人学号，并检查系统密钥库是否可用。"));
                                }
                            });
                });
    }

    private void readNext() {
        if (!alive()) return;
        if (cursor >= wanted.length) {
            prepareSave();
            return;
        }
        say("第 " + wanted[cursor] + " 周  ·  正在读取课表  " + (cursor + 1) + "/" + wanted.length);
        select(ms(), false);
    }

    private void select(long start, boolean menu) {
        if (ms() - start > 13000) {
            fail("layout", "未找到正确的学期或周次。请在个人课表选择对应学期。");
            return;
        }
        request(
                menu ? "choose" : "open",
                null,
                r -> {
                    String state = r.getString("state");
                    if ("same".equals(state)) stable(ms(), "", 0);
                    else if ("clicked".equals(state)) {
                        if (!menu) later(360, () -> select(start, true));
                        else later(620, () -> stable(ms(), "", 0));
                    } else later(280, () -> select(start, menu));
                });
    }

    private void stable(long start, String last, long since) {
        if (ms() - start > 17000) {
            fail("layout", "第 " + wanted[cursor] + " 周课表未能稳定加载，保留旧课表。");
            return;
        }
        request(
                "read",
                null,
                r -> {
                    if (!"ok".equals(r.getString("state")) || r.optInt("week") != wanted[cursor]) {
                        later(250, () -> stable(start, "", 0));
                        return;
                    }
                    SchoolData.Week value = new SchoolData.Week(wanted[cursor], r);
                    if (!value.signature.equals(last)) {
                        long time = ms();
                        later(410, () -> stable(start, value.signature, time));
                        return;
                    }
                    if (ms() - since < (value.items.isEmpty() ? 2200 : 1040)) {
                        later(340, () -> stable(start, last, since));
                        return;
                    }
                    week = value;
                    entry = 0;
                    more();
                });
    }

    private void more() {
        if (!alive()) return;
        if (entry >= week.items.size()) {
            request(
                    "read",
                    null,
                    r -> {
                        if (!"ok".equals(r.optString("state"))
                                || r.optInt("week") != week.index
                                || !week.signature.equals(r.getJSONArray("slots").toString())) {
                            fail("changed", CHANGE);
                            return;
                        }
                        collected.add(week);
                        cursor++;
                        later(175, this::readNext);
                    });
            return;
        }
        SchoolData.Item item = week.items.get(entry);
        say("第 " + week.index + " 周  ·  正在核对教室与教师  " + (entry + 1) + "/" + week.items.size());
        try {
            request(
                    "enter",
                    item.request(entry),
                    r -> {
                        if (!"clicked".equals(r.getString("state"))) {
                            fail("changed", CHANGE);
                            return;
                        }
                        long began = ms();
                        later(225, () -> popover(item, began));
                    });
        } catch (Exception e) {
            fail(DATA, LAYOUT);
        }
    }

    private void popover(SchoolData.Item item, long since) {
        try {
            request(
                    "detail",
                    item.request(entry),
                    r -> {
                        if ("ok".equals(r.getString("state")))
                            item.detail(r.getString("room"), r.getString("teacher"));
                        else if (ms() - since < 1750) {
                            later(180, () -> popover(item, since));
                            return;
                        }
                        request(
                                "leave",
                                item.request(entry),
                                x -> {
                                    entry++;
                                    later(220, this::more);
                                });
                    });
        } catch (Exception e) {
            fail(DATA, LAYOUT);
        }
    }

    private void prepareSave() {
        reading = false;
        committing = true;
        say("正在比对课表，保留个人调整…");
        final String verifiedTag = accountTag;
        workers.execute(
                () -> {
                    try {
                        SchoolData.Update value =
                                new SchoolData.Update(base, collected, verifiedTag);
                        main.post(
                                () -> {
                                    if (!alive()) {
                                        value.erase();
                                        return;
                                    }
                                    candidate = value;
                                    committing = false;
                                    if (value.needsReview) {
                                        if (auto) {
                                            fail("review", "排课变化较大，请打开学校同步核对。");
                                            return;
                                        }
                                        asked = true;
                                        String description =
                                                "第 "
                                                        + value.verify
                                                                .toString()
                                                                .replace("[", "")
                                                                .replace("]", "")
                                                        + " 周课程明显减少或改变。\\n\\n"
                                                        + value.delta()
                                                        + "。个人调课与停课会保留，继续更新前会备份当前课表。";
                                        cb.ask(
                                                description.replace("\\n", "\n"),
                                                () -> {
                                                    asked = false;
                                                    commit(true);
                                                },
                                                () -> stop(true));
                                    } else commit(false);
                                });
                    } catch (Exception e) {
                        main.post(
                                () -> {
                                    committing = false;
                                    fail(DATA, LAYOUT);
                                });
                    }
                });
    }

    private void commit(boolean approved) {
        if (!alive()) return;
        if (auto && !CampusJob.mayRun(app, widget)) {
            stop(true);
            return;
        }
        committing = true;
        say("正在加密保存并刷新桌面组件…");
        final SchoolData.Update value = candidate;
        // One short local transaction. No network or authentication work takes place here.
        try {
            value.commit(app, approved);
            String text = value.counts() + "\n" + value.delta();
            CampusJob.success(app, value, auto, base == null ? -1 : scope, widget);
            finish(true, "ok", text, true);
        } catch (Exception e) {
            committing = false;
            fail("save", "保存未完成或本机数据已修改，请重新同步。");
        }
    }

    void stop(boolean notify) {
        if (stopped) return;
        if (current.get() == this) finish(false, "cancel", "已取消同步，保留原课表。", notify);
        else stopped = true;
    }

    void fail(String code, String text) {
        if (!alive()) return;
        if (auto || code.equals(AUTH) || code.equals("owner") || code.equals("term"))
            CampusJob.error(app, code, text);
        finish(false, code, text, true);
    }

    private void finish(boolean ok, String code, String text, boolean notify) {
        if (stopped) return;
        stopped = true;
        student = "";
        accountTag = "";
        generation++;
        main.removeCallbacksAndMessages(null);
        if (current.get() == this) current.clear();
        if (candidate != null) candidate.erase();
        if (web != null) {
            final WebView v = web;
            web = null;
            v.setVisibility(View.INVISIBLE);
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            v.setWebChromeClient(null);
            v.setWebViewClient(new WebViewClient());
            new Handler(Looper.getMainLooper())
                    .post(
                            () -> {
                                try {
                                    v.stopLoading();
                                    v.clearHistory();
                                    v.destroy();
                                } catch (Exception ignored) {
                                }
                            });
        }
        if (auto) {
            Widgets.refresh(app);
            CampusJob.signal();
        }
        if (notify) cb.complete(ok, code, text);
    }

    static void clear(Context c, Runnable done) {
        stopBackground();
        Context app = c.getApplicationContext();
        AutoDuty.logout(app);
        DutyState.clear(app);
        DutyReminder.dismiss(app);
        CampusJob.state(app).edit().clear().apply();
        CampusJob.schedule(app);
        try {
            CookieManager cookies = CookieManager.getInstance();
            cookies.removeAllCookies(
                    removed -> {
                        cookies.flush();
                        WebStorage.getInstance().deleteAllData();
                        try {
                            WebView v = new WebView(app);
                            v.clearCache(true);
                            v.clearHistory();
                            v.clearFormData();
                            v.destroy();
                        } catch (Exception ignored) {
                        }
                        Widgets.refresh(app);
                        CampusJob.signal();
                        done.run();
                    });
        } catch (Exception e) {
            Widgets.refresh(app);
            CampusJob.signal();
            done.run();
        }
    }
}
