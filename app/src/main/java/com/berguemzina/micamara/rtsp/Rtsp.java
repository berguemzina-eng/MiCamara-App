package com.berguemzina.micamara.rtsp;

import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.red.Digest;
import com.berguemzina.micamara.red.Red;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recibe el vídeo de la cámara. correr() se queda en marcha hasta que se corta o se llama a close(). */
public final class Rtsp implements Closeable {
    public interface Oyente {
        /** Ya se sabe qué manda la cámara; sonido es null si no manda o no se entiende. */
        void conectado(Pista video, Pista sonido);

        /** Antes de la primera imagen, y otra vez si la cámara cambia de formato. */
        void formato(Pista video, byte[] csd0, byte[] csd1, int ancho, int alto);

        void imagen(byte[] datos, boolean clave, long us);

        void sonido(byte[] datos, long us);
    }

    private static final int ESPERA = 8000;
    private static final long SIN_SENAL = 10_000_000_000L;
    private static final Pattern DIRECCION = Pattern.compile("(?i)^rtsp://(?:([^:/@]*)(?::([^/@]*))?@)?(\\[[^\\]]*\\]|[^:/?]+)(?::(\\d+))?(.*)$", Pattern.DOTALL);

    private static final class Respuesta {
        int codigo;
        final Map<String, String> cab = new HashMap<>();
        final List<String> permisos = new ArrayList<>();
        String cuerpo = "";
    }

    private final Red red;
    private final Oyente oyente;
    private final String host, uri, usuario, clave;
    private final int puerto;
    private final boolean dejarBasic;
    private static final String VUELTA = "Require: www.onvif.org/ver20/backchannel\r\n";
    private boolean pedirVoz;
    private volatile Pista voz;
    private int canalVoz, numeroVoz = (int) (Math.random() * 30000), horaVoz = (int) (Math.random() * 1e9);
    private final int origenVoz = (int) (Math.random() * Integer.MAX_VALUE);
    private volatile boolean cerrado, recibiendo;
    private volatile Socket socket;
    private InputStream in;
    private final Object escritura = new Object();
    private int orden;
    private Digest digest;
    private String sesion;
    private long cadaCuanto = 25_000_000_000L;
    private volatile long ultimoPaquete;
    private final Map<Integer, Desempaquetador> canales = new HashMap<>();
    private final List<DatagramSocket> udp = new ArrayList<>();
    private volatile IOException falloUdp;

    public Rtsp(Red red, String direccion, String usuario, String clave, Oyente oyente) throws IOException {
        this(red, direccion, usuario, clave, true, oyente);
    }

    /** dejarBasic: si se admite mandar la contraseña sin cifrar a una cámara que no sepa otra cosa. */
    public Rtsp(Red red, String direccion, String usuario, String clave, boolean dejarBasic, Oyente oyente) throws IOException {
        this.dejarBasic = dejarBasic;
        Matcher m = DIRECCION.matcher(direccion.trim());
        if (!m.matches()) throw new IOException("La dirección del vídeo no es válida");
        this.red = red;
        this.oyente = oyente;
        this.usuario = usuario.isEmpty() && m.group(1) != null ? m.group(1) : usuario;
        this.clave = clave.isEmpty() && m.group(2) != null ? m.group(2) : clave;
        host = m.group(3);
        puerto = m.group(4) == null ? 554 : Integer.parseInt(m.group(4));
        uri = "rtsp://" + host + ":" + puerto + m.group(5);
    }

    /** Antes de correr(): preguntar a la cámara si deja hablar. */
    public void pedirVoz() {
        pedirVoz = true;
    }

    /** "PCMU" o "PCMA" si la cámara deja hablar; null si no. Se sabe a partir de conectado(). */
    public String voz() {
        Pista v = voz;
        return v == null ? null : v.codec;
    }

