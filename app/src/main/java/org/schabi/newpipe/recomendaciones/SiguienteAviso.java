package org.schabi.newpipe.recomendaciones;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.util.image.CoilHelper;

/**
 * youtube_free: en los ultimos segundos muestra la miniatura y el titulo del video que sigue
 * en la cola de reproduccion.
 */
public class SiguienteAviso {
    private static final int ANTES_MS = 15_000;
    private static final int VISIBLE_MS = 12_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View tarjeta;
    private int indiceMostrado = -1;

    public void actualizar(final Player player, final ViewGroup raiz,
                           final int posicion, final int duracion) {
        final PlayQueue cola = player.getPlayQueue();
        if (cola == null || duracion < 2 * ANTES_MS || duracion - posicion > ANTES_MS) {
            return;
        }
        final int indice = cola.getIndex();
        if (indice == indiceMostrado) {
            return;
        }
        final PlayQueueItem siguiente = cola.getItem(indice + 1);
        if (siguiente == null) {
            return;
        }
        indiceMostrado = indice;
        mostrar(raiz, siguiente);
    }

    public void ocultar() {
        handler.removeCallbacksAndMessages(null);
        if (tarjeta != null && tarjeta.getParent() instanceof ViewGroup) {
            ((ViewGroup) tarjeta.getParent()).removeView(tarjeta);
        }
        tarjeta = null;
    }

    private void mostrar(final ViewGroup raiz, final PlayQueueItem item) {
        ocultar();
        final Context ctx = raiz.getContext();
        final float d = ctx.getResources().getDisplayMetrics().density;

        final LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding((int) (8 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));
        final GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.parseColor("#E6141414"));
        fondo.setCornerRadius(12 * d);
        card.setBackground(fondo);

        final ImageView miniatura = new ImageView(ctx);
        miniatura.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(miniatura, new LinearLayout.LayoutParams((int) (112 * d), (int) (63 * d)));
        CoilHelper.INSTANCE.loadThumbnail(miniatura, item.getThumbnails());

        final LinearLayout textos = new LinearLayout(ctx);
        textos.setOrientation(LinearLayout.VERTICAL);
        textos.setPadding((int) (10 * d), 0, 0, 0);
        textos.addView(texto(ctx, "A continuación", 11, "#AAAAAA", 1));
        textos.addView(texto(ctx, item.getTitle(), 14, "#FFFFFF", 2));
        textos.addView(texto(ctx, item.getUploader(), 11, "#AAAAAA", 1));
        card.addView(textos, new LinearLayout.LayoutParams(
                (int) (170 * d), ViewGroup.LayoutParams.WRAP_CONTENT));

        final RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.ALIGN_PARENT_END);
        lp.setMargins(0, 0, (int) (16 * d), (int) (72 * d));
        raiz.addView(card, lp);
        tarjeta = card;

        handler.postDelayed(this::ocultar, VISIBLE_MS);
    }

    private static TextView texto(final Context ctx, final String s, final int sp,
                                  final String color, final int lineas) {
        final TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        t.setMaxLines(lineas);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
}
