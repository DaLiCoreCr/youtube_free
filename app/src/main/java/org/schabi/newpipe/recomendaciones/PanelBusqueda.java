package org.schabi.newpipe.recomendaciones;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.player.helper.PlayerHolder;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * youtube_free: busqueda a pantalla completa pensada para el celular.
 * Arriba siempre quedan visibles: volver, el campo de busqueda y el microfono. Mientras escribes
 * salen las sugerencias de YouTube; con la busqueda salen los resultados en el mismo orden que
 * YouTube. Tocar un resultado lo abre y reproduce (y sigue solo con relacionados, como YouTube);
 * el boton "+" lo agrega a la cola. La pestana "Fiesta" muestra y ordena la cola.
 */
public final class PanelBusqueda {
    public static final int CODIGO_VOZ = 7002;

    private static final int TIPO_VIDEO = 0;
    private static final int TIPO_SUGERENCIA = 1;

    private static View panel;
    private static Disposable accion;
    private static Disposable accionSugerencias;
    private static OnBackPressedCallback atras;
    private static EditText campo;
    private static Runnable buscarAhora;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable pendienteSugerir;
    // Lista de la fiesta mientras no hay nada sonando; "Reproducir" la convierte en la cola real.
    private static final List<StreamInfoItem> FIESTA_LOCAL = new ArrayList<>();

    private PanelBusqueda() { }

    // Fila generica: miniatura + titulo + subtitulo, o una sugerencia de texto.
    private static final class Fila {
        final int tipo;
        final List<Image> imagenes;
        final String titulo;
        final String subtitulo;
        final StreamInfoItem video;

        Fila(final List<Image> imagenes, final String titulo, final String subtitulo,
             final StreamInfoItem video) {
            this.tipo = TIPO_VIDEO;
            this.imagenes = imagenes;
            this.titulo = titulo;
            this.subtitulo = subtitulo;
            this.video = video;
        }

        Fila(final String sugerencia) {
            this.tipo = TIPO_SUGERENCIA;
            this.imagenes = Collections.emptyList();
            this.titulo = sugerencia;
            this.subtitulo = "";
            this.video = null;
        }
    }

    // youtube_free: para el boton "atras" del telefono. true si habia un panel y lo cerro.
    public static boolean cerrarSiAbierta() {
        if (panel == null) {
            return false;
        }
        ocultar();
        return true;
    }

    public static void ocultar() {
        if (accion != null) {
            accion.dispose();
            accion = null;
        }
        if (accionSugerencias != null) {
            accionSugerencias.dispose();
            accionSugerencias = null;
        }
        if (pendienteSugerir != null) {
            HANDLER.removeCallbacks(pendienteSugerir);
            pendienteSugerir = null;
        }
        if (atras != null) {
            atras.remove();
            atras = null;
        }
        if (panel != null) {
            ocultarTeclado(panel);
            if (panel.getParent() instanceof ViewGroup) {
                ((ViewGroup) panel.getParent()).removeView(panel);
            }
        }
        panel = null;
        campo = null;
        buscarAhora = null;
    }

    // Llamado desde MainActivity con el resultado del reconocimiento de voz.
    public static void resultadoVoz(final int codigo, final int resultado, final Intent datos) {
        if (codigo != CODIGO_VOZ || resultado != Activity.RESULT_OK || datos == null
                || campo == null || buscarAhora == null) {
            return;
        }
        final List<String> frases =
                datos.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (frases != null && !frases.isEmpty()) {
            campo.setText(frases.get(0));
            campo.setSelection(campo.getText().length());
            buscarAhora.run();
        }
    }

    public static void mostrar(final AppCompatActivity activity) {
        mostrar(activity, false);
    }

    private static void ocultarTeclado(final View v) {
        final InputMethodManager imm = (InputMethodManager)
                v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
    }

