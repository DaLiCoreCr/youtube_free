package org.schabi.newpipe.recomendaciones;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;

import java.io.File;

/**
 * youtube_free: crea sola la carpeta de descargas (Musica/Play Music Free y
 * Peliculas/Play Music Free) y la deja configurada, sin que haya que elegir carpetas.
 * Si Android todavia no dio permiso, usa la carpeta privada de la app para que las
 * descargas funcionen igual, y pide el permiso una vez para pasar a la carpeta publica.
 */
public final class CarpetaDescargas {
    private static final String NOMBRE = "Play Music Free";
    private static boolean preguntado = false;

    private CarpetaDescargas() { }

    // Hay permiso para escribir en la carpeta publica (Musica).
    public static boolean permisoListo(final Context ctx) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static File dirPublico(final String tipo) {
        return new File(Environment.getExternalStoragePublicDirectory(tipo), NOMBRE);
    }

    private static File dirPrivado(final Context ctx, final String tipo) {
        final File base = ctx.getExternalFilesDir(tipo);
        return new File(base == null ? ctx.getFilesDir() : base, NOMBRE);
    }

    private static String comoClave(final File dir) {
        return dir.toURI().toString();
    }

    // Crea las carpetas y las deja como destino de descargas de audio y video.
    public static void preparar(final Context ctx) {
        final boolean publico = permisoListo(ctx);
        aplicar(ctx, R.string.download_path_audio_key, Environment.DIRECTORY_MUSIC, publico);
        aplicar(ctx, R.string.download_path_video_key, Environment.DIRECTORY_MOVIES, publico);
    }

    private static void aplicar(final Context ctx, final int clave, final String tipo,
                                final boolean publico) {
        final File destino = publico ? dirPublico(tipo) : dirPrivado(ctx, tipo);
        if (!destino.exists() && !destino.mkdirs()) {
            return; // no se pudo crear; se deja como esta
        }
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        final String actual = prefs.getString(ctx.getString(clave), "");
        final boolean vacio = actual == null || actual.isEmpty();
        final boolean viejo = !vacio && (actual.startsWith("content:")
                || actual.contains("/NewPipe"));
        final boolean eraPrivada = !vacio && actual.equals(comoClave(dirPrivado(ctx, tipo)));
        if (vacio || viejo || (publico && eraPrivada)) {
            prefs.edit().putString(ctx.getString(clave), comoClave(destino)).apply();
        }
    }

    // Pide el permiso una vez por apertura de la app, con una explicacion clara.
    public static void pedirPermisoSiHaceFalta(final Activity activity) {
        if (preguntado || permisoListo(activity) || esTv(activity)) {
            return; // en la TV no hay pantalla de permisos: se usa la carpeta privada de la app
        }
        preguntado = true;
        new AlertDialog.Builder(activity)
                .setTitle("Carpeta para tu música")
                .setMessage("Voy a guardar tus descargas en la carpeta \"Música/" + NOMBRE
                        + "\" de tu teléfono. Para crearla, Android necesita que permitas el "
                        + "acceso a archivos para esta app. Es un solo toque.")
                .setPositiveButton("Dar permiso", (d, w) -> abrirPermiso(activity))
                .setNegativeButton("Ahora no", null)
                .show();
    }

    // Android TV / Google TV: no tiene las pantallas de permisos de archivos.
    public static boolean esTv(final Context ctx) {
        final android.app.UiModeManager um = (android.app.UiModeManager)
                ctx.getSystemService(Context.UI_MODE_SERVICE);
        return (um != null && um.getCurrentModeType()
                == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION)
                || ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    private static void abrirPermiso(final Activity activity) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    activity.startActivity(new Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:" + activity.getPackageName())));
                } catch (final Exception e) {
                    activity.startActivity(new Intent(
                            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                }
            } else {
                ActivityCompat.requestPermissions(activity,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7003);
            }
        } catch (final Exception e) {
            // Sin pantalla de permisos en este aparato: se sigue con la carpeta privada.
            android.widget.Toast.makeText(activity,
                    "Este aparato no permite dar ese permiso; se usa la carpeta de la app.",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
