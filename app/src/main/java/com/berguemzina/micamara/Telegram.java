package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** El bot de Telegram del dueño: solo le escribe a él, y solo desde sus aparatos. */
final class Telegram {
    /** Telegram ha contestado que no. 401 es que el token ya no vale; 403, que se ha bloqueado al bot. */
    static final class Rechazo extends IOException {
        final int codigo;

        Rechazo(int codigo, String por) {
            super(codigo + " " + por);
            this.codigo = codigo;
        }
    }

    String token = "", bot = "", quien = "", codigo = "";
    long chat;
    /** Cuándo se pegó el token, para saber si se está a medias ahora mismo o se dejó hace días. */
    long desde;
    /** También con el móvil en casa. */
    boolean siempre;

    boolean listo() {
        return !token.isEmpty() && chat != 0;
    }

    boolean aMedias() {
        return !token.isEmpty() && chat == 0;
    }

    /** Se ha ido a Telegram a tocar Iniciar y acaba de volver. */
    boolean volviendo() {
        return aMedias() && Math.abs(System.currentTimeMillis() - desde) < 20 * 60_000;
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("token", token).put("bot", bot).put("quien", quien).put("codigo", codigo).put("chat", chat).put("siempre", siempre).put("desde", desde);
    }

    static Telegram de(JSONObject o) {
        Telegram t = new Telegram();
        t.token = o.optString("token");
        t.bot = o.optString("bot");
        t.quien = o.optString("quien");
        t.codigo = o.optString("codigo");
        t.chat = o.optLong("chat");
        t.siempre = o.optBoolean("siempre");
        t.desde = o.optLong("desde");
        return t;
    }

    /** Saca el token de lo pegado, aunque sea el mensaje entero de BotFather. */
    static String buscarToken(String pegado) {
        Matcher m = Pattern.compile("\\d{6,}:[A-Za-z0-9_-]{30,}").matcher(pegado);
        return m.find() ? m.group() : null;
    }

    /** Con este código, y solo con él, se sabe que quien escribe al bot es quien está delante de la app. */
    static String nuevoCodigo() {
        String letras = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 12; i++) s.append(letras.charAt(r.nextInt(letras.length())));
        return s.toString();
    }

    JSONObject pedir(String que, Map<String, String> campos, int espera) throws IOException {
        return pedir(que, campos, null, null, null, null, 0, espera);
    }

    /** Los dos botones que salen debajo de donde se escribe. */
    private static String botones() {
        try {
            return new JSONObject().put("keyboard", new JSONArray().put(new JSONArray().put(new JSONObject().put("text", "📷 " + t("Foto"))).put(new JSONObject().put("text", "🎥 " + t("Vídeo")))))
                    .put("resize_keyboard", true).put("is_persistent", true).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void escribir(String texto) throws IOException {
        pedir("sendMessage", Map.of("chat_id", "" + chat, "text", texto, "reply_markup", botones()), 20_000);
    }

    void foto(byte[] jpeg, String texto) throws IOException {
        try (InputStream i = new ByteArrayInputStream(jpeg)) {
            pedir("sendPhoto", Map.of("chat_id", "" + chat, "caption", texto, "reply_markup", botones()), "photo", "foto.jpg", "image/jpeg", i, jpeg.length, 60_000);
        }
    }

    void video(File f, String texto) throws IOException {
        try (InputStream i = new FileInputStream(f)) {
            pedir("sendVideo", Map.of("chat_id", "" + chat, "caption", texto, "supports_streaming", "true"), "video", "video.mp4", "video/mp4", i, f.length(), 120_000);
        }
    }

    private JSONObject pedir(String que, Map<String, String> campos, String campo, String nombre, String tipo, InputStream archivo, long largo, int espera) throws IOException {
        String clase, raya = "micamara" + nuevoCodigo();
        StringBuilder s = new StringBuilder();
        byte[] despues = {};
        if (archivo == null) {
            // Sin archivo va como un formulario normal: Telegram rechaza el otro formato si no lleva nada dentro.
            clase = "application/x-www-form-urlencoded";
            for (Map.Entry<String, String> c : campos.entrySet()) s.append(s.length() == 0 ? "" : "&").append(c.getKey()).append('=').append(URLEncoder.encode(c.getValue(), "UTF-8"));
        } else {
            clase = "multipart/form-data; boundary=" + raya;
            for (Map.Entry<String, String> c : campos.entrySet()) s.append("--").append(raya).append("\r\nContent-Disposition: form-data; name=\"").append(c.getKey()).append("\"\r\n\r\n").append(c.getValue()).append("\r\n");
            s.append("--").append(raya).append("\r\nContent-Disposition: form-data; name=\"").append(campo).append("\"; filename=\"").append(nombre).append("\"\r\nContent-Type: ").append(tipo).append("\r\n\r\n");
            despues = ("\r\n--" + raya + "--\r\n").getBytes(StandardCharsets.UTF_8);
        }
        byte[] antes = s.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection h = (HttpURLConnection) new URL(BuildConfig.TELEGRAM + "/bot" + token + "/" + que).openConnection();
        try {
            h.setConnectTimeout(15_000);
            h.setReadTimeout(espera);
            h.setDoOutput(true);
            h.setInstanceFollowRedirects(false);
            h.setRequestProperty("Content-Type", clase);
            h.setFixedLengthStreamingMode(antes.length + largo + despues.length);
            try (OutputStream o = h.getOutputStream()) {
                o.write(antes);
                if (archivo != null) copiar(archivo, o);
                o.write(despues);
            }
            int codigo = h.getResponseCode();
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            try (InputStream i = codigo / 100 == 2 ? h.getInputStream() : h.getErrorStream()) {
                if (i != null) copiar(i, r);
            }
            JSONObject j;
            try {
                j = new JSONObject(r.toString("UTF-8"));
            } catch (JSONException e) {
                throw new IOException("Respuesta rara: " + codigo);
            }
            if (!j.optBoolean("ok")) throw new Rechazo(j.optInt("error_code", codigo), j.optString("description"));
            return j;
        } finally {
            h.disconnect();
        }
    }

    private static void copiar(InputStream i, OutputStream o) throws IOException {
        byte[] b = new byte[1 << 15];
        for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
    }
}
