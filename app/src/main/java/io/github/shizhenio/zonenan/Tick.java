package io.github.shizhenio.zonenan;

import android.content.*;

public final class Tick extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        if (AutoDuty.handle(c, i)) return;
        if (DutyReminder.ACTION.equals(action)) {
            DutyReminder.receive(c);
            return;
        }
        if (Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            AutoDuty.restore(c, true);
            if (DutyReminder.enabled(c)) DutyReminder.schedule(c);
        }
        if ("io.github.shizhenio.zonenan.FLIP".equals(i.getAction()))
            Widgets.change(c, i.getIntExtra("id", -1));
        if ("io.github.shizhenio.zonenan.PREV".equals(i.getAction()))
            Weekly.change(c, i.getIntExtra("id", -1), -1);
        if ("io.github.shizhenio.zonenan.NEXT".equals(i.getAction()))
            Weekly.change(c, i.getIntExtra("id", -1), 1);
        if ("io.github.shizhenio.zonenan.CURRENT".equals(i.getAction()))
            Weekly.change(c, i.getIntExtra("id", -1), 0);
        if ("io.github.shizhenio.zonenan.REFRESH".equals(i.getAction()))
            CampusJob.foreground(c, true);
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            CampusJob.schedule(c);
        }
        Widgets.refresh(c);
    }
}
