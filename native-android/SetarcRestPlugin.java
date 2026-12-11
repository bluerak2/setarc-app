package app.setarc.workout;

import android.Manifest;
import android.app.AlarmManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;

@CapacitorPlugin(
    name = "SetarcRest",
    permissions = {
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
    }
)
public class SetarcRestPlugin extends Plugin {
    private static WeakReference<SetarcRestPlugin> activePluginRef = new WeakReference<>(null);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void load() {
        super.load();
        activePluginRef = new WeakReference<>(this);
    }

    @Override
    protected void handleOnDestroy() {
        super.handleOnDestroy();
        if (activePluginRef.get() == this) {
            activePluginRef.clear();
        }
    }

    public static void emitRestEvent(String action, long endTimeMs, int totalSec) {
        SetarcRestPlugin plugin = activePluginRef.get();
        if (plugin == null) return;
        JSObject data = new JSObject();
        data.put("action", action);
        data.put("endTimeMs", endTimeMs);
        data.put("totalSec", totalSec);
        plugin.mainHandler.post(() -> {
            try {
                plugin.notifyListeners("restEvent", data);
            } catch (Exception ignored) {}
        });
    }

    private boolean isNotifGranted() {
        if (Build.VERSION.SDK_INT < 33) return true;
        return ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isExactAlarmGranted() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        try {
            AlarmManager am = (AlarmManager) getContext().getSystemService(Context.ALARM_SERVICE);
            return am != null && am.canScheduleExactAlarms();
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isBatteryUnrestricted() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    @PluginMethod
    public void getNotifPermissionStatus(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("granted", isNotifGranted());
        ret.put("exactAlarmGranted", isExactAlarmGranted());
        ret.put("batteryUnrestricted", isBatteryUnrestricted());
        call.resolve(ret);
    }

    @PluginMethod
    public void requestNotifPermission(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33 || isNotifGranted()) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            ret.put("exactAlarmGranted", isExactAlarmGranted());
            ret.put("batteryUnrestricted", isBatteryUnrestricted());
            call.resolve(ret);
            return;
        }
        requestPermissionForAlias("notifications", call, "notifPermCallback");
    }

    @PermissionCallback
    private void notifPermCallback(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("granted", getPermissionState("notifications") == PermissionState.GRANTED || isNotifGranted());
        ret.put("exactAlarmGranted", isExactAlarmGranted());
        ret.put("batteryUnrestricted", isBatteryUnrestricted());
        call.resolve(ret);
    }

