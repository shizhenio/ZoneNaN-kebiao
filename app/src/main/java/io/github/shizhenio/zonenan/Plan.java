package io.github.shizhenio.zonenan;

import android.content.SharedPreferences;

import org.json.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

final class Plan {
    static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    static final String DAYS = "一二三四五六日";
    static final DateTimeFormatter MMDD = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA);
    static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M.d", Locale.CHINA);
    static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA);

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    static String day(LocalDate d) {
        return "周" + DAYS.charAt(d.getDayOfWeek().getValue() - 1);
    }

    static String relative(LocalDate d, LocalDate base) {
        int n = (int) ChronoUnit.DAYS.between(base, d);
        return n == 0
                ? "今天"
                : n == 1
                        ? "明天"
                        : n == 2 ? "后天" : n == -1 ? "昨天" : n >= 3 && n < 7 ? day(d) : d.format(MD);
    }

    static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid calendar");
    }

    static String safe(String s) {
        require(s.length() <= 160 && !s.contains("\n") && !s.contains("\r") && !s.contains("\0"));
        return s;
    }

    static String digest(String s) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < 12; k++) b.append(Integer.toHexString((h[k] & 255) + 256).substring(1));
        return b.toString();
    }

    static final class Slot {
        final String name, room, teacher, state, key;
        final LocalDate date;
        final int a, b, tint;
        final LocalDateTime start, end;
        final boolean confirmed, stopped, edited, school;

        Slot(JSONArray row, Plan p, boolean school, SharedPreferences prefs) throws Exception {
            require(row.length() == 8);
            this.school = school;
            date = LocalDate.parse(row.getString(0));
            a = row.getInt(1);
            b = row.getInt(2);
            require(p.inTerm(date) && a >= 1 && a <= b && b <= 12);
            name = safe(row.getString(3));
            room = safe(row.getString(4));
            teacher = safe(row.getString(5));
            state = row.getString(6);
            confirmed = row.getBoolean(7);
            require(
                    !name.trim().isEmpty()
                            && ("normal".equals(state)
                                    || "adjusted".equals(state)
                                    || "stopped".equals(state)));
            start = date.atTime(p.starts[a - 1]);
            end = date.atTime(p.ends[b - 1]);
            key = "change." + digest(p.term + "|" + date + "|" + a + "|" + b + "|" + name);
            edited = !school && prefs != null && prefs.contains(key);
            stopped = edited ? prefs.getBoolean(key, false) : "stopped".equals(state);
            if (!p.palette.containsKey(name)) p.palette.put(name, p.palette.size() % 7);
            tint = p.palette.get(name);
        }

        String time() {
            return start.format(CLOCK) + " – " + end.format(CLOCK);
        }

        String sections() {
            return "第 " + a + (a == b ? "" : "–" + b) + " 节";
        }

        String where() {
            return room.isEmpty() ? "教室未填" : room;
        }

        boolean active(LocalDateTime at) {
            return !stopped && !at.isBefore(start) && at.isBefore(end);
        }

        boolean contains(String s) {
            return (name
                            + " "
                            + teacher
                            + " "
                            + room
                            + " "
                            + date
                            + " "
                            + date.format(MMDD)
                            + " "
                            + day(date))
                    .toLowerCase(Locale.ROOT)
                    .contains(s.toLowerCase(Locale.ROOT).trim());
        }

        String label() {
            return stopped ? "停课" : edited ? "已恢复" : "adjusted".equals(state) ? "调课" : "";
        }
    }

    final LocalDate first, last;
    final String term, snapshot, accountTag;
    final boolean fromSchool, onlineOnly;
    final String[] stamps;
    final LocalTime[] starts = new LocalTime[12], ends = new LocalTime[12];
    final List<Slot> personal = new ArrayList<>(), official = new ArrayList<>();
    final Map<String, Integer> palette = new LinkedHashMap<>();
    final int weeks;
    boolean school;

    Plan(byte[] raw, SharedPreferences prefs) throws Exception {
        JSONObject root = new JSONObject(new String(raw, StandardCharsets.UTF_8));
        require(root.getInt("v") == 1);
        accountTag = root.getString("accountTag");
        require(accountTag.matches("[a-zA-Z0-9_-]{43}"));
        fromSchool = root.optBoolean("fromSchool", false);
        onlineOnly = root.optBoolean("onlineOnly", false);
        term = safe(root.getString("term"));
        snapshot = safe(root.getString("snapshot"));
        require(
                term.matches("[0-9]{4}-[0-9]{4}-[1-3]")
                        && snapshot.matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"));
        first = LocalDate.parse(root.getString("first"));
        JSONArray dates = root.getJSONArray("stamps");
        weeks = dates.length();
        require(first.getDayOfWeek() == DayOfWeek.MONDAY && weeks >= 1 && weeks <= 32);
        last = first.plusWeeks(weeks).minusDays(1);
        stamps = new String[weeks];
        for (int i = 0; i < weeks; i++) stamps[i] = safe(dates.getString(i));
        for (int i = 0; i < 12; i++) {
            JSONArray pair = root.getJSONArray("periods").getJSONArray(i);
            starts[i] = LocalTime.parse(pair.getString(0));
            ends[i] = LocalTime.parse(pair.getString(1));
            require(starts[i].isBefore(ends[i]) && (i == 0 || ends[i - 1].isBefore(starts[i])));
        }
        for (boolean table : new boolean[] {false, true}) {
            JSONArray slots = root.getJSONArray(table ? "official" : "personal");
            List<Slot> list = table ? official : personal;
            require(slots.length() <= 3000);
            for (int i = 0; i < slots.length(); i++)
                list.add(new Slot(slots.getJSONArray(i), this, table, prefs));
            list.sort(Comparator.comparing(s -> s.start));
        }
        require(!personal.isEmpty() || !official.isEmpty());
        school = prefs != null && prefs.getBoolean("school", false);
    }

    boolean known(LocalDate d) {
        return inTerm(d) && !stamps[week(d) - 1].isEmpty();
    }

    List<Slot> all() {
        return school ? official : personal;
    }

    List<Slot> on(LocalDate d, boolean includeStopped) {
        ArrayList<Slot> a = new ArrayList<>();
        for (Slot s : all()) if (s.date.equals(d) && (includeStopped || !s.stopped)) a.add(s);
        return a;
    }

    Slot next(LocalDateTime at) {
        for (Slot s : all()) if (!s.stopped && s.end.isAfter(at)) return s;
        return null;
    }

    Slot firstOf(LocalDate d) {
        for (Slot s : all()) if (!s.stopped && s.date.equals(d)) return s;
        return null;
    }

    boolean inTerm(LocalDate d) {
        return !d.isBefore(first) && !d.isAfter(last);
    }

    int week(LocalDate d) {
        return (int) Math.floorDiv(ChronoUnit.DAYS.between(first, d), 7) + 1;
    }

    int boundedWeek(LocalDate d) {
        return Math.max(1, Math.min(weeks, week(d)));
    }

    LocalDate monday(int w) {
        return first.plusWeeks(w - 1);
    }

    int count(int w) {
        int n = 0;
        for (Slot s : all()) if (!s.stopped && week(s.date) == w) n++;
        return n;
    }

    int count(boolean original) {
        int n = 0;
        for (Slot s : original ? official : personal) if (!s.stopped) n++;
        return n;
    }

    LocalDate firstVisible(LocalDate day) {
        return day.isBefore(first) ? first : day.isAfter(last) ? last : day;
    }

    String weekLabel(LocalDate day) {
        return inTerm(day) ? "第 " + week(day) + " 周" : day.isBefore(first) ? "学期前" : "学期结束";
    }

    String mode() {
        return school ? "校方原表" : "个人课表";
    }

    static String fitTitle(String name) {
        if (name.matches("[\\u4e00-\\u9fff]{4}"))
            return name.substring(0, 2) + "\n" + name.substring(2);
        if (name.matches("[\\u4e00-\\u9fff]{4}（.）"))
            return name.substring(0, 2) + "\n" + name.substring(2, 4) + "\n" + name.substring(4);
        return name;
    }

    static String duration(long minutes) {
        if (minutes <= 0) return "即将开始";
        if (minutes < 60) return minutes + " 分钟后";
        return (minutes / 60)
                + " 小时"
                + (minutes % 60 == 0 ? "" : (" " + (minutes % 60) + " 分钟"))
                + "后";
    }
}
