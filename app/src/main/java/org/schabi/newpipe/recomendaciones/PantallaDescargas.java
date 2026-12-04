package org.schabi.newpipe.recomendaciones;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;

/**
 * youtube_free: lista de la musica descargada, con reproducir todo, aleatorio y tocar para
 * reproducir una. Suena con ReproductorLocal (sin internet, con la pantalla apagada).
 */
public final class PantallaDescargas {
    private static View pantalla;
    private static OnBackPressedCallback atras;
    private static Disposable carga;

    private PantallaDescargas() { }

    // youtube_free: para el boton "atras" del telefono. true si estaba abierta y la cerro.
    public static boolean cerrarSiAbierta() {
        if (pantalla == null) {
            return false;
        }
        cerrar();
        return true;
    }

    public static void cerrar() {
        if (carga != null) {
            carga.dispose();
            carga = null;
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

    private static String sinExtension(final String nombre) {
        final int punto = nombre.lastIndexOf('.');
        return punto > 0 ? nombre.substring(0, punto) : nombre;
    }

    public static void mostrar(final AppCompatActivity activity) {
        final ViewGroup contenido = activity.findViewById(android.R.id.content);
        if (contenido == null) {
            return;
        }
        cerrar();
        final float d = activity.getResources().getDisplayMetrics().density;
        final int p8 = (int) (8 * d);

        final LinearLayout caja = new LinearLayout(activity);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setClickable(true);
        caja.setBackgroundColor(Color.parseColor("#FF0F0F0F"));
        caja.setPadding(p8, p8, p8, p8);
        ViewCompat.setOnApplyWindowInsetsListener(caja, (v, insets) -> {
            final Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(p8 + b.left, p8 + b.top, p8 + b.right, p8 + b.bottom);
            return insets;
        });

        final TextView volver = new TextView(activity);
        volver.setText("←  Música descargada");
        volver.setTextColor(Color.WHITE);
        volver.setTextSize(20);
        volver.setGravity(Gravity.CENTER_VERTICAL);
        volver.setPadding((int) (8 * d), 0, 0, 0);
        volver.setOnClickListener(v -> cerrar());
        caja.addView(volver, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (52 * d)));

        final LinearLayout botones = new LinearLayout(activity);
        final TextView bTodo = boton(activity, "▶  Reproducir todo", d);
        final TextView bAzar = boton(activity, "🔀  Aleatorio", d);
        botones.addView(bTodo);
        botones.addView(bAzar);
        botones.setVisibility(View.GONE);
        caja.addView(botones);

        final TextView estado = new TextView(activity);
        estado.setTextColor(Color.parseColor("#AAAAAA"));
        estado.setTextSize(14);
        estado.setPadding((int) (8 * d), p8, (int) (8 * d), p8);
        estado.setText("Buscando tu música descargada…");
        caja.addView(estado);

        final List<ReproductorLocal.Pista> pistas = new ArrayList<>();
        final ListView lista = new ListView(activity);
        lista.setDivider(null);
        final BaseAdapter adaptador = new BaseAdapter() {
            @Override
            public int getCount() {
                return pistas.size();
            }

            @Override
            public Object getItem(final int position) {
                return pistas.get(position);
            }

            @Override
            public long getItemId(final int position) {
                return position;
            }

            @Override
            public View getView(final int position, final View convertView,
                                final ViewGroup parent) {
                final LinearLayout fila = new LinearLayout(activity);
                fila.setGravity(Gravity.CENTER_VERTICAL);
                fila.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (6 * d));
                final TextView nota = new TextView(activity);
                nota.setText("♪");
                nota.setTextSize(22);
                nota.setTextColor(Color.parseColor("#B3B3B3"));
                nota.setGravity(Gravity.CENTER);
                final GradientDrawable fondo = new GradientDrawable();
                fondo.setColor(Color.parseColor("#272727"));
                fondo.setCornerRadius(8 * d);
                nota.setBackground(fondo);
                fila.addView(nota, new LinearLayout.LayoutParams((int) (52 * d), (int) (52 * d)));
                final TextView t = new TextView(activity);
                t.setText(pistas.get(position).titulo);
                t.setTextColor(Color.WHITE);
                t.setTextSize(16);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding((int) (14 * d), 0, 0, 0);
                fila.addView(t, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                return fila;
            }
        };
        lista.setAdapter(adaptador);
        caja.addView(lista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        lista.setOnItemClickListener((parent, view, position, id) -> {
            ReproductorLocal.reproducir(activity, pistas, position);
            cerrar();
        });
        bTodo.setOnClickListener(v -> {
            ReproductorLocal.reproducir(activity, pistas, 0);
            cerrar();
        });
        bAzar.setOnClickListener(v -> {
            final List<ReproductorLocal.Pista> mezcla = new ArrayList<>(pistas);
            Collections.shuffle(mezcla);
            ReproductorLocal.reproducir(activity, mezcla, 0);
            cerrar();
        });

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

        // Las descargas se leen de la base de datos de NewPipe, fuera del hilo principal.
        carga = Single.fromCallable(() -> {
            final List<ReproductorLocal.Pista> encontradas = new ArrayList<>();
            final Set<String> vistas = new HashSet<>();
            final List<FinishedMission> terminadas = new FinishedMissionStore(activity)
                    .loadFinishedMissions();
            for (final FinishedMission m : terminadas) {
                final StoredFileHelper f = m.storage;
                if (f == null || f.isInvalid() || !f.existsAsFile()) {
                    continue;
                }
                final String tipo = f.getType() == null ? "" : f.getType();
                if (m.kind != 'a' && !tipo.startsWith("audio")) {
                    continue;
                }
                final String uri = f.getUri().toString();
                if (vistas.add(uri)) {
                    encontradas.add(new ReproductorLocal.Pista(f.getUri(),
                            sinExtension(f.getName())));
                }
            }
            return encontradas;
        }).subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(encontradas -> {
                    pistas.clear();
                    pistas.addAll(encontradas);
                    adaptador.notifyDataSetChanged();
                    botones.setVisibility(pistas.isEmpty() ? View.GONE : View.VISIBLE);
                    estado.setText(pistas.isEmpty()
                            ? "Todavía no tienes música descargada. Abre una canción y toca "
                                    + "Descargar (solo audio)."
                            : pistas.size() + " canciones · suenan sin internet");
                }, error -> estado.setText("No se pudo leer tus descargas"));
    }

    private static TextView boton(final AppCompatActivity a, final String s, final float d) {
        final TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        final GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.parseColor("#2A2A2A"));
        fondo.setCornerRadius(24 * d);
        t.setBackground(fondo);
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                (int) (48 * d), 1f);
        lp.setMargins((int) (6 * d), (int) (4 * d), (int) (6 * d), (int) (4 * d));
        t.setLayoutParams(lp);
        return t;
    }
}
