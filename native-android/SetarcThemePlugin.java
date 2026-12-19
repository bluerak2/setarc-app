package app.setarc.workout;

import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * RAKFIT 1.0.4 (구 SETARC v2.4) — keeps the Android status bar / navigation bar in step with the
 * web app theme so a dark app never shows a white clock bar.
 */
@CapacitorPlugin(name = "SetarcTheme")
public class SetarcThemePlugin extends Plugin {

    @PluginMethod
    public void set(final PluginCall call) {
        final String color = call.getString("color", "#101318");
        final boolean lightIcons = call.getBoolean("lightIcons", true);
        if (getActivity() == null) {
            call.resolve();
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Window w = getActivity().getWindow();
                    w.setStatusBarColor(Color.parseColor(color));
                    w.setNavigationBarColor(Color.parseColor(color));
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        View decor = w.getDecorView();
                        int flags = decor.getSystemUiVisibility();
                        if (lightIcons) {
                            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                        } else {
                            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            if (lightIcons) {
                                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                            } else {
                                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                            }
                        }
                        decor.setSystemUiVisibility(flags);
                    }
                } catch (Exception ignored) {
                }
                JSObject ret = new JSObject();
                ret.put("applied", true);
                call.resolve(ret);
            }
        });
    }
}
