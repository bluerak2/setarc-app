package app.setarc.workout;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import androidx.core.app.NotificationCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class RestTimerService extends Service {
    public static final String ACTION_START = "app.setarc.workout.ACTION_START";
    public static final String ACTION_UPDATE = "app.setarc.workout.ACTION_UPDATE";
    public static final String ACTION_ADD_15 = "app.setarc.workout.ACTION_ADD_15";
    public static final String ACTION_SKIP = "app.setarc.workout.ACTION_SKIP";
    public static final String ACTION_STOP = "app.setarc.workout.ACTION_STOP";

    public static final String EXTRA_END_TIME = "endTimeMs";
    public static final String EXTRA_DURATION_MS = "durationMs";
    public static final String EXTRA_TOTAL_SEC = "totalSec";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_REASON = "reason";
    public static final String EXTRA_NEXT_LABEL = "nextLabel";
    public static final String EXTRA_ALERT_MODE = "alertMode";
    public static final String EXTRA_DUCK_AUDIO = "duckAudio";
    public static final String EXTRA_PRE_WARN_10 = "preWarn10";

    private static final String CHANNEL_ONGOING = "setarc_rest_ongoing_v1";
    private static final String CHANNEL_DONE = "setarc_rest_done_v1";
    private static final int NOTIF_ID_ONGOING = 4101;
    private static final int NOTIF_ID_DONE = 4102;

    private static final int REQ_ALARM_PRE10 = 5101;
    private static final int REQ_ALARM_TICK3 = 5102;
    private static final int REQ_ALARM_TICK2 = 5103;
    private static final int REQ_ALARM_TICK1 = 5104;
    private static final int REQ_ALARM_DONE = 5105;

    private static final Object STATE_LOCK = new Object();
    private static volatile RestTimerService activeInstance = null;
    private static volatile boolean running = false;
    private static volatile long activeSessionId = 0L;
    private static volatile long currentEndTimeMs = 0L;
    private static volatile long currentEndElapsedMs = 0L;
    private static volatile int currentTotalSec = 90;

    private static volatile String sTitle = "휴식 중";
    private static volatile String sReason = "다음 세트 준비";
    private static volatile String sNextLabel = "다음 세트";
    private static volatile String sAlertMode = "both";
    private static volatile boolean sDuckAudio = true;
    private static volatile boolean sPreWarn10 = true;

    private static volatile boolean firedPre10 = false;
    private static volatile int firedTickMask = 0; // bit1=1s, bit2=2s, bit3=3s
    private static volatile boolean firedDone = false;

    private static final ExecutorService audioExecutor = Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService tickScheduler = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> tickFuture = null;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock = null;

    public static boolean isRunning() {
        return running && SystemClock.elapsedRealtime() < currentEndElapsedMs;
    }

    public static long getCurrentEndTimeMs() {
        return currentEndTimeMs;
    }

    public static int getCurrentTotalSec() {
        return currentTotalSec;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeInstance = this;
        createChannels(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        activeInstance = this;
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action) || ACTION_SKIP.equals(action)) {
            boolean fromNotif = ACTION_SKIP.equals(action);
            stopTimerInternal(fromNotif ? "stopped" : null, false);
            return START_NOT_STICKY;
        }

        if (ACTION_ADD_15.equals(action)) {
            if (!running) return START_NOT_STICKY;
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            long remMs = Math.max(1000L, (currentEndElapsedMs - nowElapsed) + 15000L);
            synchronized (STATE_LOCK) {
                activeSessionId++;
                currentEndElapsedMs = nowElapsed + remMs;
                currentEndTimeMs = nowWall + remMs;
                int remSec = (int) Math.ceil(remMs / 1000.0);
                if (remSec > currentTotalSec) currentTotalSec = remSec;
                firedPre10 = !sPreWarn10 || remSec < 14;
                firedTickMask = 0;
                firedDone = false;
            }
            refreshWakeLock();
            scheduleExactAlarms(this);
            postOngoingNotification();
            startElapsedTicker();
            SetarcRestPlugin.emitRestEvent("adjusted", currentEndTimeMs, currentTotalSec);
            return START_NOT_STICKY;
        }

        if (ACTION_START.equals(action)) {
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            long explicitDurMs = intent.getLongExtra(EXTRA_DURATION_MS, -1L);
            long targetWall = intent.getLongExtra(EXTRA_END_TIME, nowWall + 90000L);
            long remMs = explicitDurMs > 0L ? Math.max(1000L, explicitDurMs) : Math.max(1000L, targetWall - nowWall);
            int totalSec = intent.getIntExtra(EXTRA_TOTAL_SEC, (int) Math.ceil(remMs / 1000.0));
            String t = intent.getStringExtra(EXTRA_TITLE);
            String r = intent.getStringExtra(EXTRA_REASON);
            String nl = intent.getStringExtra(EXTRA_NEXT_LABEL);
            String am = intent.getStringExtra(EXTRA_ALERT_MODE);
            boolean duck = intent.getBooleanExtra(EXTRA_DUCK_AUDIO, true);
            boolean pre10 = intent.getBooleanExtra(EXTRA_PRE_WARN_10, true);

            synchronized (STATE_LOCK) {
                activeSessionId = System.nanoTime();
                currentEndTimeMs = nowWall + remMs;
                currentEndElapsedMs = nowElapsed + remMs;
                currentTotalSec = totalSec;
                if (t != null) sTitle = t;
                if (r != null) sReason = r;
                if (nl != null) sNextLabel = nl;
                if (am != null) sAlertMode = am;
                sDuckAudio = duck;
                sPreWarn10 = pre10;
                int remSec = (int) Math.ceil(remMs / 1000.0);
                firedPre10 = !sPreWarn10 || remSec < 14;
                firedTickMask = 0;
                firedDone = false;
                running = true;
            }

            cancelDoneNotification(this);
            refreshWakeLock();
            startForegroundWithNotif(buildOngoingNotification());
            scheduleExactAlarms(this);
            startElapsedTicker();
            return START_NOT_STICKY;
        }

        if (ACTION_UPDATE.equals(action)) {
            long nowWall = System.currentTimeMillis();
            long nowElapsed = SystemClock.elapsedRealtime();
            long explicitDurMs = intent.getLongExtra(EXTRA_DURATION_MS, -1L);
            long targetWall = intent.getLongExtra(EXTRA_END_TIME, currentEndTimeMs > nowWall ? currentEndTimeMs : (nowWall + 30000L));
            long remMs = explicitDurMs > 0L ? Math.max(1000L, explicitDurMs) : Math.max(1000L, targetWall - nowWall);
            int totalSec = intent.getIntExtra(EXTRA_TOTAL_SEC, currentTotalSec);
            String am = intent.getStringExtra(EXTRA_ALERT_MODE);
            boolean duck = intent.getBooleanExtra(EXTRA_DUCK_AUDIO, sDuckAudio);
            boolean pre10 = intent.getBooleanExtra(EXTRA_PRE_WARN_10, sPreWarn10);

            boolean wasRunning = running;
            synchronized (STATE_LOCK) {
                activeSessionId = System.nanoTime();
                currentEndTimeMs = nowWall + remMs;
                currentEndElapsedMs = nowElapsed + remMs;
                currentTotalSec = totalSec;
                if (am != null) sAlertMode = am;
                sDuckAudio = duck;
                sPreWarn10 = pre10;
                int remSec = (int) Math.ceil(remMs / 1000.0);
                firedPre10 = !sPreWarn10 || remSec < 14;
                firedTickMask = 0;
                firedDone = false;
                running = true;
            }

            refreshWakeLock();
            if (!wasRunning) {
                startForegroundWithNotif(buildOngoingNotification());
            } else {
                postOngoingNotification();
            }
            scheduleExactAlarms(this);
            startElapsedTicker();
            return START_NOT_STICKY;
        }

        return START_NOT_STICKY;
    }

    private void startElapsedTicker() {
        stopElapsedTicker();
        final long sessionAtStart = activeSessionId;
        tickFuture = tickScheduler.scheduleAtFixedRate(() -> {
            if (!running || sessionAtStart != activeSessionId) return;
            long remMs = currentEndElapsedMs - SystemClock.elapsedRealtime();
            int sec = (int) Math.ceil(remMs / 1000.0);

            if (remMs <= 80L || sec <= 0) {
                handleAlarmTrigger(getApplicationContext(), sessionAtStart, "done");
                return;
            }
            if (sec <= 10 && sec > 3 && sPreWarn10 && !firedPre10) {
                handleAlarmTrigger(getApplicationContext(), sessionAtStart, "pre10");
            }
            if (sec == 3 && (firedTickMask & (1 << 3)) == 0) {
                handleAlarmTrigger(getApplicationContext(), sessionAtStart, "tick3");
            } else if (sec == 2 && (firedTickMask & (1 << 2)) == 0) {
                handleAlarmTrigger(getApplicationContext(), sessionAtStart, "tick2");
            } else if (sec == 1 && (firedTickMask & (1 << 1)) == 0) {
                handleAlarmTrigger(getApplicationContext(), sessionAtStart, "tick1");
            }
        }, 0L, 120L, TimeUnit.MILLISECONDS);
    }

    private void stopElapsedTicker() {
        if (tickFuture != null) {
            try { tickFuture.cancel(false); } catch (Exception ignored) {}
            tickFuture = null;
        }
    }

    public static void handleAlarmTrigger(Context ctx, long sessionId, String eventType) {
        boolean shouldFire = false;
        String modeCopy;
        boolean duckCopy;

        synchronized (STATE_LOCK) {
            if (!running || sessionId != activeSessionId) return;
            modeCopy = sAlertMode;
            duckCopy = sDuckAudio;

            if ("pre10".equals(eventType)) {
                if (!firedPre10 && sPreWarn10) {
                    firedPre10 = true;
                    shouldFire = true;
                }
            } else if ("tick3".equals(eventType)) {
                if ((firedTickMask & (1 << 3)) == 0 && !firedDone) {
                    firedTickMask |= (1 << 3);
                    shouldFire = true;
                }
            } else if ("tick2".equals(eventType)) {
                if ((firedTickMask & (1 << 2)) == 0 && !firedDone) {
                    firedTickMask |= (1 << 2);
                    shouldFire = true;
                }
            } else if ("tick1".equals(eventType)) {
                if ((firedTickMask & (1 << 1)) == 0 && !firedDone) {
                    firedTickMask |= (1 << 1);
                    shouldFire = true;
                }
            } else if ("done".equals(eventType)) {
                if (!firedDone) {
                    firedDone = true;
                    running = false;
                    shouldFire = true;
                }
            }
        }

        if (!shouldFire) return;

        playChimeAsync(ctx, eventType, modeCopy, duckCopy);

        if ("done".equals(eventType)) {
            cancelAllExactAlarms(ctx);
            postDoneNotification(ctx);
            SetarcRestPlugin.emitRestEvent("finished", 0L, 0);
            RestTimerService inst = activeInstance;
            if (inst != null) {
                inst.stopTimerInternal(null, true);
            }
        }
    }

    private static void scheduleExactAlarms(Context ctx) {
        cancelAllExactAlarms(ctx);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        long nowWall = System.currentTimeMillis();
        long remMs = Math.max(1000L, currentEndElapsedMs - SystemClock.elapsedRealtime());
        long endWall = nowWall + remMs;
        long sid = activeSessionId;

        if (sPreWarn10 && remMs >= 13500L) {
            scheduleSingleAlarm(ctx, am, REQ_ALARM_PRE10, endWall - 10000L, sid, "pre10", false);
        }
        if (remMs > 3400L) {
            scheduleSingleAlarm(ctx, am, REQ_ALARM_TICK3, endWall - 3000L, sid, "tick3", false);
        }
        if (remMs > 2400L) {
            scheduleSingleAlarm(ctx, am, REQ_ALARM_TICK2, endWall - 2000L, sid, "tick2", false);
        }
        if (remMs > 1400L) {
            scheduleSingleAlarm(ctx, am, REQ_ALARM_TICK1, endWall - 1000L, sid, "tick1", false);
        }
        scheduleSingleAlarm(ctx, am, REQ_ALARM_DONE, endWall, sid, "done", true);
    }

    private static void scheduleSingleAlarm(Context ctx, AlarmManager am, int reqCode, long triggerWallMs, long sid, String type, boolean useAlarmClock) {
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        Intent i = new Intent(ctx, RestAlarmReceiver.class);
        i.putExtra(RestAlarmReceiver.EXTRA_EVENT_TYPE, type);
        i.putExtra(RestAlarmReceiver.EXTRA_SESSION_ID, sid);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, reqCode, i, piFlags);

        boolean canExact = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            canExact = am.canScheduleExactAlarms();
        }

        try {
            if (useAlarmClock && canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                Intent showIntent = new Intent(ctx, MainActivity.class);
                showIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent showPi = PendingIntent.getActivity(ctx, 5200, showIntent, piFlags);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerWallMs, showPi), pi);
            } else if (canExact) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerWallMs, pi);
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, triggerWallMs, pi);
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerWallMs, pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerWallMs, pi);
                }
            }
        } catch (SecurityException se) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerWallMs, pi);
                }
            } catch (Exception ignored) {}
        } catch (Exception ignored) {}
    }

    private static void cancelAllExactAlarms(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        int piFlags = PendingIntent.FLAG_NO_CREATE;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        int[] codes = new int[]{REQ_ALARM_PRE10, REQ_ALARM_TICK3, REQ_ALARM_TICK2, REQ_ALARM_TICK1, REQ_ALARM_DONE};
        for (int rc : codes) {
            try {
                Intent i = new Intent(ctx, RestAlarmReceiver.class);
                PendingIntent pi = PendingIntent.getBroadcast(ctx, rc, i, piFlags);
                if (pi != null) {
                    am.cancel(pi);
                    pi.cancel();
                }
            } catch (Exception ignored) {}
        }
    }

    private void startForegroundWithNotif(Notification notif) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID_ONGOING, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID_ONGOING, notif);
        }
    }

    private void postOngoingNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID_ONGOING, buildOngoingNotification());
        } catch (Exception ignored) {}
    }

    private Notification buildOngoingNotification() {
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 10, openIntent, piFlags);

        Intent add15Intent = new Intent(this, RestTimerService.class);
        add15Intent.setAction(ACTION_ADD_15);
        PendingIntent add15Pi = PendingIntent.getService(this, 11, add15Intent, piFlags);

        Intent skipIntent = new Intent(this, RestTimerService.class);
        skipIntent.setAction(ACTION_SKIP);
        PendingIntent skipPi = PendingIntent.getService(this, 12, skipIntent, piFlags);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_setarc)
            .setContentTitle(sTitle != null && !sTitle.isEmpty() ? sTitle : "SETARC · 세트 휴식 중")
            .setContentText(sReason != null && !sReason.isEmpty() ? sReason : "다음 세트 준비")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(currentEndTimeMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setContentIntent(openPi)
            .addAction(0, "+15초", add15Pi)
            .addAction(0, "건너뛰기", skipPi);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            b.setChronometerCountDown(true);
        }
        return b.build();
    }

    private static void postDoneNotification(Context ctx) {
        try {
            createChannels(ctx);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            Intent openIntent = new Intent(ctx, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openPi = PendingIntent.getActivity(ctx, 20, openIntent, piFlags);

            Notification notif = new NotificationCompat.Builder(ctx, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_stat_setarc)
                .setContentTitle("SETARC · 휴식 완료!")
                .setContentText("다음: " + (sNextLabel != null ? sNextLabel : "다음 세트를 시작하세요!"))
                .setAutoCancel(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setTimeoutAfter(8000L)
                .setContentIntent(openPi)
                .build();

            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID_DONE, notif);
        } catch (Exception ignored) {}
    }

    private static void cancelDoneNotification(Context ctx) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID_DONE);
        } catch (Exception ignored) {}
    }

    private static void createChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel ongoing = new NotificationChannel(
            CHANNEL_ONGOING,
            "휴식 타이머 (상단바 카운트다운)",
            NotificationManager.IMPORTANCE_LOW
        );
        ongoing.setDescription("운동 세트 간 남은 휴식시간을 상단 알림바에 실시간 표시합니다");
        ongoing.setSound(null, null);
        ongoing.enableVibration(false);
        ongoing.setShowBadge(false);
        nm.createNotificationChannel(ongoing);

        NotificationChannel done = new NotificationChannel(
            CHANNEL_DONE,
            "휴식 완료 안내 배너",
            NotificationManager.IMPORTANCE_HIGH
        );
        done.setDescription("휴식 종료 시 상단 배너로 다음 세트를 안내합니다");
        done.setSound(null, null);
        done.enableVibration(false);
        nm.createNotificationChannel(done);
    }

    private void refreshWakeLock() {
        try {
            releaseWakeLock();
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                long remMs = Math.max(10000L, currentEndElapsedMs - SystemClock.elapsedRealtime());
                long durMs = remMs + 8000L;
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SETARC:RestTimerWakeLock");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(durMs);
            }
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
            wakeLock = null;
        } catch (Exception ignored) {}
    }

    private void stopTimerInternal(String eventAction, boolean delayServiceStopForChime) {
        stopElapsedTicker();
        cancelAllExactAlarms(this);
        synchronized (STATE_LOCK) {
            running = false;
            currentEndTimeMs = 0L;
            currentEndElapsedMs = 0L;
        }
        if (eventAction != null) {
            SetarcRestPlugin.emitRestEvent(eventAction, 0L, 0);
        }
        Runnable finishStop = () -> {
            if (running) return;
            releaseWakeLock();
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE);
                } else {
                    stopForeground(true);
                }
            } catch (Exception ignored) {}
            stopSelf();
        };
        if (delayServiceStopForChime) {
            mainHandler.postDelayed(finishStop, 1200L);
        } else {
            finishStop.run();
        }
    }

    @Override
    public void onDestroy() {
        stopElapsedTicker();
        if (activeInstance == this) activeInstance = null;
        releaseWakeLock();
        super.onDestroy();
    }

    public static void playChimeAsync(Context ctx, String type, String mode, boolean duckAudio) {
        if ("mute".equals(mode)) return;
        final Context appCtx = ctx.getApplicationContext();

        if ("both".equals(mode) || "vibe".equals(mode)) {
            vibrateForType(appCtx, type);
        }
        if (!"both".equals(mode)) return;

        audioExecutor.execute(() -> playPcmChimeSync(appCtx, type, duckAudio));
    }

    private static void vibrateForType(Context ctx, String type) {
        try {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                v = vm != null ? vm.getDefaultVibrator() : null;
            } else {
                v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (v == null || !v.hasVibrator()) return;

            long[] timings;
            if ("done".equals(type)) {
                timings = new long[]{0L, 240L, 90L, 240L, 90L, 380L};
            } else if ("pre10".equals(type)) {
                timings = new long[]{200L};
            } else {
                timings = new long[]{115L};
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                VibrationEffect effect = timings.length == 1
                    ? VibrationEffect.createOneShot(timings[0], VibrationEffect.DEFAULT_AMPLITUDE)
                    : VibrationEffect.createWaveform(timings, -1);
                VibrationAttributes vAttrs = new VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build();
                v.vibrate(effect, vAttrs);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                VibrationEffect effect = timings.length == 1
                    ? VibrationEffect.createOneShot(timings[0], VibrationEffect.DEFAULT_AMPLITUDE)
                    : VibrationEffect.createWaveform(timings, -1);
                AudioAttributes vAttrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
                v.vibrate(effect, vAttrs);
            } else {
                if (timings.length == 1) {
                    v.vibrate(timings[0]);
                } else {
                    v.vibrate(timings, -1);
                }
            }
        } catch (Exception ignored) {}
    }

    private static short[] synthNotes(double[][] notes, int sampleRate) {
        double maxEnd = 0.05;
        for (double[] n : notes) {
            double end = n[2] + n[1];
            if (end > maxEnd) maxEnd = end;
        }
        int numSamples = Math.max(1, (int) Math.ceil((maxEnd + 0.02) * sampleRate));
        double[] mix = new double[numSamples];
        for (double[] n : notes) {
            double freq = n[0];
            double dur = n[1];
            double delay = n[2];
            double amp = n[3];
            int startIdx = (int) (delay * sampleRate);
            int len = (int) (dur * sampleRate);
            int atk = Math.max(1, (int) (0.008 * sampleRate));
            for (int i = 0; i < len && (startIdx + i) < numSamples; i++) {
                double t = (double) i / sampleRate;
                double env = i < atk
                    ? ((double) i / atk)
                    : Math.exp(-4.5 * ((double) (i - atk) / Math.max(1, len - atk)));
                double wave =
                    0.65 * Math.sin(2.0 * Math.PI * freq * t) +
                    0.25 * Math.sin(2.0 * Math.PI * freq * 2.0 * t) +
                    0.10 * Math.sin(2.0 * Math.PI * freq * 3.0 * t);
                mix[startIdx + i] += wave * env * amp;
            }
        }
        short[] pcm = new short[numSamples];
        for (int i = 0; i < numSamples; i++) {
            double c = Math.max(-0.96, Math.min(0.96, mix[i]));
            pcm[i] = (short) Math.round(c * 32767.0);
        }
        return pcm;
    }

    private static void playPcmChimeSync(Context ctx, String type, boolean duckAudio) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock chimeLock = null;
        try {
            if (pm != null) {
                chimeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SETARC:ChimeAudioLock");
                chimeLock.setReferenceCounted(false);
                chimeLock.acquire(3500L);
            }
        } catch (Exception ignored) {}

        final int sampleRate = 22050;
        double[][] notes;
        if ("pre10".equals(type)) {
            notes = new double[][]{{1046.5, 0.34, 0.0, 0.94}};
        } else if ("tick3".equals(type)) {
            notes = new double[][]{{880.0, 0.17, 0.0, 0.88}};
        } else if ("tick2".equals(type)) {
            notes = new double[][]{{987.8, 0.17, 0.0, 0.90}};
        } else if ("tick1".equals(type)) {
            notes = new double[][]{{1174.7, 0.19, 0.0, 0.94}};
        } else {
            notes = new double[][]{
                {880.0, 0.18, 0.00, 0.92},
                {1174.7, 0.18, 0.16, 0.92},
                {1760.0, 0.42, 0.32, 0.96}
            };
        }

        short[] pcm = synthNotes(notes, sampleRate);
        long playMs = (long) Math.ceil((pcm.length * 1000.0) / sampleRate);

        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

        AudioFocusRequest focusRequest = null;
        AudioManager.OnAudioFocusChangeListener legacyListener = null;
        AudioTrack track = null;

        try {
            if (duckAudio && am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .build();
                    am.requestAudioFocus(focusRequest);
                } else {
                    legacyListener = focusChange -> {};
                    am.requestAudioFocus(legacyListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
                }
                Thread.sleep(45L);
            }

            AudioFormat fmt = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build();

            track = new AudioTrack(
                attrs,
                fmt,
                pcm.length * 2,
                AudioTrack.MODE_STATIC,
                AudioManager.AUDIO_SESSION_ID_GENERATE
            );
            track.write(pcm, 0, pcm.length);
            track.play();
            Thread.sleep(playMs + 50L);
        } catch (Exception ignored) {
        } finally {
            if (track != null) {
                try { track.stop(); } catch (Exception ignored) {}
                try { track.release(); } catch (Exception ignored) {}
            }
            if (duckAudio && am != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusRequest != null) {
                        am.abandonAudioFocusRequest(focusRequest);
                    } else if (legacyListener != null) {
                        am.abandonAudioFocus(legacyListener);
                    }
                } catch (Exception ignored) {}
            }
            try {
                if (chimeLock != null && chimeLock.isHeld()) {
                    chimeLock.release();
                }
            } catch (Exception ignored) {}
        }
    }
}
