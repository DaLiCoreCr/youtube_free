package org.schabi.newpipe.recomendaciones;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.ExoPlayer;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.helper.PlayerHolder;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.util.List;

/**
 * youtube_free: lo que suena ahora, sea por internet (reproductor de NewPipe) o descargado
 * (ReproductorLocal). El mini reproductor y "Ahora suena" lo usan sin saber cual es.
 */
public final class Fuente {
    public final String clave;
    public final String titulo;
    public final String artista;
    @Nullable
    public final List<Image> imagenes; // null = cancion descargada (sin imagen)
    public final boolean local;
    private final ExoPlayer exo;
    @Nullable
    private final Player enLinea;

    private Fuente(final String clave, final String titulo, final String artista,
                   @Nullable final List<Image> imagenes, final boolean local,
                   final ExoPlayer exo, @Nullable final Player enLinea) {
        this.clave = clave;
        this.titulo = titulo;
        this.artista = artista;
        this.imagenes = imagenes;
        this.local = local;
        this.exo = exo;
        this.enLinea = enLinea;
    }

    // La fuente activa ahora, o null si no hay nada cargado.
    @Nullable
    public static Fuente actual() {
        final ExoPlayer le = ReproductorLocal.exo();
        final String tituloLocal = ReproductorLocal.tituloActual();
        final Player p = PlayerHolder.getInstance().getPlayerOrNull();
        final PlayQueueItem it = p == null || p.exoPlayerIsNull() ? null : p.getCurrentItem();

        final boolean hayLocal = le != null && tituloLocal != null;
        final boolean hayLinea = it != null;
        if (hayLocal && hayLinea && le.getPlayWhenReady() && p.getPlayWhenReady()) {
            le.pause(); // si empezo algo por internet, se pausa lo descargado
        }
        final boolean usarLocal = hayLocal
                && (!hayLinea || le.getPlayWhenReady() || !p.getPlayWhenReady());
        if (usarLocal) {
            return new Fuente(ReproductorLocal.claveActual(), tituloLocal,
                    "Música descargada", null, true, le, null);
        }
        if (hayLinea) {
            return new Fuente(it.getUrl(), it.getTitle(), it.getUploader(), it.getThumbnails(),
                    false, p.getExoPlayer(), p);
        }
        return null;
    }

    // Pone la caratula; las canciones descargadas muestran una nota musical.
    public void cargarImagen(final android.widget.ImageView iv) {
        if (imagenes == null) {
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            iv.setColorFilter(android.graphics.Color.parseColor("#B3B3B3"));
            iv.setPadding(iv.getWidth() / 5, iv.getHeight() / 5, iv.getWidth() / 5,
                    iv.getHeight() / 5);
            iv.setImageResource(org.schabi.newpipe.R.drawable.ic_music_note);
        } else {
            iv.clearColorFilter();
            iv.setPadding(0, 0, 0, 0);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            org.schabi.newpipe.util.image.CoilHelper.INSTANCE.loadThumbnail(iv, imagenes);
        }
    }

    public boolean sonando() {
        return exo.getPlayWhenReady();
    }

    public long posicion() {
        return exo.getCurrentPosition();
    }

    public long duracion() {
        return exo.getDuration();
    }

    public void buscar(final long ms) {
        exo.seekTo(ms);
    }

    public void pausaPlay() {
        if (enLinea != null) {
            enLinea.playPause();
        } else if (exo.getPlayWhenReady()) {
            exo.pause();
        } else {
            exo.play();
        }
    }

    public void siguiente() {
        if (enLinea != null) {
            enLinea.playNext();
        } else {
            exo.seekToNextMediaItem();
        }
    }

    public void anterior() {
        if (enLinea != null) {
            enLinea.playPrevious();
        } else {
            exo.seekToPreviousMediaItem();
        }
    }

    public void pausar() {
        exo.pause();
    }

    // Detiene por completo lo que suena y quita la notificacion.
    public void cerrar(final android.content.Context ctx) {
        exo.pause();
        if (enLinea != null) {
            PlayerHolder.getInstance().stopService();
        } else {
            ReproductorLocal.detener(ctx);
        }
    }
}
