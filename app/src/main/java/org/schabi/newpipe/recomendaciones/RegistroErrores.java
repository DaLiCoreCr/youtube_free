package org.schabi.newpipe.recomendaciones;

import android.app.Activity;
import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Date;

/**
 * youtube_free: guarda el detalle de cualquier cierre inesperado y lo muestra la proxima vez
 * que se abre la app, para poder ver el error aunque no haya computadora conectada (TV).
 */
public final class RegistroErrores {
    private static final String ARCHIVO = "ultimo-error.txt";
    private static boolean mostrado = false;

    private RegistroErrores() { }

    private static File archivo(final Context ctx) {
        return new File(ctx.getFilesDir(), ARCHIVO);
    }

    public static void instalar(final Context ctx) {
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler anterior =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((hilo, error) -> {
            try {
                final StringWriter sw = new StringWriter();
                sw.append(new Date().toString()).append(" hilo=").append(hilo.getName())
                        .append('\n');
                error.printStackTrace(new PrintWriter(sw));
                try (FileOutputStream out = new FileOutputStream(archivo(app))) {
                    out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (final Throwable ignorar) {
                // no hay nada mas que hacer
            }
            if (anterior != null) {
                anterior.uncaughtException(hilo, error);
            }
        });
    }

    // Si la vez anterior se cerro por un error, lo muestra para poder leerlo o fotografiarlo.
    public static void mostrarSiHay(final Activity activity) {
        if (mostrado) {
            return;
        }
        final File f = archivo(activity);
        if (!f.exists()) {
            return;
        }
        mostrado = true;
        try {
            String texto = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (texto.length() > 3500) {
                texto = texto.substring(0, 3500) + "\n…";
            }
            final TextViewHolder h = new TextViewHolder(activity, texto);
            new AlertDialog.Builder(activity)
                    .setTitle("La app se cerró por este error")
                    .setView(h.vista)
                    .setPositiveButton("Listo", (d, w) -> f.delete())
                    .setNegativeButton("Conservar", null)
                    .show();
        } catch (final Exception e) {
            f.delete();
        }
    }

    private static final class TextViewHolder {
        final android.widget.ScrollView vista;

        TextViewHolder(final Context ctx, final String texto) {
            final android.widget.TextView t = new android.widget.TextView(ctx);
            t.setText(texto);
            t.setTextSize(11);
            t.setTypeface(android.graphics.Typeface.MONOSPACE);
            t.setPadding(32, 16, 32, 16);
            vista = new android.widget.ScrollView(ctx);
            vista.addView(t);
        }
    }
}
