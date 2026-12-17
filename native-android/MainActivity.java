package app.setarc.workout;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(SetarcRestPlugin.class);
        registerPlugin(SetarcThemePlugin.class);
        registerPlugin(SetarcWidgetPlugin.class);
        super.onCreate(savedInstanceState);
        // v5.47 — 홈 화면 2×2 위젯을 눌러 들어온 경우: 앱의 '운동' 탭(오늘 추천 Day 미리보기)으로 보낸다.
        try { SetarcWidgetPlugin.captureLaunch(getIntent()); } catch (Exception ignored) {}
        try {
            Window w = getWindow();
            if (w != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                // v2.4: dark-first app — start with the dark navy bars and light icons.
                // The web app updates these through the SetarcTheme plugin on theme change.
                w.setStatusBarColor(Color.parseColor("#101318"));
                w.setNavigationBarColor(Color.parseColor("#101318"));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    View decor = w.getDecorView();
                    int flags = decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                    decor.setSystemUiVisibility(flags);
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // 앱이 이미 떠 있을 때 위젯을 누르면 여기로 들어온다.
        try { SetarcWidgetPlugin.captureLaunch(intent); } catch (Exception ignored) {}
    }
}
