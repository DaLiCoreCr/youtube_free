package org.schabi.newpipe.recomendaciones;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.util.ExtractorHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * youtube_free: decide que videos se ofrecen "a continuacion" (lista de relacionados y
 * reproduccion automatica).
 * Boton marcado: videos aleatorios segun los gustos. Boton desmarcado: solo videos del mismo
 * artista (canal) que se esta viendo.
 */
public final class ModoRelacionados {
    private static final String KEY = "mezclar_gustos";
    private static final long VIGENCIA_POOL_MS = 10 * 60 * 1000L;
    private static final int MAX_RESULTADOS = 40;

    private static List<StreamInfoItem> pool;
    private static long poolHora;
    private static final Map<String, List<InfoItem>> CACHE =
            new LinkedHashMap<String, List<InfoItem>>() {
                @Override
                protected boolean removeEldestEntry(final Map.Entry<String, List<InfoItem>> e) {
                    return size() > 30;
                }
            };

    private ModoRelacionados() { }

    public static boolean mezclar(final Context ctx) {
        return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(KEY, true);
    }

    public static void setMezclar(final Context ctx, final boolean valor) {
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putBoolean(KEY, valor).apply();
    }

    // Calcula la lista segun el modo actual. Hace red: llamar fuera del hilo principal.
    // Si algo falla devuelve los relacionados originales.
    public static synchronized List<InfoItem> calcular(final Context ctx, final String url,
                                                       @Nullable final String artista,
                                                       @Nullable final String artistaUrl,
                                                       final List<InfoItem> originales) {
        final boolean mezclar = mezclar(ctx);
        final String clave = (mezclar ? "m|" : "a|") + url;
        final List<InfoItem> guardada = CACHE.get(clave);
        if (guardada != null) {
            return guardada;
        }
        List<InfoItem> res = null;
        try {
            res = mezclar ? aleatorios(ctx, url) : delArtista(url, artista, artistaUrl);
        } catch (final Exception ignored) {
            // las recomendaciones nunca deben romper la reproduccion
        }
        if (res == null || res.isEmpty()) {
            return originales;
        }
        CACHE.put(clave, res);
        return res;
    }

    private static List<InfoItem> aleatorios(final Context ctx, final String url)
            throws Exception {
        if (pool == null || System.currentTimeMillis() - poolHora > VIGENCIA_POOL_MS) {
            pool = RecomendacionesFragment.armar(ctx.getApplicationContext(), null);
            poolHora = System.currentTimeMillis();
        }
        final List<InfoItem> out = new ArrayList<>();
        for (final StreamInfoItem s : pool) {
            if (!s.getUrl().equals(url)) {
                out.add(s);
            }
        }
        Collections.shuffle(out);
        return out.size() > MAX_RESULTADOS ? new ArrayList<>(out.subList(0, MAX_RESULTADOS)) : out;
    }

    private static List<InfoItem> delArtista(final String url, @Nullable final String artista,
                                             @Nullable final String artistaUrl) throws Exception {
        if (artista == null || artista.isEmpty()) {
            return null;
        }
        final List<? extends InfoItem> encontrados = ExtractorHelper.searchFor(0, artista,
                Collections.singletonList("videos"), "").blockingGet().getRelatedItems();
        final String clave = normalizar(artista);
        final List<InfoItem> mismoCanal = new ArrayList<>();
        final List<InfoItem> porTitulo = new ArrayList<>();
        for (final InfoItem i : encontrados) {
            if (!(i instanceof StreamInfoItem) || i.getUrl().equals(url)) {
                continue;
            }
            final StreamInfoItem s = (StreamInfoItem) i;
            if (artistaUrl != null && artistaUrl.equals(s.getUploaderUrl())
                    || normalizar(s.getUploaderName()).equals(clave)) {
                mismoCanal.add(s);
            } else if (clave.length() >= 3 && normalizar(s.getName()).contains(clave)) {
                porTitulo.add(s);
            }
        }
        // primero los del canal; los que solo nombran al artista en el titulo van despues
        mismoCanal.addAll(porTitulo);
        return mismoCanal;
    }

    private static String normalizar(@Nullable final String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.ROOT)
                .replace("vevo", "").replace("official", "").replace("oficial", "")
                .replace("topic", "").replaceAll("[^\\p{L}\\p{N}]+", "");
    }
}
