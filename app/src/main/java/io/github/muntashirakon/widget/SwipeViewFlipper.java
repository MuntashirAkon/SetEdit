package io.github.muntashirakon.widget;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.widget.ViewFlipper;

import androidx.annotation.Nullable;

public class SwipeViewFlipper extends ViewFlipper {
    private final int touchSlop;
    private float downX;
    private float downY;
    private boolean swiping;
    private boolean downInExcludedView;
    @Nullable
    private View horizontalSwipeExclusion;
    @Nullable
    private OnPageChangeListener pageChangeListener;

    public SwipeViewFlipper(Context context, AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void setOnPageChangeListener(@Nullable OnPageChangeListener listener) {
        pageChangeListener = listener;
    }

    public void setHorizontalSwipeExclusion(@Nullable View view) {
        horizontalSwipeExclusion = view;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                swiping = false;
                downInExcludedView = isInsideHorizontalSwipeExclusion(downX, downY);
                break;
            case MotionEvent.ACTION_MOVE:
                if (downInExcludedView) return false;
                float deltaX = event.getX() - downX;
                float deltaY = event.getY() - downY;
                if (Math.abs(deltaX) > touchSlop && Math.abs(deltaX) > Math.abs(deltaY)) {
                    swiping = true;
                    return true;
                }
                break;
        }
        return super.onInterceptTouchEvent(event);
    }

    private boolean isInsideHorizontalSwipeExclusion(float x, float y) {
        if (horizontalSwipeExclusion == null || horizontalSwipeExclusion.getVisibility() != VISIBLE) {
            return false;
        }
        Rect bounds = new Rect();
        horizontalSwipeExclusion.getHitRect(bounds);
        offsetDescendantRectToMyCoords(horizontalSwipeExclusion, bounds);
        return bounds.contains((int) x, (int) y);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!swiping) return super.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float deltaX = event.getX() - downX;
            if (Math.abs(deltaX) > getWidth() / 5f) {
                boolean forward = deltaX < 0;
                if (forward && getDisplayedChild() < getChildCount() - 1) {
                    setInAnimation(getContext(), android.R.anim.slide_in_right);
                    setOutAnimation(getContext(), android.R.anim.slide_out_left);
                    showNext();
                } else if (!forward && getDisplayedChild() > 0) {
                    setInAnimation(getContext(), android.R.anim.slide_in_left);
                    setOutAnimation(getContext(), android.R.anim.slide_out_right);
                    showPrevious();
                }
                if (pageChangeListener != null) {
                    pageChangeListener.onPageChanged(getDisplayedChild());
                }
            }
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            swiping = false;
        }
        return true;
    }

    public interface OnPageChangeListener {
        void onPageChanged(int position);
    }
}
