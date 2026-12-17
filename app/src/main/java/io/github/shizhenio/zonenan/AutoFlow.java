package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import org.json.JSONObject;

import java.time.*;

/** Transitions consume sanitized school UI states. No network or Android UI side effects here. */
final class AutoFlow {
    enum Phase {
        DISCOVER,
        CALENDAR,
        BACK,
        READY,
        DISPATCH,
        VERIFY,
        RECHECK
    }

    final LocalDate day;
    Phase phase = Phase.DISCOVER;
    String window = "";
    long began = -1;
    int stable = 0;
    boolean claimed, clicked;

    AutoFlow(LocalDate date) {
        day = date;
    }

    String command() {
        switch (phase) {
            case CALENDAR:
            case RECHECK:
                return "stats";
            case BACK:
                return "back";
            case DISPATCH:
                return "submit";
            default:
                return "read";
        }
    }

    static boolean inside(String interval, LocalTime clock) {
        if (!DutyState.validWindow(interval)) return false;
        String h = clock.format(DutyState.HM);
        return h.compareTo(interval.substring(0, 5)) >= 0 && h.compareTo(interval.substring(6)) < 0;
    }

    private void go(Phase next, long elapsed) {
        phase = next;
        began = elapsed;
        stable = 0;
    }

    boolean locationAllowed(LocalDateTime now) {
        return day.equals(now.toLocalDate())
                && inside(window, now.toLocalTime())
                && (phase == Phase.BACK
                        || phase == Phase.READY
                        || phase == Phase.DISPATCH
                        || phase == Phase.VERIFY);
    }

    Outcome timeout() {
        return claimed ? Outcome.UNCERTAIN : Outcome.TIMEOUT;
    }

    Outcome step(JSONObject v, LocalDateTime now, long ms) {
        if (!day.equals(now.toLocalDate())) return claimed ? Outcome.UNCERTAIN : Outcome.WINDOW;
        String page = v.optString("page", ""), result = v.optString("result", "");
        boolean duty = "duty".equals(page), calendar = "calendar".equals(page);
        if (!duty && !calendar) return null;
        if (began < 0) began = ms;
        if (phase == Phase.DISPATCH) {
            if (!claimed || !v.optBoolean("clicked")) return Outcome.UNCERTAIN;
            clicked = true;
            go(Phase.VERIFY, ms);
            return null;
        }
        if ("done".equals(result) && (!calendar || v.optBoolean("personal"))) {
            return clicked ? Outcome.SUCCESS : Outcome.ALREADY;
        }
        if (!claimed) {
            if ("exempt".equals(result)) return Outcome.EXEMPT;
            if ("confirmed".equals(result)) return Outcome.PROXY;
            if ("leave".equals(result)) return Outcome.LEAVE;
            if ("abnormal".equals(result)) return Outcome.ABNORMAL;
        }
        String error = v.optString("error", "");
        if ("LOCATION".equals(error)) return Outcome.LOCATION;
        if ("OUTSIDE".equals(error)) return Outcome.OUTSIDE;
        if ("DENIED".equals(error)) return Outcome.DENIED;
        if (phase == Phase.VERIFY) {
            if (duty && (v.optBoolean("ack") || ms - began > 32000)) go(Phase.RECHECK, ms);
            return null;
        }
        if (phase == Phase.RECHECK) {
            if (ms - began > 14000) return Outcome.UNCERTAIN;
            return null;
        }
        if (duty) {
            String range = v.optString("window", "");
            if ("early".equals(result) || "closed".equals(result)) return Outcome.WINDOW;
            if (!DutyState.validWindow(range)) return ms - began > 18000 ? Outcome.PAGE : null;
            if (!inside(range, now.toLocalTime())) return Outcome.WINDOW;
            if (!window.isEmpty() && !range.equals(window)) return Outcome.PAGE;
            window = range;
        }
        if (ms - began > 21000) return Outcome.PAGE;
        switch (phase) {
            case DISCOVER:
                if (duty && "pending".equals(result)) go(Phase.CALENDAR, ms);
                break;
            case CALENDAR:
                if (calendar
                        && v.optBoolean("personal")
                        && v.optBoolean("pending")
                        && "pending".equals(result)) {
                    if (++stable >= 2) go(Phase.BACK, ms);
                } else stable = 0;
                break;
            case BACK:
                if (duty || v.optBoolean("returned")) go(Phase.READY, ms);
                break;
            case READY:
                if (duty
                        && v.optBoolean("ready")
                        && "pending".equals(result)
                        && inside(window, now.toLocalTime())) {
                    if (++stable >= 2) go(Phase.DISPATCH, ms);
                } else stable = 0;
                break;
            default:
                break;
        }
        return null;
    }
}
