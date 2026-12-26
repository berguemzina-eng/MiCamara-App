package com.berguemzina.micamara;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;

/** Las cámaras y sus contraseñas, cifradas con una llave que no sale del teléfono. */
final class Almacen {
    private static final String LLAVE = "camaras";
    private final SharedPreferences p;

    Almacen(Context c) {
        p = c.getSharedPreferences("micamara", Context.MODE_PRIVATE);
    }

    List<Camara> camaras() {
        synchronized (Almacen.class) {
            return leer();
        }
    }

    private List<Camara> leer() {
        List<Camara> r = new ArrayList<>();
        for (JSONObject o : descifrar("camaras")) r.add(Camara.de(o));
        return r;
    }

    private void guardar(List<Camara> lista) {
        cifrar("camaras", lista, Camara::json);
    }

    private interface Pasar<T> {
        JSONObject json(T t) throws JSONException;
    }

    private List<JSONObject> descifrar(String que) {
        List<JSONObject> r = new ArrayList<>();
        String t = p.getString(que, null);
        if (t == null) return r;
        try {
            byte[] b = Base64.decode(t, Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, llave(), new GCMParameterSpec(128, b, 0, 12));
            JSONArray a = new JSONArray(new String(c.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) r.add(a.getJSONObject(i));
        } catch (Exception e) {
            Log.w("MiCamara", "No se ha podido leer " + que, e);
        }
        return r;
    }

    private <T> void cifrar(String que, List<T> lista, Pasar<T> como) {
        try {
            JSONArray a = new JSONArray();
            for (T x : lista) a.put(como.json(x));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, llave());
            byte[] iv = c.getIV(), d = c.doFinal(a.toString().getBytes(StandardCharsets.UTF_8)), b = new byte[12 + d.length];
            System.arraycopy(iv, 0, b, 0, 12);
            System.arraycopy(d, 0, b, 12, d.length);
            p.edit().putString(que, Base64.encodeToString(b, Base64.NO_WRAP)).apply();
        } catch (Exception e) {
            throw new IllegalStateException("No se ha podido guardar " + que, e);
        }
    }

    // ---- Otros aparatos ----

    List<Enlace> enlaces() {
        synchronized (Almacen.class) {
            List<Enlace> r = new ArrayList<>();
            for (JSONObject o : descifrar("enlaces")) r.add(Enlace.de(o));
            return r;
        }
    }

    /** Busca el aparato por su clave y lo cambia; si no estaba, lo añade. */
    void enlace(Enlace e, Consumer<Enlace> cambio) {
        synchronized (Almacen.class) {
            List<Enlace> l = enlaces();
            Enlace cual = null;
            for (Enlace x : l) if (Arrays.equals(x.clave, e.clave)) cual = x;
            if (cual == null) l.add(cual = e);
            cambio.accept(cual);
            cifrar("enlaces", l, Enlace::json);
        }
    }

    void quitar(Enlace e) {
        synchronized (Almacen.class) {
            List<Enlace> l = enlaces();
            l.removeIf(x -> Arrays.equals(x.clave, e.clave));
            cifrar("enlaces", l, Enlace::json);
        }
    }

    /** Va cifrado, como las contraseñas: quien tenga el token puede escribir en nombre del bot. */
    Telegram telegram() {
        synchronized (Almacen.class) {
            List<JSONObject> l = descifrar("telegram");
            return l.isEmpty() ? new Telegram() : Telegram.de(l.get(0));
        }
    }

    void telegram(Telegram x) {
        synchronized (Almacen.class) {
            cifrar("telegram", x.token.isEmpty() ? new ArrayList<Telegram>() : java.util.Collections.singletonList(x), Telegram::json);
        }
    }

    /** El aparato que vigila por este, o null si vigila él mismo. */
    Enlace vigilante() {
        for (Enlace e : enlaces()) if (e.vigila) return e;
        return null;
    }

