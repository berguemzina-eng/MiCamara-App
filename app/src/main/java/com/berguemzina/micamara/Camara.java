package com.berguemzina.micamara;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

/** Una cámara guardada. puerto es 0 si se escribió la dirección del vídeo a mano. */
final class Camara {
    String id = UUID.randomUUID().toString();
    String nombre = "", host = "", usuario = "", clave = "", serie = "", video = "";
    /** El vídeo pequeño, para ver varias a la vez y para vigilar. Vacío si aún no se ha preguntado. */
    String videoBajo = "";
    boolean vigilar;
    /** Se ha comprobado que deja hablar desde la app. */
    boolean hablar;
    /** Cuadros que no se miran: 16 x 9 caracteres, con 1 en los que se saltan. Vacío si se mira todo. */
    String zona = "";
    /** Dos puntas, de 0 a 1: x,y,x,y. Yendo de la primera a la segunda, avisa el lado de la derecha. Vacía si no hay línea. */
    String linea = "";
    int puerto;

    JSONObject json() throws JSONException {
        return new JSONObject().put("id", id).put("nombre", nombre).put("host", host).put("puerto", puerto)
                .put("usuario", usuario).put("clave", clave).put("serie", serie).put("video", video)
                .put("videoBajo", videoBajo).put("vigilar", vigilar).put("zona", zona).put("hablar", hablar).put("linea", linea);
    }

    static Camara de(JSONObject o) {
        Camara c = new Camara();
        c.id = o.optString("id", c.id);
        c.nombre = o.optString("nombre");
        c.host = o.optString("host");
        c.puerto = o.optInt("puerto");
        c.usuario = o.optString("usuario");
        c.clave = o.optString("clave");
        c.serie = o.optString("serie");
        c.video = o.optString("video");
        c.videoBajo = o.optString("videoBajo");
        c.vigilar = o.optBoolean("vigilar");
        c.zona = o.optString("zona");
        c.hablar = o.optBoolean("hablar");
        c.linea = o.optString("linea");
        return c;
    }
}
