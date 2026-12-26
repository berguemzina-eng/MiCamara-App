package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.text.format.DateFormat;
import android.util.Log;

import java.io.IOException;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Manda los avisos por Telegram cuando el móvil no está en casa para recibirlos. Lo hace el aparato que vigila. */
final class Mensajero {
    /** Lo que se espera a que un móvil de la casa diga que lo tiene. */
    private static final long ACUSE = 15_000;
    /** Los bots no pueden mandar vídeos más grandes. */
    private static final long MAXIMO = 49L << 20;
    private static final Map<Long, CompletableFuture<Boolean>> mandados = new ConcurrentHashMap<>();

    interface Envio {
        void mandar(Telegram t) throws IOException;
    }

    private Mensajero() {}

    static void aviso(Context c, Estacion e, String camara, Historial.Suceso s, byte[] jpeg, boolean persona, int quieto) {
        CompletableFuture<Boolean> f = new CompletableFuture<>();
        if (mandados.size() > 50) mandados.clear();
        mandados.put(s.hora, f);
        String texto = (quieto > 0 ? "⚠️ " + t("Alguien lleva ") + quieto + t(" min en ") : persona ? t("Una persona en ") : t("Movimiento en ")) + camara + ", " + DateFormat.getTimeFormat(c).format(new Date());
        new Thread(() -> f.complete(mandar(c, e, s.hora, x -> x.foto(jpeg, texto))), "telegram").start();
    }

    /** El vídeo solo va si antes ha ido la foto. */
    static void video(Context c, String camara, Historial.Suceso s) {
        CompletableFuture<Boolean> f = mandados.remove(s.hora);
        if (f == null) return;
        new Thread(() -> {
            try {
                if (!f.get(3, TimeUnit.MINUTES) || !s.video.exists() || s.video.length() > MAXIMO) return;
            } catch (Exception x) {
                return;
            }
            intentar(new Almacen(c).telegram(), x -> x.video(s.video, camara));
        }, "telegram").start();
    }

    static void caida(Context c, Estacion e, String camara, long hora, boolean si) {
        String texto = si ? camara + t(" no contesta") + ". " + t("Puede haberse apagado o quedado sin wifi.") : camara + t(" vuelve a funcionar");
        new Thread(() -> mandar(c, e, hora, x -> x.escribir(texto)), "telegram").start();
    }

    private static boolean mandar(Context c, Estacion e, long hora, Envio que) {
        Telegram t = new Almacen(c).telegram();
        if (!t.listo()) return false;
        // Si vigila el propio móvil, ya lo tiene la persona en la mano.
        if (!t.siempre && (e == null || e.recibido(hora, ACUSE))) {
            Log.i("MiCamara", "Hay alguien en casa: no se manda por Telegram");
            return false;
        }
        return intentar(t, que);
    }

    static boolean intentar(Telegram t, Envio que) {
        for (int i = 0; i < 4; i++) {
            try {
                if (i > 0) Thread.sleep(3000L << 2 * (i - 1)); // 3, 12 y 48 segundos
                que.mandar(t);
                Log.i("MiCamara", "Mandado por Telegram");
                return true;
            } catch (Telegram.Rechazo x) {
                Log.w("MiCamara", "Telegram no lo acepta: " + x.getMessage());
                if (x.codigo != 429 && x.codigo < 500) return false;
            } catch (IOException x) {
                // Sin el mensaje entero: podría llevar la dirección, y en ella va el token.
                Log.i("MiCamara", "Telegram no contesta: " + x.getClass().getSimpleName());
            } catch (InterruptedException x) {
                return false;
            }
        }
        return false;
    }
}
