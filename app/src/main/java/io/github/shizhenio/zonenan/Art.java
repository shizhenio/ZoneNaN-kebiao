package io.github.shizhenio.zonenan;

import android.content.Context;
import android.graphics.*;
import android.view.View;

import java.util.*;

final class Art {
    static final class Icon extends View {
        private final Path xPath = new Path();
        private final Path tPath = new Path();
        private final Path bellPath = new Path();
        private final Path leafPath = new Path();

        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int color;
        final String name;
        final int size;

        Icon(Context c, String name, int color, int size) {
            super(c);
            this.name = name;
            this.color = color;
            this.size = size;
        }

        void line(Canvas c, float... pt) {
            xPath.rewind();
            xPath.moveTo(pt[0], pt[1]);
            for (int i = 2; i < pt.length; i += 2) xPath.lineTo(pt[i], pt[i + 1]);
            c.drawPath(xPath, p);
        }

        void box(Canvas c, float x, float y, float w, float h, float r) {
            c.drawRoundRect(x, y, x + w, y + h, r, r, p);
        }

        void dot(Canvas c, float x, float y) {
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, 1.16f, p);
            p.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas c) {
            float px =
                    Math.min(
                            Math.min(getWidth(), getHeight()),
                            size * getResources().getDisplayMetrics().density);
            c.translate((getWidth() - px) / 2, (getHeight() - px) / 2);
            c.scale(px / 24, px / 24);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.85f);
            switch (name) {
                case "left":
                    line(c, 15, 5, 8, 12, 15, 19);
                    break;
                case "right":
                    line(c, 9, 5, 16, 12, 9, 19);
                    break;
                case "down":
                    line(c, 6, 9, 12, 15, 18, 9);
                    break;
                case "close":
                    line(c, 5, 5, 19, 19);
                    line(c, 19, 5, 5, 19);
                    break;
                case "search":
                    c.drawCircle(10.5f, 10.5f, 7.2f, p);
                    line(c, 16, 16, 21, 21);
                    break;
                case "calendar":
                case "day":
                    box(c, 3, 4.8f, 18, 16.2f, 3.4f);
                    line(c, 7.5f, 2.6f, 7.5f, 7);
                    line(c, 16.5f, 2.6f, 16.5f, 7);
                    line(c, 3, 10, 21, 10);
                    if (name.equals("day")) line(c, 9, 15.2f, 11.3f, 17.3f, 15.5f, 13.3f);
                    else {
                        dot(c, 8, 14);
                        dot(c, 12, 14);
                        dot(c, 16, 14);
                        dot(c, 8, 17.5f);
                        dot(c, 12, 17.5f);
                    }
                    break;
                case "week":
                    box(c, 3, 3.7f, 18, 16.6f, 3.1f);
                    line(c, 3, 9, 21, 9);
                    line(c, 9, 9, 9, 20);
                    line(c, 15, 9, 15, 20);
                    line(c, 3, 14.7f, 15, 14.7f);
                    break;
                case "widget":
                    box(c, 3, 3, 7, 7, 2);
                    box(c, 3, 14, 7, 7, 2);
                    box(c, 14, 14, 7, 7, 2);
                    c.save();
                    c.rotate(33, 17.5f, 6.5f);
                    box(c, 14, 3, 7, 7, 2);
                    c.restore();
                    break;
                case "clock":
                    c.drawCircle(12, 12, 9, p);
                    line(c, 12, 7, 12, 12, 15.4f, 14.1f);
                    break;
                case "user":
                    c.drawCircle(12, 7.9f, 4.3f, p);
                    c.drawArc(4, 14, 20, 26, 184, 172, false, p);
                    break;
                case "pin":
                    tPath.rewind();
                    tPath.moveTo(12, 21);
                    tPath.cubicTo(9, 18, 4.6f, 13, 4.6f, 9);
                    tPath.cubicTo(4.6f, 0.6f, 19.4f, 0.6f, 19.4f, 9);
                    tPath.cubicTo(19.4f, 13, 15, 18, 12, 21);
                    c.drawPath(tPath, p);
                    c.drawCircle(12, 9, 2.4f, p);
                    break;
                case "book":
                    box(c, 5, 3, 14, 18, 2.2f);
                    line(c, 5, 16.5f, 19, 16.5f);
                    line(c, 9, 8, 15, 8);
                    break;
                case "copy":
                    box(c, 8, 8, 12, 13, 2);
                    line(c, 15, 5, 15, 3, 4, 3, 4, 16, 5, 16);
                    break;
                case "plus":
                    line(c, 12, 5, 12, 19);
                    line(c, 5, 12, 19, 12);
                    break;
                case "check":
                    line(c, 4, 12, 9, 17, 20, 6);
                    break;
                case "switch":
                    c.drawArc(4, 4, 20, 20, 201, 133, false, p);
                    line(c, 19, 3, 19, 9, 13, 9);
                    c.drawArc(4, 4, 20, 20, 21, 133, false, p);
                    line(c, 5, 21, 5, 15, 11, 15);
                    break;
                case "edit":
                    line(c, 5, 15, 16, 4, 20, 8, 9, 19, 4, 20, 5, 15);
                    line(c, 13, 7, 17, 11);
                    break;
                case "bell":
                    bellPath.rewind();
                    bellPath.moveTo(4, 17);
                    bellPath.lineTo(20, 17);
                    bellPath.quadTo(18, 14.5f, 18, 9);
                    bellPath.cubicTo(18, 1, 6, 1, 6, 9);
                    bellPath.quadTo(6, 14.5f, 4, 17);
                    c.drawPath(bellPath, p);
                    c.drawArc(9.8f, 17, 14.2f, 21.5f, 20, 140, false, p);
                    break;
                case "bars":
                    line(c, 4, 3, 4, 20, 21, 20);
                    line(c, 9, 15, 9, 11);
                    line(c, 14, 15, 14, 6);
                    line(c, 19, 15, 19, 9);
                    break;
                case "duty":
                    c.drawCircle(12, 12, 9, p);
                    line(c, 7.5f, 12, 10.7f, 15.2f, 16.8f, 8.9f);
                    break;
                case "lock":
                    box(c, 5, 10, 14, 11, 3);
                    c.drawArc(8, 3, 16, 15, 180, 180, false, p);
                    line(c, 12, 14, 12, 17);
                    break;
                case "leaf":
                    leafPath.rewind();
                    leafPath.moveTo(5, 18);
                    leafPath.quadTo(1, 7, 19, 4);
                    leafPath.quadTo(21, 20, 5, 18);
                    c.drawPath(leafPath, p);
                    line(c, 3, 21, 14, 10);
                    break;
                case "phone":
                    box(c, 6, 2, 12, 20, 3);
                    line(c, 11, 18.5f, 13, 18.5f);
                    break;
                case "more":
                    dot(c, 5.3f, 12);
                    dot(c, 12, 12);
                    dot(c, 18.7f, 12);
                    break;
            }
        }
    }

    // A clock tower, blue ridges and a paper aeroplane are drawn at the screen's native resolution.
    static final class Sky extends View {
        private final DashPathEffect trail = new DashPathEffect(new float[] {3.5f, 4.3f}, 0);
        private Shader background, fade;

        @Override
        protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
            super.onSizeChanged(w, h, oldWidth, oldHeight);
            if (w <= 0 || h <= 0) return;
            background =
                    new LinearGradient(
                            0,
                            h,
                            w,
                            0,
                            new int[] {0xff244cd0, 0xff366bf2, 0xff7db7ff},
                            new float[] {0, .51f, 1},
                            Shader.TileMode.CLAMP);
            fade =
                    new LinearGradient(
                            0,
                            0,
                            w,
                            0,
                            new int[] {0xff2c55d6, 0xef3264ea, 0x003569ed},
                            new float[] {0f, .41f, .77f},
                            Shader.TileMode.CLAMP);
        }

        private final Path qPath = new Path();
        private final Path cutPath = new Path();
        private final Path curlPath = new Path();

        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean large;

        Sky(Context ctx, boolean large) {
            super(ctx);
            this.large = large;
        }

        void fill(int color) {
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
        }

        void rect(Canvas c, int color, float x, float y, float w, float h) {
            fill(color);
            c.drawRect(x, y, x + w, y + h, p);
        }

        void poly(Canvas c, int color, float... pts) {
            fill(color);
            qPath.rewind();
            qPath.moveTo(pts[0], pts[1]);
            for (int i = 2; i < pts.length; i += 2) qPath.lineTo(pts[i], pts[i + 1]);
            qPath.close();
            c.drawPath(qPath, p);
        }

        void ball(Canvas c, int col, float x, float y, float r) {
            fill(col);
            c.drawCircle(x, y, r, p);
        }

        void tree(Canvas c, float x, float y, float s, int a, int b) {
            fill(a);
            c.drawOval(x - 6 * s, y - 25 * s, x + 6 * s, y - 2 * s, p);
            fill(b);
            c.drawOval(x - 1 * s, y - 22 * s, x + 6 * s, y - 2 * s, p);
            rect(c, b, x - s / 2, y - 12 * s, s, 12 * s);
        }

        void windows(Canvas c, float x, float y, int nx, int ny, int col) {
            for (int i = 0; i < nx; i++)
                for (int j = 0; j < ny; j++) rect(c, col, x + i * 6, y + j * 8, 2.6f, 5);
        }

        void tower(Canvas c) {
            rect(c, 0xffa2c4fa, 61, 118, 69, 36);
            rect(c, 0xffedf6ff, 65, 119, 62, 37);
            poly(c, 0xff4265b2, 54, 119, 65, 109, 124, 109, 133, 119);
            poly(c, 0xff7294dc, 71, 119, 78, 109, 124, 109, 133, 119);
            rect(c, 0xff8faee9, 64, 119, 62, 2);
            windows(c, 70, 124, 9, 3, 0xff7596cb);
            poly(c, 0xff9fbef7, 82, 79, 92, 72, 109, 78, 109, 151, 82, 151);
            rect(c, 0xfff9fcff, 89, 79, 20, 74);
            rect(c, 0xffd7e9ff, 80, 80, 9, 72);
            rect(c, 0xffb2d3ff, 79, 80, 31, 2);
            rect(c, 0xff6690d5, 78, 76, 33, 4);
            poly(c, 0xff1f419b, 76, 77, 94, 54, 112, 77);
            poly(c, 0xff527cce, 85, 77, 94, 54, 112, 77);
            rect(c, 0xfff7e6ad, 93.5f, 48, 1, 9);
            ball(c, 0xffffedbd, 94, 48, 1.6f);
            ball(c, 0xff4770bc, 99, 92, 7);
            ball(c, 0xfffaffff, 99, 92, 5.8f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.25f);
            p.setColor(0xff4566ae);
            c.drawLine(99, 92, 99, 88, p);
            c.drawLine(99, 92, 102, 93.5f, p);
            for (int i = 0; i < 3; i++) {
                rect(c, 0xff8facd9, 92 + i * 5.5f, 105, 3, 24);
                rect(c, 0xff7396d9, 83, 86 + i * 12, 2.5f, 7);
            }
            rect(c, 0xffcadaf6, 86, 101, 25, 2);
            rect(c, 0xff7fa0e1, 88, 132, 22, 20);
            for (int i = 0; i < 4; i++) rect(c, 0xfff3faff, 89 + i * 6, 132, 3, 20);
            poly(c, 0xff4367bf, 84, 132, 99, 123, 114, 132);
            poly(c, 0xffe5f0ff, 86, 132, 99, 125, 112, 132);
            rect(c, 0xffe6f4ff, 87, 149, 24, 3);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float radius = 24 * getResources().getDisplayMetrics().density;
            cutPath.rewind();
            cutPath.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
            c.clipPath(cutPath);
            p.setShader(background);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float z = Math.min(h / 162f, w / (large ? 205f : 335f));
            c.save();
            c.translate(w - 158 * z, h - 162 * z);
            c.scale(z, z);
            ball(c, 0x1cffffff, 123, 76, 42);
            ball(c, 0x21ffffff, 123, 76, 34);
            ball(c, 0xffffe6a3, 123, 76, 25);
            fill(0x40ffffff);
            c.drawRoundRect(101, 54, 163, 57, 2, 2, p);
            c.drawRoundRect(56, 80, 76, 82, 2, 2, p);
            poly(c, 0xff79a4f2, -6, 150, 46, 112, 82, 124, 143, 86, 175, 93, 175, 169, -6, 169);
            poly(c, 0xff5185e3, 0, 154, 46, 127, 88, 139, 130, 111, 176, 103, 176, 170, 0, 170);
            rect(c, 0xff86b5ee, 29, 135, 53, 24);
            poly(c, 0xff3862bd, 26, 135, 34, 128, 80, 128, 88, 135);
            windows(c, 33, 139, 7, 2, 0xff4978cc);
            rect(c, 0xffadccfa, 114, 128, 54, 30);
            poly(c, 0xff577cc8, 110, 128, 117, 121, 155, 121, 164, 128);
            windows(c, 118, 132, 8, 3, 0xff7392c0);
            tower(c);
            for (int i = 0; i < 6; i++)
                tree(c, 40 + i * 8, 154, 0.7f + (i % 3) * 0.34f, 0xff66ceca, 0xff279dab);
            for (int i = 0; i < 5; i++)
                tree(c, 123 + i * 9, 154, 0.93f + (i % 3) * 0.46f, 0xff48bdb5, 0xff2382a8);
            fill(0xff2d60bd);
            c.drawOval(-92, 146, 114, 199, p);
            fill(0xff224ead);
            c.drawOval(63, 150, 213, 184, p);
            fill(0x85ffffff);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f);
            p.setPathEffect(trail);
            curlPath.rewind();
            curlPath.moveTo(-42, 87);
            curlPath.cubicTo(30, 90, 38, 46, 17, 50);
            curlPath.cubicTo(-6, 54, 10, 83, 60, 39);
            c.drawPath(curlPath, p);
            p.setPathEffect(null);
            poly(c, 0xfff8fcff, 45, 26, 87, 13, 71, 45, 63, 31, 82, 17, 59, 29);
            poly(c, 0xffa4ceff, 59, 29, 82, 17, 63, 31, 60, 41);
            poly(c, 0xffc2deff, 60, 41, 63, 31, 67, 37);
            c.restore();
            if (!large) {
                p.setShader(fade);
                p.setAlpha(255);
                c.drawRect(0, 0, w, h, p);
                p.setShader(null);
            }
        }
    }

    /** Scalable dusk landscape for the evening check-in card. */
    static final class Dusk extends View {
        private Shader background, fade;

        @Override
        protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
            super.onSizeChanged(w, h, oldWidth, oldHeight);
            if (w <= 0 || h <= 0) return;
            background =
                    new LinearGradient(
                            0,
                            h,
                            w,
                            0,
                            new int[] {0xff183794, 0xff344cc8, 0xff6472e5},
                            null,
                            Shader.TileMode.CLAMP);
            fade =
                    new LinearGradient(
                            0,
                            0,
                            w,
                            0,
                            new int[] {0xff243ea7, 0xe02e49bd, 0x00344ac3},
                            new float[] {0, .48f, .76f},
                            Shader.TileMode.CLAMP);
        }

        private final Path clipPath = new Path();
        private final Path pathPath = new Path();
        private final Path moonPath = new Path();
        private final Path bitePath = new Path();

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dusk(Context c) {
            super(c);
        }

        void glow(Canvas c, float x, float y, float r, int color) {
            p.setColor(color);
            c.drawCircle(x, y, r, p);
        }

        void star(Canvas c, float x, float y, float d) {
            p.setColor(0xffe4efff);
            pathPath.rewind();
            pathPath.moveTo(x, y - d);
            pathPath.lineTo(x + d * .24f, y - d * .21f);
            pathPath.lineTo(x + d * .82f, y);
            pathPath.lineTo(x + d * .22f, y + d * .21f);
            pathPath.lineTo(x, y + d);
            pathPath.lineTo(x - d * .22f, y + d * .21f);
            pathPath.lineTo(x - d * .82f, y);
            pathPath.lineTo(x - d * .22f, y - d * .21f);
            pathPath.close();
            c.drawPath(pathPath, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(),
                    h = getHeight(),
                    r = 24 * getResources().getDisplayMetrics().density;
            clipPath.rewind();
            clipPath.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
            c.clipPath(clipPath);
            p.setShader(background);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float scale = Math.min(w / 346f, h / 166f);
            c.save();
            c.translate(w - 150 * scale, (h - 166 * scale) / 2);
            c.scale(scale, scale);
            glow(c, 90, 61, 57, 0x15dce6ff);
            glow(c, 90, 61, 43, 0x22e8eaff);
            moonPath.rewind();
            moonPath.addCircle(90, 61, 28, Path.Direction.CW);
            bitePath.rewind();
            bitePath.addCircle(102, 51, 24, Path.Direction.CW);
            moonPath.op(bitePath, Path.Op.DIFFERENCE);
            p.setColor(0xffffe5a4);
            c.drawPath(moonPath, p);
            star(c, 104, 48, 6);
            star(c, 51, 18, 4);
            star(c, 30, 77, 5);
            star(c, 137, 88, 4);
            star(c, 52, 101, 2.5f);
            for (int i = 0; i < 11; i++)
                glow(
                        c,
                        13 + (i * 37) % 130,
                        14 + (i * 61) % 98,
                        i % 3 == 0 ? 1.6f : .95f,
                        0xb2f1f4ff);
            p.setColor(0x49cfdbff);
            c.drawRoundRect(80, 91, 125, 94, 2, 2, p);
            c.drawRoundRect(110, 98, 148, 100, 2, 2, p);
            c.restore();
            c.save();
            c.translate(w - 150 * scale, h - 166 * scale);
            c.scale(scale, scale);
            p.setColor(0xff4f65db);
            c.drawOval(-29, 127, 213, 235, p);
            p.setColor(0xff3d53c3);
            c.drawOval(-87, 144, 185, 210, p);
            for (int i = 0; i < 9; i++) {
                int left = 17 + 16 * i, top = 118 + (i * 13) % 28;
                p.setColor(i % 2 == 0 ? 0xff243b9f : 0xff2e46b1);
                c.drawRect(left, top, left + 17, 168, p);
                for (int j = 0; j < 3; j++)
                    for (int k = 0; k < 2; k++) {
                        int x = left + 4 + 5 * k, y = top + 6 + j * 7;
                        p.setColor((i + j + 2 * k) % 4 == 0 ? 0xffffdea0 : 0xff657bdf);
                        c.drawRect(x, y, x + 3, y + 4, p);
                    }
            }
            p.setColor(0xff1c3189);
            c.drawOval(-83, 153, 113, 235, p);
            c.drawOval(52, 146, 245, 231, p);
            c.restore();
            p.setShader(fade);
            p.setAlpha(255);
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
        }
    }
}
