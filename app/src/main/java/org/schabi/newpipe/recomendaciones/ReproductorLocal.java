package org.schabi.newpipe.recomendaciones;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.MediaMetadata;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;

import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.R;

import java.util.ArrayList;
import java.util.List;

/**
 * youtube_free: reproductor de la musica descargada. Servicio en primer plano con su propio
 * ExoPlayer, sesion de medios y notificacion (anterior, pausa/play, siguiente), asi sigue sonando
 * con la pantalla apagada y sin internet.
 */
public final class ReproductorLocal extends Service {
    private static final String ACCION_PLAY = "yf.local.PLAY";
    private static final String ACCION_PAUSA = "yf.local.PAUSA";
    private static final String ACCION_SIGUIENTE = "yf.local.SIGUIENTE";
    private static final String ACCION_ANTERIOR = "yf.local.ANTERIOR";
    private static final String ACCION_CERRAR = "yf.local.CERRAR";
    private static final String CANAL = "youtube_free_local";
    private static final int ID_NOTIF = 7101;

    // Una cancion descargada.
    public static final class Pista {
        public final Uri uri;
        public final String titulo;

        public Pista(final Uri uri, final String titulo) {
            this.uri = uri;
            this.titulo = titulo;
        }
    }

    // Estado compartido con la interfaz (todo en el hilo principal).
    private static ExoPlayer exo;
    private static List<Pista> pendientes = new ArrayList<>();
    private static int indicePendiente;

    private MediaSessionCompat sesion;

    // Reproductor activo, o null si no hay nada cargado.
    @Nullable
    public static ExoPlayer exo() {
        return exo;
    }

    // Titulo de la cancion actual, o null.
    @Nullable
    public static String tituloActual() {
        if (exo == null || exo.getCurrentMediaItem() == null) {
            return null;
        }
        final CharSequence t = exo.getCurrentMediaItem().mediaMetadata.title;
        return t == null ? null : t.toString();
    }

    @Nullable
    public static String claveActual() {
        if (exo == null || exo.getCurrentMediaItem() == null) {
            return null;
        }
        return exo.getCurrentMediaItem().mediaId;
    }

