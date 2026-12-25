package com.berguemzina.micamara;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Guarda fotos y vídeos donde la galería del teléfono los ve. */
final class Galeria {
    private static final String CARPETA = "/Mi Camara";

    private Galeria() {}

    static Uri nuevo(Context c, String camara, boolean video) throws IOException {
        ContentValues v = new ContentValues();
        String nombre = camara.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        String hora = new SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(new Date());
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, (nombre.isEmpty() ? "Camara" : nombre) + " " + hora + (video ? ".mp4" : ".jpg"));
        v.put(MediaStore.MediaColumns.MIME_TYPE, video ? "video/mp4" : "image/jpeg");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + CARPETA);
        v.put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis());
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = c.getContentResolver().insert(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (u == null) throw new IOException("La galería no deja guardar");
        return u;
    }

    static void acabar(Context c, Uri u, boolean vale) {
        ContentResolver r = c.getContentResolver();
        if (vale) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(u, v, null, null);
        } else {
            r.delete(u, null, null);
        }
    }

    /** Copia a la galería algo que ya está guardado en la app. */
    static Uri copiar(Context c, String camara, File f) throws IOException {
        boolean video = f.getName().endsWith(".mp4"), bien = false;
        Uri u = nuevo(c, camara, video);
        try (OutputStream o = c.getContentResolver().openOutputStream(u)) {
            if (o != null) {
                Files.copy(f.toPath(), o);
                bien = true;
            }
        } finally {
            acabar(c, u, bien);
        }
        if (!bien) throw new IOException("La galería no deja escribir");
        return u;
    }

    static Uri foto(Context c, String camara, Bitmap b) throws IOException {
        Uri u = nuevo(c, camara, false);
        boolean bien = false;
        try (OutputStream o = c.getContentResolver().openOutputStream(u)) {
            bien = o != null && b.compress(Bitmap.CompressFormat.JPEG, 95, o);
        } finally {
            acabar(c, u, bien);
        }
        if (!bien) throw new IOException("No se ha podido escribir la foto");
        return u;
    }
}
