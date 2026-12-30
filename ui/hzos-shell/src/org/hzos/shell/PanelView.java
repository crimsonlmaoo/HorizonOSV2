package org.hzos.shell;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

/** Shows a hosted panel in one eye and forwards the pointer. Both eyes share one session. */
final class PanelView extends View {
    /** The panel moves 0.25 scroll units per unit it receives; one wheel notch should move 1. */
    private static final float SCROLL_GAIN = 4f;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();
    private PanelSession session;

    PanelView(Context context) { super(context); }

    void setSession(PanelSession session) {
        this.session = session;
        setContentDescription(session == null ? null : session.panel.title);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        Bitmap frame = session == null ? null : session.frame();
        if (frame == null || !canvas.isHardwareAccelerated()) return;
        bounds.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(frame, null, bounds, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (session == null || !session.isVisible()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                point(event, true);
                return true;
            case MotionEvent.ACTION_UP:
                point(event, false);
                session.removePointer();
                return true;
            case MotionEvent.ACTION_CANCEL:
                session.removePointer();
                return true;
            default:
                return true;
        }
    }

    @Override public boolean onHoverEvent(MotionEvent event) {
        if (session == null || !session.isVisible()) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) {
            // A button press also ends the hover; the touch events that follow carry on from here.
            if (event.getButtonState() == 0) session.removePointer();
        } else {
            point(event, false);
        }
        return true;
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        if (session == null || event.getActionMasked() != MotionEvent.ACTION_SCROLL
                || !event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return super.onGenericMotionEvent(event);
        point(event, false);
        session.scroll(event.getAxisValue(MotionEvent.AXIS_HSCROLL) * SCROLL_GAIN,
                event.getAxisValue(MotionEvent.AXIS_VSCROLL) * SCROLL_GAIN);
        return true;
    }

    private void point(MotionEvent event, boolean pressed) {
        float x = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
        float y = Math.max(0f, Math.min(1f, event.getY() / Math.max(1, getHeight())));
        session.movePointer(x, y, pressed);
    }
}
