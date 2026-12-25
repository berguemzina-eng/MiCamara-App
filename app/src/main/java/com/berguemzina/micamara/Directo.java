package com.berguemzina.micamara;

import android.content.Context;
import android.media.MediaFormat;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import com.berguemzina.micamara.red.Buscador;
import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.red.Onvif;
import com.berguemzina.micamara.red.Red;
import com.berguemzina.micamara.rtsp.Pista;
import com.berguemzina.micamara.rtsp.Rtsp;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Mantiene en marcha el vídeo de una cámara: conecta, reconecta, suena y graba. Avisa siempre en el hilo de la pantalla. */
final class Directo implements Rtsp.Oyente, Decodificador.Oyente {
    enum Estado { CONECTANDO, EN_VIVO, CORTADO, SIN_WIFI, CLAVE_MALA }

    interface Vista {
        void estado(Estado e);

        void medida(int ancho, int alto);

        void haySonido(boolean si);

        /** Solo si se había preguntado: ¿deja la cámara hablar? */
        default void puedeHablar(boolean si) {}

        void grabado(Uri uri, boolean fallo);
    }

    private final Context contexto;
    private final Camara camara;
    private final Almacen almacen;
    private final Vista vista;
    private final Decodificador decodificador;
    private final Handler pantalla = new Handler(Looper.getMainLooper());
    private final Thread hilo;
    private final boolean pequeno;
    private volatile boolean parado, sonando;
    private volatile Rtsp rtsp;

    private Pista sonido;
    private Altavoz altavoz;
    private MediaFormat formato;
    private Grabador grabador;
    private Microfono microfono;
    /** El último minuto: para rebobinar y para que una grabación empiece en el acto. */
    private final Carrete recientes;

    Directo(Context c, Camara camara, Almacen almacen, Surface lienzo, boolean sonando, boolean pequeno, Vista vista) {
        this.pequeno = pequeno;
        recientes = new Carrete(pequeno ? 0 : 60, Aparato.tele(c) ? 16 << 20 : 40 << 20);
        contexto = c.getApplicationContext();
        this.camara = camara;
        this.almacen = almacen;
        this.sonando = sonando;
        this.vista = vista;
        decodificador = new Decodificador(lienzo, this);
        EnUso.entrar(camara.id);
        hilo = new Thread(this::seguir, "directo");
        hilo.start();
    }

    /** Después de esto ya no se usa el lienzo. Lo que se estuviera grabando queda guardado. */
    void parar() {
        if (parado) return;
        parado = true;
        EnUso.salir(camara.id);
        Rtsp r = rtsp;
        if (r != null) r.close();
        hilo.interrupt();
        hablar(false);
        dejarDeGrabar();
        decodificador.cerrar();
        synchronized (this) {
            if (altavoz != null) altavoz.cerrar();
            altavoz = null;
        }
    }

    /** Abre el micrófono hacia la cámara. Mientras, su sonido calla para que no se acople. */
    synchronized boolean hablar(boolean si) {
        if (microfono != null) microfono.parar();
        microfono = null;
        Rtsp r = rtsp;
        if (!si || parado || r == null || r.voz() == null) return false;
        if (altavoz != null) altavoz.cerrar();
        altavoz = null;
        microfono = new Microfono(r.voz(), b -> {
            try {
                r.hablar(b);
            } catch (IOException e) {
                // Se ha cortado: el directo ya se encarga de volver a conectar.
            }
        });
        return true;
    }

    void sonar(boolean si) {
        sonando = si;
        synchronized (this) {
            if (!si && altavoz != null) {
                altavoz.cerrar();
                altavoz = null;
            }
        }
    }

    synchronized boolean grabar() {
        if (parado || formato == null || recientes.vacio()) return false;
        if (grabador != null) return true;
        Grabador[] g = new Grabador[1];
        g[0] = grabador = new Grabador(contexto, camara.nombre, formato, sonido, (uri, fallo) -> {
            synchronized (this) {
                if (grabador == g[0]) grabador = null;
            }
            // Aunque se haya salido de la pantalla, quien la usa debe saber si el vídeo se guardó.
            pantalla.post(() -> vista.grabado(uri, fallo));
        });
        recientes.volcar(grabador, false);
        return true;
    }

    /** Deja en un archivo el último minuto. Avisa en el hilo de la pantalla; null si no se ha podido. */
    synchronized boolean rebobinar(File destino, Consumer<File> alAcabar) {
        if (parado || formato == null || recientes.segundos() < 2) return false;
        Grabador g = new Grabador(contexto, destino, formato, sonido, (uri, fallo) -> pantalla.post(() -> alAcabar.accept(uri == null ? null : destino)));
        recientes.volcar(g, true);
        g.acabar();
        return true;
    }

    synchronized void dejarDeGrabar() {
        if (grabador != null) grabador.acabar();
        grabador = null;
    }

    private void avisar(Estado e) {
        pantalla.post(() -> {
            if (!parado) vista.estado(e);
        });
    }

