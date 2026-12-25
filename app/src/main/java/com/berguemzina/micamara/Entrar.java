package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.red.Onvif;

import java.io.IOException;

/** Pide la contraseña, entra en la cámara y solo la guarda si ha funcionado. */
final class Entrar {
    private static final int VISIBLE = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
    private static final int OCULTA = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;

    private final Activity actividad;
    private final Camara camara;
    private final Runnable alTerminar;
    private AlertDialog dialogo;
    private EditText direccion, clave, usuario;
    private TextView fallo;
    private volatile boolean fuera;

    private Entrar(Activity a, Camara c, Runnable alTerminar) {
        actividad = a;
        camara = c;
        this.alTerminar = alTerminar;
    }

    static void pedir(Activity a, Camara c, boolean aMano, Runnable alTerminar) {
        new Entrar(a, c, alTerminar).abrir(aMano);
    }

    private void abrir(boolean aMano) {
        View v = Textos.vestir(View.inflate(actividad, R.layout.entrar, null));
        direccion = v.findViewById(R.id.direccion);
        clave = v.findViewById(R.id.clave);
        usuario = v.findViewById(R.id.usuario);
        fallo = v.findViewById(R.id.fallo);
        if (!aMano) {
            direccion.setVisibility(View.GONE);
            v.findViewById(R.id.etiqueta_direccion).setVisibility(View.GONE);
        }
        if (!camara.usuario.isEmpty()) usuario.setText(camara.usuario);
        CheckBox mostrar = v.findViewById(R.id.mostrar);
        mostrar.setOnCheckedChangeListener((b, si) -> {
            clave.setInputType(si ? VISIBLE : OCULTA);
            clave.setSelection(clave.length());
        });
        android.widget.ScrollView s = new android.widget.ScrollView(actividad);
        s.setFocusable(false);
        s.addView(v);
        dialogo = new AlertDialog.Builder(actividad).setTitle(aMano ? t("Escribir la dirección") : t("Entrar en la cámara")).setView(s)
                .setPositiveButton(t("Conectar"), null).setNegativeButton(t("Cancelar"), null).setOnDismissListener(d -> fuera = true).create();
        dialogo.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialogo.show();
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> probar(aMano));
        // La tecla "Listo" del teclado conecta: con el mando de la tele ahorra muchos pasos.
        clave.setOnEditorActionListener((t, a, e) -> {
            if (e == null || e.getAction() == android.view.KeyEvent.ACTION_DOWN) dialogo.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        (aMano ? direccion : clave).requestFocus();
    }

    private void probar(boolean aMano) {
        String u = usuario.getText().toString().trim(), c = clave.getText().toString();
        String d = aMano ? direccion.getText().toString().trim() : camara.host;
        if (d.isEmpty()) {
            decir(t("Escribe la dirección de la cámara."));
            return;
        }
        Button b = dialogo.getButton(AlertDialog.BUTTON_POSITIVE);
        b.setEnabled(false);
        b.setText(t("Conectando…"));
        fallo.setVisibility(View.GONE);
        new Thread(() -> {
            String mal = entrar(d, u, c);
            actividad.runOnUiThread(() -> {
                if (fuera || actividad.isFinishing()) return;
                if (mal == null) {
                    dialogo.dismiss();
                    alTerminar.run();
                } else {
                    b.setEnabled(true);
                    b.setText(t("Conectar"));
                    decir(mal);
                }
            });
        }, "entrar").start();
    }

    private void decir(String t) {
        fallo.setText(t);
        fallo.setVisibility(View.VISIBLE);
    }

    /** null si ha entrado; si no, lo que hay que decirle a la persona. */
    private String entrar(String d, String u, String c) {
        Wifi red = Wifi.actual(actividad);
        if (red == null) return t("El móvil no está conectado al wifi de casa.");
        if (d.toLowerCase(java.util.Locale.ROOT).startsWith("rtsp://")) {
            camara.video = d;
            camara.videoBajo = "";
            camara.host = d;
            camara.puerto = 0;
            return guardar(u, c);
        }
        String host = d.replaceFirst("(?i)^https?://", "").replaceFirst("/.*$", "");
        int puerto = d.equals(camara.host) ? camara.puerto : 0;
        int dos = host.indexOf(':');
        if (dos > 0) {
            try {
                puerto = Integer.parseInt(host.substring(dos + 1));
            } catch (NumberFormatException e) {
                return t("La dirección no está bien escrita. Es algo como 192.168.1.40.");
            }
            host = host.substring(0, dos);
        }
        if (puerto < 0 || puerto > 65535) return t("La dirección no está bien escrita. Es algo como 192.168.1.40.");
        try {
            for (int p : Onvif.PUERTOS) {
                if (puerto != 0) break;
                if (Onvif.responde(red, host, p, 2500)) puerto = p;
            }
            if (puerto == 0) return t("Esa dirección no contesta como una cámara. Mira que ONVIF esté activado en la app de Tuya.");
            Onvif.Ficha f = Onvif.conectar(red, host, puerto, u, c);
            camara.host = host;
            camara.puerto = puerto;
            camara.serie = f.serie;
            camara.video = f.video;
            camara.videoBajo = f.videoBajo;
            return guardar(u, c);
        } catch (ClaveMala e) {
            return t("La cámara no acepta esa contraseña. Es la que pusiste al activar ONVIF, no la de tu cuenta de Tuya.");
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("MiCamara", "No se ha podido entrar", e);
            return t("La cámara no contesta. Mira que esté encendida y en el mismo wifi que el móvil.");
        }
    }

    private String guardar(String u, String c) {
        camara.usuario = u;
        camara.clave = c;
        // Si se ha cancelado mientras conectaba, no se guarda nada.
        if (fuera) return null;
        try {
            Almacen a = new Almacen(actividad);
            if (camara.nombre.isEmpty()) {
                int n = a.camaras().size();
                camara.nombre = n == 0 ? t("Mi cámara") : t("Cámara ") + (n + 1);
            }
            a.poner(camara);
            a.elegir(camara.id);
            return null;
        } catch (RuntimeException e) {
            return t("El teléfono no ha podido guardar la cámara. Prueba otra vez.");
        }
    }
}
