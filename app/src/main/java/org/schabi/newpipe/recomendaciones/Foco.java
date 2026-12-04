package org.schabi.newpipe.recomendaciones;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import org.schabi.newpipe.R;

/**
 * youtube_free: hace que las pantallas propias se puedan usar con el control remoto de la TV.
 * Todo lo que se puede tocar pasa a poder recibir el foco (flechas + OK) y, al tenerlo, se
 * agranda un poco y muestra un borde blanco para saber donde esta el cursor.
 */
public final class Foco {
    private static final long CADA_MS = 300;
    private static boolean pendiente = false;

    private Foco() { }

    public static void instalar(final Activity activity) {
        final View raiz = activity.getWindow().getDecorView();
        final Handler handler = new Handler(Looper.getMainLooper());
        final ViewTreeObserver.OnGlobalLayoutListener escucha = () -> {
            if (pendiente) {
                return;
            }
            pendiente = true;
            handler.postDelayed(() -> {
                pendiente = false;
                aplicar(raiz);
            }, CADA_MS);
        };
        raiz.getViewTreeObserver().addOnGlobalLayoutListener(escucha);
    }

    static void aplicar(final View v) {
        if (v.isClickable() && v.getTag(R.id.yf_foco) == null
                && v.getOnFocusChangeListener() == null) {
            v.setTag(R.id.yf_foco, Boolean.TRUE);
            v.setFocusable(true);
            if (Build.VERSION.SDK_INT >= 26) {
                v.setDefaultFocusHighlightEnabled(false);
            }
            v.setOnFocusChangeListener(Foco::alCambiar);
        }
        if (v instanceof ViewGroup) {
            final ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                aplicar(g.getChildAt(i));
            }
        }
    }

    private static void alCambiar(final View v, final boolean tiene) {
        v.animate().scaleX(tiene ? 1.06f : 1f).scaleY(tiene ? 1.06f : 1f).setDuration(90).start();
        if (Build.VERSION.SDK_INT >= 23) {
            if (tiene) {
                final GradientDrawable borde = new GradientDrawable();
                borde.setStroke(Math.max(2, (int) (2.5f * v.getResources()
                        .getDisplayMetrics().density)), Color.WHITE);
                borde.setCornerRadius(12 * v.getResources().getDisplayMetrics().density);
                v.setForeground(borde);
            } else {
                v.setForeground(null);
            }
        }
    }
}