    private void seguir() {
        int fallos = 0;
        avisar(Estado.CONECTANDO);
        while (!parado) {
            if (pequeno && camara.videoBajo.isEmpty()) preguntarPequeno(contexto, camara, almacen);
            String direccion = pequeno && !camara.videoBajo.isEmpty() ? camara.videoBajo : camara.video;
            Red red = Wifi.hacia(contexto, camara, direccion);
            if (red == null) {
                avisar(Estado.SIN_WIFI);
                if (!esperar(2000)) return;
                continue;
            }
            long empezo = System.nanoTime();
            try {
                Rtsp r = new Rtsp(red, direccion, camara.usuario, camara.clave, this);
                if (camara.hablar) r.pedirVoz();
                rtsp = r;
                if (parado) return;
                r.correr();
                if (parado) return;
            } catch (ClaveMala e) {
                // Insistir con una contraseña mala puede hacer que la cámara se bloquee.
                avisar(Estado.CLAVE_MALA);
                return;
            } catch (IOException | RuntimeException e) {
                if (parado) return;
                Log.i("MiCamara", "Conexión cortada: " + e);
            } finally {
                olvidar();
            }
            fallos = System.nanoTime() - empezo > 20_000_000_000L ? 1 : fallos + 1;
            avisar(fallos < 2 ? Estado.CONECTANDO : Estado.CORTADO);
            if (fallos % 4 == 2 && red instanceof Wifi) volverAEncontrar((Wifi) red);
            if (!esperar(Math.min(5000, 700L * fallos))) return;
        }
    }

    private boolean esperar(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            return false;
        }
        return !parado;
    }

    /** El router puede darle otra dirección a la cámara: se la busca por su número de serie. */
    private void volverAEncontrar(Wifi red) {
        if (camara.serie.isEmpty() || camara.puerto == 0) return;
        List<String[]> vistas = new ArrayList<>();
        buscar(contexto, red, new Buscador(red, (host, puerto, nombre) -> {
            synchronized (vistas) {
                vistas.add(new String[]{host, "" + puerto});
            }
        }));
        List<String[]> copia;
        synchronized (vistas) {
            copia = new ArrayList<>(vistas);
        }
        for (String[] v : copia) {
            if (parado) return;
            int puerto = Integer.parseInt(v[1]);
            try {
                if (!camara.serie.equals(Onvif.serie(red, v[0], puerto, camara.usuario, camara.clave))) continue;
                Onvif.Ficha f = Onvif.conectar(red, v[0], puerto, camara.usuario, camara.clave);
                camara.host = v[0];
                camara.puerto = puerto;
                camara.video = f.video;
                camara.videoBajo = f.videoBajo;
                almacen.cambiar(camara.id, c -> {
                    c.host = camara.host;
                    c.puerto = camara.puerto;
                    c.video = camara.video;
                    c.videoBajo = camara.videoBajo;
                });
                return;
            } catch (IOException e) {
                // Será otra cámara.
            }
        }
    }

    /** Las cámaras guardadas con versiones anteriores no saben cuál es su vídeo pequeño. */
    static void preguntarPequeno(Context c, Camara camara, Almacen almacen) {
        if (camara.puerto == 0) return;
        Red red = Wifi.hacia(c, camara, camara.video);
        if (red == null) return;
        try {
            String v = Onvif.conectar(red, camara.host, camara.puerto, camara.usuario, camara.clave).videoBajo;
            camara.videoBajo = v;
            almacen.cambiar(camara.id, x -> x.videoBajo = v);
        } catch (IOException e) {
            // Se usa el grande y ya se preguntará otro día.
        }
    }

    static void buscar(Context c, Wifi red, Buscador b) {
        WifiManager.MulticastLock m = c.getApplicationContext().getSystemService(WifiManager.class).createMulticastLock("buscar");
        m.setReferenceCounted(false);
        m.acquire();
        try {
            b.buscar(red.vecinos());
        } finally {
            m.release();
        }
    }

    private synchronized void olvidar() {
        dejarDeGrabar();
        decodificador.parar();
        if (altavoz != null) altavoz.cerrar();
        altavoz = null;
        formato = null;
        recientes.vaciar();
    }

    @Override public void conectado(Pista video, Pista son) {
        synchronized (this) {
            sonido = son;
        }
        Rtsp r = rtsp;
        boolean voz = r != null && r.voz() != null;
        pantalla.post(() -> {
            if (!parado) vista.haySonido(son != null);
            if (!parado && camara.hablar) vista.puedeHablar(voz);
        });
    }

    static MediaFormat formatoVideo(String mime, byte[] csd0, byte[] csd1, int ancho, int alto) {
        MediaFormat f = MediaFormat.createVideoFormat(mime, ancho > 0 ? ancho : 1920, alto > 0 ? alto : 1080);
        f.setByteBuffer("csd-0", ByteBuffer.wrap(csd0));
        if (csd1 != null) f.setByteBuffer("csd-1", ByteBuffer.wrap(csd1));
        return f;
    }

    @Override public void formato(Pista video, byte[] csd0, byte[] csd1, int ancho, int alto) {
        String mime = video.codec.equals("H265") ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC;
        MediaFormat f = formatoVideo(mime, csd0, csd1, ancho, alto);
        synchronized (this) {
            dejarDeGrabar(); // Un MP4 no puede cambiar de formato a la mitad.
            formato = f;
            recientes.vaciar();
        }
        if (!parado) decodificador.formato(mime, csd0, csd1, ancho, alto);
    }

    @Override public void imagen(byte[] d, boolean clave, long us) {
        if (parado) return;
        synchronized (this) {
            recientes.video(d, clave, us);
            if (grabador != null) grabador.video(d, clave, us);
        }
        decodificador.imagen(d, clave, us);
    }

    @Override public void sonido(byte[] d, long us) {
        synchronized (this) {
            if (parado) return;
            recientes.sonido(d, us);
            if (grabador != null) grabador.sonido(d, us);
            if (!sonando || sonido == null || microfono != null) return;
            if (altavoz == null) altavoz = new Altavoz(sonido);
            altavoz.sonido(d, us);
        }
    }

    @Override public void medida(int ancho, int alto) {
        pantalla.post(() -> {
            if (!parado) vista.medida(ancho, alto);
        });
    }

    @Override public void primeraImagen() {
        avisar(Estado.EN_VIVO);
    }
}
