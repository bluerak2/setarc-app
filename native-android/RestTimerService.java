package app.setarc.workout;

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
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import androidx.core.app.NotificationCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RestTimerService extends Service {
    public static final String ACTION_START = "app.setarc.workout.ACTION_START";
    public static final String ACTION_UPDATE = "app.setarc.workout.ACTION_UPDATE";
    public static final String ACTION_ADD_15 = "app.setarc.workout.ACTION_ADD_15";
    public static final String ACTION_SKIP = "app.setarc.workout.ACTION_SKIP";
    public static final String ACTION_STOP = "app.setarc.workout.ACTION_STOP";

    public static final String EXTRA_END_TIME = "endTimeMs";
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

    private static volatile boolean running = false;
    private static volatile long currentEndTimeMs = 0L;
    private static volatile int currentTotalSec = 90;

    private static final ExecutorService audioExecutor = Executors.newSingleThreadExecutor();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock = null;

    private String title = "휴식 중";
    private String reason = "다음 세트 준비";
    private String nextLabel = "다음 세트";
    private String alertMode = "both";
    private boolean duckAudio = true;
    private boolean preWarn10 = true;

    private boolean warned10s = false;
    private int lastBeepSec = -1;

    public static boolean isRunning() {
        return running && currentEndTimeMs > System.currentTimeMillis();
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
        createChannels();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action) || ACTION_SKIP.equals(action)) {
            boolean fromNotif = ACTION_SKIP.equals(action);
            stopTimerInternal(fromNotif ? "stopped" : null);
            return START_NOT_STICKY;
        }

        if (ACTION_ADD_15.equals(action)) {
            if (!running) return START_NOT_STICKY;
            currentEndTimeMs = Math.max(System.currentTimeMillis() + 1000L, currentEndTimeMs + 15000L);
            int rem = (int) Math.ceil((currentEndTimeMs - System.currentTimeMillis()) / 1000.0);
            if (rem > currentTotalSec) currentTotalSec = rem;
            if (rem > 12) warned10s = false;
            lastBeepSec = -1;
            refreshWakeLock();
            postOngoingNotification();
            SetarcRestPlugin.emitRestEvent("adjusted", currentEndTimeMs, currentTotalSec);
            return START_NOT_STICKY;
        }

        if (ACTION_START.equals(action)) {
            currentEndTimeMs = intent.getLongExtra(EXTRA_END_TIME, System.currentTimeMillis() + 90000L);
            currentTotalSec = intent.getIntExtra(EXTRA_TOTAL_SEC, 90);
            String t = intent.getStringExtra(EXTRA_TITLE);
            String r = intent.getStringExtra(EXTRA_REASON);
            String nl = intent.getStringExtra(EXTRA_NEXT_LABEL);
            String am = intent.getStringExtra(EXTRA_ALERT_MODE);
            if (t != null) title = t;
            if (r != null) reason = r;
            if (nl != null) nextLabel = nl;
            if (am != null) alertMode = am;
            duckAudio = intent.getBooleanExtra(EXTRA_DUCK_AUDIO, true);
            preWarn10 = intent.getBooleanExtra(EXTRA_PRE_WARN_10, true);

            int rem = (int) Math.ceil((currentEndTimeMs - System.currentTimeMillis()) / 1000.0);
            warned10s = !preWarn10 || rem < 14;
            lastBeepSec = -1;
            running = true;

            cancelDoneNotification();
            refreshWakeLock();
            startForegroundWithNotif(buildOngoingNotification());
            handler.removeCallbacks(tickRunnable);
            handler.post(tickRunnable);
            return START_NOT_STICKY;
        }

        if (ACTION_UPDATE.equals(action)) {
            if (!running) {
                currentEndTimeMs = intent.getLongExtra(EXTRA_END_TIME, System.currentTimeMillis() + 30000L);
                currentTotalSec = intent.getIntExtra(EXTRA_TOTAL_SEC, 90);
                running = true;
                startForegroundWithNotif(buildOngoingNotification());
            } else {
                currentEndTimeMs = intent.getLongExtra(EXTRA_END_TIME, currentEndTimeMs);
                currentTotalSec = intent.getIntExtra(EXTRA_TOTAL_SEC, currentTotalSec);
            }
            String am = intent.getStringExtra(EXTRA_ALERT_MODE);
            if (am != null) alertMode = am;
            duckAudio = intent.getBooleanExtra(EXTRA_DUCK_AUDIO, duckAudio);
            preWarn10 = intent.getBooleanExtra(EXTRA_PRE_WARN_10, preWarn10);
            int rem = (int) Math.ceil((currentEndTimeMs - System.currentTimeMillis()) / 1000.0);
            if (rem > 12 && preWarn10) warned10s = false;
            lastBeepSec = -1;
            refreshWakeLock();
            postOngoingNotification();
            handler.removeCallbacks(tickRunnable);
            handler.post(tickRunnable);
            return START_NOT_STICKY;
        }

        return START_NOT_STICKY;
    }

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            long remainingMs = currentEndTimeMs - System.currentTimeMillis();
            int sec = (int) Math.ceil(remainingMs / 1000.0);

            if (sec <= 0) {
                if (lastBeepSec != 0) {
                    lastBeepSec = 0;
                    playChimeAsync(getApplicationContext(), "done", alertMode, duckAudio);
                }
                postDoneNotification();
                stopTimerInternal("finished");
                return;
            }

            if (sec <= 10 && sec > 3 && !warned10s && preWarn10) {
                warned10s = true;
                playChimeAsync(getApplicationContext(), "pre10", alertMode, duckAudio);
            }

            if (sec <= 3 && sec >= 1 && lastBeepSec != sec) {
                lastBeepSec = sec;
                String key = sec == 3 ? "tick3" : (sec == 2 ? "tick2" : "tick1");
                playChimeAsync(getApplicationContext(), key, alertMode, duckAudio);
            }

            handler.postDelayed(this, 200L);
        }
    };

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
            .setContentTitle(title != null && !title.isEmpty() ? title : "SETARC · 세트 휴식 중")
            .setContentText(reason != null && !reason.isEmpty() ? reason : "다음 세트 준비")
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

    private void postDoneNotification() {
        try {
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                piFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            Intent openIntent = new Intent(this, MainActivity.class);
            openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent openPi = PendingIntent.getActivity(this, 20, openIntent, piFlags);

            Notification notif = new NotificationCompat.Builder(this, CHANNEL_DONE)
                .setSmallIcon(R.drawable.ic_stat_setarc)
                .setContentTitle("SETARC · 휴식 완료!")
                .setContentText("다음: " + (nextLabel != null ? nextLabel : "다음 세트를 시작하세요!"))
                .setAutoCancel(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setTimeoutAfter(8000L)
                .setContentIntent(openPi)
                .build();

            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID_DONE, notif);
        } catch (Exception ignored) {}
    }

    private void cancelDoneNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID_DONE);
        } catch (Exception ignored) {}
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        // Completely silent ongoing channel -> NEVER ducks music when timer starts or updates!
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

        // Silent high-priority heads-up channel for rest complete banner (our AudioTrack handles exact ducked chime)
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
                long durMs = Math.max(15000L, (currentEndTimeMs - System.currentTimeMillis()) + 6000L);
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

    private void stopTimerInternal(String eventAction) {
        handler.removeCallbacks(tickRunnable);
        running = false;
        currentEndTimeMs = 0L;
        releaseWakeLock();
        if (eventAction != null) {
            SetarcRestPlugin.emitRestEvent(eventAction, 0L, 0);
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception ignored) {}
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tickRunnable);
        running = false;
        releaseWakeLock();
        super.onDestroy();
    }

    /* =========================================================================
       PRECISION TRANSIENT-DUCKING AUDIO CHIME & VIBRATION ENGINE
       Requests AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK ONLY for the exact chime length,
       and calls abandonAudioFocusRequest IMMEDIATELY in finally -> music stays 100%
       loud at all other times (including when a new rest timer starts!).
       ========================================================================= */
    public static void playChimeAsync(Context ctx, String type, String mode, boolean duckAudio) {
        if ("mute".equals(mode)) return;
        final Context appCtx = ctx.getApplicationContext();

        // Trigger tactile vibration immediately on caller thread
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (timings.length == 1) {
                    v.vibrate(VibrationEffect.createOneShot(timings[0], VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    v.vibrate(VibrationEffect.createWaveform(timings, -1));
                }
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
                // Let OS smoothly duck background music before chime starts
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
            Thread.sleep(playMs + 45L);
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
        }
    }
}
