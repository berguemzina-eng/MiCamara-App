package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.util.Log;

import com.berguemzina.micamara.red.Canal;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Atiende a los otros aparatos de la casa. En la tele está siempre en marcha. */
final class Estacion {
    interface Oyente {
        void conectado(String nombre);

        void camaras(int cuantas);
    }

    /** La clave del QR que se está enseñando ahora mismo, y a quién contarle que la han usado. */
    static volatile byte[] ofrecida;
    static volatile Oyente alEmparejar;

    private static final long LATIDO = 4 * 60_000;

    private final Context contexto;
    private final Almacen almacen;
    private final List<Canal> escuchan = new CopyOnWriteArrayList<>();
    private final java.util.Set<Long> recibidos = new java.util.HashSet<>();
    private volatile boolean parada;
    private ServerSocket puerta;
    private DatagramSocket timbre;

    Estacion(Context c) {
        contexto = c;
        almacen = new Almacen(c);
        new Thread(this::atender, "estacion").start();
        new Thread(this::contestar, "timbre").start();
        new Thread(this::latir, "latido").start();
    }

    synchronized void parar() {
        parada = true;
        try {
            if (puerta != null) puerta.close();
        } catch (IOException e) {
            // Ya estaba cerrada.
        }
        if (timbre != null) timbre.close();
        for (Canal c : escuchan) c.close();
        notifyAll();
    }

    private byte[] clave(byte[] id) {
        byte[] o = ofrecida;
        if (o != null && Arrays.equals(Canal.idDe(o), id)) return o;
        for (Enlace e : almacen.enlaces()) if (!e.llamo && e.es(id)) return e.clave;
        return null;
    }

