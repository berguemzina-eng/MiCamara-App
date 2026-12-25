package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

final class Compartir {
    private Compartir() {}

    /** Abre el menú de compartir del teléfono: WhatsApp, correo o lo que haya. */
    static Intent con(Context c, Uri u, boolean video) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(video ? "video/mp4" : "image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newUri(c.getContentResolver(), "Mi Cámara", u));
        return Intent.createChooser(i, video ? t("Compartir el vídeo") : t("Compartir la foto")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
