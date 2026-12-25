package com.berguemzina.micamara;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Guarda en memoria lo último que ha mandado la cámara, siempre desde una imagen entera. */
final class Carrete {
    private static final class Trozo {
        final byte[] datos;
        final boolean video, clave;
        final long us;

        Trozo(byte[] datos, boolean video, boolean clave, long us) {
            this.datos = datos;
            this.video = video;
            this.clave = clave;
            this.us = us;
        }
    }

    /** Cada grupo empieza con una imagen entera; las demás solo se entienden con ella. */
    private final ArrayDeque<List<Trozo>> grupos = new ArrayDeque<>();
    private final long duracion;
    private final int maximo;
    private int peso;

    Carrete(int segundos, int maximo) {
        duracion = segundos * 1_000_000L;
        this.maximo = maximo;
    }

    void video(byte[] d, boolean clave, long us) {
        if (clave) {
            // Se tira el grupo más viejo mientras el siguiente ya cubra el tiempo pedido.
            while (grupos.size() > 1) {
                List<Trozo> viejo = grupos.peekFirst(), segundo = null;
                int i = 0;
                for (List<Trozo> g : grupos) if (i++ == 1) segundo = g;
                if (us - segundo.get(0).us < duracion && peso < maximo) break;
                quitar(viejo);
            }
            if (grupos.size() == 1 && duracion == 0) quitar(grupos.peekFirst());
            grupos.addLast(new ArrayList<>());
        }
        if (grupos.isEmpty()) return;
        poner(new Trozo(d, true, clave, us));
        if (peso > maximo * 2) vaciar(); // Una cámara sin imágenes enteras no puede llenar la memoria.
    }

    void sonido(byte[] d, long us) {
        if (!grupos.isEmpty()) poner(new Trozo(d, false, false, us));
    }

    private void poner(Trozo t) {
        grupos.peekLast().add(t);
        peso += t.datos.length + 48;
    }

    private void quitar(List<Trozo> g) {
        for (Trozo t : g) peso -= t.datos.length + 48;
        grupos.remove(g);
    }

    boolean vacio() {
        return grupos.isEmpty();
    }

    /** Segundos que hay guardados. */
    int segundos() {
        if (grupos.isEmpty()) return 0;
        List<Trozo> u = grupos.peekLast();
        return (int) ((u.get(u.size() - 1).us - grupos.peekFirst().get(0).us) / 1_000_000);
    }

    void vaciar() {
        grupos.clear();
        peso = 0;
    }

    /** Pasa a una grabación todo lo guardado, o solo lo que hay desde la última imagen entera. */
    void volcar(Grabador g, boolean todo) {
        if (grupos.isEmpty()) return;
        if (todo) {
            for (List<Trozo> l : grupos) for (Trozo t : l) poner(g, t);
            return;
        }
        List<Trozo> anterior = null, ultimo = grupos.peekLast();
        for (List<Trozo> l : grupos) if (l != ultimo) anterior = l;
        // Primero la imagen entera, que marca el principio.
        long desde = ultimo.get(0).us;
        poner(g, ultimo.get(0));
        // El sonido puede llegar antes que su imagen: entonces está en el grupo anterior.
        if (anterior != null) for (Trozo t : anterior) if (!t.video && t.us >= desde) poner(g, t);
        for (Trozo t : ultimo.subList(1, ultimo.size())) poner(g, t);
    }

    private static void poner(Grabador g, Trozo t) {
        if (t.video) g.video(t.datos, t.clave, t.us);
        else g.sonido(t.datos, t.us);
    }
}
