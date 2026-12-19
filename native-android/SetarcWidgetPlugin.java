package app.setarc.workout;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONObject;

import java.lang.ref.WeakReference;

/**
 * RAKFIT 1.0.4 (구 SETARC v5.47) — 홈 화면 2×2 위젯 브리지.
 *
 * 웹앱(index_v547.html)이 위젯에 보여 줄 요약(오늘 추천 Day · 이번 주 캡슐 · 완료 여부)을
 * 이 플러그인의 update() 로 넘기면 SharedPreferences 에 그대로 저장하고,
 * SetarcWidgetProvider 로 즉시 다시 그린다. 웹/브라우저에서는 이 플러그인이 없으므로
 * 앱 쪽 JS 는 window.Capacitor.Plugins.SetarcWidget 유무를 확인하고 없으면 아무 것도 하지 않는다.
 */
@CapacitorPlugin(name = "SetarcWidget")
public class SetarcWidgetPlugin extends Plugin {

    public static final String PREFS = "setarc_widget";
    public static final String KEY_PAYLOAD = "payload";

    private static WeakReference<SetarcWidgetPlugin> activePluginRef = new WeakReference<>(null);
    private static String pendingAction = null;
    private static String pendingRoutine = null;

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

    /** MainActivity 가 위젯 탭 인텐트를 받았을 때 호출한다. */
    public static void captureLaunch(Intent intent) {
        if (intent == null) return;
        String action = intent.getStringExtra(SetarcWidgetProvider.EXTRA_ACTION);
        if (action == null || action.isEmpty()) return;
        pendingAction = action;
        String rt = intent.getStringExtra(SetarcWidgetProvider.EXTRA_ROUTINE);
        pendingRoutine = rt == null ? "" : rt;
        try {
            intent.removeExtra(SetarcWidgetProvider.EXTRA_ACTION);
            intent.removeExtra(SetarcWidgetProvider.EXTRA_ROUTINE);
        } catch (Exception ignored) {}

        SetarcWidgetPlugin plugin = activePluginRef.get();
        if (plugin != null) {
            JSObject data = new JSObject();
            data.put("action", pendingAction);
            data.put("routine", pendingRoutine == null ? "" : pendingRoutine);
            try { plugin.notifyListeners("widgetLaunch", data); } catch (Exception ignored) {}
        }
    }

    @PluginMethod
    public void update(PluginCall call) {
        JSObject data = call.getData();
        if (data == null) { call.resolve(); return; }
        try {
            Context ctx = getContext();
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_PAYLOAD, data.toString()).apply();
            SetarcWidgetProvider.refreshAll(ctx);
            JSObject ret = new JSObject();
            ret.put("saved", true);
            call.resolve(ret);
        } catch (Exception e) {
            call.reject("widget update failed", e);
        }
    }

    @PluginMethod
    public void getPayload(PluginCall call) {
        JSObject ret = new JSObject();
        try {
            SharedPreferences prefs = getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = prefs.getString(KEY_PAYLOAD, null);
            ret.put("payload", raw == null ? "" : raw);
        } catch (Exception ignored) {
            ret.put("payload", "");
        }
        call.resolve(ret);
    }

    /** 앱이 위젯 탭으로 열렸는지 한 번 확인하고 비운다. */
    @PluginMethod
    public void getLaunchAction(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("action", pendingAction == null ? "" : pendingAction);
        ret.put("routine", pendingRoutine == null ? "" : pendingRoutine);
        pendingAction = null;
        pendingRoutine = null;
        call.resolve(ret);
    }

    @PluginMethod
    public void clear(PluginCall call) {
        try {
            Context ctx = getContext();
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PAYLOAD).apply();
            SetarcWidgetProvider.refreshAll(ctx);
        } catch (Exception ignored) {}
        call.resolve();
    }

    static JSONObject readPayload(Context ctx) {
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = prefs.getString(KEY_PAYLOAD, null);
            if (raw == null || raw.isEmpty()) return null;
            return new JSONObject(raw);
        } catch (Exception e) {
            return null;
        }
    }
}
