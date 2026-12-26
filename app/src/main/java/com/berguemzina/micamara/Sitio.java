package com.berguemzina.micamara;

import org.json.JSONException;
import org.json.JSONObject;

/** Una línea o una zona con nombre: solo avisa lo que pasa por ella. */
final class Sitio {
    String nombre = "";
    /** Dos puntas, de 0 a 1: x,y,x,y. Yendo de la primera a la segunda, avisa el lado de la derecha. */
    String linea = "";
    /** 16 x 9 cuadros, con 1 en los que avisan. */
    String zona = "";

    boolean esLinea() {
        return !linea.isEmpty();
    }

    /** ¿Tiene los pies dentro? */
    boolean pisa(float[] caja, int an, int al) {
        float[] l = Encuadre.linea(linea);
        return l != null ? Encuadre.pisa(l, caja, an, al) : Encuadre.tapado(zona, caja, an, al);
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("nombre", nombre).put("linea", linea).put("zona", zona);
    }

    static Sitio de(JSONObject o) {
        Sitio s = new Sitio();
        s.nombre = o.optString("nombre");
        s.linea = o.optString("linea");
        s.zona = o.optString("zona");
        return s;
    }
}
