package com.berguemzina.micamara;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import com.berguemzina.micamara.red.Canal;

import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;

public class CanalTest {
    private interface Con {
        void hacer(Canal c) throws Exception;
    }

    private static Exception hablar(byte[] claveCliente, byte[] claveServidor, Con cliente, Con servidor) throws Exception {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Exception[] fallo = new Exception[1];
            Thread t = new Thread(() -> {
                try (Canal c = Canal.atender(s.accept(), id -> Arrays.equals(id, Canal.idDe(claveCliente)) && claveServidor != null ? claveServidor : null)) {
                    servidor.hacer(c);
                } catch (Exception e) {
                    fallo[0] = e;
                }
            });
            t.start();
            try (Canal c = Canal.llamar(new Socket(s.getInetAddress(), s.getLocalPort()), claveCliente)) {
                cliente.hacer(c);
            }
            t.join(5000);
            return fallo[0];
        }
    }

    @Test public void vaYVuelve() throws Exception {
        byte[] k = Canal.nuevaClave(), foto = new byte[3_000_000];
        new java.util.Random(1).nextBytes(foto);
        Exception e = hablar(k, k, c -> {
            c.enviar("{\"que\":\"aviso\",\"nombre\":\"Puerta ñ ع\"}", foto);
            c.enviar("dos", null);
            assertEquals("bien", c.recibir().texto);
        }, c -> {
            Canal.Mensaje m = c.recibir();
            assertEquals("{\"que\":\"aviso\",\"nombre\":\"Puerta ñ ع\"}", m.texto);
            assertArrayEquals(foto, m.datos);
            assertEquals("dos", c.recibir().texto);
            c.enviar("bien", null);
        });
        if (e != null) throw e;
    }

    @Test public void conOtraClaveNoSeEntiende() throws Exception {
        byte[] k = Canal.nuevaClave();
        Exception e = hablar(k, Canal.nuevaClave(), c -> c.enviar("hola", null), c -> c.recibir());
        assertEquals(IOException.class, e.getClass());
    }

    @Test public void unDesconocidoNoEntra() throws Exception {
        try {
            hablar(Canal.nuevaClave(), null, c -> c.recibir(), c -> { });
            fail();
        } catch (IOException bien) { }
    }
}
