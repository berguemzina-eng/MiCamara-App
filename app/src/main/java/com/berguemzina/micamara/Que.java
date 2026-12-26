package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Qué ha pasado: quién o qué se ha visto, en qué sitio y, si no se va, cuánto lleva. */
final class Que {
    static final char NADA = '-', PERSONA = 'p', COCHE = 'c', ANIMAL = 'a';
    static final char[] TIPOS = {PERSONA, COCHE, ANIMAL};

    char tipo = NADA;
    /** El nombre de la línea o la zona, si lo tiene. */
    String sitio = "";
    int quieto;

    Que() {}

    Que(char tipo, String sitio, int quieto) {
        this.tipo = tipo;
        this.sitio = sitio;
        this.quieto = quieto;
    }

    /** «Una persona en Mi cámara: Jardín». */
    String texto(String camara) {
        return (quieto > 0 ? "⚠️ " + t("Alguien lleva ") + quieto + t(" min en ") : tipo == PERSONA ? t("Una persona en ") : tipo == COCHE ? t("Un coche en ") : tipo == ANIMAL ? t("Un animal en ") : t("Movimiento en ")) + camara + (sitio.isEmpty() ? "" : ": " + sitio);
    }

    /** Sin decir dónde, para la pantalla bloqueada y el historial. */
    static String corto(char tipo) {
        return tipo == PERSONA ? t("Una persona") : tipo == COCHE ? t("Un coche") : tipo == ANIMAL ? t("Un animal") : t("Movimiento");
    }

    JSONObject poner(JSONObject o) throws JSONException {
        // «persona» es para los aparatos que aún no se han actualizado.
        return o.put("persona", tipo == PERSONA).put("tipo", String.valueOf(tipo)).put("sitio", sitio).put("quieto", quieto);
    }

    static Que de(JSONObject o) {
        String x = o.optString("tipo");
        return new Que(x.length() == 1 ? x.charAt(0) : o.optBoolean("persona") ? PERSONA : NADA, o.optString("sitio"), o.optInt("quieto"));
    }

    void apuntar(Historial.Suceso s) throws IOException {
        Historial.escribir(s.tipo, (tipo + sitio).getBytes(StandardCharsets.UTF_8));
    }

    static Que de(Historial.Suceso s) {
        try {
            if (!s.tipo.exists()) return new Que();
            String x = new String(Files.readAllBytes(s.tipo.toPath()), StandardCharsets.UTF_8);
            return x.isEmpty() ? new Que() : new Que(x.charAt(0), x.substring(1), 0);
        } catch (IOException e) {
            return new Que();
        }
    }
}
