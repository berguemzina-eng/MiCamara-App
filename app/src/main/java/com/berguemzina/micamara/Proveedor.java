package com.berguemzina.micamara;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Arrays;

/** Deja leer a otra app solo el vídeo o la foto que se comparte con ella. */
public final class Proveedor extends ContentProvider {
    private static final String NOMBRE = "com.berguemzina.micamara.archivos";

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority(NOMBRE).appendPath(f.getParentFile().getName()).appendPath(f.getName()).build();
    }

    static File carpetaTemporal(Context c) {
        File f = new File(c.getCacheDir(), "rebobinado");
        f.mkdirs();
        return f;
    }

    private File fichero(Uri u) throws FileNotFoundException {
        if (u.getPathSegments().size() != 2) throw new FileNotFoundException();
        String d = u.getPathSegments().get(0), n = u.getPathSegments().get(1);
        File dir = null;
        for (File x : new File[]{Historial.carpeta(getContext()), Continua.carpeta(getContext()), Resumen.carpeta(getContext()), carpetaTemporal(getContext())}) if (x.getName().equals(d)) dir = x;
        if (dir == null || n.contains("/") || n.contains("..")) throw new FileNotFoundException();
        File f = new File(dir, n);
        if (!f.isFile()) throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() {
        return true;
    }

    @Override public ParcelFileDescriptor openFile(Uri u, String modo) throws FileNotFoundException {
        if (!modo.equals("r")) throw new FileNotFoundException("Solo se puede leer");
        return ParcelFileDescriptor.open(fichero(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri u) {
        return String.valueOf(u.getLastPathSegment()).endsWith(".mp4") ? "video/mp4" : "image/jpeg";
    }

    @Override public Cursor query(Uri u, String[] columnas, String s, String[] a, String o) {
        String[] c = columnas == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : columnas;
        MatrixCursor r = new MatrixCursor(c);
        try {
            File f = fichero(u);
            Object[] v = new Object[c.length];
            Arrays.setAll(v, i -> c[i].equals(OpenableColumns.DISPLAY_NAME) ? (Object) f.getName() : c[i].equals(OpenableColumns.SIZE) ? (Object) f.length() : null);
            r.addRow(v);
        } catch (FileNotFoundException e) {
            // Sin filas: ya no está.
        }
        return r;
    }

    @Override public Uri insert(Uri u, ContentValues v) {
        throw new UnsupportedOperationException();
    }

    @Override public int delete(Uri u, String s, String[] a) {
        throw new UnsupportedOperationException();
    }

    @Override public int update(Uri u, ContentValues v, String s, String[] a) {
        throw new UnsupportedOperationException();
    }
}
