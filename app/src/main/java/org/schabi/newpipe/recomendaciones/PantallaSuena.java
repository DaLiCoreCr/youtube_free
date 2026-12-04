package org.schabi.newpipe.recomendaciones;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;


import java.util.Locale;

/**
 * youtube_free: pantalla "Ahora suena" simple para musica. Caratula grande, titulo, artista,
 * barra de progreso y cuatro botones grandes: anterior, pausa/play, siguiente y cola.
 */
public final class PantallaSuena {
    private static View pantalla;
    private static OnBackPressedCallback atras;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable tarea;

    private PantallaSuena() { }

    // youtube_free: para el boton "atras" del telefono. true si estaba abierta y la cerro.
    public static boolean cerrarSiAbierta() {
        if (pantalla == null) {
            return false;
        }
        cerrar();
        return true;
    }

    public static void cerrar() {
        if (tarea != null) {
            HANDLER.removeCallbacks(tarea);
            tarea = null;
        }
        if (atras != null) {
            atras.remove();
            atras = null;
        }
        if (pantalla != null && pantalla.getParent() instanceof ViewGroup) {
            ((ViewGroup) pantalla.getParent()).removeView(pantalla);
        }
        pantalla = null;
    }

    public static void mostrar(final AppCompatActivity activity) {
        final ViewGroup contenido = activity.findViewById(android.R.id.content);
        if (contenido == null) {
            return;
        }
        cerrar();
        final float d = activity.getResources().getDisplayMetrics().density;
        final int p16 = (int) (16 * d);

        final LinearLayout caja = new LinearLayout(activity);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setClickable(true);
        caja.setBackgroundColor(Color.parseColor("#FF121212"));
        caja.setPadding(p16, p16, p16, p16);
        ViewCompat.setOnApplyWindowInsetsListener(caja, (v, insets) -> {
            final Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(p16 + b.left, p16 + b.top, p16 + b.right, p16 + b.bottom);
            return insets;
        });

        // Cabecera: bajar la pantalla.
        final TextView bajar = new TextView(activity);
        bajar.setText("⌄  Ahora suena");
        bajar.setTextColor(Color.WHITE);
        bajar.setTextSize(18);
        bajar.setGravity(Gravity.CENTER_VERTICAL);
        bajar.setOnClickListener(v -> cerrar());
        caja.addView(bajar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (48 * d)));

