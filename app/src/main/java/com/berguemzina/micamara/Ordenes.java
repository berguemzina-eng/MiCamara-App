package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.text.format.DateFormat;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Atiende lo que el dueño le escribe al bot: «foto» o «vídeo». A cualquier otra persona, ni le contesta. */
final class Ordenes {
    private final Vigilante servicio;
    private final Almacen almacen;
    private volatile boolean parada;
    private final Thread hilo;

    Ordenes(Vigilante servicio) {
        this.servicio = servicio;
        almacen = new Almacen(servicio);
        hilo = new Thread(this::seguir, "ordenes");
        hilo.start();
    }

    boolean viva() {
        return hilo.isAlive();
    }

    void parar() {
        parada = true;
        hilo.interrupt();
    }

    private void seguir() {
        long desde = 0, pausa = 5000;
        Log.i("MiCamara", "Atendiendo a Telegram");
        while (!parada) {
            Telegram x = almacen.telegram();
            if (!x.listo()) return;
            if (Wifi.actual(servicio) == null) { // Fuera de casa no hay cámara que enseñar.
                dormir(60_000);
                continue;
            }
            try {
                JSONArray l = x.pedir("getUpdates", Map.of("timeout", "50", "offset", "" + desde, "allowed_updates", "[\"message\"]"), 65_000).getJSONArray("result");
                pausa = 5000;
                for (int i = 0; i < l.length() && !parada; i++) {
                    JSONObject u = l.getJSONObject(i), m = u.optJSONObject("message");
                    desde = Math.max(desde, u.getLong("update_id") + 1);
                    if (m == null || m.getJSONObject("chat").getLong("id") != x.chat) continue;
                    // Lo que se pidió mientras no había nadie atendiendo ya no interesa.
                    if (System.currentTimeMillis() / 1000 - m.optLong("date") > 300) continue;
                    atender(x, m.optString("text").toLowerCase(java.util.Locale.ROOT));
                }
            } catch (Telegram.Rechazo e) {
                Log.i("MiCamara", "Telegram: " + e.getMessage());
                if (e.codigo == 401) return; // Se ha borrado el bot o cambiado su token.
                dormir(30_000);
            } catch (IOException | JSONException | RuntimeException e) {
                dormir(pausa);
                pausa = Math.min(120_000, pausa * 2);
            }
        }
    }

    private void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // Solo se interrumpe para parar.
        }
    }

    private void atender(Telegram x, String pide) throws IOException {
        boolean video = pide.contains("video") || pide.contains("vídeo") || pide.contains("فيديو") || pide.contains("ڤيديو");
        boolean foto = pide.contains("foto") || pide.contains("photo") || pide.contains("صورة") || pide.contains("صوره") || pide.contains("تصويرة");
        if (!video && !foto) {
            x.escribir(t("Escríbeme «foto» o «vídeo», o toca un botón, y te enseño la cámara ahora mismo."));
            return;
        }
        Log.i("MiCamara", "Piden por Telegram: " + (video ? "vídeo" : "foto"));
        List<Vigilante.Guardia> l = servicio.guardias();
        if (l.isEmpty()) {
            x.escribir(t("La vigilancia está parada. Actívala en la app."));
            return;
        }
        for (Vigilante.Guardia g : l) {
            x.pedir("sendChatAction", Map.of("chat_id", "" + x.chat, "action", video ? "record_video" : "upload_photo"), 20_000);
            try {
                if (video) {
                    File f = g.pedirVideo().get(60, TimeUnit.SECONDS);
                    if (f != null) {
                        Mensajero.intentar(x, y -> y.video(f, g.camara.nombre + ", " + hora(System.currentTimeMillis())));
                        if (!f.delete()) Log.i("MiCamara", "No se borra " + f.getName());
                        continue;
                    }
                } else {
                    byte[] j = g.pedirFoto().get(30, TimeUnit.SECONDS);
                    if (j != null) {
                        Mensajero.intentar(x, y -> y.foto(j, g.camara.nombre + ", " + hora(System.currentTimeMillis())));
                        continue;
                    }
                }
            } catch (InterruptedException e) {
                return;
            } catch (ExecutionException | TimeoutException e) {
                Log.i("MiCamara", "La cámara no ha dado lo que se pide");
            }
            File u = Historial.ultima(servicio, g.camara.id);
            String por = EnUso.ahora(g.camara.id) ? t("Se está viendo ahora en la tele, y la cámara solo atiende a uno.") : t("La cámara no contesta ahora.");
            if (u.exists()) {
                byte[] j = Files.readAllBytes(u.toPath());
                Mensajero.intentar(x, y -> y.foto(j, g.camara.nombre + ". " + por + " " + t("Esta es la última imagen, de las ") + hora(u.lastModified())));
            } else {
                x.escribir(g.camara.nombre + ". " + por);
            }
        }
    }

    private String hora(long ms) {
        return DateFormat.getTimeFormat(servicio).format(new Date(ms));
    }
}
