package com.berguemzina.micamara.red;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lo justo de HTTP para hablar con una cámara: un POST y su respuesta. */
final class Http {
    private static final int MAXIMO = 1 << 20;

    static final class Respuesta {
        int codigo;
        final List<String> permisos = new ArrayList<>();
        String cuerpo = "";
    }

    private Http() {}

    static Respuesta post(Red red, String host, int puerto, String ruta, String cuerpo, String permiso, int espera) throws IOException {
        byte[] datos = cuerpo.getBytes(StandardCharsets.UTF_8);
        try (Socket s = red.abrir(host, puerto, espera)) {
            String cab = "POST " + ruta + " HTTP/1.1\r\nHost: " + host + ":" + puerto
                    + "\r\nContent-Type: application/soap+xml; charset=utf-8\r\nContent-Length: " + datos.length
                    + (permiso == null ? "" : "\r\nAuthorization: " + permiso) + "\r\nConnection: close\r\n\r\n";
            ByteArrayOutputStream todo = new ByteArrayOutputStream();
            todo.write(cab.getBytes(StandardCharsets.UTF_8));
            todo.write(datos);
            s.getOutputStream().write(todo.toByteArray());
            s.getOutputStream().flush();
            return leer(new BufferedInputStream(s.getInputStream()));
        }
    }

    private static Respuesta leer(InputStream in) throws IOException {
        Respuesta r = new Respuesta();
        int largo;
        boolean trozos;
        do { // Algunas mandan antes un "100 Continue".
            String l = linea(in);
            String[] p = l.split(" ", 3);
            if (!l.startsWith("HTTP/") || p.length < 2) throw new IOException("No es HTTP");
            try {
                r.codigo = Integer.parseInt(p[1].trim());
            } catch (NumberFormatException e) {
                throw new IOException("No es HTTP");
            }
            largo = -1;
            trozos = false;
            while (!(l = linea(in)).isEmpty()) {
                int i = l.indexOf(':');
                if (i < 0) continue;
                String n = l.substring(0, i).trim().toLowerCase(Locale.ROOT), v = l.substring(i + 1).trim();
                if (n.equals("content-length")) {
                    try {
                        largo = Integer.parseInt(v);
                    } catch (NumberFormatException ignorado) {
                        largo = -1;
                    }
                } else if (n.equals("transfer-encoding")) {
                    trozos = v.toLowerCase(Locale.ROOT).contains("chunked");
                } else if (n.equals("www-authenticate")) {
                    r.permisos.add(v);
                }
            }
        } while (r.codigo == 100);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (trozos) {
            while (true) {
                int n;
                try {
                    n = Integer.parseInt(linea(in).split(";")[0].trim(), 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Respuesta cortada");
                }
                if (n == 0) break;
                copiar(in, b, n, true);
                linea(in);
            }
        } else {
            copiar(in, b, largo < 0 ? MAXIMO : largo, largo >= 0);
        }
        r.cuerpo = b.toString("UTF-8");
        return r;
    }

    private static void copiar(InputStream in, ByteArrayOutputStream b, int n, boolean justo) throws IOException {
        if (n < 0 || n + b.size() > MAXIMO) throw new IOException("Respuesta demasiado grande");
        byte[] t = new byte[8192];
        while (n > 0) {
            int k = in.read(t, 0, Math.min(n, t.length));
            if (k < 0) {
                if (justo) throw new EOFException();
                return;
            }
            b.write(t, 0, k);
            n -= k;
        }
    }

    static String linea(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0) throw new EOFException();
            if (b.size() > 8192) throw new IOException("Línea demasiado larga");
            if (c != '\r') b.write(c);
        }
        return b.toString("UTF-8");
    }
}
