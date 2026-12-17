package io.github.shizhenio.zonenan;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** Offline tests for an empty emulator. Optional demo data lives only in the test APK. */
public final class CalendarCheck extends Instrumentation {
    private boolean demo;
    private int checks;

    @Override
    public void onCreate(Bundle args) {
        super.onCreate(args);
        demo = args != null && "true".equals(args.getString("demo"));
        start();
    }

    private void check(boolean valid, String name) {
        if (!valid) throw new AssertionError(name);
        checks++;
    }

    private interface TestAction {
        void run() throws Exception;
    }

    private void rejects(TestAction action, String name) throws Exception {
        try {
            action.run();
            throw new AssertionError(name);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private ArrayList<SchoolData.Week> sample() throws Exception {
        String[] titles = {"高等数学", "工程制图", "大学英语", "电子技术基础", "大学物理", "程序设计", "体育", "设计素描"};
        String[] rooms = {
            "A座 302", "设计楼 201", "外语楼 305", "B座 108", "科教楼 208", "信息楼 306", "体育馆", "美术楼 208"
        };
        int[][] data = {
            {1, 1, 0}, {1, 5, 1}, {2, 3, 2}, {2, 5, 3}, {2, 7, 5}, {3, 1, 4}, {3, 5, 0},
            {4, 3, 3}, {4, 5, 5}, {4, 7, 4}, {5, 1, 2}, {5, 3, 6}, {5, 7, 7}, {6, 3, 0}
        };
        ArrayList<SchoolData.Week> weeks = new ArrayList<>();
        for (int w = 1; w <= SchoolData.COUNT; w++) {
            JSONArray entries = new JSONArray();
            for (int[] record : data) {
                entries.put(
                        new JSONObject()
                                .put("name", titles[record[2]])
                                .put("day", record[0])
                                .put(
                                        "range",
                                        String.format(
                                                Locale.ROOT,
                                                "%02d-%02d",
                                                record[1],
                                                record[1] + 1)));
            }
            SchoolData.Week week =
                    new SchoolData.Week(
                            w,
                            new JSONObject()
                                    .put("slots", entries)
                                    .put("term", SchoolData.TERM)
                                    .put("week", w));
            int i = 0;
            for (SchoolData.Item item : week.items) item.detail(rooms[data[i++][2]], "示例教师");
            weeks.add(week);
        }
        return weeks;
    }

    private void calendar(Context context) throws Exception {
        String testId = "000001";
        String tag = Vault.accountTag(testId);
        String other = Vault.accountTag("000002");
        check(tag.length() == 43 && !tag.equals(other), "distinct tags");
        check(tag.equals(Vault.accountTag(testId)), "stable keystore tag");
        for (String bad :
                new String[] {"", null, "000000", "12345", "123abc", "123456789012345678901"})
            rejects(() -> Vault.accountTag(bad), "invalid student id");

        var weeks = sample();
        check(SchoolData.targets(0, true).length == SchoolData.COUNT, "first sync");
        var first = new SchoolData.Update(null, weeks, tag);
        try {
            var raw = new String(first.raw, StandardCharsets.UTF_8);
            check(!raw.contains(testId), "student id absent from calendar");
            Plan plan = new Plan(first.raw, null);
            check(plan.accountTag.equals(tag) && plan.weeks == SchoolData.COUNT, "first binding");
            check(plan.official.size() == 14 * SchoolData.COUNT, "sample size");
            check(
                    plan.week(plan.first) == 1 && plan.week(plan.last) == plan.weeks,
                    "week boundaries");
            check(plan.on(plan.first, false).size() == 2, "first day");
            check(plan.next(plan.last.atTime(23, 59)) == null, "end of term");
            var partial = Collections.singletonList(weeks.get(0));
            rejects(() -> new SchoolData.Update(plan, partial, other), "account mismatch");
            rejects(() -> new SchoolData.Update(null, partial, ""), "empty tag");
            var next = new SchoolData.Update(plan, partial, tag);
            try {
                check(next.added + next.removed + next.changed == 0, "idempotence");
                check(
                        new Plan(next.raw, null).personal.size() == plan.personal.size(),
                        "other weeks retained");
            } finally {
                next.erase();
            }

            // The normal test never writes a timetable. Demo is explicitly opted in.
            if (demo) {
                first.commit(context, true);
                Vault.invalidate();
                Plan disk = Vault.load(context);
                check(
                        disk.accountTag.equals(Vault.accountTag(testId)),
                        "binding after disk reload");
                check(disk.official.size() == plan.official.size(), "roundtrip");
                String encrypted =
                        new String(Vault.dest(context).readFully(), StandardCharsets.ISO_8859_1);
                check(!encrypted.contains(tag), "tag not in cleartext");
                Vault.checkpoint(context);
                check(Vault.restore(context).accountTag.equals(tag), "restored binding");
                Vault.checkpoint(context);
            }
        } finally {
            first.erase();
        }
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            Context ctx = getTargetContext();
            if (!Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish"))
                throw new IllegalStateException("Use an Android emulator");
            if (Vault.exists(ctx) || Vault.hasPrevious(ctx) || CampusJob.linked(ctx))
                throw new IllegalStateException("Use a fresh emulator with an empty app");
            int flow = AutoChecks.run();
            calendar(ctx);
            result.putString(
                    "stream",
                    "\nPASSED "
                            + flow
                            + " scheduling checks, "
                            + checks
                            + " calendar checks"
                            + (demo ? " (demo data installed)" : "")
                            + "\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "\nFAILED " + error + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