    // Empieza a sonar la lista desde la posicion indicada.
    public static void reproducir(final Context ctx, final List<Pista> lista, final int indice) {
        if (lista.isEmpty()) {
            return;
        }
        pendientes = new ArrayList<>(lista);
        indicePendiente = Math.max(0, Math.min(indice, lista.size() - 1));
        try {
            ContextCompat.startForegroundService(ctx, new Intent(ctx, ReproductorLocal.class)
                    .setAction(ACCION_PLAY));
        } catch (final RuntimeException e) {
            android.widget.Toast.makeText(ctx, "No se pudo iniciar la música: " + e.getMessage(),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    public static void detener(final Context ctx) {
        try {
            ctx.startService(new Intent(ctx, ReproductorLocal.class).setAction(ACCION_CERRAR));
        } catch (final RuntimeException e) {
            // si no se pudo, no hay nada que cerrar
        }
    }

    @Nullable
    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        final NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CANAL, "Música descargada",
                    NotificationManager.IMPORTANCE_LOW));
        }
        exo = new ExoPlayer.Builder(this).build();
        exo.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true);
        exo.setHandleAudioBecomingNoisy(true);
        exo.setRepeatMode(Player.REPEAT_MODE_ALL);

        sesion = new MediaSessionCompat(this, "youtube_free_local");
        sesion.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                exo.play();
            }

            @Override
            public void onPause() {
                exo.pause();
            }

            @Override
            public void onSkipToNext() {
                exo.seekToNextMediaItem();
            }

            @Override
            public void onSkipToPrevious() {
                exo.seekToPreviousMediaItem();
            }

            @Override
            public void onSeekTo(final long pos) {
                exo.seekTo(pos);
            }
        });
        sesion.setActive(true);

        exo.addListener(new Player.Listener() {
            @Override
            public void onEvents(final Player player, final Player.Events events) {
                actualizar();
            }
        });
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        final String accion = intent == null ? null : intent.getAction();
        if (ACCION_PLAY.equals(accion)) {
            final List<MediaItem> items = new ArrayList<>();
            for (final Pista p : pendientes) {
                items.add(new MediaItem.Builder().setUri(p.uri).setMediaId(p.uri.toString())
                        .setMediaMetadata(new MediaMetadata.Builder().setTitle(p.titulo).build())
                        .build());
            }
            // Antes de arrancar, se pausa lo que sonaba por internet.
            final org.schabi.newpipe.player.Player np =
                    org.schabi.newpipe.player.helper.PlayerHolder.getInstance().getPlayerOrNull();
            if (np != null && !np.exoPlayerIsNull()) {
                np.getExoPlayer().pause();
            }
            exo.setMediaItems(items, indicePendiente, 0);
            exo.prepare();
            exo.play();
        } else if (ACCION_PAUSA.equals(accion)) {
            if (exo.isPlaying()) {
                exo.pause();
            } else {
                exo.play();
            }
        } else if (ACCION_SIGUIENTE.equals(accion)) {
            exo.seekToNextMediaItem();
        } else if (ACCION_ANTERIOR.equals(accion)) {
            exo.seekToPreviousMediaItem();
        } else if (ACCION_CERRAR.equals(accion)) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            ServiceCompat.startForeground(this, ID_NOTIF, notificacion(),
                    Build.VERSION.SDK_INT >= 29
                            ? android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                            : 0);
        } catch (final RuntimeException e) {
            // Sin notificacion (por ejemplo en algunas TV) la musica sigue sonando igual.
        }
        return START_NOT_STICKY;
    }

    private PendingIntent accion(final String a, final int codigo) {
        return PendingIntent.getService(this, codigo,
                new Intent(this, ReproductorLocal.class).setAction(a),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification notificacion() {
        final String titulo = tituloActual();
        final boolean suena = exo != null && exo.getPlayWhenReady();
        final PendingIntent abrir = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_music_note)
                .setContentTitle(titulo == null ? "Música descargada" : titulo)
                .setContentText("Sin conexión")
                .setContentIntent(abrir)
                .setOnlyAlertOnce(true)
                .setOngoing(suena)
                .setDeleteIntent(accion(ACCION_CERRAR, 5))
                .addAction(R.drawable.ic_previous, "Anterior", accion(ACCION_ANTERIOR, 1))
                .addAction(suena ? R.drawable.ic_pause : R.drawable.ic_play_arrow,
                        suena ? "Pausa" : "Reproducir", accion(ACCION_PAUSA, 2))
                .addAction(R.drawable.ic_next, "Siguiente", accion(ACCION_SIGUIENTE, 3))
                .addAction(R.drawable.ic_close, "Cerrar", accion(ACCION_CERRAR, 4))
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(sesion.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build();
    }

    private void actualizar() {
        if (exo == null) {
            return;
        }
        final String titulo = tituloActual();
        sesion.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, titulo == null ? "" : titulo)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, Math.max(0, exo.getDuration()))
                .build());
        sesion.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                        | PlaybackStateCompat.ACTION_PLAY_PAUSE
                        | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                        | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackStateCompat.ACTION_SEEK_TO)
                .setState(exo.getPlayWhenReady() ? PlaybackStateCompat.STATE_PLAYING
                        : PlaybackStateCompat.STATE_PAUSED, exo.getCurrentPosition(), 1f)
                .build());
        try {
            getSystemService(NotificationManager.class).notify(ID_NOTIF, notificacion());
        } catch (final RuntimeException e) {
            // sin notificacion, la musica sigue
        }
    }

    @Override
    public void onDestroy() {
        if (sesion != null) {
            sesion.release();
        }
        if (exo != null) {
            exo.release();
            exo = null;
        }
        super.onDestroy();
    }
}