    private static void mostrarTeclado(final View v) {
        final InputMethodManager imm = (InputMethodManager)
                v.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    public static void mostrar(final AppCompatActivity activity, final boolean fiesta) {
        final ViewGroup contenido = activity.findViewById(android.R.id.content);
        if (contenido == null) {
            return;
        }
        ocultar();

        final float d = activity.getResources().getDisplayMetrics().density;
        final int p8 = (int) (8 * d);

        // Pantalla completa. El relleno se ajusta a barras del sistema y teclado.
        final LinearLayout caja = new LinearLayout(activity);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setClickable(true);
        caja.setBackgroundColor(Color.parseColor("#FF0F0F0F"));
        caja.setPadding(p8, p8, p8, p8);
        ViewCompat.setOnApplyWindowInsetsListener(caja, (v, insets) -> {
            final Insets barras = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            final Insets teclado = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(p8 + barras.left, p8 + barras.top, p8 + barras.right,
                    p8 + Math.max(barras.bottom, teclado.bottom));
            return insets;
        });

        // Fila superior: volver, campo de busqueda, microfono.
        final LinearLayout filaEntrada = new LinearLayout(activity);
        filaEntrada.setOrientation(LinearLayout.HORIZONTAL);
        filaEntrada.setGravity(Gravity.CENTER_VERTICAL);

        final TextView volver = iconoBoton(activity, "←", d);
        volver.setOnClickListener(v -> ocultar());
        filaEntrada.addView(volver, new LinearLayout.LayoutParams((int) (48 * d), (int) (48 * d)));

        final EditText entrada = new EditText(activity);
        entrada.setHint("Buscar música o videos");
        entrada.setHintTextColor(Color.parseColor("#888888"));
        entrada.setTextColor(Color.WHITE);
        entrada.setTextSize(17);
        entrada.setSingleLine(true);
        entrada.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        final GradientDrawable fondoEntrada = new GradientDrawable();
        fondoEntrada.setColor(Color.parseColor("#272727"));
        fondoEntrada.setCornerRadius(24 * d);
        entrada.setBackground(fondoEntrada);
        entrada.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), (int) (10 * d));
        final LinearLayout.LayoutParams lpEntrada = new LinearLayout.LayoutParams(0,
                (int) (48 * d), 1f);
        lpEntrada.setMargins((int) (6 * d), 0, (int) (6 * d), 0);
        filaEntrada.addView(entrada, lpEntrada);

        final TextView voz = iconoBoton(activity, "🎤", d);
        voz.setTextSize(22);
        filaEntrada.addView(voz, new LinearLayout.LayoutParams((int) (52 * d), (int) (48 * d)));
        caja.addView(filaEntrada);
        caja.addView(new View(activity), new LinearLayout.LayoutParams(1, (int) (10 * d)));

        // Pestanas Buscar / Fiesta, siempre a la vista.
        final LinearLayout pestanas = new LinearLayout(activity);
        pestanas.setOrientation(LinearLayout.HORIZONTAL);
        final TextView pBuscar = boton(activity, "Buscar", d);
        final TextView pCola = boton(activity, "Fiesta (cola)", d);
        final LinearLayout.LayoutParams lpPestana = new LinearLayout.LayoutParams(0,
                (int) (44 * d), 1f);
        lpPestana.setMargins((int) (4 * d), 0, (int) (4 * d), 0);
        pestanas.addView(pBuscar, lpPestana);
        pestanas.addView(pCola, new LinearLayout.LayoutParams(lpPestana));
        caja.addView(pestanas);

        // Acciones de la cola (solo en la pestana Fiesta); se pueden deslizar de lado.
        final LinearLayout acciones = new LinearLayout(activity);
        acciones.setOrientation(LinearLayout.HORIZONTAL);
        final TextView bMezclar = boton(activity, "Mezclar", d);
        final TextView bAgregar = boton(activity, "+ Agregar", d);
        final TextView bLimpiar = boton(activity, "Limpiar", d);
        final TextView bReproducir = boton(activity, "Reproducir", d);
        acciones.addView(bReproducir);
        acciones.addView(bMezclar);
        acciones.addView(bAgregar);
        acciones.addView(bLimpiar);
        final HorizontalScrollView scrollAcciones = new HorizontalScrollView(activity);
        scrollAcciones.setHorizontalScrollBarEnabled(false);
        scrollAcciones.addView(acciones);
        scrollAcciones.setVisibility(View.GONE);
        caja.addView(scrollAcciones);

