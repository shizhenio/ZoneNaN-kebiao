package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import org.json.*;

import java.time.*;
import java.util.*;

/** Deterministic checks. No permissions, network, cookies, alarms or account are necessary. */
final class AutoChecks {
    int count;
    final LocalDate day = LocalDate.of(2026, 12, 31);
    final LocalDateTime now = day.atTime(21, 15);
    final String hours = "20:00-23:30";

    void check(boolean ok, String name) {
        if (!ok) throw new AssertionError("auto: " + name);
        count++;
    }

    JSONObject duty(String state) throws Exception {
        return new JSONObject().put("page", "duty").put("result", state).put("window", hours);
    }

    JSONObject row(String state) throws Exception {
        return new JSONObject()
                .put("page", "calendar")
                .put("result", state)
                .put("personal", true)
                .put("pending", "pending".equals(state));
    }

    AutoFlow ready() throws Exception {
        AutoFlow f = new AutoFlow(day);
        check("read".equals(f.command()), "read first");
        check(
                f.step(duty("pending"), now, 1500) == null && f.command().equals("stats"),
                "statistics first");
        check(
                f.step(row("pending"), now, 2000) == null && f.command().equals("stats"),
                "stable record needed");
        check(
                f.step(row("pending"), now, 2500) == null && f.command().equals("back"),
                "confirmed pending record");
        check(
                f.step(row("pending").put("returned", true), now, 3000) == null
                        && f.command().equals("read"),
                "read on return");
        check(
                f.step(duty("pending").put("ready", true), now, 3500) == null
                        && f.command().equals("read"),
                "stable button needed");
        return f;
    }

    AutoFlow dispatched() throws Exception {
        AutoFlow f = ready();
        check(
                f.step(duty("pending").put("ready", true), now, 4000) == null
                        && f.command().equals("submit"),
                "ready to dispatch");
        check(
                f.locationAllowed(now)
                        && !f.locationAllowed(day.atTime(23, 30))
                        && !f.locationAllowed(now.plusDays(1)),
                "authorized slot only");
        f.claimed = true;
        check(
                f.step(duty("pending").put("clicked", true), now, 4100) == null
                        && f.command().equals("read")
                        && f.clicked,
                "click is not success");
        return f;
    }

    int execute() throws Exception {
        long token = now.atZone(Plan.ZONE).toInstant().toEpochMilli();
        for (int minute = 0; minute < 1440; minute++) {
            LocalDateTime t = day.atStartOfDay().plusMinutes(minute);
            long next = AutoDuty.next(t, minute, "");
            check(next == t.plusDays(1).atZone(Plan.ZONE).toInstant().toEpochMilli(), "next day");
            check(
                    AutoFlow.inside(hours, t.toLocalTime()) == (minute >= 1200 && minute < 1410),
                    "time range");
            check(
                    AutoDuty.next(t.minusSeconds(1), minute, "")
                            == t.atZone(Plan.ZONE).toInstant().toEpochMilli(),
                    "future minute");
            check(
                    AutoDuty.next(t.minusSeconds(1), minute, day.toString()) == next,
                    "no second attempt");
        }
        check(!AutoDuty.due(token, token - 1) && AutoDuty.due(token, token), "alarm not early");
        check(
                AutoDuty.due(token, token + AutoDuty.LATE)
                        && !AutoDuty.due(token, token + AutoDuty.LATE + 1),
                "delayed alarm");
        long end = day.atTime(23, 59).atZone(Plan.ZONE).toInstant().toEpochMilli();
        check(!AutoDuty.due(end, end + 60000L), "no previous day submission");
        for (String bad :
                new String[] {"24:15-24:16", "12:00-12:00", "00", "", null, "23:30-20:00"})
            check(!AutoFlow.inside(bad, now.toLocalTime()), "invalid hours");
        for (String status :
                new String[] {
                    "exempt", "done", "early", "closed", "abnormal", "leave", "confirmed"
                }) {
            AutoFlow f = new AutoFlow(day);
            Outcome value = f.step(duty(status), now, 1500);
            check(value != null && value != Outcome.SUCCESS && !f.claimed, "skip " + status);
        }
        for (String problem : new String[] {"OUTSIDE", "LOCATION", "DENIED"}) {
            Outcome result =
                    new AutoFlow(day).step(duty("pending").put("error", problem), now, 1000);
            check(result.name().equals(problem), "school rejection before click");
            check(
                    dispatched().step(duty("pending").put("error", problem), now, 6000) == result,
                    "school rejection after click");
        }
        check(
                new AutoFlow(day).step(duty("pending"), day.atTime(19, 59), 1000) == Outcome.WINDOW,
                "before school opens");
        check(
                new AutoFlow(day).step(duty("pending"), day.atTime(23, 30), 1000) == Outcome.WINDOW,
                "closing minute");
        AutoFlow unknown = new AutoFlow(day);
        unknown.step(duty("pending"), now, 500);
        for (int n = 0; n < 22; n++)
            check(
                    unknown.step(row("pending").put("personal", false), now, 1000 + n * 900) == null
                            && unknown.command().equals("stats"),
                    "wrong task stays read only");
        check(unknown.step(row("pending"), now, 24000) == Outcome.PAGE, "unknown task timeout");
        check(
                ready().step(
                                        duty("pending")
                                                .put("ready", true)
                                                .put("window", "20:00-23:29"),
                                        now,
                                        4000)
                        == Outcome.PAGE,
                "school changed hours");
        check(ready().step(duty("done"), now, 4000) == Outcome.ALREADY, "completed elsewhere");
        check(
                ready().step(duty("pending"), now.plusDays(1), 4200) == Outcome.WINDOW,
                "date changed");
        AutoFlow noButton = ready();
        for (int i = 0; i < 20; i++)
            check(
                    noButton.step(duty("pending"), now, 4100 + i * 800) == null
                            && !noButton.command().equals("submit"),
                    "disabled button");
        AutoFlow lost = ready();
        lost.step(duty("pending").put("ready", true), now, 4000);
        lost.claimed = true;
        check(lost.step(duty("pending"), now, 4100) == Outcome.UNCERTAIN, "no click confirmation");
        check(
                dispatched().step(duty("done"), now, 7600) == Outcome.SUCCESS,
                "verified done message");
        AutoFlow update = dispatched();
        check(
                update.step(duty("pending").put("ack", true), now, 6400) == null
                        && update.command().equals("stats"),
                "dialog triggers recheck");
        check(update.step(row("done"), now, 8500) == Outcome.SUCCESS, "successful record");
        AutoFlow unclear = dispatched();
        for (int i = 0; i < 41; i++)
            check(
                    unclear.step(duty("pending"), now, 5000 + i * 850) == null
                            && !unclear.command().equals("submit"),
                    "never repeat");
        check(unclear.step(row("pending"), now, 55000) == Outcome.UNCERTAIN, "uncertain timeout");
        check(
                dispatched().step(duty("pending"), now.plusDays(1), 4700) == Outcome.UNCERTAIN,
                "after midnight");
        check(
                dispatched().timeout() == Outcome.UNCERTAIN
                        && new AutoFlow(day).timeout() == Outcome.TIMEOUT,
                "timeout types");
        for (Outcome value : Outcome.values()) {
            check(!value.title.isEmpty() && !value.detail.isEmpty(), "outcome wording");
            check(value == Outcome.SUCCESS || !value.title.contains("成功"), "no misleading success");
        }
        return count;
    }

    static int run() throws Exception {
        return new AutoChecks().execute();
    }
}
