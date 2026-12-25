package com.berguemzina.micamara.rtsp;

/** Pasa la hora que pone la cámara a cada paquete a microsegundos del teléfono, sin saltos hacia atrás. */
final class Reloj {
    private static final long SALTO = 1_500_000, VENTANA = 2_000_000;

    private final int frecuencia;
    private boolean empezado;
    private int ultimoRtp;
    private long cuenta, base, ultimo;
    private long finVentana, menorRetraso;

    Reloj(int frecuencia) {
        this.frecuencia = frecuencia;
    }

    long us(int rtp, long ahora) {
        if (!empezado) {
            empezado = true;
            base = ahora;
            ultimo = ahora - 1;
            finVentana = ahora + VENTANA;
            menorRetraso = Long.MAX_VALUE;
        } else {
            cuenta += rtp - ultimoRtp; // La resta con signo aguanta la vuelta a cero.
        }
        ultimoRtp = rtp;
        long t = base + cuenta * 1_000_000 / frecuencia;
        // Nada llega antes de salir: si parece que sí, es que el primer paquete llegó con retraso.
        if (t > ahora || ahora - t > SALTO) {
            base += ahora - t;
            t = ahora;
        }
        // Si durante un rato todo llega tarde, ese es el nuevo ritmo; un tirón suelto no cuenta.
        menorRetraso = Math.min(menorRetraso, ahora - t);
        if (ahora >= finVentana) {
            if (menorRetraso > 60_000) {
                base += menorRetraso;
                t += menorRetraso;
            }
            finVentana = ahora + VENTANA;
            menorRetraso = Long.MAX_VALUE;
        }
        ultimo = Math.max(t, ultimo + 1);
        return ultimo;
    }
}
