package com.hzos.flatxr;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Starts the v2.10 VrRuntimeService from an ordinary app process instead of adb shell.
 *
 * <p>{@code am start-service} runs as the shell/system uid, which ActivityManager treats as a
 * foreground caller and enforces the 20 s SERVICE_TIMEOUT while the runtime's native init takes
 * ~23 s (CompositorServer/WarpThread init). A manifest receiver runs in a background process, so
 * the service gets the 200 s background timeout. Started by {@code hzxr.sh start}:
 * {@code am broadcast --allow-background-activity-starts -n com.hzos.flatxr/.StartRuntimeReceiver}.
 */
public final class StartRuntimeReceiver extends BroadcastReceiver {
    private static final String TAG = "FlatXr";

    @Override public void onReceive(Context context, Intent intent) {
        Intent start = new Intent().setClassName("com.oculus.systemdriver",
                "com.oculus.vrruntimeservice.VrRuntimeService");
        try {
            context.startService(start);
            Log.i(TAG, "startService(VrRuntimeService) requested from background receiver");
        } catch (RuntimeException error) {
            Log.e(TAG, "startService(VrRuntimeService) failed", error);
        }
    }
}
