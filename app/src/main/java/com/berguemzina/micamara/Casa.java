package com.berguemzina.micamara;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.berguemzina.micamara.red.Canal;
import com.berguemzina.micamara.red.Red;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Lo que un aparato le pide a otro de la casa: que guarde las cámaras, que vigile o que enseñe un aviso. */
final class Casa {
    static final int PUERTO = 7979;

    private Casa() {}

    static String yo(Context c) {
        String n = android.provider.Settings.Global.getString(c.getContentResolver(), "device_name");
        if (n == null || n.trim().isEmpty()) n = Build.MODEL;
        return n;
    }

    static JSONObject orden(String que) {
        try {
            return new JSONObject().put("que", que);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static Canal llamar(Context c, Enlace e) throws IOException {
        Red red = porDonde(c);
        if (red == null) throw new IOException("Sin red");
        try {
            return Canal.llamar(red.abrir(e.host, e.puerto, 5000), e.clave);
        } catch (IOException x) {
            // El router puede haberle dado otra dirección: se pregunta a toda la casa.
            String nueva = red instanceof Wifi ? preguntar(red, e) : null;
            if (nueva == null || nueva.equals(e.host)) throw x;
            e.host = nueva;
            new Almacen(c).enlace(e, y -> y.host = nueva);
            return Canal.llamar(red.abrir(nueva, e.puerto, 5000), e.clave);
        }
    }

    private static Red porDonde(Context c) {
        Wifi w = Wifi.actual(c);
        return w != null ? w : Wifi.hayVpn(c) ? Red.NORMAL : null;
    }

    private static String preguntar(Red red, Enlace e) {
        try (DatagramSocket s = red.datagrama()) {
            s.setBroadcast(true);
            byte[] p = pregunta(e.clave);
            s.setSoTimeout(700);
            for (int i = 0; i < 3; i++) {
                s.send(new DatagramPacket(p, p.length, InetAddress.getByName("255.255.255.255"), PUERTO));
                DatagramPacket r = new DatagramPacket(new byte[64], 64);
                try {
                    s.receive(r);
                } catch (IOException x) {
                    continue;
                }
                if (Arrays.equals(Arrays.copyOf(r.getData(), r.getLength()), respuesta(e.clave))) return r.getAddress().getHostAddress();
            }
        } catch (IOException x) {
            Log.i("MiCamara", "No se puede preguntar en este wifi: " + x);
        }
        return null;
    }

    static byte[] pregunta(byte[] clave) {
        return marca("MICAMARA?", Canal.idDe(clave));
    }

    static byte[] respuesta(byte[] clave) {
        return marca("MICAMARA!", Canal.idDe(Canal.idDe(clave)));
    }

    private static byte[] marca(String t, byte[] id) {
        byte[] a = t.getBytes(StandardCharsets.US_ASCII), r = Arrays.copyOf(a, a.length + id.length);
        System.arraycopy(id, 0, r, a.length, id.length);
        return r;
    }

    /** Manda una orden y espera el "bien". */
    static JSONObject pedir(Context c, Enlace e, JSONObject que, byte[] datos) throws IOException {
        try (Canal k = llamar(c, e)) {
            k.espera(15_000);
            k.enviar(que.toString(), datos);
            return new JSONObject(k.recibir().texto);
        } catch (JSONException x) {
            throw new IOException(x);
        }
    }

    static JSONObject camaras(Context c) throws JSONException {
        JSONArray l = new JSONArray();
        // Cada aparato decide si vigila: eso va aparte.
        for (Camara x : new Almacen(c).camaras()) l.put(x.json().put("vigilar", false));
        return orden("camaras").put("lista", l);
    }

    /** Le dice al otro que vigile, con qué cámaras y cómo; o que deje de hacerlo. */
    static JSONObject vigilar(Context c, boolean si) throws JSONException {
        JSONArray l = new JSONArray();
        Almacen a = new Almacen(c);
        for (Camara x : a.camaras()) l.put(x.json().put("vigilar", si && x.vigilar));
        return orden("vigilar").put("lista", l).put("ajustes", a.vigilancia().json()).put("telegram", (si && a.telegram().listo() ? a.telegram() : new Telegram()).json());
    }

    /** Después de cambiar algo en este móvil, si vigila otro, se le cuenta. */
    static void contarCambios(Context contexto) {
        Context c = contexto.getApplicationContext();
        Enlace e = new Almacen(c).vigilante();
        if (e == null || !e.llamo) return;
        new Thread(() -> {
            try {
                pedir(c, e, vigilar(c, true), null);
            } catch (IOException | JSONException x) {
                Log.i("MiCamara", "No se ha podido contar el cambio: " + x);
            }
        }, "cambios").start();
    }

    private static JSONObject aviso(Context c, String camara, Que q) throws JSONException {
        Almacen.Vigilancia v = new Almacen(c).vigilancia();
        return q.poner(orden("aviso").put("nombre", camara)).put("esquina", v.esquina).put("tamano", v.tamano);
    }

    /** Para ver cómo queda: lo enseñan todas las teles conectadas. Espera; ¿lo ha enseñado alguna? */
    static boolean probarAviso(Context c, String camara, byte[] jpeg) {
        boolean alguna = false;
        for (Enlace e : new Almacen(c).enlaces()) {
            if (!e.tele || !e.llamo) continue;
            try {
                alguna |= "bien".equals(pedir(c, e, aviso(c, camara, new Que()), jpeg).optString("que"));
            } catch (IOException | JSONException x) {
                Log.i("MiCamara", e.nombre + " no ha enseñado la prueba: " + x);
            }
        }
        return alguna;
    }

    /** Enseña este aviso en la pantalla de los aparatos que lo tengan activado. */
    static void avisarEnPantallas(Context contexto, String camara, byte[] jpeg, Que q) {
        Context c = contexto.getApplicationContext();
        for (Enlace e : new Almacen(c).enlaces()) {
            if (!e.avisar || !e.llamo) continue;
            new Thread(() -> {
                try {
                    pedir(c, e, aviso(c, camara, q), jpeg);
                } catch (IOException | JSONException x) {
                    Log.i("MiCamara", e.nombre + " no ha enseñado el aviso: " + x);
                }
            }, "pantalla").start();
        }
    }
}
