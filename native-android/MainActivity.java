package app.setarc.workout;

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
        super.onCreate(savedInstanceState);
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
}