    /** Manda a la cámara un trozo de sonido ya en su formato. */
    public void hablar(byte[] g711) throws IOException {
        Pista v = voz;
        Socket s = socket;
        if (v == null || s == null || !recibiendo) return;
        int n = g711.length + 12;
        byte[] b = new byte[n + 4];
        b[0] = '$';
        b[1] = (byte) canalVoz;
        b[2] = (byte) (n >> 8);
        b[3] = (byte) n;
        b[4] = (byte) 0x80;
        b[5] = (byte) v.tipo;
        b[6] = (byte) (numeroVoz >> 8);
        b[7] = (byte) numeroVoz++;
        for (int i = 0; i < 4; i++) {
            b[8 + i] = (byte) (horaVoz >> 24 - 8 * i);
            b[12 + i] = (byte) (origenVoz >> 24 - 8 * i);
        }
        horaVoz += g711.length;
        System.arraycopy(g711, 0, b, 16, g711.length);
        synchronized (escritura) {
            s.getOutputStream().write(b);
        }
    }

    @Override public void close() {
        cerrado = true;
        // Si ya hay vídeo, el hilo que lo recibe se despide de la cámara y cierra él.
        if (!recibiendo) cerrarTodo();
    }

    private void cerrarTodo() {
        Socket s = socket;
        try {
            if (s != null) s.close();
        } catch (IOException ignorada) {
            // Ya estaba cerrado.
        }
        synchronized (udp) {
            for (DatagramSocket d : udp) d.close();
        }
    }

    public void correr() throws IOException {
        try {
            Socket s = red.abrir(host, puerto, ESPERA);
            socket = s;
            if (cerrado) throw new EOFException();
            in = new BufferedInputStream(s.getInputStream(), 1 << 16);
            String base = preparar();
            recibiendo = true;
            recibir(base);
        } finally {
            if (sesion != null) {
                try {
                    // Hay cámaras con pocas plazas: despedirse deja la nuestra libre.
                    escribir("TEARDOWN", uri, "");
                } catch (IOException ignorada) {
                    // Ya no había conexión.
                }
            }
            cerrarTodo();
        }
    }

    private String preparar() throws IOException {
        Respuesta d = pedir("DESCRIBE", uri, "Accept: application/sdp\r\n" + (pedirVoz ? VUELTA : ""));
        if (pedirVoz && d.codigo / 100 != 2 && d.codigo != 401) d = pedir("DESCRIBE", uri, "Accept: application/sdp\r\n");
        exigir(d);
        String base = d.cab.getOrDefault("content-base", d.cab.getOrDefault("content-location", uri));
        Pista.Sdp sdp = Pista.leer(d.cuerpo);
        Pista video = null, sonido = null, hacia = null;
        for (Pista p : sdp.pistas) {
            if (p.codec == null) continue;
            if (p.esVideo && video == null) video = p;
            if (!p.esVideo && !p.haciaCamara && sonido == null) sonido = p;
            if (pedirVoz && p.haciaCamara && hacia == null && p.codec.startsWith("PCM")) hacia = p;
        }
        if (video == null) throw new IOException("El vídeo viene en un formato que la app no entiende");
        String todo = juntar(base, sdp.control);
        boolean porUdp = poner(video, juntar(base, video.control), 0, false);
        if (sonido != null) {
            try {
                poner(sonido, juntar(base, sonido.control), 2, porUdp);
            } catch (ClaveMala e) {
                throw e;
            } catch (RespuestaMala e) {
                sonido = null; // Mejor ver sin oír que nada.
            }
        }
        if (hacia != null && !porUdp) {
            Respuesta r = pedir("SETUP", juntar(base, hacia.control), "Transport: RTP/AVP/TCP;unicast;interleaved=4-5\r\n" + VUELTA);
            if (r.codigo / 100 == 2) {
                Matcher m = Pattern.compile("interleaved\\s*=\\s*(\\d+)").matcher(r.cab.getOrDefault("transport", ""));
                canalVoz = m.find() ? Integer.parseInt(m.group(1)) : 4;
                voz = hacia;
            }
        }
        oyente.conectado(video, sonido);
        ultimoPaquete = System.nanoTime();
        exigir(pedir("PLAY", todo, "Range: npt=0.000-\r\n" + (voz != null ? VUELTA : "")));
        return todo;
    }

    private static final class RespuestaMala extends IOException {
        final int codigo;

        RespuestaMala(int codigo) {
            super(codigo == 453 || codigo == 503 ? "La cámara está ocupada (" + codigo + ")" : "La cámara no da el vídeo (" + codigo + ")");
            this.codigo = codigo;
        }
    }

