package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * youtube_free: FrameLayout que mide su alto con "sin limite", como lo hacia el AppBar donde
 * estaba antes el video. Asi el reproductor (que pide alto "match_parent") ocupa solo el alto
 * del video y no toda la pantalla.
 */
public class UnspecifiedHeightFrameLayout extends FrameLayout {
    public UnspecifiedHeightFrameLayout(@NonNull final Context context) {
        super(context);
    }

    public UnspecifiedHeightFrameLayout(@NonNull final Context context,
                                        @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    public UnspecifiedHeightFrameLayout(@NonNull final Context context,
                                        @Nullable final AttributeSet attrs,
                                        final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec,
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }
}
