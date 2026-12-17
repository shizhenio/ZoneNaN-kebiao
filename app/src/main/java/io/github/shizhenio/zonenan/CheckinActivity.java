package io.github.shizhenio.zonenan;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;

import org.json.JSONObject;

import java.net.URI;
import java.time.LocalDate;
import java.util.Locale;

/** The portal owns the sign-in form, location check and final confirmation. */
public final class CheckinActivity extends Ui {
    static final String SITE = "zhxg.csu.edu.cn";
    static final String ENTRY = "https://" + SITE + "/fdcwonsun/caslogin_h5.jsp";
    private static final String BASE = "https://" + SITE + "/znzhxgpt_h5/";
    static final String PORTAL = BASE + "#/ywViews/qxjlfx/dk/index";
    static final int OPEN = 0, HISTORY = 1, SUMMARY = 2;

    static Intent launch(android.content.Context c, int mode) {
        return new Intent(c, CheckinActivity.class).putExtra("mode", mode);
    }

    private int mode, steps;
    private boolean navigated, selectedHistory, seenDuty, seenStats, seenSummary, manual;
    private String readScript;
    private LocalDate date;
    private final Runnable watch = this::inspect;
    private static final int LOCATION = 104;
    private WebView web;
    private FrameLayout frame;
    private TextView host, status;
    private ProgressBar progress;
    private AlertDialog geoDialog;
    private String geoOrigin;
    private GeolocationPermissions.Callback pending;
    private boolean visible, failed, asking;
    private boolean locationRequested;
    static boolean active;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> error("学校响应超时，请检查网络后重试。");

    static String host(String address) {
        try {
            if (address == null || address.indexOf('\\') >= 0) return "";
            URI u = URI.create(address);
            if (!"https".equalsIgnoreCase(u.getScheme())
                    || u.getRawUserInfo() != null
                    || u.getHost() == null
                    || (u.getPort() != -1 && u.getPort() != 443)) return "";
            String name = u.getHost().toLowerCase(Locale.ROOT);
            if (!u.getRawAuthority().equalsIgnoreCase(name)
                    && !u.getRawAuthority().equalsIgnoreCase(name + ":443")) return "";
            if (SITE.equals(name) || SchoolSync.LOGIN.equals(name)) return name;
        } catch (IllegalArgumentException ignored) {
        }
        return "";
    }

    static boolean locationOrigin(String origin, String page) {
        return (("https://" + SITE).equals(origin) || ("https://" + SITE + "/").equals(origin))
                && dutyRoute(page);
    }

    static boolean h5(String url) {
        if (!SITE.equals(host(url))) return false;
        String path = Uri.parse(url).getEncodedPath();
        return "/znzhxgpt_h5/".equals(path) || "/znzhxgpt_h5/index.html".equals(path);
    }

    static boolean dutyRoute(String url) {
        if (!h5(url)) return false;
        String hash = Uri.parse(url).getEncodedFragment();
        return "/ywViews/qxjlfx/dk/index".equals(hash)
                || (hash != null && hash.startsWith("/ywViews/qxjlfx/dk/index?"));
    }

    private void again(long delay) {
        main.removeCallbacks(watch);
        if (visible && !failed && !isFinishing()) main.postDelayed(watch, delay);
    }

