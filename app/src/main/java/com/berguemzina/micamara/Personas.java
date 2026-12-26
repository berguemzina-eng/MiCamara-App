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

/** Reconoce personas, coches y animales donde se ha movido algo. Todo pasa dentro del aparato: no se manda ninguna imagen fuera. */
final class Personas {
    /** Bajo a propósito: es peor no avisar de una persona que avisar de más. */
    private static final float[] SEGURO = {.5f, .35f, .22f};
    /** Un coche o un animal tiene que moverse de verdad; con una persona basta que toque lo que se mueve. */
    private static final float SE_MUEVE = .3f;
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

    /** Lo que hay: arriba, izquierda, abajo y derecha, en puntos de la imagen, y qué es (0 persona, 1 coche, 2 animal). donde: solo cuenta lo que se mueve ahí; null, todo. */
    List<float[]> buscar(Fotograma.Imagen i, boolean[] donde, int[] cerca, int sensible) {
        long t = System.nanoTime();
        List<float[]> l = new ArrayList<>();
        // Primero de cerca, que es como se reconoce a alguien lejos; luego la imagen entera.
        float s = mirar(i, donde, cerca, SEGURO[sensible], l);
        if (l.isEmpty()) s = Math.max(s, mirar(i, donde, new int[]{0, 0, Math.max(i.ancho(), i.alto())}, SEGURO[sensible], l));
        Log.i("MiCamara", String.format(Locale.ROOT, "Persona: %.2f, en %d ms, %s", s, (System.nanoTime() - t) / 1_000_000, nombres(l)));
        return l;
    }

    private float mirar(Fotograma.Imagen i, boolean[] donde, int[] r, float seguro, List<float[]> gente) {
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
            int tipo = Encuadre.tipo(Math.round(clases[0][k]));
            if (tipo < 0) continue;
            float[] c = cajas[0][k];
            float[] enImagen = {r[1] + c[0] * r[2], r[0] + c[1] * r[2], r[1] + c[2] * r[2], r[0] + c[3] * r[2], tipo};
            if (donde != null && !Encuadre.toca(donde, enImagen, i.ancho(), i.alto())) continue;
            if (donde != null && tipo > 0 && Encuadre.parte(donde, enImagen, i.ancho(), i.alto()) < SE_MUEVE) continue;
            if (tipo == 0) mejor = Math.max(mejor, notas[0][k]);
            if (notas[0][k] >= seguro) gente.add(enImagen);
        }
        return mejor;
    }

    private static String nombres(List<float[]> l) {
        StringBuilder s = new StringBuilder();
        for (float[] x : l) s.append(Que.TIPOS[(int) x[4]]);
        return s.length() == 0 ? "nada" : s.toString();
    }

    void cerrar() {
        red.close();
    }
}
