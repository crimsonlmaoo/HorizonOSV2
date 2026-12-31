package com.hzos.flatxr;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Head-locked flat screen through the OpenXR runtime.
 *
 * <p>Default: a test card. With {@code --ez desktop true} the quad is an Android virtual display instead; the
 * display id is logged so that an app can be started on it. With {@code --ez shell true} ("HZOS XR Shell") the
 * quad is a world-locked panel (LOCAL space) and the virtual display hosts HZOS Shell with the v71 Navigator
 * dock, so the whole desktop is rendered in XR instead of on the flat 2D display.
 */
public final class FlatXrActivity extends Activity {
    private static final String TAG = "FlatXr";
    private static final String RUNTIME = "com.oculus.systemdriver";
    private static final String SHELL_PACKAGE = "org.hzos.shell";
    private static final String SHELL_ACTIVITY = "org.hzos.shell.XrShellActivity";
    /**
     * DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED (system API, value 1 << 10). A public virtual display is
     * untrusted unless this is set, and untrusted displays only accept activities with
     * FLAG_ALLOW_EMBEDDED. Requires ADD_TRUSTED_DISPLAY (signature), which FlatXr holds via the platform key.
     */
    private static final int VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 << 10;

    private VirtualDisplay display; // the system drops the display when this is collected
    private boolean shell;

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
        shell = getIntent().getBooleanExtra("shell", false);
        Log.i(TAG, "runtime library: " + library
                + (shell ? " (HZOS XR shell, world-locked LOCAL space)"
                        : world ? " (world-locked LOCAL space)" : ""));
        nativeStart(library, getIntent().getBooleanExtra("desktop", false), world, shell);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        nativeStop(); // ends the process, which also releases the virtual display
    }

    /** Called on the render thread with the producer side of the quad's swapchain. */
    @SuppressWarnings("unused")
    private void onQuadSurface(Surface surface, int width, int height) {
        // PUBLIC adds AUTO_MIRROR, which needs CAPTURE_VIDEO_OUTPUT unless OWN_CONTENT_ONLY clears it again, so
        // every data-app display keeps OWN_CONTENT_ONLY. Shell mode adds TRUSTED so that org.hzos.shell (a
        // different package) is allowed to launch its activity onto the display.
        int flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY;
        if (shell) flags |= VIRTUAL_DISPLAY_FLAG_TRUSTED;
        display = getSystemService(DisplayManager.class).createVirtualDisplay(
                shell ? "HZOS XR shell" : "HZOS flat", width, height, 200, surface, flags);
        final int id = display.getDisplay().getDisplayId();
        Log.i(TAG, "virtual display id: " + id + (shell ? " (shell)" : ""));
        if (!shell) return;
        // startActivity() needs a Looper; onQuadSurface arrives on the native render thread.
        new Handler(Looper.getMainLooper()).post(() -> launchShell(id));
    }

    private void launchShell(int displayId) {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(SHELL_PACKAGE, SHELL_ACTIVITY));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        ActivityOptions options = ActivityOptions.makeBasic();
        options.setLaunchDisplayId(displayId);
        try {
            startActivity(intent, options.toBundle());
            Log.i(TAG, "launched " + SHELL_PACKAGE + "/" + SHELL_ACTIVITY + " on display " + displayId);
        } catch (RuntimeException error) {
            Log.e(TAG, "cannot launch HZOS XR shell on display " + displayId, error);
        }
    }

    private native void nativeStart(String runtimeLibrary, boolean desktop, boolean world, boolean shell);

    private native void nativeStop();
}
