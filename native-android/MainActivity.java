package app.setarc.workout;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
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
                w.setStatusBarColor(Color.parseColor("#0c0e13"));
                w.setNavigationBarColor(Color.parseColor("#0c0e13"));
            }
        } catch (Exception ignored) {}
    }
}
