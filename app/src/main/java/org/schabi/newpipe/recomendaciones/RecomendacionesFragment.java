package org.schabi.newpipe.recomendaciones;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.annotation.Nullable;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.ListInfo;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ThemeHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.reactivex.rxjava3.core.Single;

/**
 * youtube_free: pestana "Para ti". Recomienda segun los gustos locales (TasteStore) y muestra
 * una fila de chips (Todo + tus temas) como la web de YouTube. Sin gustos todavia, muestra
 * tendencias sin en vivo ni Shorts.
 */
public class RecomendacionesFragment
        extends BaseListInfoFragment<StreamInfoItem, ListInfo<StreamInfoItem>> {

    private static final int YT = 0;

    private static final String[] GENEROS = {"Pop", "Reggaetón", "Rock", "Baladas", "Salsa",
        "Bachata", "Regional mexicano", "Electrónica", "Hip hop", "Relax"};

    @Nullable
    private String filtro = null;
    private volatile List<StreamInfoItem> ultimaLista = new ArrayList<>();

    // Radio: reproduce toda la lista como cola (al terminar sigue sola con parecidos).
    private void reproducirLista(final boolean aleatorio) {
        final List<StreamInfoItem> l = new ArrayList<>(ultimaLista);
        if (l.isEmpty()) {
            android.widget.Toast.makeText(requireContext(), "Espera a que carguen las canciones",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (aleatorio) {
            Collections.shuffle(l);
        }
        NavigationHelper.playOnBackgroundPlayer(requireContext(), new SinglePlayQueue(l, 0), true);
    }

    @Nullable
    private io.reactivex.rxjava3.disposables.Disposable seguirDisp;

    @Override
    public void onDestroyView() {
        if (seguirDisp != null) {
            seguirDisp.dispose();
            seguirDisp = null;
        }
        super.onDestroyView();
    }

    public static RecomendacionesFragment getInstance() {
        final RecomendacionesFragment f = new RecomendacionesFragment();
        f.setInitialData(YT, "youtube_free://para-ti", "Para ti");
        return f;
    }

    public RecomendacionesFragment() {
        super(UserAction.REQUESTED_KIOSK);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_para_ti, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        cargarSeguirEscuchando(rootView);
        activarDeslizar();
        final View bTodo = rootView.findViewById(R.id.btn_reproducir_todo);
        final View bAzar = rootView.findViewById(R.id.btn_aleatorio);
        if (bTodo != null) {
            bTodo.setOnClickListener(v -> reproducirLista(false));
        }
        if (bAzar != null) {
            bAzar.setOnClickListener(v -> reproducirLista(true));
        }
        final ChipGroup grupo = rootView.findViewById(R.id.chips_gustos);
        if (grupo == null) {
            return;
        }
        final TasteStore taste = TasteStore.load(requireContext());
        final List<String> temas = new ArrayList<>();
        temas.add(null);
        temas.add("Música");
        temas.addAll(TasteStore.top(taste.channels, 3));
        temas.addAll(TasteStore.top(taste.words, 3));
        for (final String g : GENEROS) {
            if (!temas.contains(g)) {
                temas.add(g);
            }
        }
        // Primer chip: la musica descargada (suena sin internet).
        final Chip descargas = (Chip) LayoutInflater.from(requireContext())
                .inflate(R.layout.chip, grupo, false);
        descargas.setText("⬇ Descargas");
        descargas.setCheckable(false);
        estilarChip(descargas);
        descargas.setOnClickListener(v -> PantallaDescargas.mostrar(
                (androidx.appcompat.app.AppCompatActivity) requireActivity()));
        grupo.addView(descargas);
        for (final String tema : temas) {
            final Chip chip = (Chip) LayoutInflater.from(requireContext())
                    .inflate(R.layout.chip, grupo, false);
            chip.setText(tema == null ? "Todo" : tema);
            chip.setCheckable(true);
            estilarChip(chip);
            chip.setChecked(tema == null ? filtro == null : tema.equals(filtro));
            chip.setOnClickListener(v -> {
                filtro = tema;
                startLoading(true);
            });
            grupo.addView(chip);
        }
    }

    // Deslizar una tarjeta: derecha = a la cola, izquierda = "No me interesa".
    private void activarDeslizar() {
        if (itemsList == null) {
            return;
        }
        final float d = getResources().getDisplayMetrics().density;
        final android.graphics.Paint pincel = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        pincel.setColor(android.graphics.Color.WHITE);
        pincel.setTextSize(16 * d);
        new androidx.recyclerview.widget.ItemTouchHelper(
                new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(0,
                        androidx.recyclerview.widget.ItemTouchHelper.LEFT
                                | androidx.recyclerview.widget.ItemTouchHelper.RIGHT) {
                    @Override
                    public boolean onMove(
                            @NonNull final androidx.recyclerview.widget.RecyclerView rv,
                            @NonNull final androidx.recyclerview.widget.RecyclerView.ViewHolder a,
                            @NonNull final androidx.recyclerview.widget.RecyclerView.ViewHolder b) {
                        return false;
                    }

                    private StreamInfoItem itemDe(
                            final androidx.recyclerview.widget.RecyclerView.ViewHolder h) {
                        final int pos = h.getBindingAdapterPosition();
                        final List<InfoItem> todos = infoListAdapter.getItemsList();
                        if (pos < 0 || pos >= todos.size()
                                || !(todos.get(pos) instanceof StreamInfoItem)) {
                            return null;
                        }
                        return (StreamInfoItem) todos.get(pos);
                    }

                    @Override
                    public int getSwipeDirs(
                            @NonNull final androidx.recyclerview.widget.RecyclerView rv,
                            @NonNull final androidx.recyclerview.widget.RecyclerView.ViewHolder h) {
                        return itemDe(h) == null ? 0 : super.getSwipeDirs(rv, h);
                    }

                    @Override
                    public void onSwiped(
                            @NonNull final androidx.recyclerview.widget.RecyclerView.ViewHolder h,
                            final int direccion) {
                        final StreamInfoItem it = itemDe(h);
                        final int pos = h.getBindingAdapterPosition();
                        if (it == null || getContext() == null) {
                            return;
                        }
                        if (direccion == androidx.recyclerview.widget.ItemTouchHelper.RIGHT) {
                            NavigationHelper.enqueueOnPlayer(requireContext(),
                                    new SinglePlayQueue(it));
                            android.widget.Toast.makeText(requireContext(),
                                    "Agregada a la cola", android.widget.Toast.LENGTH_SHORT)
                                    .show();
                            infoListAdapter.notifyItemChanged(pos); // vuelve a su lugar
                        } else {
                            TasteStore.descartar(requireContext(), it.getUploaderName(),
                                    it.getName(), it.getUrl());
                            android.widget.Toast.makeText(requireContext(),
                                    "Listo, te mostraremos menos como esto",
                                    android.widget.Toast.LENGTH_SHORT).show();
                            infoListAdapter.notifyItemChanged(pos);
                            startLoading(true);
                        }
                    }

                    @Override
                    public void onChildDraw(
                            @NonNull final android.graphics.Canvas c,
                            @NonNull final androidx.recyclerview.widget.RecyclerView rv,
                            @NonNull final androidx.recyclerview.widget.RecyclerView.ViewHolder h,
                            final float dX, final float dY, final int estado,
                            final boolean activo) {
                        final View v = h.itemView;
                        if (dX != 0) {
                            final boolean der = dX > 0;
                            pincel.setColor(der ? 0xFF1DB954 : 0xFFB3261E);
                            c.drawRect(der ? v.getLeft() : v.getRight() + dX, v.getTop(),
                                    der ? v.getLeft() + dX : v.getRight(), v.getBottom(), pincel);
                            pincel.setColor(android.graphics.Color.WHITE);
                            final String txt = der ? "+ A la cola" : "No me interesa";
                            final float x = der ? v.getLeft() + 24 * d
                                    : v.getRight() - 24 * d - pincel.measureText(txt);
                            c.drawText(txt, x, v.getTop() + v.getHeight() / 2f, pincel);
                        }
                        super.onChildDraw(c, rv, h, dX, dY, estado, activo);
                    }
                }).attachToRecyclerView(itemsList);
    }

    // "Seguir escuchando": lo ultimo que oiste, a un toque.
    private void cargarSeguirEscuchando(final View rootView) {
        final android.view.ViewGroup cont = rootView.findViewById(R.id.seguir_container);
        if (cont == null) {
            return;
        }
        final Context ctx = requireContext().getApplicationContext();
        seguirDisp = (Single.fromCallable(() -> {
            final List<org.schabi.newpipe.database.history.model.StreamHistoryEntry> h =
                    new HistoryRecordManager(ctx).getStreamHistorySortedById().firstOrError()
                            .blockingGet();
            final Map<String, StreamInfoItem> vistos = new LinkedHashMap<>();
            for (int i = h.size() - 1; i >= 0 && vistos.size() < 10; i--) {
                final StreamInfoItem it = h.get(i).getStreamEntity().toStreamInfoItem();
                vistos.putIfAbsent(it.getUrl(), it);
            }
            return new ArrayList<>(vistos.values());
        }).subscribeOn(io.reactivex.rxjava3.schedulers.Schedulers.io())
                .observeOn(io.reactivex.rxjava3.android.schedulers.AndroidSchedulers.mainThread())
                .subscribe(lista -> {
                    if (lista.isEmpty() || getContext() == null) {
                        return;
                    }
                    pintarSeguir(cont, lista);
                }, e -> { /* sin historial no pasa nada */ }));
    }

    private void pintarSeguir(final android.view.ViewGroup cont,
                              final List<StreamInfoItem> lista) {
        final Context c = requireContext();
        final float d = c.getResources().getDisplayMetrics().density;
        final boolean claro = ThemeHelper.isLightThemeSelected(c);
        final int colorTexto = claro ? 0xFF0F0F0F : 0xFFFFFFFF;
        cont.removeAllViews();

        final android.widget.TextView titulo = new android.widget.TextView(c);
        titulo.setText("Seguir escuchando");
        titulo.setTextSize(20);
        titulo.setTypeface(null, android.graphics.Typeface.BOLD);
        titulo.setTextColor(colorTexto);
        titulo.setPadding((int) (16 * d), (int) (12 * d), 0, (int) (8 * d));
        cont.addView(titulo);

        final android.widget.LinearLayout fila = new android.widget.LinearLayout(c);
        fila.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        fila.setPadding((int) (12 * d), 0, (int) (12 * d), (int) (4 * d));
        for (final StreamInfoItem s : lista) {
            final android.widget.LinearLayout tarjeta = new android.widget.LinearLayout(c);
            tarjeta.setOrientation(android.widget.LinearLayout.VERTICAL);
            tarjeta.setPadding((int) (4 * d), 0, (int) (4 * d), 0);
            final android.widget.ImageView img = new android.widget.ImageView(c);
            img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            img.setBackgroundResource(R.drawable.bg_thumb_redondeado);
            img.setClipToOutline(true);
            tarjeta.addView(img, new android.widget.LinearLayout.LayoutParams(
                    (int) (136 * d), (int) (136 * d)));
            org.schabi.newpipe.util.image.CoilHelper.INSTANCE.loadThumbnail(img,
                    s.getThumbnails());
            final android.widget.TextView t = new android.widget.TextView(c);
            t.setText(s.getName());
            t.setTextColor(colorTexto);
            t.setTextSize(13);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setWidth((int) (136 * d));
            t.setPadding(0, (int) (6 * d), 0, 0);
            tarjeta.addView(t);
            tarjeta.setOnClickListener(v -> NavigationHelper.openVideoDetailFragment(c,
                    getFM(), s.getServiceId(), s.getUrl(), s.getName(),
                    null, false));
            fila.addView(tarjeta);
        }
        final android.widget.HorizontalScrollView sv = new android.widget.HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.addView(fila);
        cont.addView(sv);
        cont.setVisibility(View.VISIBLE);
    }

    private void estilarChip(final Chip chip) {
        final boolean claro = ThemeHelper.isLightThemeSelected(requireContext());
        final int fondoOff = claro ? 0xFFF2F2F2 : 0xFF272727;
        final int textoOff = claro ? 0xFF0F0F0F : 0xFFFFFFFF;
        final int fondoOn = claro ? 0xFF0F0F0F : 0xFFFFFFFF;
        final int textoOn = claro ? 0xFFFFFFFF : 0xFF0F0F0F;
        final int[][] estados = {{android.R.attr.state_checked}, {}};
        chip.setChipBackgroundColor(new ColorStateList(estados, new int[]{fondoOn, fondoOff}));
        chip.setTextColor(new ColorStateList(estados, new int[]{textoOn, textoOff}));
        chip.setChipStrokeWidth(0f);
        chip.setCheckedIconVisible(false);
        chip.setChipCornerRadius(40f);
    }

    @Override
    protected Single<ListInfo<StreamInfoItem>> loadResult(final boolean forceLoad) {
        final Context ctx = requireContext().getApplicationContext();
        final String f = filtro;
        return Single.fromCallable(() -> {
            final ListInfo<StreamInfoItem> info = new ListInfo<StreamInfoItem>(YT,
                    new ListLinkHandler("youtube_free://para-ti", "youtube_free://para-ti",
                            "para-ti", Collections.emptyList(), ""), "Para ti") { };
            final List<StreamInfoItem> armada = armar(ctx, f);
            ultimaLista = new ArrayList<>(armada);
            info.setRelatedItems(armada);
            return info;
        });
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<StreamInfoItem>> loadMoreItemsLogic() {
        return Single.just(ListExtractor.InfoItemsPage.emptyPage());
    }

    private static List<StreamInfoItem> armar(final Context ctx, @Nullable final String filtro)
            throws Exception {
        TasteStore taste = TasteStore.load(ctx);
        if (taste.isEmpty()) {
            importarHistorial(ctx);
            taste = TasteStore.load(ctx);
        }
        final Map<String, StreamInfoItem> candidatos = new LinkedHashMap<>();

        if (filtro != null) {
            final boolean esGenero = java.util.Arrays.asList(GENEROS).contains(filtro);
            agregar(candidatos, ExtractorHelper.searchFor(YT,
                    esGenero ? filtro + " mix canciones" : filtro,
                    Collections.singletonList("videos"), "").blockingGet().getRelatedItems(),
                    taste);
            return new ArrayList<>(candidatos.values());
        }

        if (taste.isEmpty()) {
            // youtube_free: el inicio es musica
            final String[] base = {"musica mix", "musica en espanol", "top canciones"};
            for (final String q : base) {
                try {
                    agregar(candidatos, ExtractorHelper.searchFor(YT, q,
                            Collections.singletonList("videos"), "")
                            .blockingGet().getRelatedItems(), taste);
                } catch (final Exception ignored) {
                    // idem
                }
            }
            return new ArrayList<>(candidatos.values());
        }

        for (final String url : taste.last.subList(0, Math.min(3, taste.last.size()))) {
            try {
                agregar(candidatos, ExtractorHelper.getStreamInfo(YT, url, false)
                        .blockingGet().getRelatedItems(), taste);
            } catch (final Exception ignored) {
                // un video que falla no debe tumbar la lista
            }
        }

        final List<String> consultas = new ArrayList<>(TasteStore.top(taste.channels, 2));
        final List<String> palabras = TasteStore.top(taste.words, 2);
        if (!palabras.isEmpty()) {
            consultas.add(String.join(" ", palabras) + " musica");
        }
        consultas.add("musica nueva");
        for (final String q : consultas) {
            try {
                agregar(candidatos, ExtractorHelper.searchFor(YT, q,
                        Collections.singletonList("videos"), "")
                        .blockingGet().getRelatedItems(), taste);
            } catch (final Exception ignored) {
                // idem
            }
        }

        final List<StreamInfoItem> lista = new ArrayList<>(candidatos.values());
        final Map<StreamInfoItem, Integer> puntos = new LinkedHashMap<>();
        for (final StreamInfoItem it : lista) {
            int p = 0;
            final Integer c = taste.channels.get(it.getUploaderName());
            if (c != null) {
                p += 3 * c;
            }
            for (final String w : TasteStore.tokens(it.getName())) {
                final Integer n = taste.words.get(w);
                if (n != null) {
                    p += n;
                }
            }
            puntos.put(it, p);
        }
        lista.sort((a, b) -> puntos.get(b) - puntos.get(a));
        return lista.size() > 60 ? new ArrayList<>(lista.subList(0, 60)) : lista;
    }

    // Primera vez: aprende de lo que ya viste en el historial de la app.
    private static void importarHistorial(final Context ctx) {
        try {
            final List<StreamStatisticsEntry> historial =
                    new HistoryRecordManager(ctx).getStreamStatistics().firstOrError()
                            .blockingGet();
            final List<String[]> vistos = new ArrayList<>();
            for (final StreamStatisticsEntry e : historial) {
                if (vistos.size() >= 150) {
                    break;
                }
                vistos.add(new String[]{e.getStreamEntity().getUploader(),
                        e.getStreamEntity().getTitle(), e.getStreamEntity().getUrl()});
            }
            TasteStore.registrarVarios(ctx, vistos);
        } catch (final Exception ignored) {
            // sin historial no pasa nada
        }
    }

    @Override
    protected void showInfoItemDialog(final StreamInfoItem item) {
        final Context ctx = requireContext();
        new AlertDialog.Builder(ctx)
                .setTitle(item.getName())
                .setItems(new CharSequence[]{"Agregar a la cola", "Reproducir solo audio",
                        "No me interesa", "Más opciones"}, (dialog, which) -> {
                            if (which == 0) {
                                NavigationHelper.enqueueOnPlayer(ctx, new SinglePlayQueue(item));
                            } else if (which == 1) {
                                NavigationHelper.playOnBackgroundPlayer(ctx,
                                        new SinglePlayQueue(item), true);
                            } else if (which == 2) {
                                TasteStore.descartar(ctx, item.getUploaderName(), item.getName(),
                                        item.getUrl());
                                startLoading(true);
                            } else {
                                super.showInfoItemDialog(item);
                            }
                        })
                .show();
    }

    private static void agregar(final Map<String, StreamInfoItem> destino,
                                final List<? extends InfoItem> items, final TasteStore taste) {
        for (final InfoItem i : items) {
            if (!(i instanceof StreamInfoItem)) {
                continue;
            }
            final StreamInfoItem s = (StreamInfoItem) i;
            final boolean envivo = s.getStreamType() == StreamType.LIVE_STREAM
                    || s.getStreamType() == StreamType.AUDIO_LIVE_STREAM;
            final boolean corto = s.getDuration() >= 1 && s.getDuration() <= 60;
            final Integer peso = taste.channels.get(s.getUploaderName());
            if (envivo || corto || taste.seen.contains(s.getUrl())
                    || (peso != null && peso <= -3)) {
                continue;
            }
            destino.putIfAbsent(s.getUrl(), s);
        }
    }
}
