package io.github.shizhenio.zonenan;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.util.*;

abstract class Ui extends Activity {
    private boolean interceptBack;
    private Runnable detachBack;

    void handleBack() {
        finish();
    }

    void interceptBack(boolean enabled) {
        if (interceptBack == enabled) return;
        interceptBack = enabled;
        if (Build.VERSION.SDK_INT >= 33) {
            if (detachBack != null) detachBack.run();
            detachBack = enabled ? BackGesture.attach(this) : null;
        }
    }

    @android.annotation.TargetApi(33)
    private static final class BackGesture {
        static Runnable attach(Ui activity) {
            android.window.OnBackInvokedCallback callback = activity::handleBack;
            android.window.OnBackInvokedDispatcher dispatcher =
                    activity.getOnBackInvokedDispatcher();
            dispatcher.registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }
    }

    // Android 8–12 still dispatch the platform callback. Newer devices use BackGesture.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        if (interceptBack) handleBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        interceptBack(false);
        super.onDestroy();
    }

    static final int MATCH = -1, WRAP = -2;
    static final int WHITE = 0xffffffff,
            BLUE = 0xff345feb,
            INK = 0xff182b4c,
            TEXT = 0xff495e7f,
            MUTED = 0xff677a99,
            BG = 0xfff5f7fc,
            SOFT = 0xffe9f0ff,
            BORDER = 0xffe6ebf4,
            ERROR = 0xffb84951,
            TEAL = 0xff16897d;
    static final int[] LIGHT = {
        0xffe3ecff, 0xffd8f5ee, 0xffeee5ff, 0xffffecdc, 0xffdceffc, 0xffffe3ee, 0xffeaf4d6
    };
    static final int[] DEEP = {
        0xff2856c0, 0xff087467, 0xff7841b9, 0xffa44d18, 0xff235e9d, 0xffae386b, 0xff507720
    };

    int dp(float d) {
        return Math.round(d * getResources().getDisplayMetrics().density);
    }

    int px(int dim) {
        return dim < 0 ? dim : dp(dim);
    }

    int width() {
        return getResources().getConfiguration().screenWidthDp;
    }

    int height() {
        return getResources().getConfiguration().screenHeightDp;
    }

    int pad() {
        return width() <= 350 ? 14 : 20;
    }

    float font() {
        return getResources().getConfiguration().fontScale;
    }

    boolean narrow() {
        return width() < 365 || font() > 1.18f;
    }

    GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    GradientDrawable outline(int bg, int color, int r) {
        GradientDrawable g = round(bg, r);
        g.setStroke(Math.max(1, dp(.8f)), color);
        return g;
    }

    void pad(View v, int x, int y) {
        pad(v, x, y, x, y);
    }

    void pad(View v, int l, int t, int r, int b) {
        v.setPadding(dp(l), dp(t), dp(r), dp(b));
    }

    LinearLayout stack() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout line() {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    <T extends View> T add(LinearLayout p, T view, int w, int h, float weight) {
        p.addView(view, new LinearLayout.LayoutParams(px(w), px(h), weight));
        return view;
    }

    <T extends View> T add(LinearLayout p, T view, int w, int h) {
        return add(p, view, w, h, 0);
    }

    <T extends View> T add(LinearLayout p, T view) {
        return add(p, view, MATCH, WRAP);
    }

    <T extends View> T edge(LinearLayout p, T view, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(px(w), px(h));
        a.setMargins(dp(l), dp(t), dp(r), dp(b));
        p.addView(view, a);
        return view;
    }

    <T extends View> T layer(FrameLayout p, T v, int w, int h, int gravity) {
        p.addView(v, new FrameLayout.LayoutParams(px(w), px(h), gravity));
        return v;
    }

    void gap(LinearLayout p, int size) {
        add(
                p,
                new Space(this),
                p.getOrientation() == LinearLayout.VERTICAL ? 1 : size,
                p.getOrientation() == LinearLayout.VERTICAL ? size : 1);
    }

    void spring(LinearLayout p) {
        add(p, new Space(this), 0, 0, 1);
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return t;
    }

    TextView one(String s, float sp, int color, boolean bold) {
        TextView v = text(s, sp, color, bold);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    TextView mid(String s, float sp, int color, boolean bold) {
        TextView v = one(s, sp, color, bold);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    TextView hint(String s) {
        TextView t = text(s, 13, MUTED, false);
        t.setLineSpacing(dp(3), 1);
        return t;
    }

    View icon(String symbol, int color, int size) {
        return new Art.Icon(this, symbol, color, size);
    }

    void tap(View v, int r, Runnable cb) {
        Drawable base = v.getBackground();
        v.setBackground(
                new RippleDrawable(ColorStateList.valueOf(0x253764d7), base, round(WHITE, r)));
        v.setFocusable(true);
        v.setOnClickListener(z -> cb.run());
    }

    View tool(String symbol, String desc, Runnable cb) {
        View v = icon(symbol, INK, 22);
        v.setBackground(round(WHITE, 24));
        v.setContentDescription(desc);
        tap(v, 24, cb);
        return v;
    }

    LinearLayout pill(String symbol, String title, boolean strong, Runnable cb) {
        LinearLayout b = line();
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(46));
        pad(b, 12, 8);
        int color = strong ? WHITE : BLUE;
        b.setBackground(round(strong ? BLUE : SOFT, 15));
        if (symbol != null) {
            add(b, icon(symbol, color, 19), 20, 22);
            gap(b, 6);
        }
        add(b, mid(title, 15, color, true), WRAP, WRAP);
        tap(b, 15, cb);
        return b;
    }

    LinearLayout group(int x, int y) {
        LinearLayout p = stack();
        p.setBackground(round(WHITE, 20));
        pad(p, x, y);
        return p;
    }

    void divider(LinearLayout p) {
        View d = add(p, new View(this), MATCH, 1);
        d.setBackgroundColor(0xffedf1f7);
    }

    TextView chip(String s, int color, int bg) {
        TextView t = mid(s, 12, color, true);
        t.setBackground(round(bg, 9));
        pad(t, 9, 5);
        return t;
    }

    ScrollView scroll(LinearLayout p) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.addView(p, new FrameLayout.LayoutParams(MATCH, WRAP));
        return scroll;
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    void hideKeyboard(View v) {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    void showKeyboard(EditText field) {
        field.requestFocus();
        field.postDelayed(
                () ->
                        getSystemService(InputMethodManager.class)
                                .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT),
                200);
    }

    Dialog sheet(LinearLayout contents, boolean keyboard) {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout wrapper = stack();
        wrapper.setGravity(Gravity.CENTER_HORIZONTAL);
        wrapper.setBackground(round(WHITE, 26));
        pad(wrapper, 0, 8, 0, 0);
        View grip = add(wrapper, new View(this), 38, 4);
        grip.setBackground(round(0xffdfe6f2, 2));
        ScrollView s = scroll(contents);
        add(wrapper, s, MATCH, WRAP);
        d.setContentView(wrapper);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(.32f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        w.setNavigationBarColor(WHITE);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        w.setWindowAnimations(android.R.style.Animation_Dialog);
        d.show();
        w.setLayout(Math.min(dp(610), getResources().getDisplayMetrics().widthPixels), WRAP);
        return d;
    }

    void sheetTop(LinearLayout box, String title, Dialog dialog) {
        LinearLayout top = add(box, line());
        add(top, one(title, 21, INK, true), 0, WRAP, 1);
        View close = add(top, icon("close", TEXT, 20), 40, 40);
        close.setBackground(round(BG, 24));
        close.setContentDescription("关闭");
        tap(close, 24, dialog::dismiss);
    }

    EditText input(String hint) {
        EditText t = new EditText(this);
        t.setTextSize(16);
        t.setSingleLine(true);
        t.setTextColor(INK);
        t.setHintTextColor(0xff8292ab);
        t.setHint(hint);
        t.setBackground(outline(BG, BORDER, 15));
        t.setMinimumHeight(dp(52));
        pad(t, 14, 12);
        t.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        t.setImeOptions(
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return t;
    }
}
