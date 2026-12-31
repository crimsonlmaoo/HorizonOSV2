package org.hzos.shell;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives gaze-pointer touches from the XR shell client ({@code com.hzos.flatxr}): the head-locked gaze
 * dot selects a panel position and Volume Down emits touch down / move / up there. The synthetic
 * MotionEvent is dispatched into the active {@link XrShellActivity} view hierarchy.
 */
public final class XrInputReceiver extends BroadcastReceiver {
    public static final String ACTION_XR_POINTER = "org.hzos.shell.action.XR_POINTER";
    public static final String ACTION_XR_SCROLL = "org.hzos.shell.action.XR_SCROLL";
    public static final String ACTION_XR_BACK = "org.hzos.shell.action.XR_BACK";

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_XR_POINTER.equals(action)) ShellActivity.dispatchXrPointer(intent);
        else if (ACTION_XR_SCROLL.equals(action)) ShellActivity.dispatchXrScroll(intent);
        else if (ACTION_XR_BACK.equals(action)) ShellActivity.dispatchXrBack(intent);
    }
}
