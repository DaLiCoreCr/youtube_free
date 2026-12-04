package org.schabi.newpipe.recomendaciones;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;


/**
 * youtube_free: mini reproductor fijo abajo (sobre las pestanas). Muestra lo que suena con
 * pausa, siguiente y barra de progreso. Tocarlo (o deslizar hacia arriba) abre "Ahora suena".
 */
public final class MiniReproductor {
    private static final long CADA_MS = 500;

    // Temporizador para dormir: momento (ms del reloj) en que se pausa, 0 = apagado.
    private static long apagarEn = 0;

    private static final Handler RELOJ = new Handler(Looper.getMainLooper());
    // Corre aunque la pantalla este apagada o estes en otra pantalla (el proceso sigue vivo).
    private static final Runnable PAUSAR = () -> {
        apagarEn = 0;
        final Fuente f = Fuente.actual();
        if (f != null) {
            f.pausar();
        }
    };

    private MiniReproductor() { }

    public static void instalar(final AppCompatActivity activity, final ViewGroup contenedor) {
        final float d = activity.getResources().getDisplayMetrics().density;
        final Handler handler = new Handler(Looper.getMainLooper());

        final LinearLayout caja = new LinearLayout(activity);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setBackgroundColor(Color.parseColor("#FF1E1E1E"));

        final ProgressBar progreso = new ProgressBar(activity, null,
                android.R.attr.progressBarStyleHorizontal);
        progreso.setMax(1000);
        caja.addView(progreso, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (3 * d)));

        final LinearLayout fila = new LinearLayout(activity);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.setPadding((int) (8 * d), (int) (6 * d), (int) (4 * d), (int) (6 * d));
        caja.addView(fila);

        final ImageView mini = new ImageView(activity);
        mini.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fila.addView(mini, new LinearLayout.LayoutParams((int) (56 * d), (int) (56 * d)));

