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
        super.onCreate(savedInstanceState);
        try {
            Window w = getWindow();
            if (w != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                w.setStatusBarColor(Color.parseColor("#eff6f5"));
                w.setNavigationBarColor(Color.parseColor("#eff6f5"));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    View decor = w.getDecorView();
                    int flags = decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                    decor.setSystemUiVisibility(flags);
                }
            }
        } catch (Exception ignored) {}
    }
}
