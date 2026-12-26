package com.berguemzina.micamara;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.berguemzina.micamara.red.Buscador;
import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.red.Onvif;
import com.berguemzina.micamara.red.Red;
import com.berguemzina.micamara.rtsp.Pista;
import com.berguemzina.micamara.rtsp.Rtsp;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Contra una cámara de mentira (pruebas/camara.py). Hacen falta python3 y ffmpeg. */
public class CamaraTest {
    private static final String CLAVE = "secreta1";
    private Process camara;
    private static int turno;
    private int onvif, rtsp;
    private volatile String voz;

    static File raiz() {
        File f = new File("").getAbsoluteFile();
        while (f != null && !new File(f, "pruebas/camara.py").exists()) f = f.getParentFile();
        return f;
    }

    @Before public void herramientas() throws Exception {
        try {
            Assume.assumeTrue(new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).redirectOutput(new File("/dev/null")).start().waitFor() == 0);
        } catch (IOException e) {
            Assume.assumeTrue("Sin ffmpeg", false);
        }
        turno++;
        onvif = 18000 + turno;
        rtsp = 18554 + turno;
    }

    private void encender(String... mas) throws Exception {
        List<String> o = new ArrayList<>(Arrays.asList("python3", new File(raiz(), "pruebas/camara.py").getPath(), "--onvif", "" + onvif, "--rtsp", "" + rtsp, "--medida", "640x360"));
        o.addAll(Arrays.asList(mas));
        camara = new ProcessBuilder(o).redirectErrorStream(true).start();
        BufferedReader r = new BufferedReader(new InputStreamReader(camara.getInputStream()));
        String l;
        while ((l = r.readLine()) != null && !l.equals("LISTA")) System.out.println(l);
        assertNotNull("La cámara de mentira no arranca", l);
        Thread t = new Thread(() -> {
            try {
                for (String x; (x = r.readLine()) != null; ) if (x.startsWith("VOZ")) voz = x;
            } catch (IOException ignorada) { }
        });
        t.setDaemon(true);
        t.start();
    }

    @After public void apagar() throws Exception {
        if (camara == null) return;
        camara.destroy(); // Ella misma cierra su ffmpeg.
        camara.waitFor(5, TimeUnit.SECONDS);
    }

    private static final class Toma implements Rtsp.Oyente {
        final ByteArrayOutputStream video = new ByteArrayOutputStream();
        final List<Long> horas = new ArrayList<>(), horasSonido = new ArrayList<>();
        Pista v, s;
        int claves, bytesSonido, ancho, alto;
        boolean primeraClave;

        @Override public void conectado(Pista video, Pista sonido) {
            v = video;
            s = sonido;
        }

        @Override public void formato(Pista p, byte[] csd0, byte[] csd1, int an, int al) {
            video.write(csd0, 0, csd0.length);
            if (csd1 != null) video.write(csd1, 0, csd1.length);
            ancho = an;
            alto = al;
        }

        @Override public void imagen(byte[] d, boolean k, long us) {
            if (horas.isEmpty()) primeraClave = k;
            if (k) claves++;
            horas.add(us);
            video.write(d, 0, d.length);
        }

        @Override public void sonido(byte[] d, long us) {
            horasSonido.add(us);
            bytesSonido += d.length;
        }
    }

    private Toma ver(String uri, String clave, int segundos) throws Exception {
        Toma t = new Toma();
        Rtsp r = new Rtsp(Red.NORMAL, uri, "admin", clave, t);
        Thread fin = new Thread(() -> {
            try {
                Thread.sleep(segundos * 1000L);
            } catch (InterruptedException ignorada) { }
            r.close();
        });
        fin.setDaemon(true);
        fin.start();
        r.correr();
        return t;
    }

    /** Las imágenes que ffmpeg consigue sacar de lo recibido; con cualquier error de vídeo, falla. */
    private static int decodificar(Toma t) throws Exception {
        File f = File.createTempFile("toma", ".bin");
        Files.write(f.toPath(), t.video.toByteArray());
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-stats", "-f", t.v.codec.equals("H265") ? "hevc" : "h264", "-i", f.getPath(), "-f", "null", "-")
                .redirectErrorStream(true).start();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; (n = p.getInputStream().read(b)) > 0; ) o.write(b, 0, n);
        assertEquals(0, p.waitFor());
        f.delete();
        String s = o.toString().replace('\r', '\n').trim();
        assertTrue("ffmpeg se queja: " + s, Arrays.stream(s.split("\n")).allMatch(x -> x.isEmpty() || x.startsWith("frame=")));
        String[] l = s.split("\n");
        return Integer.parseInt(l[l.length - 1].replaceAll("frame=\\s*(\\d+).*", "$1"));
    }

    private void comprobar(Toma t, String video, String sonido, int segundos) throws Exception {
        assertEquals(video, t.v.codec);
        assertTrue(t.primeraClave);
        assertEquals(640, t.ancho);
        assertEquals(360, t.alto);
        assertTrue("Solo " + t.horas.size() + " imágenes", t.horas.size() > (segundos - 3) * 15);
        assertEquals(t.horas.size(), decodificar(t));
        for (int i = 1; i < t.horas.size(); i++) assertTrue(t.horas.get(i) > t.horas.get(i - 1));
        // La cámara de mentira arranca a tirones: el ritmo se mide cuando ya va lanzada.
        int medio = t.horas.size() / 2, resto = t.horas.size() - 1 - medio;
        assertEquals(1 / 15.0, (t.horas.get(medio + resto) - t.horas.get(medio)) / 1e6 / resto, .01);
        if (sonido == null) {
            assertNull(t.s);
        } else {
            assertEquals(sonido, t.s.codec);
            assertFalse(t.horasSonido.isEmpty());
        }
    }

    @Test public void todoComoLaNivian() throws Exception {
        encender("--video", "h265", "--audio", "pcmu");
        assertTrue(Onvif.responde(Red.NORMAL, "127.0.0.1", onvif, 2000));
        assertFalse(Onvif.responde(Red.NORMAL, "127.0.0.1", rtsp, 1000));
        Onvif.Ficha f = Onvif.conectar(Red.NORMAL, "127.0.0.1", onvif, "admin", CLAVE);
        assertEquals("NVS-IPC-02-L", f.nombre);
        assertEquals("NIV0012345", f.serie);
        assertEquals(640, f.ancho);
        assertEquals("rtsp://127.0.0.1:" + rtsp + "/sub?a=1&b=2", f.videoBajo);
        // La cámara da otra IP; tiene que valer la que ha contestado.
        assertEquals("rtsp://127.0.0.1:" + rtsp + "/main?a=1&b=2", f.video);
        Toma t = ver(f.video, CLAVE, 6);
        comprobar(t, "H265", "PCMU", 6);
        assertTrue("Sonido: " + t.bytesSonido, t.bytesSonido > 8000 * 3 && t.bytesSonido < 8000 * 8);
    }

    @Test public void h264ConAac() throws Exception {
        encender("--video", "h264", "--audio", "aac");
        Toma t = ver("rtsp://127.0.0.1:" + rtsp + "/main", CLAVE, 5);
        comprobar(t, "H264", "AAC", 5);
        assertEquals(16000, t.s.reloj);
        assertTrue(t.s.config.length >= 2);
    }

    @Test public void soloUdpYSinSonido() throws Exception {
        encender("--solo-udp", "--audio", "no");
        comprobar(ver("rtsp://127.0.0.1:" + rtsp + "/main", CLAVE, 5), "H265", null, 5);
    }

    @Test public void sinCabecerasEnElAnuncio() throws Exception {
        encender("--sin-cabeceras", "--audio", "pcma");
        comprobar(ver("rtsp://127.0.0.1:" + rtsp + "/main", CLAVE, 5), "H265", "PCMA", 5);
    }

    @Test public void claveMala() throws Exception {
        encender();
        try {
            Onvif.conectar(Red.NORMAL, "127.0.0.1", onvif, "admin", "otra");
            fail();
        } catch (ClaveMala bien) { }
        try {
            ver("rtsp://127.0.0.1:" + rtsp + "/main", "otra", 4);
            fail();
        } catch (ClaveMala bien) { }
    }

    @Test public void relojMalPuesto() throws Exception {
        encender("--wsse", "--reloj-mal");
        assertEquals("NIV0012345", Onvif.conectar(Red.NORMAL, "127.0.0.1", onvif, "admin", CLAVE).serie);
        try {
            Onvif.conectar(Red.NORMAL, "127.0.0.1", onvif, "admin", "otra");
            fail();
        } catch (ClaveMala bien) { }
    }

    @Test public void seLePuedeHablar() throws Exception {
        encender("--hablar");
        Toma t = new Toma();
        Rtsp r = new Rtsp(Red.NORMAL, "rtsp://127.0.0.1:" + rtsp + "/main", "admin", CLAVE, t);
        r.pedirVoz();
        Thread boca = new Thread(() -> {
            try {
                Thread.sleep(2000);
                for (int i = 0; i < 150; i++) {
                    r.hablar(new byte[160]);
                    Thread.sleep(20);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
            r.close();
        });
        boca.start();
        r.correr();
        assertEquals("PCMA", r.voz());
        assertEquals("PCMU", t.s.codec);
        assertTrue(String.valueOf(voz), voz != null && voz.startsWith("VOZ 1") || voz != null && voz.startsWith("VOZ 2"));
        assertTrue(t.horas.size() > 20);
    }

    @Test public void siNoSePuedeHablarSeVeIgual() throws Exception {
        encender();
        Toma t = new Toma();
        Rtsp r = new Rtsp(Red.NORMAL, "rtsp://127.0.0.1:" + rtsp + "/main", "admin", CLAVE, t);
        r.pedirVoz();
        Thread fin = new Thread(() -> {
            try {
                Thread.sleep(4000);
            } catch (InterruptedException ignorada) { }
            r.close();
        });
        fin.start();
        r.correr();
        assertNull(r.voz());
        assertTrue(t.horas.size() > 20);
    }

    @Test public void corteDeConexion() throws Exception {
        encender("--cortar", "3");
        long t = System.nanoTime();
        try {
            ver("rtsp://127.0.0.1:" + rtsp + "/main", CLAVE, 15);
            fail();
        } catch (ClaveMala mal) {
            throw mal;
        } catch (IOException bien) { }
        assertTrue(System.nanoTime() - t < 9e9);
    }

    @Test public void laEncuentraEnElWifi() throws Exception {
        onvif = 8000;
        encender("--audio", "no");
        List<String> vistas = new ArrayList<>();
        new Buscador(Red.NORMAL, (h, p, n) -> {
            synchronized (vistas) {
                vistas.add(h + ":" + p);
            }
        }).buscar(Arrays.asList("127.0.0.1", "127.0.0.2"));
        assertTrue(vistas.toString(), vistas.contains("127.0.0.1:8000"));
    }

    @Test public void visionNocturna() throws Exception {
        encender("--noche");
        Onvif.Noche n = Onvif.noche(Red.NORMAL, "127.0.0.1", onvif, "admin", CLAVE, null, null);
        assertEquals("AUTO", n.modo);
        assertEquals(List.of("AUTO", "OFF", "ON"), n.modos);
        assertEquals(List.of("tt:WhiteLight|On", "tt:WhiteLight|Off"), n.ordenes);
        assertEquals("OFF", Onvif.noche(Red.NORMAL, "127.0.0.1", onvif, "admin", CLAVE, "OFF", "tt:WhiteLight|On").modo);
    }

    @Test public void sinVisionNocturna() throws Exception {
        encender();
        Onvif.Noche n = Onvif.noche(Red.NORMAL, "127.0.0.1", onvif, "admin", CLAVE, null, null);
        assertTrue(n.modos.isEmpty() && n.ordenes.isEmpty());
    }
}