        final LinearLayout textos = new LinearLayout(activity);
        textos.setOrientation(LinearLayout.VERTICAL);
        textos.setPadding((int) (12 * d), 0, (int) (4 * d), 0);
        final TextView titulo = texto(activity, 15, "#FFFFFF");
        final TextView canal = texto(activity, 12, "#AAAAAA");
        textos.addView(titulo);
        textos.addView(canal);
        fila.addView(textos, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView sueno = boton(activity, "⏲");
        sueno.setTextSize(22);
        fila.addView(sueno, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
        sueno.setOnClickListener(v -> dialogoSueno(activity));

        final TextView pausa = boton(activity, "⏸");
        final TextView siguiente = boton(activity, "⏭");
        fila.addView(pausa, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
        fila.addView(siguiente, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
        final TextView cerrar = boton(activity, "✕");
        cerrar.setTextSize(20);
        fila.addView(cerrar, new LinearLayout.LayoutParams((int) (44 * d), (int) (52 * d)));
        cerrar.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.cerrar(activity);
            }
            caja.setVisibility(View.GONE);
        });

        pausa.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.pausaPlay();
            }
        });
        siguiente.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.siguiente();
            }
        });

        // Tocar o deslizar hacia arriba la barra abre la cola.
        final float[] inicioY = {0f};
        fila.setOnClickListener(v -> abrirVideo(activity));
        fila.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                inicioY[0] = e.getY();
            } else if (e.getAction() == MotionEvent.ACTION_UP
                    && inicioY[0] - e.getY() > 40 * d) {
                abrirVideo(activity);
                return true;
            }
            return false;
        });

        contenedor.removeAllViews();
        contenedor.addView(caja);
        caja.setVisibility(View.GONE);

        final String[] ultimo = {null};
        final Runnable[] tarea = new Runnable[1];
        tarea[0] = () -> {
            if (!caja.isAttachedToWindow()) {
                return; // al salir la pantalla se detiene; instalar() lo reinicia
            }
            final Fuente f = Fuente.actual();
            if (apagarEn > 0) {
                final long falta = apagarEn - System.currentTimeMillis();
                if (falta <= 0) {
                    apagarEn = 0;
                    if (f != null) {
                        f.pausar();
                    }
                    sueno.setText("⏲");
                } else {
                    sueno.setText("⏲" + (falta / 60_000 + 1));
                }
            } else {
                sueno.setText("⏲");
            }
            if (f == null || (!f.local && hayBarraDeVideo(activity))) {
                // Con un video abierto NewPipe ya muestra su propia barra abajo: no duplicar.
                caja.setVisibility(View.GONE);
            } else {
                caja.setVisibility(View.VISIBLE);
                if (!f.clave.equals(ultimo[0])) {
                    ultimo[0] = f.clave;
                    titulo.setText(f.titulo);
                    canal.setText(f.artista);
                    f.cargarImagen(mini);
                }
                pausa.setText(f.sonando() ? "⏸" : "▶");
                final long dur = f.duracion();
                final long pos = f.posicion();
                progreso.setProgress(dur > 0 ? (int) (1000 * pos / dur) : 0);
            }
            handler.postDelayed(tarea[0], CADA_MS);
        };
        caja.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(final View v) {
                handler.removeCallbacks(tarea[0]);
                handler.post(tarea[0]);
            }

            @Override
            public void onViewDetachedFromWindow(final View v) {
                handler.removeCallbacks(tarea[0]);
            }
        });
        if (caja.isAttachedToWindow()) {
            handler.post(tarea[0]);
        }
    }

    // Dialogo del temporizador para dormir (lo usan la barra de musica y la de video).
    public static void dialogoSueno(final android.content.Context activity) {
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle("Temporizador para dormir")
                .setItems(new CharSequence[]{"15 minutos", "30 minutos", "1 hora",
                        "2 horas", "Desactivar"}, (dialogo, cual) -> {
                            final long[] mins = {15, 30, 60, 120, 0};
                            apagarEn = mins[cual] == 0 ? 0
                                    : System.currentTimeMillis() + mins[cual] * 60_000L;
                            RELOJ.removeCallbacks(PAUSAR);
                            if (mins[cual] > 0) {
                                RELOJ.postDelayed(PAUSAR, mins[cual] * 60_000L);
                            }
                            android.widget.Toast.makeText(activity, mins[cual] == 0
                                    ? "Temporizador desactivado"
                                    : "Se pausará en " + mins[cual] + " min",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        })
                .show();
    }

    // "⏲" o "⏲N" con los minutos que faltan.
    public static String etiquetaSueno() {
        if (apagarEn <= 0) {
            return "⏲";
        }
        return "⏲" + (Math.max(0, apagarEn - System.currentTimeMillis()) / 60_000 + 1);
    }

    private static boolean hayBarraDeVideo(final AppCompatActivity activity) {
        final View holder = activity.findViewById(org.schabi.newpipe.R.id.fragment_player_holder);
        return holder != null
                && com.google.android.material.bottomsheet.BottomSheetBehavior.from(holder)
                        .getState() != com.google.android.material.bottomsheet.BottomSheetBehavior
                        .STATE_HIDDEN;
    }

    private static TextView texto(final AppCompatActivity a, final int sp, final String color) {
        final TextView t = new TextView(a);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    // Tocar la barra vuelve a la pagina del video (video arriba, lista y scroll debajo).
    // "Ahora suena" queda solo para la musica descargada o si no hay pagina de video abierta.
    private static void abrirVideo(final AppCompatActivity activity) {
        final Fuente f = Fuente.actual();
        final View holder = activity.findViewById(org.schabi.newpipe.R.id.fragment_player_holder);
        if (f != null && !f.local && holder != null) {
            final com.google.android.material.bottomsheet.BottomSheetBehavior<View> sheet =
                    com.google.android.material.bottomsheet.BottomSheetBehavior.from(holder);
            if (sheet.getState()
                    != com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HIDDEN) {
                sheet.setState(
                        com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
                return;
            }
        }
        PantallaSuena.mostrar(activity);
    }

    private static TextView boton(final AppCompatActivity a, final String s) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(26);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        return t;
    }
}