    private static void exigir(Respuesta r) throws IOException {
        if (r.codigo == 401 || r.codigo == 403) throw new ClaveMala();
        if (r.codigo / 100 != 2) throw new RespuestaMala(r.codigo);
    }

    /** Devuelve true si el vídeo va por UDP. */
    private boolean poner(Pista p, String control, int canal, boolean porUdp) throws IOException {
        Desempaquetador des = new Desempaquetador(p, oyente);
        if (!porUdp) {
            Respuesta r = pedir("SETUP", control, "Transport: RTP/AVP/TCP;unicast;interleaved=" + canal + "-" + (canal + 1) + "\r\n");
            if (r.codigo != 461) {
                exigir(r);
                Matcher m = Pattern.compile("interleaved\\s*=\\s*(\\d+)").matcher(r.cab.getOrDefault("transport", ""));
                canales.put(m.find() ? Integer.parseInt(m.group(1)) : canal, des);
                return false;
            }
        }
        DatagramSocket[] par = pareja();
        Respuesta r = pedir("SETUP", control, "Transport: RTP/AVP;unicast;client_port=" + par[0].getLocalPort() + "-" + par[1].getLocalPort() + "\r\n");
        exigir(r);
        Matcher m = Pattern.compile("server_port\\s*=\\s*(\\d+)").matcher(r.cab.getOrDefault("transport", ""));
        if (m.find()) {
            // Un paquete vacío hacia la cámara para que el cortafuegos deje entrar los suyos.
            byte[] nada = {(byte) 0x80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            par[0].send(new DatagramPacket(nada, nada.length, InetAddress.getByName(host), Integer.parseInt(m.group(1))));
        }
        InetAddress camara = InetAddress.getByName(host);
        Thread t = new Thread(() -> {
            byte[] b = new byte[65535];
            try {
                while (!cerrado) {
                    DatagramPacket q = new DatagramPacket(b, b.length);
                    par[0].receive(q);
                    if (!camara.equals(q.getAddress())) continue;
                    ultimoPaquete = System.nanoTime();
                    synchronized (canales) {
                        des.paquete(b, q.getLength());
                    }
                }
            } catch (IOException e) {
                falloUdp = e;
            }
        }, "udp");
        t.setDaemon(true);
        t.start();
        return true;
    }

    private DatagramSocket[] pareja() throws IOException {
        for (int i = 0; i < 30; i++) {
            int p = 20000 + 2 * (int) (Math.random() * 15000);
            DatagramSocket a, b;
            try {
                a = new DatagramSocket(p);
                try {
                    b = new DatagramSocket(p + 1);
                } catch (IOException e) {
                    a.close();
                    throw e;
                }
            } catch (IOException e) {
                continue;
            }
            a.setReceiveBufferSize(1 << 20);
            synchronized (udp) {
                udp.add(a);
                udp.add(b);
            }
            return new DatagramSocket[]{a, b};
        }
        throw new IOException("No hay puertos libres");
    }

    private void recibir(String todo) throws IOException {
        long ultimoSaludo = System.nanoTime();
        while (!cerrado) {
            if (falloUdp != null) throw falloUdp;
            long ahora = System.nanoTime();
            if (ahora - ultimoPaquete > SIN_SENAL) throw new SocketTimeoutException("La cámara ha dejado de mandar vídeo");
            if (ahora - ultimoSaludo > cadaCuanto) {
                ultimoSaludo = ahora;
                escribir("GET_PARAMETER", todo, "");
            }
            socket.setSoTimeout(1000);
            int c;
            try {
                c = in.read();
            } catch (SocketTimeoutException e) {
                continue;
            }
            socket.setSoTimeout(ESPERA);
            Respuesta r = mensaje(c);
            // La contraseña de un solo uso ha caducado: se vuelve a saludar con la nueva.
            if (r != null && r.codigo == 401 && renovar(r)) escribir("OPTIONS", todo, "");
        }
    }

    private boolean renovar(Respuesta r) {
        Digest d = Digest.de(r.permisos, dejarBasic);
        if (d != null) digest = d;
        return d != null;
    }

    private Respuesta pedir(String metodo, String a, String cabeceras) throws IOException {
        for (int vez = 0; ; vez++) {
            escribir(metodo, a, cabeceras);
            Respuesta r;
            do r = mensaje(in.read()); while (r == null);
            if (r.codigo == 401 && vez < 1 && renovar(r)) continue;
            String s = r.cab.get("session");
            if (s != null && r.codigo / 100 == 2) {
                sesion = s.split(";")[0].trim();
                Matcher m = Pattern.compile("timeout\\s*=\\s*(\\d+)").matcher(s);
                if (m.find()) cadaCuanto = Math.max(5, Math.min(25, Integer.parseInt(m.group(1)) / 2)) * 1_000_000_000L;
            }
            return r;
        }
    }

    private void escribir(String metodo, String a, String cabeceras) throws IOException {
        StringBuilder b = new StringBuilder(metodo).append(' ').append(a).append(" RTSP/1.0\r\nCSeq: ").append(++orden)
                .append("\r\nUser-Agent: MiCamara\r\n");
        if (digest != null) b.append("Authorization: ").append(digest.cabecera(metodo, a, usuario, clave)).append("\r\n");
        if (sesion != null) b.append("Session: ").append(sesion).append("\r\n");
        b.append(cabeceras).append("\r\n");
        Socket s = socket;
        synchronized (escritura) {
            s.getOutputStream().write(b.toString().getBytes(StandardCharsets.UTF_8));
            s.getOutputStream().flush();
        }
    }

    /** Un paquete de vídeo (devuelve null) o una respuesta escrita. c es el primer byte, ya leído. */
    private Respuesta mensaje(int c) throws IOException {
        if (c < 0) throw new EOFException("La cámara ha cerrado la conexión");
        if (c == '$') {
            int canal = byteSeguro(), n = byteSeguro() << 8 | byteSeguro();
            byte[] b = todo(n);
            ultimoPaquete = System.nanoTime();
            Desempaquetador d = canales.get(canal);
            if (d != null) d.paquete(b, n);
            return null;
        }
        if (c < 'A' || c > 'Z') return null; // Restos: se saltan hasta volver a encontrar el hilo.
        String l = (char) c + linea();
        Respuesta r = new Respuesta();
        String[] p = l.split(" ", 3);
        if (l.startsWith("RTSP/") && p.length > 1) {
            try {
                r.codigo = Integer.parseInt(p[1].trim());
            } catch (NumberFormatException e) {
                throw new IOException("Respuesta sin sentido");
            }
        }
        while (!(l = linea()).isEmpty()) {
            int i = l.indexOf(':');
            if (i < 0) continue;
            String n = l.substring(0, i).trim().toLowerCase(Locale.ROOT), v = l.substring(i + 1).trim();
            if (n.equals("www-authenticate")) r.permisos.add(v);
            else r.cab.put(n, v);
        }
        int largo;
        try {
            largo = Integer.parseInt(r.cab.getOrDefault("content-length", "0"));
        } catch (NumberFormatException e) {
            largo = 0;
        }
        if (largo < 0 || largo > 1 << 18) throw new IOException("Respuesta demasiado grande");
        r.cuerpo = new String(todo(largo), StandardCharsets.UTF_8);
        return r.codigo == 0 ? null : r; // Sin código, es una petición de la cámara y no una respuesta.
    }

    private int byteSeguro() throws IOException {
        int c = in.read();
        if (c < 0) throw new EOFException("La cámara ha cerrado la conexión");
        return c;
    }

    private byte[] todo(int n) throws IOException {
        byte[] b = new byte[n];
        for (int i = 0; i < n; ) {
            int k = in.read(b, i, n - i);
            if (k < 0) throw new EOFException("La cámara ha cerrado la conexión");
            i += k;
        }
        return b;
    }

    private String linea() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = byteSeguro()) != '\n') {
            if (b.size() > 8192) throw new IOException("Respuesta sin sentido");
            if (c != '\r') b.write(c);
        }
        return b.toString("UTF-8");
    }

    static String juntar(String base, String control) {
        if (control.isEmpty() || control.equals("*")) return base;
        if (control.regionMatches(true, 0, "rtsp://", 0, 7)) return control;
        return base.endsWith("/") ? base + control : base + "/" + control;
    }
}
