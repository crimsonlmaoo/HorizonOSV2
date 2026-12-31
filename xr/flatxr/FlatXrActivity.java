package com.hzos.flatxr;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.SurfaceTexture;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.WindowManager;

/**
 * OpenXR client for HZOS: a test card (or an Android surface in {@code desktop} mode) and the HZOS XR Shell.
 *
 * <p>With {@code --ez shell true} ("HZOS XR Shell") the quad is a world-locked panel (LOCAL space) whose
 * texture comes from a VirtualDisplay hosting HZOS Shell with the v71 Navigator dock / Library. The
 * VirtualDisplay renders into this app's own {@link SurfaceTexture}; flatxr.cpp samples that external
 * texture and draws it into a normal OpenXR GL swapchain quad.
 */
public final class FlatXrActivity extends Activity {
    private static final String TAG = "FlatXr";
    private static final String RUNTIME = "com.oculus.systemdriver";
    private static final String SHELL_PACKAGE = "org.hzos.shell";
    private static final String SHELL_ACTIVITY = "org.hzos.shell.XrShellActivity";
    private static final int SHELL_WIDTH = 1920;
    private static final int SHELL_HEIGHT = 1080;
    /**
     * DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED (system API, value 1 << 10). A public virtual display is
     * untrusted unless this is set, and untrusted displays only accept activities with
     * FLAG_ALLOW_EMBEDDED. Requires ADD_TRUSTED_DISPLAY (signature), which FlatXr holds via the platform key.
     */
    private static final int VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 << 10;

    private static FlatXrActivity active; // for ShellKeyReceiver broadcasts from the focused XR display

    private VirtualDisplay display; // the system drops the display when this is collected
    private SurfaceTexture shellTexture; // shell mode: producer side of HZOS XR shell frames
    private Surface shellSurface; // Surface(shellTexture), kept alive for the VirtualDisplay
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
        boolean desktop = getIntent().getBooleanExtra("desktop", false);
        boolean world = getIntent().getBooleanExtra("world", false);
        shell = getIntent().getBooleanExtra("shell", false);
        Log.i(TAG, "runtime library: " + library
                + (shell ? " (HZOS XR shell, world-locked LOCAL space)"
                        : world ? " (world-locked LOCAL space)" : ""));
        if (shell) startShellDisplay();
        active = this;
        nativeStart(library, desktop, world, shell);
    }

    @Override
    protected void onDestroy() {
        if (active == this) active = null;
        super.onDestroy();
        nativeStop(); // ends the process, which also releases the virtual display
    }

    /** Called by {@link ShellKeyReceiver}: Volume Down arrived on the focused XR shell window. */
    static void onShellVolumeKey(boolean down) {
        FlatXrActivity activity = active;
        if (activity == null || !activity.shell) return;
        activity.runOnUiThread(() -> {
            Log.i(TAG, down ? "volume down pressed (gaze click)" : "volume down released");
            if (down) activity.nativeShellKeyDown();
            else activity.nativeShellKeyUp();
        });
    }

    /**
     * Shell mode: Volume Down is the gaze-cursor button. Press = touch down, hold = keep it down (long press
     * or drag with the head), release = touch up, two quick presses = double tap. Volume Up is untouched.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (shell && event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    Log.i(TAG, "volume down pressed (gaze click)");
                    nativeShellKeyDown();
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP) {
                Log.i(TAG, "volume down released");
                nativeShellKeyUp();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    /** Called from flatxr.cpp on the render thread: forwards a gaze-pointer MotionEvent to HZOS Shell. */
    @SuppressWarnings("unused")
    private void onShellPointer(int action, int x, int y, long downTime, long eventTime) {
        Intent intent = new Intent("org.hzos.shell.action.XR_POINTER");
        intent.setComponent(new ComponentName(SHELL_PACKAGE, "org.hzos.shell.XrInputReceiver"));
        intent.putExtra("action", action);
        intent.putExtra("x", x);
        intent.putExtra("y", y);
        intent.putExtra("downTime", downTime);
        intent.putExtra("eventTime", eventTime);
        sendBroadcast(intent);
    }

    /** Shell mode: VirtualDisplay -> SurfaceTexture (created and attached to GL by flatxr.cpp). */
    private void startShellDisplay() {
        shellTexture = new SurfaceTexture(false);
        shellTexture.setDefaultBufferSize(SHELL_WIDTH, SHELL_HEIGHT);
        shellSurface = new Surface(shellTexture);
        // PUBLIC adds AUTO_MIRROR, which needs CAPTURE_VIDEO_OUTPUT unless OWN_CONTENT_ONLY clears it again,
        // so the display keeps OWN_CONTENT_ONLY. TRUSTED lets org.hzos.shell (another package) launch onto it.
        display = getSystemService(DisplayManager.class).createVirtualDisplay("HZOS XR shell", SHELL_WIDTH,
                SHELL_HEIGHT, 200, shellSurface, DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY | VIRTUAL_DISPLAY_FLAG_TRUSTED);
        final int id = display.getDisplay().getDisplayId();
        Log.i(TAG, "virtual display id: " + id + " (shell)");
        nativeSetShellTexture(shellTexture);
        // startActivity() needs a Looper; onCreate is on the main thread.
        new Handler(Looper.getMainLooper()).post(() -> launchShell(id));
    }

    /** Desktop test mode: called on the render thread with the producer side of the quad's swapchain. */
    @SuppressWarnings("unused")
    private void onQuadSurface(Surface surface, int width, int height) {
        display = getSystemService(DisplayManager.class).createVirtualDisplay("HZOS flat", width, height, 200, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
        Log.i(TAG, "virtual display id: " + display.getDisplay().getDisplayId());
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

    private native void nativeSetShellTexture(SurfaceTexture texture);

    private native void nativeShellKeyDown();

    private native void nativeShellKeyUp();

    private native void nativeStart(String runtimeLibrary, boolean desktop, boolean world, boolean shell);

    private native void nativeStop();
}
