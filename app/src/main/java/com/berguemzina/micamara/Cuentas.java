package com.berguemzina.micamara;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.TreeMap;

/** Lo que ha ido pasando, para contarlo aunque los vídeos ya se hayan borrado. Una línea por suceso. */
final class Cuentas {
    private static final int MAXIMO = 512 << 10;

    private Cuentas() {}

    private static File archivo(Context c) {
        return new File(c.getFilesDir(), "cuentas.txt");
    }

    /** Si el mismo suceso se apunta dos veces, vale la última: puede empezar sin saberse qué es. */
    static synchronized void apuntar(Context c, long hora, char tipo) {
        File f = archivo(c);
        try {
            if (!f.exists()) empezar(c, f);
            if (f.length() > MAXIMO) {
                List<String> l = Files.readAllLines(f.toPath());
                Files.write(f.toPath(), l.subList(l.size() / 2, l.size()));
            }
            escribir(f, hora, tipo);
        } catch (IOException e) {
            Log.i("MiCamara", "Sin apuntar: " + e);
        }
    }

    private static void escribir(File f, long hora, char tipo) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true), StandardCharsets.UTF_8)) {
            w.write(hora + "\t" + tipo + "\n");
        }
    }

    /** La primera vez se cuenta también lo que ya había en el historial. */
    private static void empezar(Context c, File f) throws IOException {
        for (Historial.Suceso s : Historial.todos(c)) escribir(f, s.hora, Que.de(s).tipo);
    }

    /** Hora de cada suceso y qué era. */
    static synchronized TreeMap<Long, Character> leer(Context c) {
        TreeMap<Long, Character> r = new TreeMap<>();
        File f = archivo(c);
        try {
            if (!f.exists()) empezar(c, f);
            if (!f.exists()) return r;
            for (String l : Files.readAllLines(f.toPath())) {
                int i = l.indexOf('\t');
                if (i > 0 && l.length() == i + 2) r.put(Long.parseLong(l.substring(0, i)), l.charAt(i + 1));
            }
        } catch (IOException | NumberFormatException e) {
            Log.w("MiCamara", "No se pueden leer las cuentas", e);
        }
        return r;
    }
}
