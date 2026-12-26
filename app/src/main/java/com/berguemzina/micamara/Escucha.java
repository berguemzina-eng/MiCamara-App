package com.berguemzina.micamara;

import android.util.Log;

import com.berguemzina.micamara.red.Canal;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

/** En el móvil, cuando vigila la tele: espera sus avisos casi sin gastar, porque no pasa vídeo hasta que hay algo. */
final class Escucha {
    interface Casero {
        void aviso(String camara, String nombre, long hora, byte[] jpeg, boolean viejo, Que q);

        void caida(String camara, String nombre, boolean si);

        void cambio();

        /** Descansar hasta que haya red o pase ese tiempo. */
        void descansar(Escucha e, long ms);
    }

    private final Vigilante servicio;
    private final Casero casero;
    final Enlace enlace;
    private volatile boolean parada;
    private volatile Canal canal;
    volatile boolean conectada;

    Escucha(Vigilante servicio, Enlace enlace, Casero casero) {
        this.servicio = servicio;
        this.enlace = enlace;
        this.casero = casero;
        new Thread(this::seguir, "escucha").start();
    }

    void parar() {
        parada = true;
        Canal c = canal;
        if (c != null) new Thread(c::close).start(); // Cerrar toca la red, y Android no la deja tocar en el hilo de la pantalla.
    }

    private void seguir() {
        int fallos = 0;
        Almacen almacen = new Almacen(servicio);
        while (!parada) {
            try (Canal c = Casa.llamar(servicio, enlace)) {
                canal = c;
                if (parada) return;
                long visto = enlace.visto;
                for (Enlace e : almacen.enlaces()) if (java.util.Arrays.equals(e.clave, enlace.clave)) visto = e.visto;
                c.enviar(Casa.orden("escuchar").put("desde", visto).toString(), null);
                conectada = true;
                fallos = 0;
                Log.i("MiCamara", "Escuchando a " + enlace.nombre);
                casero.cambio();
                c.espera(10 * 60_000); // La tele da señales de vida cada cuatro minutos.
                while (!parada) entender(almacen, c.recibir());
            } catch (IOException | JSONException | RuntimeException e) {
                if (!parada) Log.i("MiCamara", enlace.nombre + " no contesta: " + e);
            } finally {
                canal = null;
                conectada = false;
            }
            if (parada) return;
            casero.cambio();
            casero.descansar(this, ++fallos < 5 ? 5000L * fallos : 15 * 60_000);
        }
    }

    private void entender(Almacen almacen, Canal.Mensaje m) throws JSONException, IOException {
        JSONObject o = new JSONObject(m.texto);
        String camara = o.optString("camara"), nombre = o.optString("nombre");
        long hora = o.optLong("hora");
        if (camara.contains("/") || camara.contains("..")) return;
        Historial.Suceso s = new Historial.Suceso(hora, camara, Historial.carpeta(servicio));
        switch (o.optString("que")) {
            case "aviso" -> {
                Historial.escribir(s.foto, m.datos);
                Historial.escribir(Historial.ultima(servicio, camara), m.datos);
                almacen.enlace(enlace, e -> e.visto = Math.max(e.visto, hora));
                Que q = Que.de(o);
                q.apuntar(s);
                Cuentas.apuntar(servicio, hora, q.tipo);
                casero.aviso(camara, nombre, hora, m.datos, o.optBoolean("viejo"), q);
            }
            case "video" -> {
                if (s.foto.exists()) {
                    Historial.escribir(s.video, m.datos);
                    Que q = Que.de(o); // Mientras grababa puede haber visto qué era.
                    if (q.tipo != Que.NADA) {
                        q.apuntar(s);
                        Cuentas.apuntar(servicio, hora, q.tipo);
                    }
                }
                Log.i("MiCamara", "Vídeo recibido de " + enlace.nombre);
            }
            case "caida" -> casero.caida(camara, nombre, o.optBoolean("si"));
            default -> {
                return;
            }
        }
        // Así la tele sabe que el móvil está en casa y no hace falta mandarlo por Telegram.
        Canal c = canal;
        if (c != null && hora != 0) c.enviar(Casa.orden("recibido").put("hora", hora).toString(), null);
    }
}
