package app.setarc.workout;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * FITCODEX 1.0 (SETARC v5.67) — 홈 화면 2×2 위젯.
 *
 * v5.67 리뉴얼:
 *  - 다크 차콜(#0E0F12/#16181D) + 에메랄드 기본. 앱에서 고른 6종 테마(에메랄드/블루/오렌지/핑크/레드/옐로)와
 *    라이트 모드 색을 JS(widgetThemeColors)가 payload.colors 로 넘겨 주면 그 색으로 그린다.
 *  - 샤프한 10dp 모서리 + 1dp 테두리(배경·캡슐·주간 칩·진행 바는 런타임 비트맵).
 *  - 얇은 주간 완료율 진행 바 + 각진 월~일 캡슐 칩 + 캡슐 배지(이번 주 N/M).
 *  - 종목 미리보기는 1줄 고정(말줄임), 하단 수분·단백질 한 줄 + 각각 얇은 진행 바.
 *  - 위젯 클래스·applicationId·id(sw_*)는 그대로라 기존에 놓인 위젯도 자동으로 새 디자인으로 갱신된다.
 */
public class SetarcWidgetProvider extends AppWidgetProvider {

    public static final String EXTRA_ACTION = "setarc_widget_action";
    public static final String EXTRA_ROUTINE = "setarc_widget_routine";
    public static final String ACTION_OPEN_TRAIN = "open_train";

    private static final int[] DAY_TEXT_IDS = {
        R.id.sw_d0, R.id.sw_d1, R.id.sw_d2, R.id.sw_d3, R.id.sw_d4, R.id.sw_d5, R.id.sw_d6
    };
    private static final int[] DAY_BG_IDS = {
        R.id.sw_db0, R.id.sw_db1, R.id.sw_db2, R.id.sw_db3, R.id.sw_db4, R.id.sw_db5, R.id.sw_db6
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

    private static int color(String hex, int fallback) {
        try {
            if (hex == null || hex.isEmpty()) return fallback;
            return Color.parseColor(hex.trim());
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

    private static int blend(int base, int over, float t) {
        int r = Math.round(Color.red(base) * (1f - t) + Color.red(over) * t);
        int g = Math.round(Color.green(base) * (1f - t) + Color.green(over) * t);
        int b = Math.round(Color.blue(base) * (1f - t) + Color.blue(over) * t);
        return Color.rgb(r, g, b);
    }

    /** 모서리 둥근(샤프) 사각형 비트맵. strokeWidth <= 0 이면 테두리 없음. */
    private static Bitmap roundedRect(int w, int h, float radius, int fill, int strokeWidth, int stroke) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        RectF r = new RectF(0, 0, w, h);
        c.drawRoundRect(r, radius, radius, p);
        if (strokeWidth > 0) {
            Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
            sp.setStyle(Paint.Style.STROKE);
            sp.setStrokeWidth(strokeWidth);
            sp.setColor(stroke);
            float half = strokeWidth / 2f;
            c.drawRoundRect(new RectF(half, half, w - half, h - half), radius, radius, sp);
        }
        return bmp;
    }

    /** 얇은 가로 진행 바 — 트랙 위에 달성률(0~100)만큼 포인트 컬러 채움. */
    private static Bitmap progressBar(int w, int h, int track, int fill, int pct) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float rad = h * 0.35f;
        p.setColor(track);
        c.drawRoundRect(new RectF(0, 0, w, h), rad, rad, p);
        int clamped = Math.max(0, Math.min(100, pct));
        if (clamped > 0) {
            p.setColor(fill);
            float fw = Math.max(h, w * clamped / 100f);
            c.drawRoundRect(new RectF(0, 0, fw, h), rad, rad, p);
        }
        return bmp;
    }

    public static RemoteViews buildViews(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.setarc_widget);

        JSONObject p = SetarcWidgetPlugin.readPayload(ctx);
        boolean dark = p != null ? p.optBoolean("dark", true) : true;

        /* 기본 팔레트 — 다크 차콜 + 에메랄드 (라이트 모드일 때만 라이트 팔레트) */
        int bg = color(dark ? "#0E0F12" : "#F7F3EF", Color.parseColor("#0E0F12"));
        int surface = color(dark ? "#16181D" : "#FFFFFF", Color.parseColor("#16181D"));
        int surface2 = color(dark ? "#1D2026" : "#F1ECE7", Color.parseColor("#1D2026"));
        int border = color(dark ? "#2A2E37" : "#DCD5CD", Color.parseColor("#2A2E37"));
        int ink = color(dark ? "#F2F3F5" : "#1A1C20", Color.parseColor("#F2F3F5"));
        int dim = color(dark ? "#A6ABB4" : "#4A4E55", Color.parseColor("#A6ABB4"));
        int dime = color(dark ? "#8B919B" : "#5B6068", Color.parseColor("#8B919B"));
        int accent = color(dark ? "#10B981" : "#047857", Color.parseColor("#10B981"));
        int accentText = color(dark ? "#6EE7B7" : "#047857", Color.parseColor("#6EE7B7"));
        int onAccent = color(dark ? "#04231A" : "#FFFFFF", Color.parseColor("#04231A"));

        JSONObject colors = p != null ? p.optJSONObject("colors") : null;
        if (colors != null) {
            bg = color(colors.optString("bg", ""), bg);
            surface = color(colors.optString("surface", ""), surface);
            surface2 = color(colors.optString("surface2", ""), surface2);
            border = color(colors.optString("border", ""), border);
            ink = color(colors.optString("ink", ""), ink);
            dim = color(colors.optString("inkDim", ""), dim);
            dime = color(colors.optString("dime", ""), dime);
            accent = color(colors.optString("accent", ""), accent);
            accentText = color(colors.optString("accentText", ""), accentText);
            onAccent = color(colors.optString("onAccent", ""), onAccent);
        }

        /* 카드 배경: 샤프 10dp 모서리 + 1dp 테두리 (360px 기준 반경 24px · 테두리 3px ≈ 1dp) */
        v.setImageViewBitmap(R.id.sw_bg, roundedRect(360, 360, 24f, bg, 3, border));

        int badgeFill = blend(surface2, accent, 0.20f);
        int badgeStroke = blend(surface2, accent, 0.70f);

        if (p == null) {
            v.setTextViewText(R.id.sw_head, "핏코덱스");
            v.setTextColor(R.id.sw_head, accentText);
            v.setViewVisibility(R.id.sw_badge_wrap, View.GONE);
            v.setTextViewText(R.id.sw_title, "앱을 열어 시작");
            v.setTextColor(R.id.sw_title, ink);
            v.setTextViewText(R.id.sw_meta, "운동 기록을 불러오면 여기에 오늘 루틴이 표시됩니다");
            v.setTextColor(R.id.sw_meta, dim);
            v.setViewVisibility(R.id.sw_ex_list, View.GONE);
            v.setViewVisibility(R.id.sw_week, View.GONE);
            v.setViewVisibility(R.id.sw_week_bar, View.GONE);
            v.setTextViewText(R.id.sw_foot, "탭해서 열기");
            v.setTextColor(R.id.sw_foot, dime);
            v.setViewVisibility(R.id.sw_foot_bars, View.GONE);
            attachClick(ctx, v, "");
            return v;
        }

        String state = safe(p, "state");
        String head = safe(p, "head");
        if (head.isEmpty()) head = "핏코덱스";
        String day = safe(p, "day");
        String name = safe(p, "name");
        String title = day.isEmpty() ? name : (name.isEmpty() ? day : day + " · " + name);
        if (title.isEmpty()) title = "핏코덱스";

        int weekCount = p.optInt("weekCount", 0);
        int weekGoal = p.optInt("weekGoal", 0);
        String badge = weekGoal > 0 ? ("이번 주 " + weekCount + "/" + weekGoal) : "";

        v.setTextViewText(R.id.sw_head, head);
        v.setTextColor(R.id.sw_head, accentText);
        if (badge.isEmpty()) {
            v.setViewVisibility(R.id.sw_badge_wrap, View.GONE);
        } else {
            v.setViewVisibility(R.id.sw_badge_wrap, View.VISIBLE);
            v.setImageViewBitmap(R.id.sw_badge_bg, roundedRect(220, 64, 16f, badgeFill, 2, badgeStroke));
            v.setTextViewText(R.id.sw_badge, badge);
            v.setTextColor(R.id.sw_badge, accentText);
        }

        v.setTextViewText(R.id.sw_title, title);
        v.setTextColor(R.id.sw_title, ink);
        v.setTextViewText(R.id.sw_meta, safe(p, "meta"));
        v.setTextColor(R.id.sw_meta, dim);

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
        int track = surface2;
        if (week != null && week.length() == 7) {
            v.setViewVisibility(R.id.sw_week, View.VISIBLE);
            int doneCount = 0;
            for (int i = 0; i < 7; i++) {
                boolean done = week.optInt(i, 0) == 1;
                if (done) doneCount++;
            }
            int weekPct = p.optInt("weekPct", weekGoal > 0 ? Math.round(doneCount * 100f / weekGoal) : 0);
            v.setViewVisibility(R.id.sw_week_bar, View.VISIBLE);
            v.setImageViewBitmap(R.id.sw_week_bar, progressBar(600, 12, track, accent, weekPct));
            for (int i = 0; i < 7; i++) {
                boolean done = week.optInt(i, 0) == 1;
                boolean isToday = i == todayIdx;
                String label = labels != null && labels.length() > i ? labels.optString(i, "") : "";
                int fill, stroke, txt;
                if (done) {
                    fill = accent; stroke = accent; txt = onAccent;
                } else if (isToday) {
                    fill = blend(surface2, accent, 0.18f); stroke = accent; txt = accentText;
                } else {
                    fill = surface2; stroke = surface2; txt = dime;
                }
                v.setImageViewBitmap(DAY_BG_IDS[i], roundedRect(64, 64, 14f, fill, 2, stroke));
                v.setTextViewText(DAY_TEXT_IDS[i], label);
                v.setTextColor(DAY_TEXT_IDS[i], txt);
            }
        } else {
            v.setViewVisibility(R.id.sw_week, View.GONE);
            v.setViewVisibility(R.id.sw_week_bar, View.GONE);
        }

        String foot = safe(p, "foot");
        v.setTextViewText(R.id.sw_foot, foot.isEmpty() ? "탭해서 열기" : foot);
        v.setTextColor(R.id.sw_foot, dime);
        if (foot.isEmpty()) {
            v.setViewVisibility(R.id.sw_foot_bars, View.GONE);
        } else {
            v.setViewVisibility(R.id.sw_foot_bars, View.VISIBLE);
            int waterPct = p.optInt("waterPct", 0);
            int protPct = p.optInt("protPct", 0);
            v.setImageViewBitmap(R.id.sw_water_bar, progressBar(300, 12, track, accent, waterPct));
            v.setImageViewBitmap(R.id.sw_prot_bar, progressBar(300, 12, track, accentText, protPct));
        }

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
