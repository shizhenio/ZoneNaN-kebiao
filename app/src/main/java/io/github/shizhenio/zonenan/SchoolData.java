package io.github.shizhenio.zonenan;

import android.content.Context;

import org.json.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class SchoolData {
    static final String TERM = "2026-2027-1";
    static final LocalDate FIRST = LocalDate.of(2026, 9, 7);
    static final int COUNT = 22;
    static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA);

    static String now() {
        return Plan.now().format(STAMP);
    }

    static int current() {
        return Math.min(
                COUNT,
                Math.max(
                        1,
                        (int) Math.floorDiv(Plan.today().toEpochDay() - FIRST.toEpochDay(), 7)
                                + 1));
    }

    static int[] targets(int scope, boolean fresh) {
        int current = current();
        if (scope == -1 || fresh) {
            int[] all = new int[COUNT];
            int n = 0;
            for (int i = current; i <= COUNT; i++) all[n++] = i;
            for (int i = 1; i < current; i++) all[n++] = i;
            return all;
        }
        if (scope > 0) {
            Plan.require(scope <= COUNT);
            return new int[] {scope};
        }
        return current == COUNT ? new int[] {COUNT} : new int[] {current, current + 1};
    }

    static final class Item {
        final String name, range;
        final int day;
        String room = "", teacher = "";
        boolean confirmed;

        Item(JSONObject j) throws Exception {
            name = clean(j.getString("name"));
            range = j.getString("range");
            day = j.getInt("day");
            Plan.require(
                    !name.trim().isEmpty()
                            && day >= 1
                            && day <= 7
                            && range.matches("01-02|03-04|05-06|07-08|09-10|11-12"));
        }

        static String clean(String s) {
            Plan.require(!s.contains("://") && !s.matches(".*[\\p{Cntrl}].*"));
            return Plan.safe(s);
        }

        void detail(String r, String t) {
            room = clean(r);
            teacher = clean(t);
            confirmed = true;
        }

        String id() {
            return day + "/" + range + "/" + name;
        }

        JSONObject request(int i) throws Exception {
            return new JSONObject()
                    .put("name", name)
                    .put("day", day)
                    .put("range", range)
                    .put("index", i);
        }

        JSONArray row(int week) throws Exception {
            LocalDate d = FIRST.plusDays((week - 1) * 7L + day - 1);
            return new JSONArray()
                    .put(d.toString())
                    .put(Integer.parseInt(range.substring(0, 2)))
                    .put(Integer.parseInt(range.substring(3, 5)))
                    .put(name)
                    .put(room)
                    .put(teacher)
                    .put("normal")
                    .put(confirmed);
        }
    }

    static final class Week {
        final List<Item> items = new ArrayList<>();
        final int index;
        final String signature;

        Week(int w, JSONObject x) throws Exception {
            index = w;
            Plan.require(
                    w >= 1
                            && w <= COUNT
                            && x.getInt("week") == w
                            && TERM.equals(x.getString("term")));
            JSONArray raw = x.getJSONArray("slots");
            signature = raw.toString();
            Plan.require(raw.length() <= 84);
            Set<String> unique = new HashSet<>();
            for (int i = 0; i < raw.length(); i++) {
                Item s = new Item(raw.getJSONObject(i));
                Plan.require(unique.add(s.id()));
                items.add(s);
            }
        }
    }

    private static String key(JSONArray r) throws Exception {
        return r.getString(0) + "|" + r.getInt(1) + "|" + r.getInt(2) + "|" + r.getString(3);
    }

    static JSONArray copy(Plan.Slot s) throws Exception {
        return new JSONArray()
                .put(s.date.toString())
                .put(s.a)
                .put(s.b)
                .put(s.name)
                .put(s.room)
                .put(s.teacher)
                .put(s.state)
                .put(s.confirmed);
    }

    private static JSONArray fillDetails(JSONArray a, JSONArray b) throws Exception {
        return a.put(4, b.getString(4)).put(5, b.getString(5)).put(7, b.getBoolean(7));
    }

    private static boolean differs(JSONArray a, JSONArray b) throws Exception {
        return !a.getString(4).equals(b.getString(4)) || !a.getString(5).equals(b.getString(5));
    }

    static final class Update {
        final int weeks;
        int classes, added, removed, changed, details, retained;
        boolean needsReview;
        final Set<Integer> verify = new TreeSet<>();
        byte[] raw;
        final Plan base;
        final String stamp = now();

        String counts() {
            String label = weeks + " 周 · " + classes + " 次课";
            return classes == 0
                    ? label
                    : label + " · " + (details == classes ? "详情齐全" : "已核对 " + details + " 次详情");
        }

        String delta() {
            return added + removed + changed == 0
                    ? "排课未变"
                    : "新增 " + added + "，移除 " + removed + "，更新地点或教师 " + changed;
        }

        Update(Plan prior, List<Week> inputs, String accountTag) throws Exception {
            Plan.require(accountTag != null && accountTag.matches("[a-zA-Z0-9_-]{43}"));
            Plan.require(prior == null || prior.accountTag.equals(accountTag));
            base = prior;
            weeks = inputs.size();
            Plan.require(!inputs.isEmpty() && inputs.size() <= COUNT);
            if (prior != null)
                Plan.require(
                        prior.term.equals(TERM)
                                && prior.first.equals(FIRST)
                                && prior.weeks == COUNT);
            Map<Integer, Week> in = new HashMap<>();
            for (Week week : inputs) Plan.require(in.put(week.index, week) == null);
            JSONObject data =
                    new JSONObject()
                            .put("v", 1)
                            .put("fromSchool", true)
                            .put("term", TERM)
                            .put("first", FIRST.toString())
                            .put("accountTag", accountTag)
                            .put("onlineOnly", prior == null || prior.onlineOnly)
                            .put("snapshot", stamp);
            JSONArray periods = new JSONArray(),
                    dates = new JSONArray(),
                    personal = new JSONArray(),
                    official = new JSONArray();
            String[] defaultStarts = {
                "08:00", "08:55", "10:00", "10:55", "14:00", "14:55", "16:00", "16:55", "19:00",
                "19:55", "21:00", "21:55"
            };
            for (int i = 0; i < 12; i++) {
                LocalTime start =
                        prior == null ? LocalTime.parse(defaultStarts[i]) : prior.starts[i];
                LocalTime end = prior == null ? start.plusMinutes(45) : prior.ends[i];
                periods.put(
                        new JSONArray().put(start.format(Plan.CLOCK)).put(end.format(Plan.CLOCK)));
            }
            for (int w = 1; w <= COUNT; w++) {
                Week week = in.get(w);
                dates.put(week == null ? (prior == null ? "" : prior.stamps[w - 1]) : stamp);
                LinkedHashMap<String, JSONArray> old = new LinkedHashMap<>(),
                        own = new LinkedHashMap<>(),
                        incoming = new LinkedHashMap<>();
                Set<String> edits = new HashSet<>();
                if (prior != null) {
                    for (Plan.Slot s : prior.official)
                        if (prior.week(s.date) == w) {
                            JSONArray r = copy(s);
                            old.put(key(r), r);
                        }
                    for (Plan.Slot s : prior.personal)
                        if (prior.week(s.date) == w) {
                            JSONArray r = copy(s);
                            // Never silently drop an ambiguous duplicate personal row.
                            if (own.containsKey(key(r))) personal.put(r);
                            else own.put(key(r), r);
                            if (s.edited) edits.add(key(r));
                        }
                }
                if (week == null) {
                    for (JSONArray r : old.values()) official.put(r);
                    for (JSONArray r : own.values()) personal.put(r);
                    continue;
                }
                int common = 0;
                for (Item x : week.items) {
                    JSONArray row = x.row(w);
                    String id = key(row);
                    JSONArray previous = old.get(id);
                    if (x.confirmed) details++;
                    else if (previous != null) fillDetails(row, previous);
                    else if (own.containsKey(id)) fillDetails(row, own.get(id));
                    if (!x.confirmed) row.put(7, false);
                    if (previous == null) added++;
                    else {
                        common++;
                        if (differs(row, previous)) changed++;
                    }
                    incoming.put(id, row);
                    official.put(row);
                    classes++;
                }
                removed += old.size() - common;
                if (!old.isEmpty()
                        && (incoming.isEmpty() || (old.size() >= 3 && 2 * common < old.size()))) {
                    verify.add(w);
                    needsReview = true;
                }
                for (Map.Entry<String, JSONArray> prev : own.entrySet()) {
                    String id = prev.getKey();
                    JSONArray r = prev.getValue(), before = old.get(id), fresh = incoming.get(id);
                    boolean custom = before == null || differs(r, before);
                    boolean personalOnly =
                            custom || edits.contains(id) || !r.getString(6).equals("normal");
                    if (fresh != null) {
                        if (!custom) fillDetails(r, fresh);
                        if (personalOnly) retained++;
                        personal.put(r);
                    } else if (personalOnly) {
                        personal.put(r);
                        retained++;
                    }
                }
                for (Map.Entry<String, JSONArray> slot : incoming.entrySet()) {
                    if (!own.containsKey(slot.getKey()) && !old.containsKey(slot.getKey()))
                        personal.put(slot.getValue());
                }
            }
            data.put("personal", personal)
                    .put("official", official)
                    .put("stamps", dates)
                    .put("periods", periods);
            Plan.require(official.length() > 0 && personal.length() > 0);
            raw = data.toString().getBytes(StandardCharsets.UTF_8);
            new Plan(raw, null);
        }

        void erase() {
            if (raw != null) Arrays.fill(raw, (byte) 0);
            raw = null;
        }

        Plan commit(Context c, boolean approved) throws Exception {
            synchronized (Vault.class) {
                Plan.require(!needsReview || approved);
                if (Vault.load(c) != base) throw new IllegalStateException("Calendar changed");
                if (base != null && (changed + added + removed > 0 || !Vault.hasPrevious(c)))
                    Vault.checkpoint(c);
                return Vault.save(c, raw);
            }
        }
    }
}
