package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Map;

/** Conectar el bot de Telegram paso a paso. */
public final class TelegramActivity extends PantallaAjustes {
    private Almacen almacen;
    private volatile Thread espera;
    private boolean ocupada;
    /** Lo último que ha fallado, para que se pueda leer con calma. */
    private String fallo = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        almacen = new Almacen(this);
        poner(t("Avisos por Telegram"));
    }

    @Override protected void onResume() {
        super.onResume();
        pintar();
        esperarInicio();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        Thread h = espera;
        espera = null;
        if (h != null) h.interrupt();
    }

    private void pintar() {
        lista.removeAllViews();
        Telegram x = almacen.telegram();
        if (x.listo()) {
            texto(t("Los avisos llegan al Telegram de ") + x.quien + ".");
            Enlace otro = almacen.vigilante();
            if (otro == null) texto(t("Ahora vigila este móvil, y al salir de casa deja de ver la cámara. Para recibir avisos fuera, haz que vigile la tele en Tele y otros aparatos."));
            else texto(t("Los manda ") + otro.nombre + t(", que es quien vigila."));
            if (otro != null) texto(t("Estés donde estés, escríbele al bot «foto» o «vídeo», o usa sus botones, y te manda lo que ve la cámara en ese momento."));
            fila(t("Mandar una prueba"), t("Un mensaje, para ver que llega"), this::probar);
            interruptor(t("También cuando estoy en casa"), x.siempre ? t("Llegan siempre por los dos sitios") : t("Ahora solo llegan si el móvil no está en casa"), x.siempre, si -> {
                x.siempre = si;
                almacen.telegram(x);
                contar();
                pintar();
            });
            fila(t("Quitar"), t("Deja de mandar avisos por Telegram"), this::quitar);
            return;
        }
        texto(t("Te manda la foto y el vídeo cuando no estás en casa, sin VPN. Esas fotos salen de tu casa y pasan por Telegram, que podría verlas."));
        titulo(t("1. Crea tu bot"));
        texto(t("Abre BotFather, toca Iniciar y escribe /newbot. Te pide un nombre y luego un usuario que acabe en bot. Al final te da un token: copia ese mensaje."));
        fila(t("Abrir BotFather"), t("Es el robot oficial de Telegram para crear bots"), () -> abrir("https://t.me/BotFather"));
        titulo(t("2. Pega el token"));
        fila(x.aMedias() ? t("Cambiar el token") : t("Pegar el token"), x.aMedias() ? "@" + x.bot : t("Vale pegar el mensaje entero. No se lo enseñes a nadie."), this::pegar);
        if (!fallo.isEmpty()) texto(fallo);
        if (!x.aMedias()) return;
        titulo(t("3. Preséntate a tu bot"));
        fila(t("Abrir mi bot"), t("Toca Iniciar y vuelve aquí"), () -> abrir("https://t.me/" + x.bot + "?start=" + x.codigo));
        texto(t("Si no sale el botón Iniciar, escríbele esto:") + "\n/start " + x.codigo);
    }

    private void abrir(String donde) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(donde)));
        } catch (ActivityNotFoundException e) {
            decir(t("Instala Telegram en este móvil"));
        }
    }

    private void pegar() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMaxLines(6);
        e.setHint(t("Mantén el dedo y toca Pegar"));
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle(t("Token del bot")).setView(f).setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Conectar"), (d, w) -> {
            String k = Telegram.buscarToken(e.getText().toString());
            fallo = "";
            if (k == null) decir(t("Ahí no hay ningún token. Es algo como 123456789:AAE…"));
            else comprobar(k);
        }).show();
    }

    private void comprobar(String token) {
        if (ocupada) return;
        ocupada = true;
        decir(t("Comprobando…"));
        new Thread(() -> {
            Telegram x = new Telegram();
            x.token = token;
            String mal = null;
            try {
                x.bot = x.pedir("getMe", Map.of(), 20_000).getJSONObject("result").getString("username");
                x.codigo = Telegram.nuevoCodigo();
                x.desde = System.currentTimeMillis();
            } catch (Telegram.Rechazo e) {
                mal = t("Telegram no reconoce ese token. Cópialo otra vez de BotFather.");
            } catch (IOException | JSONException e) {
                mal = t("Telegram no contesta. Mira que tengas internet.");
            }
            String fin = mal;
            runOnUiThread(() -> {
                ocupada = false;
                if (isDestroyed()) return;
                fallo = fin == null ? "" : fin;
                if (fin != null) {
                    pintar();
                    return;
                }
                almacen.telegram(x);
                pintar();
                esperarInicio();
            });
        }, "telegram").start();
    }

    /** Espera a que la persona le escriba al bot, y así se sabe a quién mandar los avisos. */
    private void esperarInicio() {
        if (espera != null || !almacen.telegram().aMedias()) return;
        Thread h = new Thread(() -> {
            long desde = 0;
            while (espera == Thread.currentThread()) {
                Telegram x = almacen.telegram();
                if (!x.aMedias()) break;
                try {
                    JSONArray l = x.pedir("getUpdates", Map.of("timeout", "20", "offset", "" + desde, "allowed_updates", "[\"message\"]"), 35_000).getJSONArray("result");
                    for (int i = 0; i < l.length(); i++) {
                        JSONObject u = l.getJSONObject(i), m = u.optJSONObject("message");
                        desde = Math.max(desde, u.getLong("update_id") + 1);
                        if (m == null || !m.optString("text").trim().equals("/start " + x.codigo) || !"private".equals(m.getJSONObject("chat").optString("type"))) continue;
                        x.chat = m.getJSONObject("chat").getLong("id");
                        x.quien = m.getJSONObject("chat").optString("first_name", "Telegram");
                        x.codigo = "";
                    }
                    if (!x.listo()) continue;
                    if (!almacen.telegram().token.equals(x.token)) continue; // Se ha cambiado mientras tanto.
                    almacen.telegram(x);
                    contar(); // Aunque se haya salido de esta pantalla.
                    x.escribir(t("Listo. Aquí llegarán los avisos de Mi Cámara."));
                    break;
                } catch (Telegram.Rechazo e) {
                    Log.i("MiCamara", "Telegram: " + e.getMessage());
                    if (e.codigo == 401) break;
                    dormir();
                } catch (IOException | JSONException e) {
                    dormir();
                }
            }
            if (espera != Thread.currentThread()) return;
            espera = null;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                pintar();
            });
        }, "telegram");
        espera = h;
        h.start();
    }

    private static void dormir() {
        try {
            Thread.sleep(3000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Si vigila otro aparato, es él quien necesita saberlo. */
    private void contar() {
        Enlace otro = almacen.vigilante();
        if (otro == null) return;
        new Thread(() -> {
            boolean bien;
            try {
                bien = "bien".equals(Casa.pedir(getApplicationContext(), otro, Casa.vigilar(getApplicationContext(), true), null).optString("que"));
            } catch (IOException | JSONException | RuntimeException e) {
                bien = false;
            }
            if (!bien) runOnUiThread(() -> {
                if (!isDestroyed()) decir(otro.nombre + t(" no contesta. Mira que esté encendido y en el mismo wifi."));
            });
        }, "contar").start();
    }

    private void probar() {
        Telegram x = almacen.telegram();
        new Thread(() -> {
            String r;
            try {
                x.escribir(t("Prueba de Mi Cámara: los avisos llegan bien."));
                r = t("Mandado. Míralo en Telegram.");
            } catch (Telegram.Rechazo e) {
                r = e.codigo == 403 ? t("Has bloqueado al bot en Telegram. Desbloquéalo y prueba otra vez.") : t("Telegram no reconoce ese token. Cópialo otra vez de BotFather.");
            } catch (IOException e) {
                r = t("Telegram no contesta. Mira que tengas internet.");
            }
            String fin = r;
            runOnUiThread(() -> {
                if (!isDestroyed()) decir(fin);
            });
        }, "telegram").start();
    }

    private void quitar() {
        new AlertDialog.Builder(this).setTitle(t("¿Dejar de usar Telegram?")).setMessage(t("El bot sigue existiendo en Telegram. Si quieres borrarlo del todo, escribe /deletebot en BotFather."))
                .setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Quitar"), (d, w) -> {
                    almacen.telegram(new Telegram());
                    contar();
                    pintar();
                }).show();
    }

    private void decir(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
