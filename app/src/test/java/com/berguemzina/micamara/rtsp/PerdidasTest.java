package com.berguemzina.micamara.rtsp;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Si se pierde un paquete, no se enseña nada hasta la siguiente imagen entera. */
public final class PerdidasTest {
    private final StringBuilder visto = new StringBuilder();
    private int numero = 65530, hora;
    private Desempaquetador d;

    private void empezar() {
        Pista p = new Pista();
        p.esVideo = true;
        p.codec = "H264";
        p.tipo = 96;
        p.reloj = 90000;
        p.parametros.add(new byte[]{0x67, 66, 0, 30, 1, 2});
        p.parametros.add(new byte[]{0x68, 1, 2});
        d = new Desempaquetador(p, new Rtsp.Oyente() {
            @Override public void conectado(Pista v, Pista s) { }

            @Override public void formato(Pista q, byte[] a, byte[] b, int an, int al) { }

            @Override public void imagen(byte[] b, boolean clave, long us) {
                visto.append(clave ? 'I' : 'p');
            }

            @Override public void sonido(byte[] b, long us) { }
        });
    }

    /** Un paquete. principio: es el primer trozo de la imagen. */
    private void paquete(int tipo, boolean principio, boolean marca, boolean llega) {
        byte[] b = new byte[20];
        b[0] = (byte) 0x80;
        b[1] = (byte) (96 | (marca ? 0x80 : 0));
        b[2] = (byte) (numero >> 8);
        b[3] = (byte) numero;
        numero = numero + 1 & 0xFFFF;
        for (int i = 0; i < 4; i++) b[4 + i] = (byte) (hora >> 24 - 8 * i);
        b[12] = (byte) (0x60 | tipo);
        b[13] = (byte) (principio ? 0x88 : 0x08);
        if (llega) d.paquete(b, b.length);
    }

    private void imagen(char c, boolean a, boolean b) {
        hora += 6000;
        int t = c == 'I' ? 5 : 1;
        paquete(t, true, false, a);
        paquete(t, false, true, b);
    }

    private void bien(String s) {
        for (char c : s.toCharArray()) imagen(c, true, true);
    }

    @Test public void sinPerdidasSeVeTodo() {
        empezar();
        bien("ppIpppIpp");
        assertEquals("IpppIpp", visto.toString());
    }

    @Test public void faltaElFinalDeUna() {
        empezar();
        bien("Ip");
        imagen('p', true, false);
        bien("ppIpp");
        assertEquals("IpIpp", visto.toString());
    }

    @Test public void faltaElPrincipioDeUna() {
        empezar();
        bien("Ip");
        imagen('p', false, true);
        bien("ppIpp");
        assertEquals("IpIpp", visto.toString());
    }

    @Test public void faltaUnaEntera() {
        empezar();
        bien("Ip");
        imagen('p', false, false);
        bien("ppIpp");
        assertEquals("IpIpp", visto.toString());
    }

    @Test public void siFaltaLaDeAntesLaEnteraVale() {
        empezar();
        bien("Ip");
        imagen('p', false, false);
        bien("Ipp");
        assertEquals("IpIpp", visto.toString());
    }

    @Test public void siSeRompeLaEnteraSeEsperaLaSiguiente() {
        empezar();
        bien("Ip");
        imagen('I', true, false);
        bien("ppIp");
        assertEquals("IpIp", visto.toString());
    }
}
