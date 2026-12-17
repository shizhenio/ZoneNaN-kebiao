package io.github.shizhenio.zonenan;

import android.appwidget.*;
import android.content.*;
import android.os.Bundle;

public class TodayWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Widgets.refresh(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle opts) {
        Widgets.refresh(c);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        for (int id : ids)
            Vault.prefs(c)
                    .edit()
                    .remove("tomorrow." + id)
                    .remove("week." + id)
                    .remove("base." + id)
                    .apply();
    }

    @Override
    public void onDisabled(Context c) {
        Widgets.refresh(c);
    }
}
