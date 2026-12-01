package org.schabi.newpipe.recomendaciones;

import android.content.Context;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonWriter;

import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * youtube_free: gustos del usuario guardados en un archivo local pequeno (gustos.json).
 * Nunca sale del telefono. Se alimenta de lo que se reproduce.
 */
public final class TasteStore {
    private static final String FILE_NAME = "gustos.json";
    private static final int MAX_SEEN = 400;
    private static final int MAX_LAST = 5;
    private static final int MAX_WORDS = 300;
    private static final int MAX_CHANNELS = 100;
    private static final Set<String> STOP = Set.of(
            "para", "como", "esta", "este", "esto", "unos", "unas", "pero", "con", "los",
            "las", "del", "por", "que", "una", "the", "and", "with", "from", "this", "that",
            "official", "video", "videos", "oficial", "full");

    public final Map<String, Integer> channels = new HashMap<>();
    public final Map<String, Integer> words = new HashMap<>();
    public final LinkedHashSet<String> seen = new LinkedHashSet<>();
    public final List<String> last = new ArrayList<>();

    private TasteStore() { }

    public boolean isEmpty() {
        return channels.isEmpty() && words.isEmpty();
    }

    public static synchronized TasteStore load(final Context context) {
        final TasteStore t = new TasteStore();
        final File f = new File(context.getApplicationContext().getFilesDir(), FILE_NAME);
        if (!f.exists()) {
            return t;
        }
        try (FileInputStream in = new FileInputStream(f)) {
            final JsonObject o = JsonParser.object().from(in);
            readMap(o.getObject("canales"), t.channels);
            readMap(o.getObject("palabras"), t.words);
            for (final Object s : o.getArray("vistos")) {
                t.seen.add(String.valueOf(s));
            }
            for (final Object s : o.getArray("ultimos")) {
                t.last.add(String.valueOf(s));
            }
        } catch (final Exception ignored) {
            // archivo danado: se empieza de cero
        }
        return t;
    }

    public static synchronized void record(final Context context, final StreamInfo info) {
        try {
            final TasteStore t = load(context);
            final String canal = info.getUploaderName();
            if (canal != null && !canal.isEmpty()) {
                t.channels.merge(canal, 1, Integer::sum);
            }
            for (final String w : tokens(info.getName())) {
                t.words.merge(w, 1, Integer::sum);
            }
            final String url = info.getUrl();
            if (url != null) {
                t.seen.remove(url);
                t.seen.add(url);
                while (t.seen.size() > MAX_SEEN) {
                    t.seen.remove(t.seen.iterator().next());
                }
                t.last.remove(url);
                t.last.add(0, url);
                while (t.last.size() > MAX_LAST) {
                    t.last.remove(t.last.size() - 1);
                }
            }
            trim(t.words, MAX_WORDS);
            trim(t.channels, MAX_CHANNELS);
            t.save(context);
        } catch (final Exception ignored) {
            // las recomendaciones nunca deben romper la reproduccion
        }
    }

    // Importa videos ya vistos: cada item es {canal, titulo, url}.
    public static synchronized void registrarVarios(final Context context,
                                                    final List<String[]> vistos) {
        try {
            final TasteStore t = load(context);
            for (final String[] v : vistos) {
                t.aplicar(v[0], v[1], v[2], 1);
            }
            trim(t.words, MAX_WORDS);
            trim(t.channels, MAX_CHANNELS);
            t.save(context);
        } catch (final Exception ignored) {
            // idem
        }
    }

    // "No me interesa": resta peso al canal y a las palabras del titulo.
    public static synchronized void descartar(final Context context, final String canal,
                                              final String titulo, final String url) {
        try {
            final TasteStore t = load(context);
            t.aplicar(canal, titulo, url, -3);
            t.save(context);
        } catch (final Exception ignored) {
            // idem
        }
    }

    private void aplicar(final String canal, final String titulo, final String url,
                         final int peso) {
        if (canal != null && !canal.isEmpty()) {
            channels.merge(canal, peso, Integer::sum);
        }
        for (final String w : tokens(titulo)) {
            words.merge(w, peso > 0 ? 1 : -1, Integer::sum);
        }
        if (url != null) {
            seen.remove(url);
            seen.add(url);
            while (seen.size() > MAX_SEEN) {
                seen.remove(seen.iterator().next());
            }
        }
    }

    public static List<String> tokens(final String text) {
        final List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (final String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() > 3 && !STOP.contains(w)) {
                out.add(w);
            }
        }
        return out;
    }

    public static List<String> top(final Map<String, Integer> map, final int n) {
        final List<Map.Entry<String, Integer>> es = new ArrayList<>(map.entrySet());
        es.sort((a, b) -> b.getValue() - a.getValue());
        final List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, es.size()); i++) {
            out.add(es.get(i).getKey());
        }
        return out;
    }

    private static void trim(final Map<String, Integer> map, final int max) {
        if (map.size() <= max) {
            return;
        }
        map.keySet().retainAll(top(map, max / 2));
    }

    private static void readMap(final JsonObject o, final Map<String, Integer> into) {
        for (final String k : o.keySet()) {
            into.put(k, o.getInt(k, 1));
        }
    }

    private void save(final Context context) throws Exception {
        final JsonObject o = new JsonObject();
        o.put("canales", new JsonObject(new HashMap<String, Object>(channels)));
        o.put("palabras", new JsonObject(new HashMap<String, Object>(words)));
        o.put("vistos", new JsonArray(new ArrayList<Object>(seen)));
        o.put("ultimos", new JsonArray(new ArrayList<Object>(last)));
        final File f = new File(context.getApplicationContext().getFilesDir(), FILE_NAME);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(JsonWriter.string(o).getBytes(StandardCharsets.UTF_8));
        }
    }
}