    /** Las cámaras que manda otro aparato: las que ya había, por su id o su número de serie, se cambian por estas. */
    void recibir(List<Camara> nuevas) {
        synchronized (Almacen.class) {
            List<Camara> l = camaras();
            for (Camara n : nuevas) {
                int sitio = -1;
                for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(n.id) || (!n.serie.isEmpty() && n.serie.equals(l.get(i).serie))) sitio = i;
                if (sitio < 0) l.add(n);
                else l.set(sitio, n);
            }
            guardar(l);
        }
    }

    /** Añade la cámara o cambia la que tenga el mismo id. */
    void poner(Camara c) {
        synchronized (Almacen.class) {
            ponerla(c);
        }
    }

    private void ponerla(Camara c) {
        List<Camara> l = camaras();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(c.id)) {
                l.set(i, c);
                guardar(l);
                return;
            }
        }
        l.add(c);
        guardar(l);
    }

    /** Cambia solo unos datos, sin pisar lo que se haya cambiado mientras tanto en otra pantalla. */
    void cambiar(String id, Consumer<Camara> cambio) {
        synchronized (Almacen.class) {
            for (Camara c : camaras()) {
                if (!c.id.equals(id)) continue;
                cambio.accept(c);
                poner(c);
                return;
            }
        }
    }

    void quitar(String id) {
        synchronized (Almacen.class) {
            List<Camara> l = camaras();
            l.removeIf(c -> c.id.equals(id));
            guardar(l);
        }
    }

    String elegida() {
        return p.getString("elegida", "");
    }

    void elegir(String id) {
        p.edit().putString("elegida", id).apply();
    }

    boolean sonido() {
        return p.getBoolean("sonido", false);
    }

    void sonido(boolean si) {
        p.edit().putBoolean("sonido", si).apply();
    }

    boolean huella() {
        return p.getBoolean("huella", true);
    }

    void huella(boolean si) {
        p.edit().putBoolean("huella", si).apply();
    }

    /** Cómo se vigila. Vale para todas las cámaras. */
    static final class Vigilancia {
        boolean pausada, clips = true, caida = true, horario, alarma, calidad = true, siempre, personas, coches, animales, directo = true;
        /** 0 poca, 1 media, 2 mucha. */
        int sensible = 1;
        /** Dónde sale el aviso en la tele (arriba derecha, arriba izquierda, abajo derecha, abajo izquierda) y si es pequeño, mediano o grande. */
        int esquina, tamano = 1;
        /** Minutos que puede quedarse alguien antes de avisar fuerte; 0 es nunca. */
        int quieto;
        int gigas = 5;
        int desde = 22 * 60, hasta = 7 * 60, alarmaDesde, alarmaHasta = 7 * 60;

        JSONObject json() throws JSONException {
            return new JSONObject().put("pausada", pausada).put("clips", clips).put("caida", caida).put("horario", horario).put("calidad", calidad).put("siempre", siempre).put("personas", personas).put("coches", coches).put("animales", animales).put("sensible", sensible).put("esquina", esquina).put("tamano", tamano).put("directo", directo).put("quieto", quieto).put("gigas", gigas).put("desde", desde).put("hasta", hasta);
        }

        /** Lo que decide el otro aparato. La alarma no: suena donde está la persona. */
        void leer(JSONObject o) {
            pausada = o.optBoolean("pausada", pausada);
            clips = o.optBoolean("clips", clips);
            caida = o.optBoolean("caida", caida);
            horario = o.optBoolean("horario", horario);
            calidad = o.optBoolean("calidad", calidad);
            siempre = o.optBoolean("siempre", siempre);
            personas = o.optBoolean("personas", personas);
            coches = o.optBoolean("coches", coches);
            animales = o.optBoolean("animales", animales);
            esquina = o.optInt("esquina", esquina) & 3;
            tamano = Math.max(0, Math.min(2, o.optInt("tamano", tamano)));
            sensible = Math.max(0, Math.min(2, o.optInt("sensible", sensible)));
            directo = o.optBoolean("directo", directo);
            quieto = o.optInt("quieto", quieto);
            gigas = o.optInt("gigas", gigas);
            desde = o.optInt("desde", desde);
            hasta = o.optInt("hasta", hasta);
        }

        /** ¿Se ha pedido que avise de esto? 0 persona, 1 coche, 2 animal. */
        boolean quiere(int tipo) {
            return tipo == 0 ? personas : tipo == 1 ? coches : animales;
        }

        boolean elige() {
            return personas || coches || animales;
        }

        /** ¿Toca vigilar a esta hora? */
        boolean toca(int minuto) {
            return !pausada && (!horario || Horario.dentro(minuto, desde, hasta));
        }
    }

    Vigilancia vigilancia() {
        Vigilancia v = new Vigilancia();
        v.pausada = p.getBoolean("v_pausada", false);
        v.clips = p.getBoolean("v_clips", true);
        v.calidad = p.getBoolean("v_calidad", true);
        v.caida = p.getBoolean("v_caida", true);
        v.horario = p.getBoolean("v_horario", false);
        v.alarma = p.getBoolean("v_alarma", false);
        v.siempre = p.getBoolean("v_siempre", false);
        v.personas = p.getBoolean("v_personas", false);
        v.coches = p.getBoolean("v_coches", false);
        v.animales = p.getBoolean("v_animales", false);
        v.sensible = p.getInt("v_sensible", 1);
        v.esquina = p.getInt("v_esquina", 0);
        v.tamano = p.getInt("v_tamano", 1);
        v.directo = p.getBoolean("v_directo", true);
        v.quieto = p.getInt("v_quieto", 0);
        v.gigas = p.getInt("v_gigas", v.gigas);
        v.desde = p.getInt("v_desde", v.desde);
        v.hasta = p.getInt("v_hasta", v.hasta);
        v.alarmaDesde = p.getInt("v_alarma_desde", v.alarmaDesde);
        v.alarmaHasta = p.getInt("v_alarma_hasta", v.alarmaHasta);
        return v;
    }

    void vigilancia(Vigilancia v) {
        p.edit().putBoolean("v_siempre", v.siempre).putBoolean("v_personas", v.personas).putBoolean("v_coches", v.coches).putBoolean("v_animales", v.animales).putInt("v_sensible", v.sensible).putInt("v_esquina", v.esquina).putInt("v_tamano", v.tamano).putBoolean("v_directo", v.directo).putInt("v_quieto", v.quieto).putInt("v_gigas", v.gigas).putBoolean("v_pausada", v.pausada).putBoolean("v_clips", v.clips).putBoolean("v_calidad", v.calidad).putBoolean("v_caida", v.caida).putBoolean("v_horario", v.horario)
                .putBoolean("v_alarma", v.alarma).putInt("v_desde", v.desde).putInt("v_hasta", v.hasta).putInt("v_alarma_desde", v.alarmaDesde).putInt("v_alarma_hasta", v.alarmaHasta).apply();
    }

    long ultimaBusqueda() {
        return p.getLong("actualizar", 0);
    }

    void ultimaBusqueda(long t) {
        p.edit().putLong("actualizar", t).apply();
    }

    private static Key llave() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore");
        k.load(null);
        Key l = k.getKey(LLAVE, null);
        if (l != null) return l;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(LLAVE, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }
}
