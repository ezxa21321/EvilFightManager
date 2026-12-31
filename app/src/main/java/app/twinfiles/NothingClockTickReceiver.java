package app.twinfiles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class NothingClockTickReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (NothingClockWidgetProvider.ACTION_TICK.equals(intent.getAction())) {
            NothingClockWidgetProvider.updateAll(context);
        }
    }
}
