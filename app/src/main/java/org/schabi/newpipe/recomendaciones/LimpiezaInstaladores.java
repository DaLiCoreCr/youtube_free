package org.schabi.newpipe.recomendaciones;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.os.Environment;

import androidx.appcompat.app.AlertDialog;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * youtube_free: al abrir la app busca los instaladores (.apk) de esta misma app que quedaron
 * guardados en el telefono (Descargas, WhatsApp...). Si hay mas de uno, avisa y, con permiso,
 * borra los anteriores y deja solo el de version mas alta.
 */
public final class LimpiezaInstaladores {
    private static boolean preguntado = false;

    private LimpiezaInstaladores() { }

    private static final class Instalador {
        final File archivo;
        final String version;
        final long codigo;

        Instalador(final File archivo, final String version, final long codigo) {
            this.archivo = archivo;
            this.version = version;
            this.codigo = codigo;
        }
    }

    public static void revisar(final Activity activity) {
        if (preguntado || !CarpetaDescargas.permisoListo(activity)) {
            return;
        }
        preguntado = true;
        new Thread(() -> {
            final List<Instalador> todos = buscar(activity);
            if (todos.size() < 2) {
                return;
            }
            todos.sort(Comparator
                    .comparingLong((Instalador i) -> i.codigo).reversed()
                    .thenComparing(i -> -i.archivo.lastModified()));
            final Instalador ultimo = todos.get(0);
            final List<Instalador> sobrantes = new ArrayList<>(todos.subList(1, todos.size()));
            activity.runOnUiThread(() -> preguntar(activity, ultimo, sobrantes));
        }, "limpieza-instaladores").start();
    }

    private static List<Instalador> buscar(final Activity activity) {
        final List<File> raices = new ArrayList<>();
        final File descargas = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS);
        raices.add(descargas);
        raices.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS));
        final File sd = Environment.getExternalStorageDirectory();
        raices.add(new File(sd, "WhatsApp/Media/WhatsApp Documents"));
        raices.add(new File(sd,
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"));
        raices.add(new File(sd, "Download"));

        final List<File> apks = new ArrayList<>();
        for (final File r : raices) {
            listar(r, 0, apks);
        }
        final List<Instalador> res = new ArrayList<>();
        final List<String> vistos = new ArrayList<>();
        for (final File f : apks) {
            try {
                final String ruta = f.getCanonicalPath();
                if (vistos.contains(ruta)) {
                    continue;
                }
                vistos.add(ruta);
                final PackageInfo info = activity.getPackageManager()
                        .getPackageArchiveInfo(ruta, 0);
                if (info != null && activity.getPackageName().equals(info.packageName)) {
                    res.add(new Instalador(f, info.versionName,
                            info.getLongVersionCode()));
                }
            } catch (final Exception ignored) {
                // un archivo que no se puede leer se ignora
            }
        }
        return res;
    }

    // Busca .apk hasta 2 carpetas de profundidad.
    private static void listar(final File dir, final int nivel, final List<File> salida) {
        final File[] hijos = dir == null ? null : dir.listFiles();
        if (hijos == null) {
            return;
        }
        for (final File h : hijos) {
            if (h.isDirectory()) {
                if (nivel < 2) {
                    listar(h, nivel + 1, salida);
                }
            } else if (h.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                salida.add(h);
            }
        }
    }

    private static void preguntar(final Activity activity, final Instalador ultimo,
                                  final List<Instalador> sobrantes) {
        if (activity.isFinishing()) {
            return;
        }
        final StringBuilder sb = new StringBuilder();
        sb.append("Hay ").append(sobrantes.size() + 1)
                .append(" instaladores de esta app guardados en tu teléfono.\n\n")
                .append("Se queda: versión ").append(ultimo.version).append("\n\nSe borran:");
        for (final Instalador i : sobrantes) {
            sb.append("\n• versión ").append(i.version).append(" (")
                    .append(i.archivo.getName()).append(")");
        }
        new AlertDialog.Builder(activity)
                .setTitle("Instaladores repetidos")
                .setMessage(sb.toString())
                .setPositiveButton("Borrar los anteriores", (d, w) -> {
                    int borrados = 0;
                    for (final Instalador i : sobrantes) {
                        if (i.archivo.delete()) {
                            borrados++;
                        }
                    }
                    android.widget.Toast.makeText(activity,
                            borrados + " instalador(es) borrado(s)",
                            android.widget.Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Ahora no", null)
                .show();
    }
}
