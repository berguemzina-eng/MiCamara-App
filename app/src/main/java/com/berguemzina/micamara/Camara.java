package com.berguemzina.micamara;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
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
    /** Si hay alguno, solo avisa lo que pase por ellos. */
    List<Sitio> sitios = new ArrayList<>();
    int puerto;

    JSONObject json() throws JSONException {
        return new JSONObject().put("id", id).put("nombre", nombre).put("host", host).put("puerto", puerto)
                .put("usuario", usuario).put("clave", clave).put("serie", serie).put("video", video)
                .put("videoBajo", videoBajo).put("vigilar", vigilar).put("zona", zona).put("hablar", hablar).put("sitios", losSitios());
    }

    JSONArray losSitios() throws JSONException {
        JSONArray l = new JSONArray();
        for (Sitio s : sitios) l.put(s.json());
        return l;
    }

    /** El sitio que pisa, o null. */
    Sitio pisa(float[] caja, int an, int al) {
        for (Sitio s : sitios) if (s.pisa(caja, an, al)) return s;
        return null;
    }

    /** ¿Hay que empezar a vigilarla de nuevo? */
    boolean vigilaIgual(Camara c) {
        try {
            return clave.equals(c.clave) && video.equals(c.video) && nombre.equals(c.nombre) && zona.equals(c.zona) && losSitios().toString().equals(c.losSitios().toString());
        } catch (JSONException e) {
            return false;
        }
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
        JSONArray l = o.optJSONArray("sitios");
        for (int i = 0; l != null && i < l.length(); i++) if (l.optJSONObject(i) != null) c.sitios.add(Sitio.de(l.optJSONObject(i)));
        if (l == null && !o.optString("linea").isEmpty()) {
            // Hasta la 1.6 solo podía haber una línea, sin nombre.
            Sitio s = new Sitio();
            s.linea = o.optString("linea");
            c.sitios.add(s);
        }
        return c;
    }
}
