package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.*;
import android.view.View;
import android.webkit.*;

import org.json.JSONObject;

import java.time.*;

/** Uses the app's existing authenticated WebView session and the school's own controls. */
final class AutoPortal {
    interface Listener {
        boolean valid();

        boolean claim();

        void complete(Outcome outcome);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context app;
    private final Listener owner;
    private final AutoFlow flow;
    private final String adapter;
    private final Runnable poll = this::read;
    private long start;
    private WebView web;
    private boolean ended, loading, inspecting, navigated;
    private int generation;
    private long loginAt;

    AutoPortal(Context app, LocalDate day, Listener listener) throws Exception {
        this.app = app;
        owner = listener;
        flow = new AutoFlow(day);
        adapter =
                SchoolSync.text(app, "auto-duty.js")
                        + "(\n"
                        + SchoolSync.text(app, "checkin.js")
                        + "\n,";
    }

    private long elapsed() {
        return SystemClock.elapsedRealtime() - start;
    }

    private boolean live() {
        return !ended && owner.valid();
    }

    private void later(long ms) {
        main.removeCallbacks(poll);
        if (live()) main.postDelayed(poll, ms);
    }

    void start() {
        if (!live() || web != null) return;
        WebView page = create();
        page.loadUrl(CheckinActivity.ENTRY);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView create() {
        start = SystemClock.elapsedRealtime();
        web = new WebView(app);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setGeolocationEnabled(true);
        s.setSavePassword(false);
        s.setSaveFormData(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setTextZoom(100);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        web.setSaveEnabled(false);
        web.setSaveFromParentEnabled(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setDownloadListener((url, ua, disposition, mime, size) -> fail(Outcome.PAGE));
        web.setWebChromeClient(
                new WebChromeClient() {
                    @Override
                    public boolean onConsoleMessage(ConsoleMessage message) {
                        return true;
                    }

                    @Override
                    public void onPermissionRequest(PermissionRequest p) {
                        p.deny();
                    }

                    @Override
                    public boolean onShowFileChooser(
                            WebView view, ValueCallback<Uri[]> reply, FileChooserParams params) {
                        reply.onReceiveValue(null);
                        return true;
                    }

                    @Override
                    public void onGeolocationPermissionsShowPrompt(
                            String origin, GeolocationPermissions.Callback cb) {
                        boolean ok =
                                live()
                                        && web != null
                                        && CheckinActivity.locationOrigin(origin, web.getUrl())
                                        && flow.locationAllowed(Plan.now())
                                        && AutoDuty.missing(app) == null;
                        cb.invoke(origin, ok, false);
                        if (!ok && flow.claimed) fail(Outcome.LOCATION);
                    }

                    @Override
                    public boolean onJsAlert(
                            WebView view, String url, String msg, JsResult result) {
                        result.cancel();
                        fail(Outcome.PAGE);
                        return true;
                    }

                    @Override
                    public boolean onJsConfirm(
                            WebView view, String url, String msg, JsResult result) {
                        result.cancel();
                        fail(Outcome.PAGE);
                        return true;
                    }

                    @Override
                    public boolean onJsPrompt(
                            WebView view,
                            String url,
                            String msg,
                            String value,
                            JsPromptResult result) {
                        result.cancel();
                        fail(Outcome.PAGE);
                        return true;
                    }
                });
        web.setWebViewClient(
                new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        if (!live()) return true;
                        if (!req.isForMainFrame())
                            return !"https".equalsIgnoreCase(req.getUrl().getScheme());
                        if (!CheckinActivity.host(req.getUrl().toString()).isEmpty()) return false;
                        fail(Outcome.PAGE);
                        return true;
                    }

                    @Override
                    public void onPageStarted(WebView v, String url, Bitmap icon) {
                        if (!live()) return;
                        if (CheckinActivity.host(url).isEmpty()) {
                            v.stopLoading();
                            fail(Outcome.PAGE);
                            return;
                        }
                        generation++;
                        loading = true;
                        inspecting = false;
                        main.removeCallbacks(poll);
                        if (flow.claimed && !flow.clicked) fail(Outcome.UNCERTAIN);
                    }

                    @Override
                    public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                        if (live() && !loading) later(450);
                    }

                    @Override
                    public void onPageFinished(WebView v, String url) {
                        if (!live() || v != web || url == null) return;
                        if (!url.equals(v.getUrl())
                                && !(CheckinActivity.h5(url) && CheckinActivity.h5(v.getUrl())))
                            return;
                        loading = false;
                        later(480);
                    }

                    @Override
                    public void onReceivedError(
                            WebView v, WebResourceRequest req, WebResourceError e) {
                        if (req.isForMainFrame()) fail(Outcome.NETWORK);
                    }

                    @Override
                    public void onReceivedHttpError(
                            WebView v, WebResourceRequest req, WebResourceResponse resp) {
                        if (req.isForMainFrame())
                            fail(
                                    resp.getStatusCode() == 401 || resp.getStatusCode() == 403
                                            ? Outcome.AUTH
                                            : Outcome.NETWORK);
                    }

                    @Override
                    public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError e) {
                        handler.cancel();
                        fail(Outcome.CERT);
                    }

                    @Override
                    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                        if (v == web) {
                            web = null;
                            fail(Outcome.WEBVIEW);
                            v.destroy();
                        }
                        return true;
                    }
                });
        float scale = app.getResources().getDisplayMetrics().density;
        int w = Math.round(412 * scale), h = Math.round(895 * scale);
        web.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        web.layout(0, 0, w, h);
        main.postDelayed(() -> fail(flow.timeout()), 92000);
        return web;
    }

    private void read() {
        if (!live() || loading || inspecting || web == null) return;
        String url = web.getUrl();
        String host = CheckinActivity.host(url);
        if (SchoolSync.LOGIN.equals(host)) {
            if (loginAt == 0) loginAt = SystemClock.elapsedRealtime();
            if (SystemClock.elapsedRealtime() - loginAt >= 3200) {
                fail(Outcome.AUTH);
                return;
            }
            later(520);
            return;
        }
        if (!CheckinActivity.h5(url)) {
            if (elapsed() > 21000) {
                fail(Outcome.PAGE);
                return;
            }
            later(650);
            return;
        }
        LocalDateTime now = Plan.now();
        if (!flow.day.equals(now.toLocalDate())) {
            fail(Outcome.WINDOW);
            return;
        }
        String command = flow.command();
        boolean submit = "submit".equals(command);
        if (submit) {
            if (flow.claimed || !CheckinActivity.dutyRoute(url) || !flow.locationAllowed(now)) {
                fail(flow.claimed ? Outcome.UNCERTAIN : Outcome.WINDOW);
                return;
            }
            Outcome missing = AutoDuty.missing(app);
            if (missing != null) {
                fail(missing);
                return;
            }
            if (!CampusJob.connected(app)) {
                fail(Outcome.NETWORK);
                return;
            }
            if (!owner.claim()) {
                fail(Outcome.INTERRUPTED);
                return;
            }
            flow.claimed = true;
        }
        String js =
                adapter
                        + JSONObject.quote(command)
                        + ",'"
                        + flow.day
                        + "','"
                        + now.format(DutyState.HM)
                        + "',"
                        + JSONObject.quote(flow.window)
                        + ","
                        + System.currentTimeMillis()
                        + ")";
        final int id = generation;
        inspecting = true;
        try {
            web.evaluateJavascript(
                    js,
                    reply -> {
                        if (!live() || id != generation || web == null) return;
                        inspecting = false;
                        if (!CheckinActivity.h5(web.getUrl())) {
                            if (submit) fail(Outcome.UNCERTAIN);
                            else later(650);
                            return;
                        }
                        try {
                            JSONObject v = new JSONObject(reply);
                            if ("home".equals(v.optString("page")) && !navigated && !flow.claimed) {
                                navigated = true;
                                web.loadUrl(CheckinActivity.PORTAL);
                                later(700);
                                return;
                            }
                            if (!CheckinActivity.dutyRoute(web.getUrl())) {
                                if (submit || elapsed() > 24000) fail(Outcome.PAGE);
                                else later(650);
                                return;
                            }
                            if (!submit
                                    && (!"calendar".equals(v.optString("page"))
                                            || v.optBoolean("personal")))
                                DutyState.save(app, flow.day, v);
                            Outcome result = flow.step(v, Plan.now(), elapsed());
                            if (result != null) {
                                finish(result);
                                return;
                            }
                        } catch (Exception ex) {
                            if (submit) {
                                fail(Outcome.UNCERTAIN);
                                return;
                            }
                            if (!flow.claimed && elapsed() > 33000) {
                                fail(Outcome.PAGE);
                                return;
                            }
                        }
                        later(flow.claimed ? 750 : 520);
                    });
        } catch (RuntimeException error) {
            fail(flow.timeout());
        }
    }

    private void fail(Outcome result) {
        if (ended) return;
        main.post(
                () -> {
                    if (live()) finish(result);
                });
    }

    private void finish(Outcome result) {
        if (!live()) return;
        close();
        owner.complete(result);
    }

    void close() {
        if (ended) return;
        ended = true;
        main.removeCallbacksAndMessages(null);
        WebView old = web;
        web = null;
        if (old != null) {
            try {
                old.stopLoading();
                old.setWebChromeClient(null);
                old.setWebViewClient(new WebViewClient());
                old.destroy();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