        final TextView estado = new TextView(activity);
        estado.setTextColor(Color.parseColor("#AAAAAA"));
        estado.setTextSize(13);
        estado.setPadding((int) (4 * d), p8, 0, p8);
        caja.addView(estado);

        final List<StreamInfoItem> resultados = new ArrayList<>();
        final List<String> sugerencias = new ArrayList<>();
        final List<Fila> filas = new ArrayList<>();
        // 0 = buscar/resultados, 1 = fiesta (cola)
        final boolean[] modoCola = {false};
        final boolean[] verSugerencias = {false};
        final ListView lista = new ListView(activity);
        lista.setDivider(null);
        lista.setSelector(new ColorDrawable(Color.parseColor("#33FFFFFF")));
        lista.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(final AbsListView view, final int scrollState) {
                // al deslizar la lista se baja el teclado para ver todos los resultados
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) {
                    ocultarTeclado(view);
                }
            }

            @Override
            public void onScroll(final AbsListView view, final int first, final int visible,
                                 final int total) {
                // nada
            }
        });

        final BaseAdapter adaptador = new BaseAdapter() {
            @Override
            public int getCount() {
                return filas.size();
            }

            @Override
            public Object getItem(final int position) {
                return filas.get(position);
            }

            @Override
            public long getItemId(final int position) {
                return position;
            }

            @Override
            public View getView(final int position, final View convertView,
                                final ViewGroup parent) {
                final Fila f = filas.get(position);
                final LinearLayout item = new LinearLayout(activity);
                item.setOrientation(LinearLayout.HORIZONTAL);
                item.setGravity(Gravity.CENTER_VERTICAL);

                if (f.tipo == TIPO_SUGERENCIA) {
                    item.setPadding((int) (12 * d), (int) (14 * d), (int) (12 * d),
                            (int) (14 * d));
                    final TextView lupa = new TextView(activity);
                    lupa.setText("🔍");
                    lupa.setTextSize(16);
                    item.addView(lupa);
                    final TextView t = texto(activity, f.titulo, 17, "#FFFFFF", 1);
                    t.setPadding((int) (14 * d), 0, 0, 0);
                    item.addView(t, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    return item;
                }

                item.setPadding((int) (4 * d), (int) (6 * d), 0, (int) (6 * d));
                final ImageView mini = new ImageView(activity);
                mini.setScaleType(ImageView.ScaleType.CENTER_CROP);
                item.addView(mini, new LinearLayout.LayoutParams((int) (128 * d), (int) (72 * d)));
                CoilHelper.INSTANCE.loadThumbnail(mini, f.imagenes);

                final LinearLayout textos = new LinearLayout(activity);
                textos.setOrientation(LinearLayout.VERTICAL);
                textos.setPadding((int) (10 * d), 0, 0, 0);
                textos.addView(texto(activity, f.titulo, 15, "#FFFFFF", 2));
                textos.addView(texto(activity, f.subtitulo, 12, "#AAAAAA", 1));
                item.addView(textos, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (f.video != null) {
                    // Boton "+" grande (48dp) para agregar a la cola sin abrir el video.
                    final TextView mas = iconoBoton(activity, "+", d);
                    mas.setTextSize(26);
                    mas.setFocusable(false);
                    mas.setOnClickListener(v -> {
                        agregarACola(activity, f.video);
                        estado.setText("Agregada a la cola: " + f.video.getName());
                    });
                    item.addView(mas, new LinearLayout.LayoutParams((int) (52 * d),
                            (int) (52 * d)));
                }
                return item;
            }
        };
        lista.setAdapter(adaptador);
        caja.addView(lista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable verCola = () -> {
            modoCola[0] = true;
            verSugerencias[0] = false;
            ocultarTeclado(entrada);
            filaEntrada.setVisibility(View.GONE);
            scrollAcciones.setVisibility(View.VISIBLE);
            filas.clear();
            final PlayQueue cola = PlayerHolder.getInstance().getCurrentQueue();
            final boolean enVivo = cola != null && cola.size() > 0;
            bReproducir.setVisibility(enVivo || FIESTA_LOCAL.isEmpty()
                    ? View.GONE : View.VISIBLE);
            if (enVivo) {
                final int actual = cola.getIndex();
                int i = 0;
                for (final PlayQueueItem q : cola.getStreams()) {
                    filas.add(new Fila(q.getThumbnails(),
                            (i == actual ? "▶ " : "") + q.getTitle(), q.getUploader(), null));
                    i++;
                }
                estado.setText("Fiesta: " + filas.size() + " en la cola. Toca una para "
                        + "reproducirla, subirla o quitarla. Al terminar sigue sola con "
                        + "artistas parecidos.");
            } else {
                for (final StreamInfoItem s : FIESTA_LOCAL) {
                    filas.add(new Fila(s.getThumbnails(), s.getName(), s.getUploaderName(), null));
                }
                estado.setText(filas.isEmpty()
                        ? "Arma tu fiesta: toca + Agregar y busca canciones"
                        : filas.size() + " canciones. Toca Reproducir cuando estés listo");
            }
            pBuscar.setAlpha(0.6f);
            pCola.setAlpha(1f);
            adaptador.notifyDataSetChanged();
        };
        final Runnable verBusqueda = () -> {
            modoCola[0] = false;
            verSugerencias[0] = false;
            filaEntrada.setVisibility(View.VISIBLE);
            scrollAcciones.setVisibility(View.GONE);
            filas.clear();
            for (final StreamInfoItem s : resultados) {
                filas.add(new Fila(s.getThumbnails(), s.getName(), s.getUploaderName(), s));
            }
            if (resultados.isEmpty()) {
                // Sin resultados todavia: se muestran las busquedas recientes.
                final List<String> recientes = leerRecientes(activity);
                for (final String r : recientes) {
                    filas.add(new Fila(r));
                }
                estado.setText(recientes.isEmpty()
                        ? "Escribe o toca 🎤 para buscar. Toca un resultado para reproducirlo, "
                                + "o + para agregarlo a la cola."
                        : "Búsquedas recientes (mantén presionada una para quitarla)");
            } else {
                estado.setText("Toca para reproducir · + para agregar a la cola");
            }
            pBuscar.setAlpha(1f);
            pCola.setAlpha(0.6f);
            adaptador.notifyDataSetChanged();
        };
        pBuscar.setOnClickListener(v -> verBusqueda.run());
        pCola.setOnClickListener(v -> verCola.run());

        lista.setOnItemLongClickListener((parent, view, position, id) -> {
            if (position >= filas.size() || modoCola[0] || verSugerencias[0]
                    || !resultados.isEmpty() || filas.get(position).tipo != TIPO_SUGERENCIA) {
                return false;
            }
            quitarReciente(activity, filas.get(position).titulo);
            filas.remove(position);
            adaptador.notifyDataSetChanged();
            return true;
        });
        lista.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= filas.size()) {
                return;
            }
            final Fila fila = filas.get(position);
            if (fila.tipo == TIPO_SUGERENCIA) {
                entrada.setText(fila.titulo);
                entrada.setSelection(entrada.getText().length());
                buscarAhora.run();
                return;
            }
            if (!modoCola[0]) {
                final StreamInfoItem elegido = fila.video;
                if (elegido == null) {
                    return;
                }
                // Igual que YouTube: abre el video y sigue solo con relacionados.
                ocultar();
                NavigationHelper.openVideoDetailFragment(activity,
                        activity.getSupportFragmentManager(), elegido.getServiceId(),
                        elegido.getUrl(), elegido.getName(), null, false);
                return;
            }
            final PlayQueue cola = PlayerHolder.getInstance().getCurrentQueue();
            if (cola == null || cola.size() == 0) {
                if (position < FIESTA_LOCAL.size()) {
                    new AlertDialog.Builder(activity)
                            .setItems(new CharSequence[]{"Subir", "Bajar", "Quitar"},
                                    (dialogo, cual) -> {
                                        final StreamInfoItem it = FIESTA_LOCAL.get(position);
                                        if (cual == 2) {
                                            FIESTA_LOCAL.remove(position);
                                        } else {
                                            final int destino = position + (cual == 0 ? -1 : 1);
                                            if (destino >= 0 && destino < FIESTA_LOCAL.size()) {
                                                FIESTA_LOCAL.remove(position);
                                                FIESTA_LOCAL.add(destino, it);
                                            }
                                        }
                                        verCola.run();
                                    })
                            .show();
                }
                return;
            }
            new AlertDialog.Builder(activity)
                    .setItems(new CharSequence[]{"Reproducir ahora", "Poner siguiente",
                                    "Subir", "Bajar", "Quitar de la cola"},
                            (dialogo, cual) -> {
                                final int actual = cola.getIndex();
                                if (cual == 0) {
                                    cola.setIndex(position);
                                } else if (cual == 1) {
                                    cola.move(position, position > actual ? actual + 1 : actual);
                                } else if (cual == 2) {
                                    cola.move(position, position - 1);
                                } else if (cual == 3) {
                                    cola.move(position, position + 1);
                                } else {
                                    cola.remove(position);
                                }
                                verCola.run();
                            })
                    .show();
        });

        bAgregar.setOnClickListener(v -> {
            verBusqueda.run();
            entrada.requestFocus();
            mostrarTeclado(entrada);
        });
        bMezclar.setOnClickListener(v -> {
            final PlayQueue cola = PlayerHolder.getInstance().getCurrentQueue();
            if (cola != null && cola.size() > 0) {
                cola.shuffle();
            } else {
                Collections.shuffle(FIESTA_LOCAL);
            }
            verCola.run();
        });
        bLimpiar.setOnClickListener(v -> {
            final PlayQueue cola = PlayerHolder.getInstance().getCurrentQueue();
            if (cola != null && cola.size() > 0) {
                // se deja solo lo que esta sonando
                for (int i = cola.size() - 1; i >= 0; i--) {
                    if (i != cola.getIndex()) {
                        cola.remove(i);
                    }
                }
            } else {
                FIESTA_LOCAL.clear();
            }
            verCola.run();
        });
        bReproducir.setOnClickListener(v -> {
            if (FIESTA_LOCAL.isEmpty()) {
                return;
            }
            NavigationHelper.playOnBackgroundPlayer(activity,
                    new SinglePlayQueue(new ArrayList<>(FIESTA_LOCAL), 0), true);
            FIESTA_LOCAL.clear();
            estado.setText("Arrancando la fiesta…");
        });

        buscarAhora = () -> {
            final String q = entrada.getText().toString().trim();
            if (q.isEmpty()) {
                return;
            }
            if (accionSugerencias != null) {
                accionSugerencias.dispose();
            }
            if (pendienteSugerir != null) {
                HANDLER.removeCallbacks(pendienteSugerir);
            }
            ocultarTeclado(entrada);
            guardarReciente(activity, q);
            estado.setText("Buscando…");
            if (accion != null) {
                accion.dispose();
            }
            accion = ExtractorHelper.searchFor(ServiceHelper.getSelectedServiceId(activity), q,
                            Collections.singletonList("videos"), "")
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(info -> {
                        resultados.clear();
                        for (final InfoItem i : info.getRelatedItems()) {
                            if (i instanceof StreamInfoItem) {
                                resultados.add((StreamInfoItem) i);
                            }
                        }
                        verBusqueda.run();
                        if (resultados.isEmpty()) {
                            estado.setText("Sin resultados");
                        }
                    }, error -> estado.setText("No se pudo buscar. Revisa tu internet."));
        };
        entrada.setOnEditorActionListener((tv, actionId, event) -> {
            buscarAhora.run();
            return true;
        });

        // Sugerencias de YouTube mientras escribes (con una pausa corta para no saturar).
        entrada.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(final CharSequence s, final int a, final int b,
                                          final int c) {
                // nada
            }

            @Override
            public void onTextChanged(final CharSequence s, final int a, final int b,
                                      final int c) {
                // nada
            }

            @Override
            public void afterTextChanged(final Editable e) {
                if (modoCola[0]) {
                    return;
                }
                if (pendienteSugerir != null) {
                    HANDLER.removeCallbacks(pendienteSugerir);
                }
                final String q = e.toString().trim();
                if (q.isEmpty()) {
                    verBusqueda.run();
                    return;
                }
                pendienteSugerir = () -> {
                    if (accionSugerencias != null) {
                        accionSugerencias.dispose();
                    }
                    accionSugerencias = ExtractorHelper
                            .suggestionsFor(ServiceHelper.getSelectedServiceId(activity), q)
                            .subscribeOn(Schedulers.io())
                            .observeOn(AndroidSchedulers.mainThread())
                            .subscribe(lista2 -> {
                                if (modoCola[0]) {
                                    return;
                                }
                                sugerencias.clear();
                                sugerencias.addAll(lista2);
                                verSugerencias[0] = true;
                                filas.clear();
                                for (final String sug : sugerencias) {
                                    filas.add(new Fila(sug));
                                }
                                estado.setText(sugerencias.isEmpty()
                                        ? "Toca el botón de buscar del teclado"
                                        : "Sugerencias de YouTube");
                                adaptador.notifyDataSetChanged();
                                lista.setSelection(0);
                            }, error -> { /* sin sugerencias no pasa nada */ });
                };
                HANDLER.postDelayed(pendienteSugerir, 250);
            }
        });

        voz.setOnClickListener(v -> {
            final Intent intento = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intento.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intento.putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres escuchar?");
            try {
                activity.startActivityForResult(intento, CODIGO_VOZ);
            } catch (final ActivityNotFoundException e) {
                estado.setText("Este teléfono no tiene búsqueda por voz");
            }
        });

        atras = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                ocultar();
            }
        };
        activity.getOnBackPressedDispatcher().addCallback(activity, atras);

        contenido.addView(caja, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panel = caja;
        campo = entrada;
        ViewCompat.requestApplyInsets(caja);
        if (fiesta) {
            verCola.run();
        } else {
            verBusqueda.run();
            entrada.requestFocus();
            entrada.post(() -> mostrarTeclado(entrada));
        }
    }

    private static final String PREFS = "youtube_free_busquedas";
    private static final String CLAVE = "recientes";

    private static List<String> leerRecientes(final Context ctx) {
        final String crudo = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(CLAVE, "");
        final List<String> lista = new ArrayList<>();
        for (final String r : crudo.split("\n")) {
            if (!r.trim().isEmpty()) {
                lista.add(r.trim());
            }
        }
        return lista;
    }

    private static void escribirRecientes(final Context ctx, final List<String> lista) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(CLAVE, TextUtils.join("\n", lista)).apply();
    }

    private static void guardarReciente(final Context ctx, final String q) {
        final List<String> lista = leerRecientes(ctx);
        lista.removeIf(r -> r.equalsIgnoreCase(q));
        lista.add(0, q.replace("\n", " "));
        escribirRecientes(ctx, lista.size() > 10 ? lista.subList(0, 10) : lista);
    }

    private static void quitarReciente(final Context ctx, final String q) {
        final List<String> lista = leerRecientes(ctx);
        lista.removeIf(r -> r.equalsIgnoreCase(q));
        escribirRecientes(ctx, lista);
    }

    private static void agregarACola(final AppCompatActivity activity, final StreamInfoItem s) {
        final PlayQueue viva = PlayerHolder.getInstance().getCurrentQueue();
        if (viva != null && viva.size() > 0) {
            NavigationHelper.enqueueOnPlayer(activity, new SinglePlayQueue(s));
        } else {
            FIESTA_LOCAL.add(s);
        }
    }

    // Boton cuadrado con un simbolo (volver, microfono, mas).
    private static TextView iconoBoton(final Activity ctx, final String simbolo, final float d) {
        final TextView t = new TextView(ctx);
        t.setText(simbolo);
        t.setTextColor(Color.WHITE);
        t.setTextSize(24);
        t.setGravity(Gravity.CENTER);
        t.setClickable(true);
        return t;
    }

    private static TextView boton(final Activity ctx, final String texto, final float d) {
        final TextView t = new TextView(ctx);
        t.setText(texto);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        final GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(Color.parseColor("#272727"));
        fondo.setCornerRadius(22 * d);
        t.setBackground(fondo);
        t.setPadding((int) (16 * d), (int) (10 * d), (int) (16 * d), (int) (10 * d));
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
        t.setLayoutParams(lp);
        return t;
    }

    private static TextView texto(final Activity ctx, final String s, final int sp,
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
