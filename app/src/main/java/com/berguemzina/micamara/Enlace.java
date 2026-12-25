package com.berguemzina.micamara;

import com.berguemzina.micamara.red.Canal;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Base64;

/** Otro aparato de la casa con el que este comparte cámaras y avisos. */
final class Enlace {
    byte[] clave = new byte[0];
    String nombre = "", host = "";
    int puerto;
    /** Este aparato es el que llama (el que leyó el QR); el otro espera la llamada. */
    boolean llamo;
    boolean tele;
    /** El otro vigila las cámaras y este recibe los avisos. */
    boolean vigila;
    /** El otro enseña en su pantalla los avisos de este. */
    boolean avisar;
    /** Hasta qué aviso se ha recibido ya. */
    long visto;

    boolean es(byte[] id) {
        return Arrays.equals(Canal.idDe(clave), id);
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("clave", Base64.getEncoder().encodeToString(clave)).put("nombre", nombre).put("host", host).put("puerto", puerto).put("llamo", llamo)
                .put("tele", tele).put("vigila", vigila).put("avisar", avisar).put("visto", visto);
    }

    static Enlace de(JSONObject o) {
        Enlace e = new Enlace();
        e.clave = Base64.getDecoder().decode(o.optString("clave"));
        e.nombre = o.optString("nombre");
        e.host = o.optString("host");
        e.puerto = o.optInt("puerto");
        e.llamo = o.optBoolean("llamo");
        e.tele = o.optBoolean("tele");
        e.vigila = o.optBoolean("vigila");
        e.avisar = o.optBoolean("avisar");
        e.visto = o.optLong("visto");
        return e;
    }
}
