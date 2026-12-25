package com.berguemzina.micamara.red;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.function.Function;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Conversación cifrada entre dos aparatos que comparten una clave de 32 bytes (la del código QR).
 * Cada conexión usa claves nuevas y cada mensaje lleva su número, así que nadie puede leerlos ni repetirlos.
 */
public final class Canal implements Closeable {
    public static final int CLAVE = 32, ID = 8;
    private static final byte[] SALUDO = {'M', 'C', 'A', '1'};
    private static final int MAXIMO = 24 << 20;

    public static final class Mensaje {
        public final String texto;
        public final byte[] datos;

        Mensaje(String texto, byte[] datos) {
            this.texto = texto;
            this.datos = datos;
        }
    }

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final SecretKeySpec mia, suya;
    private long mandados, recibidos;
    /** Con quién se habla: sirve para saber qué clave se ha usado. */
    public final byte[] id;

    private Canal(Socket s, DataInputStream in, DataOutputStream out, byte[] clave, byte[] id, byte[] deCliente, byte[] deServidor, boolean cliente) throws IOException {
        socket = s;
        this.in = in;
        this.out = out;
        this.id = id;
        SecretKeySpec c = derivar(clave, 'c', deCliente, deServidor), v = derivar(clave, 's', deCliente, deServidor);
        mia = cliente ? c : v;
        suya = cliente ? v : c;
    }

    public static byte[] nuevaClave() {
        byte[] b = new byte[CLAVE];
        new SecureRandom().nextBytes(b);
        return b;
    }

    public static byte[] idDe(byte[] clave) {
        try {
            return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(clave), ID);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Canal llamar(Socket s, byte[] clave) throws IOException {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            byte[] yo = azar(), id = idDe(clave), el = new byte[16];
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            b.write(SALUDO);
            b.write(id);
            b.write(yo);
            out.write(b.toByteArray());
            out.flush();
            in.readFully(el);
            return new Canal(s, in, out, clave, id, yo, el, true);
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e;
        }
    }

    /** claves: da la clave de ese id, o null si no se conoce. */
    public static Canal atender(Socket s, Function<byte[], byte[]> claves) throws IOException {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            byte[] hola = new byte[SALUDO.length], id = new byte[ID], el = new byte[16], yo = azar();
            in.readFully(hola);
            if (!Arrays.equals(hola, SALUDO)) throw new IOException("No es un aparato de Mi Cámara");
            in.readFully(id);
            in.readFully(el);
            byte[] clave = claves.apply(id);
            if (clave == null) throw new IOException("Aparato desconocido");
            out.write(yo);
            out.flush();
            return new Canal(s, in, out, clave, id, el, yo, false);
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e;
        }
    }

    private static byte[] azar() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return b;
    }

    private static SecretKeySpec derivar(byte[] clave, char lado, byte[] a, byte[] b) throws IOException {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(clave, "HmacSHA256"));
            m.update((byte) lado);
            m.update(a);
            m.update(b);
            return new SecretKeySpec(m.doFinal(), "AES");
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    private static byte[] cifrar(int modo, SecretKeySpec k, long n, byte[] d) throws IOException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(modo, k, new GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(n).array()));
            return c.doFinal(d);
        } catch (GeneralSecurityException e) {
            throw new IOException("La clave no coincide", e);
        }
    }

    public synchronized void enviar(String texto, byte[] datos) throws IOException {
        byte[] t = texto.getBytes(StandardCharsets.UTF_8);
        int n = datos == null ? 0 : datos.length;
        ByteBuffer b = ByteBuffer.allocate(4 + t.length + n).putInt(t.length).put(t);
        if (n > 0) b.put(datos);
        byte[] c = cifrar(Cipher.ENCRYPT_MODE, mia, mandados++, b.array());
        out.writeInt(c.length);
        out.write(c);
        out.flush();
    }

    public Mensaje recibir() throws IOException {
        int n = in.readInt();
        if (n < 20 || n > MAXIMO) throw new IOException("Mensaje imposible");
        byte[] c = new byte[n];
        in.readFully(c);
        ByteBuffer b = ByteBuffer.wrap(cifrar(Cipher.DECRYPT_MODE, suya, recibidos++, c));
        int t = b.getInt();
        if (t < 0 || t > b.remaining()) throw new EOFException();
        byte[] x = new byte[t], d;
        b.get(x);
        d = new byte[b.remaining()];
        b.get(d);
        return new Mensaje(new String(x, StandardCharsets.UTF_8), d);
    }

    public void espera(int ms) throws IOException {
        socket.setSoTimeout(ms);
    }

    public String host() {
        return socket.getInetAddress().getHostAddress();
    }

    @Override public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            // Ya estaba cerrado.
        }
    }
}
