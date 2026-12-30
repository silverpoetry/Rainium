package silverpoetry.rainium.source;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import org.chromium.build.annotations.Nullable;

/** Owns the touch stream handed to ThinWebView. A parent can synthesize a one-point
 * CANCEL after a system gesture has taken several fingers away from AndroidView.
 * Blink expects exactly the contacts still down, including nonzero pointer IDs. */
final class PageTouchPane extends FrameLayout {
    private @Nullable MotionEvent mActive;
    private int mExcluded = -1;
    private int mContentTop;
    private int mStreamTop;

    int contentTop() { return mContentTop; }

    void contentTop(int pixels) {
        mContentTop = pixels;
    }

    // ThinWebView's transparent event receiver covers the backing surface.
    // Blink expects document coordinates. Keep a single origin for a whole
    // gesture, including history, pinch and synthetic cancel events.
    private boolean dispatchToDocument(MotionEvent event) {
        if (mStreamTop == 0) return super.dispatchTouchEvent(event);
        final int top = mStreamTop;
        event.offsetLocation(0, -top);
        try {
            return super.dispatchTouchEvent(event);
        } finally {
            event.offsetLocation(0, top);
        }
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        final int top = mContentTop;
        if (top == 0 || !event.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER)) {
            return super.dispatchGenericMotionEvent(event);
        }
        event.offsetLocation(0, -top);
        try {
            return super.dispatchGenericMotionEvent(event);
        } finally {
            event.offsetLocation(0, top);
        }
    }

    private final java.util.function.Predicate<android.view.KeyEvent> shortcut;

    PageTouchPane(Context context, java.util.function.Predicate<android.view.KeyEvent> shortcut) {
        super(context);
        this.shortcut = shortcut;
        setMotionEventSplittingEnabled(false);
    }

    // Only the focused document sees extension accelerators. Do not intercept text
    // entry in the address bar, IME events, system keys or auto-repeat.
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (hasFocus() && event.getAction() == android.view.KeyEvent.ACTION_DOWN
                && event.getRepeatCount() == 0 && !event.isSystem()
                && (event.getFlags() & android.view.KeyEvent.FLAG_SOFT_KEYBOARD) == 0
                && (event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed())
                && !android.view.KeyEvent.isModifierKey(event.getKeyCode())
                && shortcut.test(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public android.view.@Nullable ActionMode startActionModeForChild(
            android.view.View child, android.view.ActionMode.Callback callback, int type) {
        if (type == android.view.ActionMode.TYPE_FLOATING && callback instanceof PageSelection selection) {
            return selection.start(this);
        }
        return super.startActionModeForChild(child, callback, type);
    }

    private void forget() {
        if (mActive != null) mActive.recycle();
        mActive = null;
        mExcluded = -1;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL && mActive != null) {
            int expected = mActive.getPointerCount() - (mExcluded < 0 ? 0 : 1);
            if (event.getPointerCount() != expected) return cancelStream();
            for (int i = 0; i < mActive.getPointerCount(); i++) {
                if (i != mExcluded && event.findPointerIndex(mActive.getPointerId(i)) < 0) {
                    return cancelStream();
                }
            }
            // Preserve a well-formed Android cancellation including its device flags.
            forget();
        }
        if (action == MotionEvent.ACTION_DOWN) {
            cancelStream();
            mStreamTop = mContentTop;
            if (event.getY() < mStreamTop) return false;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
                || action == MotionEvent.ACTION_POINTER_UP) {
            // Membership changes only. Do not copy any of the scroll / pinch frames.
            forget();
            mActive = MotionEvent.obtainNoHistory(event);
            if (action == MotionEvent.ACTION_POINTER_UP) mExcluded = event.getActionIndex();
        } else if (action == MotionEvent.ACTION_UP) {
            forget();
        }
        boolean handled = dispatchToDocument(event);
        if (!handled && action == MotionEvent.ACTION_DOWN) forget();
        return handled;
    }

    boolean cancelStream() {
        MotionEvent active = mActive;
        if (active == null) return false;
        int n = active.getPointerCount() - (mExcluded < 0 ? 0 : 1);
        var properties = new MotionEvent.PointerProperties[n];
        var coords = new MotionEvent.PointerCoords[n];
        for (int i = 0, j = 0; i < active.getPointerCount(); ++i) {
            if (i == mExcluded) continue;
            properties[j] = new MotionEvent.PointerProperties();
            coords[j] = new MotionEvent.PointerCoords();
            active.getPointerProperties(i, properties[j]);
            active.getPointerCoords(i, coords[j]);
            ++j;
        }
        var cancel = MotionEvent.obtain(active.getDownTime(), SystemClock.uptimeMillis(),
                MotionEvent.ACTION_CANCEL, n, properties, coords, active.getMetaState(),
                active.getButtonState(), active.getXPrecision(), active.getYPrecision(),
                active.getDeviceId(), active.getEdgeFlags(), active.getSource(), active.getFlags());
        forget();
        try {
            return dispatchToDocument(cancel);
        } finally {
            cancel.recycle();
        }
    }

    @Override protected void onDetachedFromWindow() {
        cancelStream();
        super.onDetachedFromWindow();
    }
}
