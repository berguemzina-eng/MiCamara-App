package com.berguemzina.micamara.red;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Encuentra cámaras en el wifi: pregunta a todas a la vez y, por si alguna no contesta, mira casa por casa. */
public final class Buscador {
    public interface Oyente {
        /** Se llama una vez por cámara, desde otro hilo. */
        void encontrada(String host, int puerto, String nombre);
    }

    private final Red red;
    private final Oyente oyente;
    private final Set<String> vistas = new HashSet<>();
    private volatile boolean parado;

    public Buscador(Red red, Oyente oyente) {
        this.red = red;
        this.oyente = oyente;
    }

    public void parar() {
        parado = true;
    }

    /** Tarda unos segundos y vuelve cuando ha terminado. vecinos: las direcciones del mismo wifi. */
    public void buscar(List<String> vecinos) {
        ExecutorService hilos = Executors.newFixedThreadPool(48);
        hilos.execute(this::preguntarATodas);
        for (String v : vecinos) hilos.execute(() -> mirar(v));
        hilos.shutdown();
        try {
            hilos.awaitTermination(40, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            parado = true;
            hilos.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void mirar(String host) {
        for (int p : Onvif.PUERTOS) {
            if (parado) return;
            try {
                red.abrir(host, p, 900).close();
            } catch (IOException e) {
                continue;
            }
            if (!parado && Onvif.responde(red, host, p, 3000)) {
                avisar(host, p, "");
                return;
            }
        }
    }

    private void preguntarATodas() {
        String pregunta = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><e:Envelope xmlns:e=\"http://www.w3.org/2003/05/soap-envelope\""
                + " xmlns:w=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\" xmlns:d=\"http://schemas.xmlsoap.org/ws/2005/04/discovery\""
                + " xmlns:dn=\"http://www.onvif.org/ver10/network/wsdl\"><e:Header><w:MessageID>uuid:" + UUID.randomUUID()
                + "</w:MessageID><w:To e:mustUnderstand=\"true\">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>"
                + "<w:Action e:mustUnderstand=\"true\">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>"
                + "<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>";
        byte[] b = pregunta.getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket s = red.datagrama()) {
            InetAddress todas = InetAddress.getByName("239.255.255.250");
            s.setSoTimeout(500);
            byte[] sitio = new byte[65535];
            for (int i = 0; i < 10 && !parado; i++) {
                if (i % 3 == 0) s.send(new DatagramPacket(b, b.length, todas, 3702));
                long fin = System.nanoTime() + 500_000_000L;
                while (System.nanoTime() < fin && !parado) {
                    DatagramPacket p = new DatagramPacket(sitio, sitio.length);
                    try {
                        s.receive(p);
                    } catch (SocketTimeoutException e) {
                        break;
                    }
                    leer(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8), p.getAddress().getHostAddress());
                }
            }
        } catch (IOException e) {
            // Sin permiso para preguntar a todas queda el repaso una a una.
        }
    }

    private void leer(String xml, String host) {
        String dirs = Onvif.valor(xml, "XAddrs");
        if (dirs.isEmpty()) return;
        int puerto = 80;
        Matcher m = Pattern.compile("http://(?:\\[[^\\]]*\\]|[^:/\\s]+)(?::(\\d{1,5}))?").matcher(dirs);
        if (m.find() && m.group(1) != null) puerto = Integer.parseInt(m.group(1));
        String nombre = "";
        Matcher n = Pattern.compile("onvif://www\\.onvif\\.org/name/([^\\s<]+)").matcher(xml);
        if (n.find()) {
            try {
                nombre = java.net.URLDecoder.decode(n.group(1), "UTF-8");
            } catch (Exception e) {
                nombre = n.group(1);
            }
        }
        avisar(host, puerto, nombre);
    }

    private void avisar(String host, int puerto, String nombre) {
        synchronized (vistas) {
            if (parado || !vistas.add(host)) return;
        }
        oyente.encontrada(host, puerto, nombre);
    }
}
