package io.github.shizhenio.zonenan;

import static io.github.shizhenio.zonenan.DutyReports.Outcome;

import android.app.Service;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Short, visible location foreground service started only by the exact alarm. */
public final class AutoDutyService extends Service implements AutoPortal.Listener {
    private static AutoDutyService current;

    static boolean running() {
        return current != null;
    }

    static void stopCurrent() {
        if (current != null) current.release();
    }

    private AutoPortal portal;
    private long token;
    private PowerManager.WakeLock lock;
    private boolean released;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (current == this) return START_NOT_STICKY;
        token = intent == null ? 0 : intent.getLongExtra("at", 0);
        current = this;
        if (!valid()) {
            release();
            return START_NOT_STICKY;
        }
        try {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(
                        DutyReports.RUNNING_ID,
                        DutyReports.progress(this, token),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(DutyReports.RUNNING_ID, DutyReports.progress(this, token));
            if (!AutoDuty.due(token, System.currentTimeMillis())) {
                complete(Outcome.MISSED);
                return START_NOT_STICKY;
            }
            Outcome missing = AutoDuty.missing(this);
            if (missing != null) {
                complete(missing);
                return START_NOT_STICKY;
            }
            if (CheckinActivity.active || SchoolSync.running()) {
                complete(Outcome.BUSY);
                return START_NOT_STICKY;
            }
            if (!CampusJob.connected(this)) {
                complete(Outcome.NETWORK);
                return START_NOT_STICKY;
            }
            lock =
                    getSystemService(PowerManager.class)
                            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ZoneNaN:scheduled-duty");
            lock.setReferenceCounted(false);
            lock.acquire(105000L);
            portal = new AutoPortal(getApplicationContext(), AutoDuty.date(token), this);
            portal.start();
        } catch (SecurityException error) {
            complete(Outcome.PERMISSION);
        } catch (Exception | LinkageError error) {
            complete(portal == null ? Outcome.SYSTEM : Outcome.WEBVIEW);
        }
        return START_NOT_STICKY;
    }

    @Override
    public boolean valid() {
        return !released
                && token > 0
                && current == this
                && AutoDuty.enabled(this)
                && AutoDuty.active(this) == token;
    }

    @Override
    public boolean claim() {
        return valid() && AutoDuty.claim(this, token);
    }

    @Override
    public void complete(Outcome result) {
        if (valid()) AutoDuty.finish(this, token, result);
        release();
    }

    private void release() {
        if (released) return;
        released = true;
        if (current == this) current = null;
        if (portal != null) {
            portal.close();
            portal = null;
        }
        if (lock != null && lock.isHeld()) lock.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (valid()) AutoDuty.finish(this, token, Outcome.INTERRUPTED);
        release();
        super.onDestroy();
    }
}
