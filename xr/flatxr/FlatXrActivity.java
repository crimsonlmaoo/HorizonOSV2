package com.hzos.flatxr;

import android.app.Activity;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Head-locked flat screen through the OpenXR runtime.
 *
 * <p>Default: a test card. With {@code --ez desktop true} the quad is an Android virtual display instead; the
 * display id is logged so that an app can be started on it.
 */
public final class FlatXrActivity extends Activity {
    private static final String TAG = "FlatXr";
    private static final String RUNTIME = "com.oculus.systemdriver";

    private VirtualDisplay display; // the system drops the display when this is collected

    static {
        System.loadLibrary("flatxr");
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String library = getIntent().getStringExtra("runtime");
        if (library == null) {
            try {
                library = getPackageManager().getApplicationInfo(RUNTIME, 0).sourceDir
                        + "!/lib/arm64-v8a/libopenxr_forwardloader.so";
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                Log.e(TAG, RUNTIME + " is not installed");
                finish();
                return;
            }
        }
        boolean world = getIntent().getBooleanExtra("world", false);
        Log.i(TAG, "runtime library: " + library + (world ? " (world-locked LOCAL space)" : ""));
        nativeStart(library, getIntent().getBooleanExtra("desktop", false), world);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        nativeStop(); // ends the process, which also releases the virtual display
    }

    /** Called on the render thread with the producer side of the quad's swapchain. */
    @SuppressWarnings("unused")
    private void onQuadSurface(Surface surface, int width, int height) {
        display = getSystemService(DisplayManager.class).createVirtualDisplay("HZOS flat", width, height, 200, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        Log.i(TAG, "virtual display id: " + display.getDisplay().getDisplayId());
    }

    private native void nativeStart(String runtimeLibrary, boolean desktop, boolean world);

    private native void nativeStop();
}
