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

import org.json.JSONObject;

/**
 * FITCODEX 1.0.3 — 홈 화면 2×2 위젯.
 *
 * 1.0.2 리뉴얼(오른쪽 '사용시간' 위젯처럼 큰 글씨·여백 중심) +
 * 1.0.3 다듬기(2026-12-19 실기기 캡처 반영 — 테두리·글자가 가장자리에 붙고 가운데가 비던 문제):
 *  - 안쪽 여백 18dp(좌우) · 16dp(상하), 루트 LinearLayout gravity="center_vertical" 로 전체 블록을 세로 중앙에 모은다.
 *  - 라벨 13sp · 제목 25sp Bold · 본문 3줄 15sp · 세로 막대 3.5dp×14dp, 제목→본문 13dp · 줄 사이 6dp.
 *  - 카드 모서리 22dp(비트맵 360px 기준 50f), 테두리는 테마 색을 10%만 섞은 매우 은은한 약 1dp 선(2px).
 *  - 색은 앱에서 고른 6종 테마(블루/에메랄드/오렌지/핑크/레드/옐로)를 JS(widgetThemeColors)가 payload.colors 로 넘겨 주면 그대로 따르고,
 *    기본값은 블루(#5091FA). Apps 에 아직 페이로드가 없을 때도 블루 기본 팔레트로 그린다.
 *  - 위젯 클래스·applicationId·id(sw_*)는 그대로라 기존에 놓인 위젯도 자동으로 새 디자인으로 갱신된다.
 */
public class SetarcWidgetProvider extends AppWidgetProvider {

    public static final String EXTRA_ACTION = "setarc_widget_action";
    public static final String EXTRA_ROUTINE = "setarc_widget_routine";
    public static final String ACTION_OPEN_TRAIN = "open_train";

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

    /** 둥근 사각형 비트맵. strokeWidth <= 0 이면 테두리 없음. */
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

    private static void setRow(RemoteViews v, int wrapId, int barId, int textId, String text, int barColor, int textColor) {
        if (text == null) text = "";
        if (text.trim().isEmpty()) {
            v.setViewVisibility(wrapId, View.GONE);
            return;
        }
        v.setViewVisibility(wrapId, View.VISIBLE);
        v.setImageViewBitmap(barId, roundedRect(28, 112, 9f, barColor, 0, 0));
        v.setTextViewText(textId, text);
        v.setTextColor(textId, textColor);
    }

    public static RemoteViews buildViews(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.setarc_widget);

        JSONObject p = SetarcWidgetPlugin.readPayload(ctx);
        boolean dark = p != null ? p.optBoolean("dark", true) : true;

        /* 기본 팔레트 — 다크 차콜 + 블루(#5091FA). 라이트 모드일 때만 라이트 팔레트 */
        int bg = color(dark ? "#0E0F12" : "#F7F3EF", Color.parseColor("#0E0F12"));
        int border = color(dark ? "#2A2E37" : "#DCD5CD", Color.parseColor("#2A2E37"));
        int ink = color(dark ? "#F2F3F5" : "#1A1C20", Color.parseColor("#F2F3F5"));
        int dim = color(dark ? "#A6ABB4" : "#4A4E55", Color.parseColor("#A6ABB4"));
        int accent = color(dark ? "#5091FA" : "#1E52D8", Color.parseColor("#5091FA"));
        int accentText = color(dark ? "#8AB4FF" : "#1D4ED8", Color.parseColor("#8AB4FF"));

        JSONObject colors = p != null ? p.optJSONObject("colors") : null;
        if (colors != null) {
            bg = color(colors.optString("bg", ""), bg);
            border = color(colors.optString("border", ""), border);
            ink = color(colors.optString("ink", ""), ink);
            dim = color(colors.optString("inkDim", ""), dim);
            accent = color(colors.optString("accent", ""), accent);
            accentText = color(colors.optString("accentText", ""), accentText);
        }

        /* 카드 배경(1.0.3): 부드러운 22dp 모서리 + 매우 은은한 약 1dp 테두리. 테마 포인트 색을 카드 톤에 8%, 테두리에는 10%만 섞는다. */
        int cardBg = blend(bg, accent, dark ? 0.08f : 0.03f);
        int cardBorder = blend(border, accent, dark ? 0.10f : 0.08f);
        v.setImageViewBitmap(R.id.sw_bg, roundedRect(360, 360, 50f, cardBg, 2, cardBorder));

        String head, title, row1, row2, row3, rt;
        if (p == null) {
            head = "FITCODEX";
            title = "자유 운동";
            row1 = "앱을 열어 시작";
            row2 = "";
            row3 = "탭해서 열기";
            rt = "";
        } else {
            head = safe(p, "head");
            title = safe(p, "title");
            row1 = safe(p, "row1");
            row2 = safe(p, "row2");
            row3 = safe(p, "row3");
            rt = safe(p, "rt");
            /* 1.0.1 이하 페이로드 호환 */
            if (title.isEmpty()) {
                String day = safe(p, "day");
                String name = safe(p, "name");
                title = day.isEmpty() ? name : (name.isEmpty() ? day : day + " · " + name);
            }
            if (row1.isEmpty()) row1 = safe(p, "meta");
            if (row2.isEmpty()) {
                int weekCount = p.optInt("weekCount", 0);
                int weekGoal = p.optInt("weekGoal", 0);
                if (weekGoal > 0) row2 = "이번 주 " + weekCount + "/" + weekGoal + "회";
            }
            if (row3.isEmpty()) row3 = safe(p, "foot");
        }
        if (head.isEmpty()) head = "오늘 추천";
        if (title.isEmpty()) title = "자유 운동";

        v.setTextViewText(R.id.sw_head, head);
        v.setTextColor(R.id.sw_head, accentText);
        v.setTextViewText(R.id.sw_title, title);
        v.setTextColor(R.id.sw_title, ink);

        int rowInk = blend(ink, cardBg, 0.14f);
        setRow(v, R.id.sw_rowwrap1, R.id.sw_bar1, R.id.sw_row1, row1, accent, rowInk);
        setRow(v, R.id.sw_rowwrap2, R.id.sw_bar2, R.id.sw_row2, row2, accent, rowInk);
        setRow(v, R.id.sw_rowwrap3, R.id.sw_bar3, R.id.sw_row3, row3, accent, rowInk);

        attachClick(ctx, v, rt);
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
