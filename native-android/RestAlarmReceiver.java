package app.setarc.workout;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class RestAlarmReceiver extends BroadcastReceiver {
    public static final String EXTRA_EVENT_TYPE = "eventType";
    public static final String EXTRA_SESSION_ID = "sessionId";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        final String eventType = intent.getStringExtra(EXTRA_EVENT_TYPE);
        final long sessionId = intent.getLongExtra(EXTRA_SESSION_ID, 0L);
        if (eventType == null || sessionId == 0L) return;

        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock rxLock = null;
        try {
            if (pm != null) {
                rxLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SETARC:AlarmRxLock");
                rxLock.setReferenceCounted(false);
                rxLock.acquire(5000L);
            }
            RestTimerService.handleAlarmTrigger(context.getApplicationContext(), sessionId, eventType);
        } catch (Exception ignored) {
        } finally {
            try {
                if (rxLock != null && rxLock.isHeld()) {
                    rxLock.release();
                }
            } catch (Exception ignored) {}
        }
    }
}