    private void atender() {
        while (!parada) {
            try (ServerSocket s = new ServerSocket()) {
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(Casa.PUERTO), 8);
                synchronized (this) {
                    if (parada) return;
                    puerta = s;
                }
                Log.i("MiCamara", "Esperando a otros aparatos");
                while (!parada) {
                    Socket x = s.accept();
                    new Thread(() -> hablar(x), "visita").start();
                }
            } catch (IOException e) {
                if (parada) return;
                Log.w("MiCamara", "No se puede esperar a otros aparatos", e);
                dormir(5000);
            }
        }
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Contesta a quien nos busca porque el router nos ha cambiado la dirección. */
    private void contestar() {
        while (!parada) {
            try (DatagramSocket s = new DatagramSocket(null)) {
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(Casa.PUERTO));
                synchronized (this) {
                    if (parada) return;
                    timbre = s;
                }
                DatagramPacket p = new DatagramPacket(new byte[64], 64);
                while (!parada) {
                    p.setLength(64);
                    s.receive(p);
                    byte[] q = Arrays.copyOf(p.getData(), p.getLength());
                    for (Enlace e : almacen.enlaces()) {
                        if (e.llamo || !Arrays.equals(q, Casa.pregunta(e.clave))) continue;
                        byte[] r = Casa.respuesta(e.clave);
                        s.send(new DatagramPacket(r, r.length, p.getSocketAddress()));
                    }
                }
            } catch (IOException e) {
                if (!parada) dormir(5000);
            }
        }
    }

    private void latir() {
        while (true) {
            synchronized (this) {
                if (parada) return;
                try {
                    wait(LATIDO);
                } catch (InterruptedException e) {
                    return;
                }
                if (parada) return;
            }
            difundir(Casa.orden("vivo"), null);
        }
    }

    private void hablar(Socket x) {
        Canal c = null;
        try {
            x.setTcpNoDelay(true);
            x.setKeepAlive(true);
            x.setSoTimeout(15_000);
            c = Canal.atender(x, this::clave);
            while (!parada) {
                Canal.Mensaje m = c.recibir();
                JSONObject o = new JSONObject(m.texto);
                String que = o.optString("que");
                if (que.equals("escuchar")) {
                    seguir(c, o.optLong("desde"));
                    return;
                }
                entender(c, que, o, m.datos);
            }
        } catch (IOException | JSONException | RuntimeException e) {
            Log.i("MiCamara", "Visita terminada: " + e);
        } finally {
            if (c != null) {
                escuchan.remove(c);
                c.close();
            }
        }
    }

    private void entender(Canal c, String que, JSONObject o, byte[] datos) throws IOException, JSONException {
        JSONObject r = Casa.orden("bien");
        switch (que) {
            case "hola" -> {
                byte[] k = clave(c.id);
                Enlace e = new Enlace();
                e.clave = k;
                String n = o.optString("nombre", t("Otro aparato"));
                almacen.enlace(e, y -> {
                    y.nombre = n;
                    y.host = c.host();
                });
                Oyente l = alEmparejar;
                if (Arrays.equals(k, ofrecida) && l != null) l.conectado(n);
                r.put("nombre", Casa.yo(contexto)).put("tele", Aparato.tele(contexto));
            }
            case "camaras" -> {
                List<Camara> l = lista(o);
                almacen.recibir(conSuVigilancia(l));
                Vigilante.ajustar(contexto);
                Oyente y = alEmparejar;
                if (y != null) y.camaras(l.size());
            }
            case "vigilar" -> {
                almacen.recibir(lista(o));
                Almacen.Vigilancia v = almacen.vigilancia();
                v.leer(o.optJSONObject("ajustes") == null ? new JSONObject() : o.getJSONObject("ajustes"));
                almacen.vigilancia(v);
                if (o.optJSONObject("telegram") != null) almacen.telegram(Telegram.de(o.getJSONObject("telegram")));
                Vigilante.ajustar(contexto);
            }
            case "aviso" -> {
                Almacen.Vigilancia v = almacen.vigilancia();
                AvisoPantalla.ensenar(contexto, o.optString("nombre"), datos, Que.de(o), null, o.optInt("esquina", v.esquina) & 3, Math.max(0, Math.min(2, o.optInt("tamano", v.tamano))));
            }
            default -> r = Casa.orden("nada");
        }
        c.enviar(r.toString(), null);
    }

    private static List<Camara> lista(JSONObject o) throws JSONException {
        List<Camara> l = new ArrayList<>();
        JSONArray a = o.getJSONArray("lista");
        for (int i = 0; i < a.length(); i++) l.add(Camara.de(a.getJSONObject(i)));
        return l;
    }

    /** Recibir otra vez las cámaras no apaga la vigilancia que ya hacía este aparato. */
    private List<Camara> conSuVigilancia(List<Camara> l) {
        for (Camara n : l) for (Camara x : almacen.camaras()) if (x.id.equals(n.id)) {
            n.vigilar = x.vigilar;
            n.zona = x.zona;
            n.sitios = x.sitios;
        }
        return l;
    }

    /** A quien se queda escuchando se le manda lo que se ha perdido y, desde ahí, todo lo que pase. */
    private void seguir(Canal c, long desde) throws IOException {
        List<Historial.Suceso> perdidos = new ArrayList<>();
        for (Historial.Suceso s : Historial.todos(contexto)) if (s.hora > desde && !s.nadie.exists() && perdidos.size() < 30) perdidos.add(0, s);
        for (Historial.Suceso s : perdidos) {
            if (!s.foto.exists()) continue;
            c.enviar(suceso("aviso", s, true).toString(), Files.readAllBytes(s.foto.toPath()));
            if (s.video.exists()) c.enviar(suceso("video", s, true).toString(), Files.readAllBytes(s.video.toPath()));
        }
        escuchan.add(c);
        Log.i("MiCamara", "Un aparato escucha los avisos");
        c.espera(0);
        while (!parada) {
            try {
                JSONObject o = new JSONObject(c.recibir().texto);
                if (!o.optString("que").equals("recibido")) continue;
                synchronized (recibidos) {
                    if (recibidos.size() > 200) recibidos.clear();
                    recibidos.add(o.optLong("hora"));
                    recibidos.notifyAll();
                }
            } catch (JSONException e) {
                throw new IOException(e);
            }
        }
    }

    /** ¿Ha dicho algún móvil que tiene ese aviso? Uno que se ha ido de casa parece conectado un buen rato, pero no contesta. */
    boolean recibido(long hora, long ms) {
        long fin = System.nanoTime() + ms * 1_000_000;
        synchronized (recibidos) {
            while (!recibidos.contains(hora)) {
                long queda = (fin - System.nanoTime()) / 1_000_000;
                if (queda <= 0 || parada || escuchan.isEmpty()) return false;
                try {
                    recibidos.wait(Math.min(queda, 1000));
                } catch (InterruptedException e) {
                    return false;
                }
            }
            return true;
        }
    }

    private JSONObject suceso(String que, Historial.Suceso s, boolean viejo) {
        try {
            String n = "";
            for (Camara c : almacen.camaras()) if (c.id.equals(s.camara)) n = c.nombre;
            return Que.de(s).poner(Casa.orden(que).put("camara", s.camara).put("nombre", n).put("hora", s.hora).put("viejo", viejo));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    void difundir(JSONObject o, byte[] datos) {
        for (Canal c : escuchan) {
            // Uno que no contesta no puede retrasar a los demás.
            new Thread(() -> {
                try {
                    c.enviar(o.toString(), datos);
                } catch (IOException e) {
                    escuchan.remove(c);
                    c.close();
                }
            }, "difundir").start();
        }
    }

    void aviso(Historial.Suceso s, byte[] jpeg, Que q) {
        JSONObject o = suceso("aviso", s, false);
        try {
            q.poner(o);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        difundir(o, jpeg);
    }

    void video(Historial.Suceso s) {
        if (escuchan.isEmpty()) return;
        try {
            if (s.video.length() < 20 << 20) difundir(suceso("video", s, false), Files.readAllBytes(s.video.toPath()));
        } catch (IOException e) {
            Log.i("MiCamara", "Vídeo sin mandar: " + e);
        }
    }

    void caida(Camara c, long hora, boolean si) {
        try {
            difundir(Casa.orden("caida").put("camara", c.id).put("nombre", c.nombre).put("hora", hora).put("si", si), null);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
