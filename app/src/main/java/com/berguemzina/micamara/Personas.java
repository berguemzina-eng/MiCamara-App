package com.berguemzina.micamara;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Dice si hay una persona donde se ha movido algo. Todo pasa dentro del aparato: no se manda ninguna imagen fuera. */
final class Personas {
    /** Bajo a propósito: es peor no avisar de una persona que avisar de más. */
    private static final float SEGURO = .35f;
    private static final int CUANTAS = 25;

    private final Interpreter red;
    private final ByteBuffer entrada = ByteBuffer.allocateDirect(Encuadre.LADO * Encuadre.LADO * 3).order(ByteOrder.nativeOrder());

    Personas(Context c) throws IOException {
        ByteBuffer modelo;
        try (AssetFileDescriptor f = c.getAssets().openFd("personas.tflite"); FileInputStream i = new FileInputStream(f.getFileDescriptor())) {
            modelo = i.getChannel().map(FileChannel.MapMode.READ_ONLY, f.getStartOffset(), f.getDeclaredLength());
        }
        red = new Interpreter(modelo, new Interpreter.Options().setNumThreads(2));
    }

    /** Las personas que hay: arriba, izquierda, abajo y derecha, en puntos de la imagen. donde: solo cuentan las que se mueven ahí; null, todas. */
    List<float[]> buscar(Fotograma.Imagen i, boolean[] donde, int[] cerca) {
        long t = System.nanoTime();
        List<float[]> l = new ArrayList<>();
        // Primero de cerca, que es como se reconoce a alguien lejos; luego la imagen entera.
        float s = mirar(i, donde, cerca, l);
        if (l.isEmpty()) s = Math.max(s, mirar(i, donde, new int[]{0, 0, Math.max(i.ancho(), i.alto())}, l));
        Log.i("MiCamara", String.format(Locale.ROOT, "Persona: %.2f, en %d ms", s, (System.nanoTime() - t) / 1_000_000));
        return l;
    }

    private float mirar(Fotograma.Imagen i, boolean[] donde, int[] r, List<float[]> gente) {
        entrada.rewind();
        i.pintar(r, entrada);
        entrada.rewind();
        float[][][] cajas = new float[1][CUANTAS][4];
        float[][] clases = new float[1][CUANTAS], notas = new float[1][CUANTAS];
        float[] n = new float[1];
        Map<Integer, Object> salida = new HashMap<>();
        salida.put(0, cajas);
        salida.put(1, clases);
        salida.put(2, notas);
        salida.put(3, n);
        red.runForMultipleInputsOutputs(new Object[]{entrada}, salida);
        float mejor = 0;
        for (int k = 0; k < Math.min(CUANTAS, Math.round(n[0])); k++) {
            if (Math.round(clases[0][k]) != 0) continue; // La clase 0 es «persona».
            float[] c = cajas[0][k];
            float[] enImagen = {r[1] + c[0] * r[2], r[0] + c[1] * r[2], r[1] + c[2] * r[2], r[0] + c[3] * r[2]};
            if (donde != null && !Encuadre.toca(donde, enImagen, i.ancho(), i.alto())) continue;
            mejor = Math.max(mejor, notas[0][k]);
            if (notas[0][k] >= SEGURO) gente.add(enImagen);
        }
        return mejor;
    }

    void cerrar() {
        red.close();
    }
}
