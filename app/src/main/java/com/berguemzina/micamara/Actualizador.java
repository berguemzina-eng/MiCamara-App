package com.berguemzina.micamara;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Busca versiones nuevas en el repositorio público de descargas, las baja y las instala. */
final class Actualizador {
    private static final String SITIO = "https://raw.githubusercontent.com/berguemzina-eng/MiCamara-App/main/";
    private static final long CADA = 6 * 3600_000L;

    interface Oyente {
        void lista(String version);
    }

    private static volatile File lista;
    private static volatile String nombreLista = "";
    private static volatile boolean buscando;
    /** Lo que Android pide confirmar a la persona, guardado hasta que esté delante. */
    private static volatile Intent pregunta;

    private Actualizador() {}

    static boolean hayLista() {
        return lista != null;
    }

    static String nombre() {
        return nombreLista;
    }

    /** nada: no hay otra versión. fallo: no se ha podido saber. */
    static void buscar(Context contexto, boolean yaMismo, Oyente o, Runnable nada, Runnable fallo) {
        Context c = contexto.getApplicationContext();
        Almacen a = new Almacen(c);
        long ahora = System.currentTimeMillis();
        if (hayLista()) {
            o.lista(nombreLista);
            return;
        }
        if (buscando || (!yaMismo && Math.abs(ahora - a.ultimaBusqueda()) < CADA)) return;
        buscando = true;
        Handler pantalla = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Runnable fin = nada;
            try {
                ByteArrayOutputStream que = new ByteArrayOutputStream();
                bajar(SITIO + "version.json?" + ahora / 60_000, 1 << 16, que);
                JSONObject v = new JSONObject(que.toString("UTF-8"));
                a.ultimaBusqueda(ahora);
                long yo = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
                if (v.getLong("codigo") > yo) {
                    File f = new File(c.getCacheDir(), "nueva.apk");
                    // Directa al disco: una tele no tiene memoria para tenerla entera.
                    String r;
                    try (OutputStream s = new FileOutputStream(f)) {
                        r = bajar(SITIO + v.getString("archivo"), 64 << 20, s);
                    }
                    if (!v.getString("sha256").equalsIgnoreCase(r)) throw new IOException("La descarga no coincide");
                    if (!mismaFirma(c, f)) throw new IOException("La versión nueva no está firmada como esta");
                    lista = f;
                    nombreLista = v.getString("nombre");
                    fin = () -> o.lista(nombreLista);
                    Log.i("MiCamara", "Versión nueva lista: " + nombreLista);
                }
            } catch (IOException | JSONException | PackageManager.NameNotFoundException | RuntimeException e) {
                Log.i("MiCamara", "Sin actualizar: " + e);
                fin = fallo;
            } finally {
                buscando = false;
            }
            if (fin != null) pantalla.post(fin);
        }, "actualizar").start();
    }

    /** Devuelve el resumen SHA-256 de lo bajado. */
    private static String bajar(String url, int maximo, OutputStream a) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(20_000);
        h.setUseCaches(false);
        try {
            // GitHub a veces dice que está ocupado; casi siempre se le pasa en unos segundos.
            for (int i = 1; h.getResponseCode() >= 500 && i < 5; i++) {
                h.disconnect();
                Thread.sleep(3000L * i);
                h = (HttpURLConnection) new URL(url).openConnection();
                h.setConnectTimeout(10_000);
                h.setReadTimeout(20_000);
                h.setUseCaches(false);
            }
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            MessageDigest m = MessageDigest.getInstance("SHA-256");
            try (InputStream i = h.getInputStream()) {
                byte[] b = new byte[1 << 15];
                int suma = 0;
                for (int n; (n = i.read(b)) > 0; ) {
                    suma += n;
                    if (suma > maximo) throw new IOException("Demasiado grande");
                    m.update(b, 0, n);
                    a.write(b, 0, n);
                }
            }
            StringBuilder s = new StringBuilder();
            for (byte x : m.digest()) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            return s.toString();
        } catch (NoSuchAlgorithmException | InterruptedException e) {
            throw new IllegalStateException(e);
        } finally {
            h.disconnect();
        }
    }

    @SuppressWarnings({"deprecation", "PackageManagerGetSignatures"})
    private static boolean mismaFirma(Context c, File f) throws PackageManager.NameNotFoundException {
        PackageManager p = c.getPackageManager();
        // Hasta Android 11, la firma de un archivo sin instalar solo se da por el camino antiguo.
        int que = PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES;
        PackageInfo n = p.getPackageArchiveInfo(f.getPath(), que), y = p.getPackageInfo(c.getPackageName(), que);
        if (n == null || !c.getPackageName().equals(n.packageName)) return false;
        Signature[] suya = firma(n), mia = firma(y);
        return suya != null && suya.length > 0 && Arrays.equals(suya, mia);
    }

    @SuppressWarnings({"deprecation", "PackageManagerGetSignatures"})
    private static Signature[] firma(PackageInfo i) {
        return i.signingInfo != null ? i.signingInfo.getApkContentsSigners() : i.signatures;
    }

    /** Al salir de la app, en Android 12 o más: se cambia sola sin molestar. Si Android quiere preguntar, se hace al volver. */
    static void instalarSinMolestar(Context c) {
        if (Build.VERSION.SDK_INT >= 31 && lista != null && pregunta == null && c.getPackageManager().canRequestPackageInstalls()) instalar(c);
    }

    /** La pregunta de Android que esté esperando, o null. */
    static Intent pregunta() {
        Intent i = pregunta;
        pregunta = null;
        return i;
    }

    static void instalar(Context contexto) {
        Context c = contexto.getApplicationContext();
        File f = lista;
        if (f == null) return;
        new Thread(() -> {
            PackageInstaller in = c.getPackageManager().getPackageInstaller();
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(c.getPackageName());
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = in.createSession(p);
                try (PackageInstaller.Session s = in.openSession(id)) {
                    try (OutputStream o = s.openWrite("app", 0, f.length()); InputStream i = new FileInputStream(f)) {
                        byte[] b = new byte[1 << 16];
                        for (int n; (n = i.read(b)) > 0; ) o.write(b, 0, n);
                        s.fsync(o);
                    }
                    Intent r = new Intent(c, Resultado.class);
                    s.commit(PendingIntent.getBroadcast(c, id, r, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
                }
            } catch (IOException | RuntimeException e) {
                Log.w("MiCamara", "No se ha podido instalar", e);
            }
        }, "instalar").start();
    }

    /** Lo que contesta Android a la instalación. */
    public static final class Resultado extends BroadcastReceiver {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c, Intent i) {
            int e = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            Log.i("MiCamara", "Instalación: " + e + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            if (e != PackageInstaller.STATUS_PENDING_USER_ACTION) return;
            Intent p = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (p == null) return;
            PrincipalActivity a = PrincipalActivity.delante;
            if (a != null) a.ir(p);
            else pregunta = p;
        }
    }
}
