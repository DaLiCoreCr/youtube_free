package com.liskovsoft.smartyoutubetv2.common.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * youtube_free: "Aleatorio" (otro artista al azar) o "Mismo artista" para lo que suena despues.
 */
public final class ModoRelacionados {
    private static final String CLAVE = "yf_mezclar";
    private static int sVersion = 0;

    private ModoRelacionados() { }

    public static boolean aleatorio(final Context ctx) {
        return prefs(ctx).getBoolean(CLAVE, true);
    }

    public static void alternar(final Context ctx) {
        prefs(ctx).edit().putBoolean(CLAVE, !aleatorio(ctx)).apply();
        sVersion++;
    }

    // Cambia cada vez que se alterna el modo, para descartar la eleccion guardada.
    public static int version() {
        return sVersion;
    }

    public static String etiqueta(final Context ctx) {
        return aleatorio(ctx) ? "🔀 Aleatorio" : "Mismo artista";
    }

    private static SharedPreferences prefs(final Context ctx) {
        return PreferenceManager.getDefaultSharedPreferences(ctx.getApplicationContext());
    }
}
