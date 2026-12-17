package app.setarc.workout;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * SETARC v5.48 — 홈 화면 2×2 위젯.
 *
 * v5.48: 제목·글자를 키우고(제목 20sp) 위/가운데/아래를 weight 여백으로 고르게 채운다.
 *        운동 전·진행 중이면 오늘 종목 목록(sw_ex_list)을 한 줄 더 보여 주고, 완료 상태에서는 숨긴다.
 *
 * 앱(WebView)이 SetarcWidgetPlugin 으로 넘긴 요약 JSON 을 SharedPreferences 에서 읽어
 * RemoteViews 로 그린다. 문구·숫자는 앱이 만든 문자열을 그대로 쓴다(앱과 위젯이 어긋나지 않게).
 * 앱이 아직 한 번도 열리지 않았으면 안내 문구만 보여 준다.
 * 위젯을 누르면 MainActivity 가 열리면서 '운동' 탭(오늘 추천 Day 미리보기)으로 이동한다.
 */
public class SetarcWidgetProvider extends AppWidgetProvider {

    public static final String EXTRA_ACTION = "setarc_widget_action";
    public static final String EXTRA_ROUTINE = "setarc_widget_routine";
    public static final String ACTION_OPEN_TRAIN = "open_train";

    private static final int[] DAY_IDS = {
        R.id.sw_d0, R.id.sw_d1, R.id.sw_d2, R.id.sw_d3, R.id.sw_d4, R.id.sw_d5, R.id.sw_d6
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context));
        }
    }

    @Override
    public void onEnabled(Context context) {
        refreshAll(context);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        // 런처가 다시 그리라고 할 때(재부팅·테마 변경·주기 갱신)도 최신 상태로 맞춘다.
        if (intent != null && AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(intent.getAction())) {
            refreshAll(context);
        }
    }

    public static void refreshAll(Context context) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(context);
            ComponentName cn = new ComponentName(context, SetarcWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            RemoteViews views = buildViews(context);
            for (int id : ids) {
                try { mgr.updateAppWidget(id, views); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private static boolean systemDark(Context ctx) {
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int color(String hex, int fallback) {
        try {
            if (hex == null || hex.isEmpty()) return fallback;
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String todayIso() {
        try {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(new Date());
        } catch (Exception e) {
            return "";
        }
    }

    private static String safe(JSONObject o, String key) {
        if (o == null) return "";
        try {
            String v = o.optString(key, "");
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    public static RemoteViews buildViews(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.setarc_widget);

        JSONObject p = SetarcWidgetPlugin.readPayload(ctx);
        boolean dark = p != null ? p.optBoolean("dark", systemDark(ctx)) : systemDark(ctx);

        int ink = dark ? Color.parseColor("#edf0f6") : Color.parseColor("#121722");
        int dim = dark ? Color.parseColor("#9ba4b5") : Color.parseColor("#4b5565");
        int dime = dark ? Color.parseColor("#7c8599") : Color.parseColor("#555f70");
        int accent = dark ? Color.parseColor("#7daeff") : Color.parseColor("#2563eb");

        JSONObject colors = p != null ? p.optJSONObject("colors") : null;
        if (colors != null) {
            ink = color(colors.optString("ink", ""), ink);
            dim = color(colors.optString("inkDim", ""), dim);
            dime = color(colors.optString("inkDim", ""), dime);
            accent = color(colors.optString("accent", ""), accent);
        }

        if (p == null) {
            v.setTextViewText(R.id.sw_head, "SETARC");
            v.setTextViewText(R.id.sw_badge, "");
            v.setTextViewText(R.id.sw_title, "앱을 열어 시작");
            v.setTextViewText(R.id.sw_meta, "운동 기록을 불러오면 여기에 오늘 루틴이 표시됩니다");
            v.setTextViewText(R.id.sw_foot, "탭해서 열기");
            v.setViewVisibility(R.id.sw_week, View.GONE);
            v.setViewVisibility(R.id.sw_ex_list, View.GONE); /* v5.48 — 자료 없음 = 종목 줄 숨김 */
            v.setTextColor(R.id.sw_head, accent);
            v.setTextColor(R.id.sw_badge, dime);
            v.setTextColor(R.id.sw_title, ink);
            v.setTextColor(R.id.sw_meta, dim);
            v.setTextColor(R.id.sw_foot, dime);
            attachClick(ctx, v, "");
            return v;
        }

        String state = safe(p, "state");
        String head = safe(p, "head");
        if (head.isEmpty()) head = "SETARC";
        String day = safe(p, "day");
        String name = safe(p, "name");
        String title = day.isEmpty() ? name : (name.isEmpty() ? day : day + " · " + name);
        if (title.isEmpty()) title = "SETARC";

        int weekCount = p.optInt("weekCount", 0);
        int weekGoal = p.optInt("weekGoal", 0);
        String badge = weekGoal > 0 ? ("이번 주 " + weekCount + "/" + weekGoal) : "";

        v.setTextViewText(R.id.sw_head, head);
        v.setTextColor(R.id.sw_head, "done".equals(state) ? accent : dime);
        v.setTextViewText(R.id.sw_badge, badge);
        v.setTextColor(R.id.sw_badge, dime);

        v.setTextViewText(R.id.sw_title, title);
        v.setTextColor(R.id.sw_title, ink);
        v.setTextViewText(R.id.sw_meta, safe(p, "meta"));
        v.setTextColor(R.id.sw_meta, dim);

        /* v5.48 — 오늘 할 종목 한 줄(운동 전·진행 중). 오늘 완료 상태에서는 앱이 빈 문자열을 보내
           이 줄을 숨기고, 남는 높이는 두 개의 weight 여백이 나눠 가진다. */
        String exList = safe(p, "exList");
        if (exList.trim().isEmpty()) {
            v.setViewVisibility(R.id.sw_ex_list, View.GONE);
        } else {
            v.setViewVisibility(R.id.sw_ex_list, View.VISIBLE);
            v.setTextViewText(R.id.sw_ex_list, exList);
            v.setTextColor(R.id.sw_ex_list, dim);
        }

        JSONArray week = p.optJSONArray("week");
        JSONArray labels = p.optJSONArray("weekLabels");
        int todayIdx = p.optInt("todayIdx", -1);
        boolean stale = !todayIso().equals(p.optString("date", ""));
        if (stale) todayIdx = -1;
        if (week != null && week.length() == 7) {
            v.setViewVisibility(R.id.sw_week, View.VISIBLE);
            for (int i = 0; i < 7; i++) {
                boolean done = week.optInt(i, 0) == 1;
                boolean isToday = i == todayIdx;
                String label = labels != null && labels.length() > i ? labels.optString(i, "") : "";
                v.setTextViewText(DAY_IDS[i], label);
                if (done) v.setTextColor(DAY_IDS[i], accent);
                else if (isToday) v.setTextColor(DAY_IDS[i], ink);
                else v.setTextColor(DAY_IDS[i], dime);
            }
        } else {
            v.setViewVisibility(R.id.sw_week, View.GONE);
        }

        String foot = safe(p, "foot");
        v.setTextViewText(R.id.sw_foot, foot.isEmpty() ? "탭해서 열기" : foot);
        v.setTextColor(R.id.sw_foot, dime);

        attachClick(ctx, v, safe(p, "rt"));
        return v;
    }

    private static void attachClick(Context ctx, RemoteViews v, String routineId) {
        try {
            Intent i = new Intent(ctx, MainActivity.class);
            i.setAction(Intent.ACTION_VIEW);
            i.putExtra(EXTRA_ACTION, ACTION_OPEN_TRAIN);
            if (routineId != null && !routineId.isEmpty()) i.putExtra(EXTRA_ROUTINE, routineId);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent pi = PendingIntent.getActivity(ctx, 5471, i, flags);
            v.setOnClickPendingIntent(R.id.sw_root, pi);
        } catch (Exception ignored) {}
    }
}