        // Caratula grande, cuadrada, ocupa el espacio sobrante.
        final FrameLayout zona = new FrameLayout(activity);
        final ImageView caratula = new ImageView(activity);
        caratula.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final GradientDrawable fondoCar = new GradientDrawable();
        fondoCar.setColor(Color.parseColor("#272727"));
        fondoCar.setCornerRadius(12 * d);
        caratula.setBackground(fondoCar);
        caratula.setClipToOutline(true);
        zona.addView(caratula, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));
        caja.addView(zona, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // la caratula se mantiene cuadrada segun el ancho disponible
        zona.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            final int lado = Math.min(r - l, b - t);
            final FrameLayout.LayoutParams lp =
                    (FrameLayout.LayoutParams) caratula.getLayoutParams();
            if (lp.width != lado || lp.height != lado) {
                lp.width = lado;
                lp.height = lado;
                caratula.setLayoutParams(lp);
            }
        });

        final TextView titulo = new TextView(activity);
        titulo.setTextColor(Color.WHITE);
        titulo.setTextSize(22);
        titulo.setTypeface(null, android.graphics.Typeface.BOLD);
        titulo.setMaxLines(2);
        titulo.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titulo.setPadding(0, p16, 0, 0);
        caja.addView(titulo);

        final TextView artista = new TextView(activity);
        artista.setTextColor(Color.parseColor("#B3B3B3"));
        artista.setTextSize(16);
        artista.setSingleLine(true);
        artista.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artista.setPadding(0, (int) (4 * d), 0, 0);
        caja.addView(artista);

        // Progreso con tiempos.
        final SeekBar barra = new SeekBar(activity);
        barra.setMax(1000);
        barra.setPadding(0, (int) (12 * d), 0, (int) (4 * d));
        caja.addView(barra, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout tiempos = new LinearLayout(activity);
        final TextView tActual = chico(activity, "0:00");
        final TextView tTotal = chico(activity, "0:00");
        tiempos.addView(tActual, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tiempos.addView(tTotal);
        caja.addView(tiempos);

        // Cuatro botones grandes.
        final LinearLayout botones = new LinearLayout(activity);
        botones.setOrientation(LinearLayout.HORIZONTAL);
        botones.setGravity(Gravity.CENTER);
        botones.setPadding(0, p16, 0, (int) (8 * d));
        final TextView bAnterior = grande(activity, "⏮", 34);
        final TextView bPausa = grande(activity, "⏸", 44);
        final TextView bSiguiente = grande(activity, "⏭", 34);
        final TextView bCola = grande(activity, "☰", 30);
        for (final TextView b : new TextView[]{bAnterior, bPausa, bSiguiente, bCola}) {
            botones.addView(b, new LinearLayout.LayoutParams(0, (int) (72 * d), 1f));
        }
        caja.addView(botones);

        bAnterior.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.anterior();
            }
        });
        bPausa.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.pausaPlay();
            }
        });
        bSiguiente.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null) {
                f.siguiente();
            }
        });
        bCola.setOnClickListener(v -> {
            final Fuente f = Fuente.actual();
            if (f != null && f.local) {
                PantallaDescargas.mostrar(activity);
            } else {
                PanelBusqueda.mostrar(activity, true);
            }
        });

        final boolean[] arrastrando = {false};
        barra.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(final SeekBar s, final int valor,
                                          final boolean usuario) {
                if (usuario) {
                    final Fuente f = Fuente.actual();
                    if (f != null) {
                        tActual.setText(formato(f.duracion() * valor / 1000));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(final SeekBar s) {
                arrastrando[0] = true;
            }

            @Override
            public void onStopTrackingTouch(final SeekBar s) {
                final Fuente f = Fuente.actual();
                if (f != null && f.duracion() > 0) {
                    f.buscar(f.duracion() * s.getProgress() / 1000);
                }
                arrastrando[0] = false;
            }
        });

        final String[] ultimo = {null};
        tarea = new Runnable() {
            @Override
            public void run() {
                if (pantalla == null) {
                    return;
                }
                final Fuente f = Fuente.actual();
                if (f == null) {
                    cerrar(); // ya no suena nada
                    return;
                }
                if (!f.clave.equals(ultimo[0])) {
                    ultimo[0] = f.clave;
                    titulo.setText(f.titulo);
                    artista.setText(f.artista);
                    f.cargarImagen(caratula);
                }
                bPausa.setText(f.sonando() ? "⏸" : "▶");
                final long dur = f.duracion();
                final long pos = f.posicion();
                tTotal.setText(formato(dur));
                if (!arrastrando[0]) {
                    tActual.setText(formato(pos));
                    barra.setProgress(dur > 0 ? (int) (1000 * pos / dur) : 0);
                }
                HANDLER.postDelayed(this, 500);
            }
        };

        atras = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                cerrar();
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, atras);

        contenido.addView(caja, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pantalla = caja;
        ViewCompat.requestApplyInsets(caja);
        HANDLER.post(tarea);
    }

    private static String formato(final long ms) {
        if (ms <= 0) {
            return "0:00";
        }
        final long s = ms / 1000;
        return s >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static TextView chico(final AppCompatActivity a, final String s) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(Color.parseColor("#B3B3B3"));
        t.setTextSize(12);
        return t;
    }

    private static TextView grande(final AppCompatActivity a, final String s, final int sp) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        return t;
    }
}