    private void inspect() {
        if (!visible || web == null || isFinishing() || failed || !h5(web.getUrl())) return;
        WebView current = web;
        LocalDate today = Plan.today();
        if (date != null && !date.equals(today)) {
            status.setText("日期已变更，请点「重新进入」读取今天的打卡安排。");
            return;
        }
        boolean stats = mode != OPEN && !selectedHistory && !seenStats && dutyRoute(web.getUrl());
        String script = readScript + "(" + (stats ? "true" : "false") + ",'" + today + "')";
        current.evaluateJavascript(
                script,
                value -> {
                    if (current != web
                            || !visible
                            || failed
                            || isFinishing()
                            || !h5(current.getUrl())) return;
                    steps++;
                    try {
                        JSONObject view = new JSONObject(value);
                        String page = view.optString("page", "");
                        if ("home".equals(page) && !navigated) {
                            navigated = true;
                            steps = 0;
                            status.setText("正在前往校内住宿打卡…");
                            current.loadUrl(PORTAL);
                            again(650);
                            return;
                        }
                        if (dutyRoute(current.getUrl())) {
                            if ("duty".equals(page)) {
                                boolean ok = DutyState.save(this, today, view);
                                if (ok) {
                                    date = today;
                                    seenDuty = true;
                                    AutoDuty.prefs(this)
                                            .edit()
                                            .putBoolean("sessionRenewed", true)
                                            .apply();
                                }
                                if (view.optBoolean("switched")) selectedHistory = true;
                                if (ok && !manual) {
                                    DutyState s = DutyState.read(this, today);
                                    if (mode == HISTORY && steps >= 14 && !seenStats)
                                        status.setText("请点学校页面下方的「统计」查看每日记录。");
                                    else if (mode != OPEN && !seenStats && steps < 14)
                                        status.setText("正在核对学校月度统计…");
                                    else if (s.complete())
                                        status.setText(
                                                getString(
                                                        R.string.duty_summary,
                                                        s.label(Plan.now().toLocalTime())));
                                    else if (mode != OPEN) status.setText("若需提交，请退出后选择「去打卡」。");
                                    else status.setText("请核对学校打卡时间和实际位置，由你确认提交。");
                                }
                            } else if ("calendar".equals(page) || "other".equals(page)) {
                                seenStats = true;
                                boolean ok = DutyState.save(this, today, view);
                                if (ok) {
                                    seenSummary = true;
                                    date = today;
                                }
                                if (!manual) status.setText("点日期查看记录，返回后保留今日状态。");
                                if (mode == SUMMARY && ok && view.optInt("days", -1) >= 0) {
                                    toast("已核对今日状态和本月统计");
                                    finish();
                                    return;
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    if (steps == 18 && !seenDuty && !seenStats) {
                        status.setText("未找到个人打卡页。请点右上角重新进入，或在智慧学工内选择平安打卡。");
                    }
                    if (mode == SUMMARY && steps > 19) {
                        if (seenSummary || seenDuty) {
                            toast(seenSummary ? "已更新学校状态" : "已读取打卡页，请在「月度统计」核对记录");
                            finish();
                            return;
                        }
                        status.setText("未读到今天的状态，请在学校页面查看。");
                    }
                    again(steps < 18 ? 540 : 1800);
                });
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (AutoDuty.busy(this)) {
            toast("自动打卡正在核对学校记录，请稍后再试");
            finish();
            return;
        }
        mode = getIntent().getIntExtra("mode", OPEN);
        if (mode < 0 || mode > SUMMARY) mode = OPEN;
        active = true;
        SchoolSync.stopBackground();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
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
        pad(head, 5, 4, 12, 4);
        add(head, tool("close", "退出打卡", this::finish), 44, 44);
        add(head, icon("lock", TEAL, 16), 18, 32);
        gap(head, 5);
        host = add(head, one("智慧学工", 15, INK, true), 0, WRAP, 1);
        TextView go = add(head, chip("重新进入", BLUE, SOFT), WRAP, 38);
        tap(go, 14, this::open);
        status = add(root, text("正在连接中南大学…", 13, TEXT, false));
        pad(status, 16, 10);
        status.setBackgroundColor(BG);
        progress =
                add(
                        root,
                        new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal),
                        MATCH,
                        3);
        frame = add(root, new FrameLayout(this), MATCH, 0, 1);
        setContentView(root);
        open();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void open() {
        discard();
        failed = false;
        steps = 0;
        date = null;
        navigated = selectedHistory = seenDuty = seenStats = seenSummary = manual = false;
        try {
            readScript = SchoolSync.text(this, "checkin.js");
        } catch (Exception ex) {
            error("打卡页面配置无法读取，请重新安装新版应用。");
            return;
        }
        host.setText("智慧学工");
        status.setText("正在连接中南大学…");
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        if (!CampusJob.connected(this)) {
            error("当前离线，请连接网络后重试。");
            return;
        }
        try {
            web = new WebView(this);
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setGeolocationEnabled(true);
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
            web.setDownloadListener((url, ua, d, m, n) -> toast("打卡窗口不支持下载文件"));
            web.setWebChromeClient(
                    new WebChromeClient() {
                        @Override
                        public void onProgressChanged(WebView v, int n) {
                            if (web == v && !failed) progress.setProgress(n);
                        }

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

                        @Override
                        public void onGeolocationPermissionsShowPrompt(
                                String origin, GeolocationPermissions.Callback cb) {
                            askLocation(origin, cb);
                        }

                        @Override
                        public void onGeolocationPermissionsHidePrompt() {
                            answer(false);
                        }
                    });
            web.setWebViewClient(
                    new WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                            if (v != web || failed) return true;
                            if (!req.isForMainFrame())
                                return !"https".equalsIgnoreCase(req.getUrl().getScheme());
                            if (!host(req.getUrl().toString()).isEmpty()) return false;
                            status.setText("已拦截非智慧学工链接。可重新进入学校打卡页。");
                            return true;
                        }

                        @Override
                        public void onPageStarted(WebView v, String url, Bitmap icon) {
                            if (v != web || failed) return;
                            answer(false);
                            String name = host(url);
                            if (name.isEmpty()) {
                                error("页面不属于智慧学工或学校统一认证，已停止访问。");
                                return;
                            }
                            host.setText(name);
                            status.setText(
                                    SchoolSync.LOGIN.equals(name)
                                            ? "请在学校统一身份认证页面登录。"
                                            : "正在打开智慧学工…");
                            progress.setVisibility(View.VISIBLE);
                            main.removeCallbacks(timeout);
                            main.postDelayed(timeout, 45000);
                        }

                        @Override
                        public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                            if (v == web && !failed && h5(url)) again(450);
                        }

                        @Override
                        public void onPageFinished(WebView v, String url) {
                            if (v != web
                                    || failed
                                    || host(url).isEmpty()
                                    || !url.equals(v.getUrl())) return;
                            main.removeCallbacks(timeout);
                            progress.setVisibility(View.INVISIBLE);
                            host.setText(host(url));
                            if (SITE.equals(host(url))) {
                                status.setText("正在读取智慧学工…");
                                again(360);
                            } else status.setText("请在学校统一身份认证页面登录。");
                        }

                        @Override
                        public void onReceivedError(
                                WebView v, WebResourceRequest req, WebResourceError err) {
                            if (v == web && req.isForMainFrame()) error("无法连接智慧学工，请检查网络或稍后重试。");
                        }

                        @Override
                        public void onReceivedHttpError(
                                WebView v, WebResourceRequest req, WebResourceResponse resp) {
                            if (v == web && req.isForMainFrame())
                                error("学校页面暂时不可用（" + resp.getStatusCode() + "）。请稍后重试。");
                        }

                        @Override
                        public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
                            h.cancel();
                            if (v == web) error("学校证书验证失败，已停止连接。请检查系统日期和网络。");
                        }

                        @Override
                        public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                            if (v == web) {
                                web = null;
                                frame.removeView(v);
                                v.destroy();
                                error("系统网页组件意外退出，请重新进入。");
                            }
                            return true;
                        }
                    });
            layer(frame, web, MATCH, MATCH, 0);
            web.loadUrl(ENTRY);
            main.postDelayed(timeout, 45000);
        } catch (Exception | LinkageError ex) {
            error("无法打开学校页面，请启用或更新 Android System WebView。");
        }
    }

    private void error(String reason) {
        if (failed || isFinishing() || isDestroyed()) return;
        failed = true;
        main.removeCallbacks(timeout);
        answer(false);
        if (web != null) {
            web.setVisibility(View.GONE);
            web.stopLoading();
        }
        progress.setVisibility(View.INVISIBLE);
        status.setText("可稍后在打卡页重新进入。");
        host.setText("智慧学工");
        LinearLayout box = stack();
        pad(box, 26, 20);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        View emblem = add(box, icon("duty", BLUE, 38), 70, 70);
        emblem.setBackground(round(SOFT, 35));
        gap(box, 18);
        add(box, mid("未能打开打卡页", 22, INK, true));
        gap(box, 9);
        TextView details = add(box, text(reason, 15, TEXT, false));
        details.setGravity(Gravity.CENTER);
        details.setLineSpacing(dp(4), 1);
        gap(box, 24);
        add(box, pill("switch", "重试", true, this::open));
        gap(box, 10);
        add(box, pill(null, "返回打卡", false, this::finish));
        layer(frame, scroll(box), MATCH, WRAP, Gravity.CENTER);
    }

    private boolean permitted() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void askLocation(String origin, GeolocationPermissions.Callback cb) {
        if (mode != OPEN
                || !visible
                || failed
                || web == null
                || pending != null
                || asking
                || !locationOrigin(origin, web.getUrl())) {
            cb.invoke(origin, false, false);
            return;
        }
        pending = cb;
        geoOrigin = origin;
        boolean settings =
                locationRequested
                        && !permitted()
                        && !shouldShowRequestPermissionRationale(
                                Manifest.permission.ACCESS_COARSE_LOCATION);
        if (settings) {
            answer(false);
            manual = true;
            status.setText("请允许位置权限后重新进入。");
            new AlertDialog.Builder(this)
                    .setTitle("允许前台定位")
                    .setMessage("如需打卡，请在系统应用权限中允许使用位置。返回后点右上角「重新进入」。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton(
                            "系统设置",
                            (d, i) -> {
                                try {
                                    startActivity(
                                            new Intent(
                                                    android.provider.Settings
                                                            .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.parse("package:" + getPackageName())));
                                } catch (android.content.ActivityNotFoundException e) {
                                    toast("请在系统设置中管理定位权限");
                                }
                            })
                    .show();
            return;
        }
        geoDialog =
                new AlertDialog.Builder(this)
                        .setTitle("向智慧学工提供当前位置？")
                        .setMessage("学校打卡页需要读取当前位置核对打卡范围。只允许当前页面使用，应用不保存位置。")
                        .setNegativeButton(
                                "暂不允许",
                                (d, i) -> {
                                    manual = true;
                                    status.setText("未提供定位。需要打卡时可重新进入。");
                                    answer(false);
                                })
                        .setOnCancelListener(d -> answer(false))
                        .setPositiveButton(
                                "本次允许",
                                (d, i) -> {
                                    if (permitted()) answer(true);
                                    else {
                                        asking = true;
                                        locationRequested = true;
                                        requestPermissions(
                                                new String[] {
                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                },
                                                LOCATION);
                                    }
                                })
                        .show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        super.onRequestPermissionsResult(req, names, results);
        if (req == LOCATION) {
            asking = false;
            boolean ok = results.length > 0 && permitted();
            if (!ok) {
                manual = true;
                status.setText("未获定位权限。允许后可重新进入，或先查打卡记录。");
            }
            answer(ok);
        }
    }

    private void answer(boolean allow) {
        if (geoDialog != null) {
            geoDialog.dismiss();
            geoDialog = null;
        }
        GeolocationPermissions.Callback cb = pending;
        String origin = geoOrigin;
        pending = null;
        geoOrigin = null;
        if (cb != null)
            cb.invoke(
                    origin,
                    allow
                            && visible
                            && !failed
                            && web != null
                            && locationOrigin(origin, web.getUrl()),
                    false);
    }

    private void discard() {
        main.removeCallbacksAndMessages(null);
        answer(false);
        WebView old = web;
        web = null;
        if (frame != null) frame.removeAllViews();
        if (old != null) {
            old.stopLoading();
            old.setWebChromeClient(null);
            old.setWebViewClient(new WebViewClient());
            old.destroy();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        if (web != null) {
            web.onResume();
            again(500);
        }
    }

    @Override
    protected void onStop() {
        visible = false;
        main.removeCallbacks(watch);
        answer(false);
        if (web != null) web.onPause();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        visible = false;
        discard();
        if (frame != null) active = false;
        super.onDestroy();
    }
}
