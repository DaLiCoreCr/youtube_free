package org.schabi.newpipe.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

import java.util.ArrayList;
import java.util.List;

/**
 * youtube_free: guarda la cola de reproduccion (items, indice, posicion y tipo de reproductor)
 * para poder retomarla al volver a abrir la app.
 */
public final class QueueStore {
    private static final String KEY = "youtube_free_saved_queue";
    private static final int MAX_ITEMS = 200;

    private QueueStore() { }

    public static final class Saved {
        public final PlayQueue queue;
        public final long positionMs;
        public final boolean audioOnly;
        public final String title;

        Saved(final PlayQueue queue, final long positionMs, final boolean audioOnly,
              final String title) {
            this.queue = queue;
            this.positionMs = positionMs;
            this.audioOnly = audioOnly;
            this.title = title;
        }
    }

    private static SharedPreferences prefs(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static void save(@NonNull final Context context, @Nullable final PlayQueue queue,
                            final long positionMs, final boolean audioOnly) {
        try {
            if (queue == null || queue.isEmpty()) {
                return;
            }
            final List<PlayQueueItem> streams = queue.getStreams();
            final int index = queue.getIndex();
            // Guardamos una ventana alrededor del item actual para no crecer sin limite.
            final int from = Math.max(0, Math.min(index, streams.size() - MAX_ITEMS));
            final int to = Math.min(streams.size(), from + MAX_ITEMS);

            final JSONArray items = new JSONArray();
            for (int i = from; i < to; i++) {
                final PlayQueueItem it = streams.get(i);
                final JSONObject o = new JSONObject();
                o.put("t", it.getTitle());
                o.put("u", it.getUrl());
                o.put("s", it.getServiceId());
                o.put("d", it.getDuration());
                o.put("up", it.getUploader());
                o.put("uu", it.getUploaderUrl());
                o.put("st", it.getStreamType().name());
                items.put(o);
            }
            final JSONObject root = new JSONObject();
            root.put("items", items);
            root.put("index", index - from);
            root.put("pos", Math.max(0, positionMs));
            root.put("audio", audioOnly);
            prefs(context).edit().putString(KEY, root.toString()).apply();
        } catch (final Exception ignored) {
            // no es critico: simplemente no se guarda
        }
    }

    @Nullable
    public static Saved load(@NonNull final Context context) {
        try {
            final String raw = prefs(context).getString(KEY, null);
            if (raw == null) {
                return null;
            }
            final JSONObject root = new JSONObject(raw);
            final JSONArray arr = root.getJSONArray("items");
            if (arr.length() == 0) {
                return null;
            }
            final List<StreamInfoItem> items = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                final JSONObject o = arr.getJSONObject(i);
                final StreamInfoItem item = new StreamInfoItem(o.getInt("s"), o.getString("u"),
                        o.getString("t"), StreamType.valueOf(o.getString("st")));
                item.setDuration(o.optLong("d", 0));
                item.setUploaderName(o.optString("up", ""));
                item.setUploaderUrl(o.optString("uu", null));
                items.add(item);
            }
            final int index = Math.max(0, Math.min(root.optInt("index", 0), items.size() - 1));
            final long pos = root.optLong("pos", 0);
            final PlayQueue queue = new SinglePlayQueue(items, index);
            if (pos > 0) {
                queue.setRecovery(index, pos);
            }
            return new Saved(queue, pos, root.optBoolean("audio", false),
                    items.get(index).getName());
        } catch (final Exception e) {
            return null;
        }
    }

    public static void clear(@NonNull final Context context) {
        prefs(context).edit().remove(KEY).apply();
    }
}