    @PluginMethod
    public void openExactAlarmSettings(PluginCall call) {
        Context ctx = getContext();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                call.resolve();
                return;
            }
        } catch (Exception ignored) {}
        openAppDetailsFallback(ctx);
        call.resolve();
    }

    @PluginMethod
    public void openBatterySettings(PluginCall call) {
        Context ctx = getContext();
        openAppDetailsFallback(ctx);
        call.resolve();
    }

    private void openAppDetailsFallback(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {}
    }

    @PluginMethod
    public void saveDownloadFile(PluginCall call) {
        String filename = call.getString("filename", "SETARC_backup.json");
        String mimeType = call.getString("mimeType", "application/json");
        String content = call.getString("content", "");
        Context ctx = getContext();
        JSObject ret = new JSObject();
        try {
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = ctx.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream os = resolver.openOutputStream(uri)) {
                        if (os != null) {
                            os.write(bytes);
                            os.flush();
                        }
                    }
                    ret.put("saved", true);
                    ret.put("filename", filename);
                    call.resolve(ret);
                    return;
                }
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, filename);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(bytes);
                    fos.flush();
                }
                ret.put("saved", true);
                ret.put("filename", outFile.getName());
                call.resolve(ret);
                return;
            }
        } catch (Exception ignored) {}
        ret.put("saved", false);
        call.resolve(ret);
    }

    private long readLong(PluginCall call, String key, long defaultVal) {
        try {
            Object raw = call.getData().opt(key);
            if (raw instanceof Number) return ((Number) raw).longValue();
            if (raw instanceof String) return Long.parseLong(((String) raw).trim());
        } catch (Exception ignored) {}
        return defaultVal;
    }

    @PluginMethod
    public void startRest(PluginCall call) {
        long now = System.currentTimeMillis();
        long durationMs = readLong(call, "durationMs", -1L);
        int totalSec = call.getInt("totalSec", 90);
        long endTimeMs;
        if (durationMs > 0L) {
            endTimeMs = now + durationMs;
        } else {
            endTimeMs = readLong(call, "endTimeMs", now + (Math.max(1, totalSec) * 1000L));
            durationMs = Math.max(1000L, endTimeMs - now);
        }
        String title = call.getString("title", "휴식 중");
        String reason = call.getString("reason", "다음 세트 준비");
        String nextLabel = call.getString("nextLabel", "다음 세트");
        String alertMode = call.getString("alertMode", "both");
        boolean duckAudio = Boolean.TRUE.equals(call.getBoolean("duckAudio", true));
        boolean preWarn10 = Boolean.TRUE.equals(call.getBoolean("preWarn10", true));

        Context ctx = getContext();
        Intent intent = new Intent(ctx, RestTimerService.class);
        intent.setAction(RestTimerService.ACTION_START);
        intent.putExtra(RestTimerService.EXTRA_END_TIME, endTimeMs);
        intent.putExtra(RestTimerService.EXTRA_DURATION_MS, durationMs);
        intent.putExtra(RestTimerService.EXTRA_TOTAL_SEC, totalSec);
        intent.putExtra(RestTimerService.EXTRA_TITLE, title);
        intent.putExtra(RestTimerService.EXTRA_REASON, reason);
        intent.putExtra(RestTimerService.EXTRA_NEXT_LABEL, nextLabel);
        intent.putExtra(RestTimerService.EXTRA_ALERT_MODE, alertMode);
        intent.putExtra(RestTimerService.EXTRA_DUCK_AUDIO, duckAudio);
        intent.putExtra(RestTimerService.EXTRA_PRE_WARN_10, preWarn10);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(ctx, intent);
        } else {
            ctx.startService(intent);
        }
        call.resolve();
    }

    @PluginMethod
    public void adjustRest(PluginCall call) {
        long now = System.currentTimeMillis();
        long durationMs = readLong(call, "durationMs", -1L);
        int totalSec = call.getInt("totalSec", 90);
        long endTimeMs;
        if (durationMs > 0L) {
            endTimeMs = now + durationMs;
        } else {
            endTimeMs = readLong(call, "endTimeMs", now + 30000L);
            durationMs = Math.max(1000L, endTimeMs - now);
        }
        String alertMode = call.getString("alertMode", "both");
        boolean duckAudio = Boolean.TRUE.equals(call.getBoolean("duckAudio", true));
        boolean preWarn10 = Boolean.TRUE.equals(call.getBoolean("preWarn10", true));

        Context ctx = getContext();
        Intent intent = new Intent(ctx, RestTimerService.class);
        intent.setAction(RestTimerService.ACTION_UPDATE);
        intent.putExtra(RestTimerService.EXTRA_END_TIME, endTimeMs);
        intent.putExtra(RestTimerService.EXTRA_DURATION_MS, durationMs);
        intent.putExtra(RestTimerService.EXTRA_TOTAL_SEC, totalSec);
        intent.putExtra(RestTimerService.EXTRA_ALERT_MODE, alertMode);
        intent.putExtra(RestTimerService.EXTRA_DUCK_AUDIO, duckAudio);
        intent.putExtra(RestTimerService.EXTRA_PRE_WARN_10, preWarn10);

        try {
            ctx.startService(intent);
        } catch (Exception e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(ctx, intent);
            }
        }
        call.resolve();
    }

    @PluginMethod
    public void stopRest(PluginCall call) {
        Context ctx = getContext();
        Intent intent = new Intent(ctx, RestTimerService.class);
        intent.setAction(RestTimerService.ACTION_STOP);
        try {
            ctx.startService(intent);
        } catch (Exception ignored) {}
        call.resolve();
    }

    @PluginMethod
    public void playChime(PluginCall call) {
        String type = call.getString("type", "done");
        String alertMode = call.getString("alertMode", "both");
        boolean duckAudio = Boolean.TRUE.equals(call.getBoolean("duckAudio", true));
        RestTimerService.playChimeAsync(getContext().getApplicationContext(), type, alertMode, duckAudio);
        call.resolve();
    }

    @PluginMethod
    public void testAlert(PluginCall call) {
        String alertMode = call.getString("alertMode", "both");
        boolean duckAudio = Boolean.TRUE.equals(call.getBoolean("duckAudio", true));
        Context appCtx = getContext().getApplicationContext();
        RestTimerService.playChimeAsync(appCtx, "pre10", alertMode, duckAudio);
        mainHandler.postDelayed(() -> RestTimerService.playChimeAsync(appCtx, "tick3", alertMode, duckAudio), 900);
        mainHandler.postDelayed(() -> RestTimerService.playChimeAsync(appCtx, "tick2", alertMode, duckAudio), 1400);
        mainHandler.postDelayed(() -> RestTimerService.playChimeAsync(appCtx, "tick1", alertMode, duckAudio), 1900);
        mainHandler.postDelayed(() -> RestTimerService.playChimeAsync(appCtx, "done", alertMode, duckAudio), 2400);
        call.resolve();
    }

    @PluginMethod
    public void getState(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("running", RestTimerService.isRunning());
        ret.put("endTimeMs", RestTimerService.getCurrentEndTimeMs());
        ret.put("totalSec", RestTimerService.getCurrentTotalSec());
        call.resolve(ret);
    }
}
