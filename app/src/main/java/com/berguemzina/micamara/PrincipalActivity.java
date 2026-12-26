package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Rational;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.OrientationEventListener;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** La cámara en directo. */
public final class PrincipalActivity extends Base implements Visor.Oyente, Directo.Vista {
    private static final int ANADIR = 1, MICRO = 3;

    /** La pantalla, si está a la vista. */
    static volatile PrincipalActivity delante;

    private final Handler reloj = new Handler(Looper.getMainLooper());
    private Almacen almacen;
    private Visor visor;
    private View arriba, mandos, estado, espera, rueda;
    private TextView titulo, estadoTexto, esperaTexto, sonido, foto, grabar, grande, rebobinar, aclarar, historial, hablar, todas, mas, avisoTexto, avisoVer, avisoCompartir, novedad;
    private View cerrojo, aviso;
    private LinearLayout filas;
    private View estadoPunto;
    private Button esperaBoton;
    private LinearLayout fichas;
    private OrientationEventListener postura;

    private Camara camara;
    private Directo directo;
    /** Se acaba de abrir desde fuera, no se vuelve de otra pantalla de la app. */
    private boolean porIcono = true;
    private boolean aclarada, voz, probandoVoz, hablando, visible, tumbada, pedidaTumbada, haySonido, enVivo, preguntado, flotando, tele, pidiendo;
    private int cuantas, anchoVideo = 16, altoVideo = 9;
    private CancellationSignal peticion;
    private long grabandoDesde;
    private int[] margenes = new int[4];

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        almacen = new Almacen(this);
        tele = Aparato.tele(this);
        if (b == null) elegida(getIntent());
        setContentView(R.layout.principal);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Barras.bajoLasBarras(getWindow());
        visor = findViewById(R.id.visor);
        arriba = findViewById(R.id.arriba);
        mandos = findViewById(R.id.mandos);
        estado = findViewById(R.id.estado);
        estadoPunto = findViewById(R.id.estado_punto);
        estadoTexto = findViewById(R.id.estado_texto);
        espera = findViewById(R.id.espera);
        rueda = findViewById(R.id.espera_rueda);
        esperaTexto = findViewById(R.id.espera_texto);
        esperaBoton = findViewById(R.id.espera_boton);
        titulo = findViewById(R.id.titulo);
        fichas = findViewById(R.id.fichas);
        sonido = findViewById(R.id.sonido);
        foto = findViewById(R.id.foto);
        grabar = findViewById(R.id.grabar);
        grande = findViewById(R.id.grande);
        aviso = findViewById(R.id.aviso);
        avisoTexto = findViewById(R.id.aviso_texto);
        avisoVer = findViewById(R.id.aviso_ver);
        avisoCompartir = findViewById(R.id.aviso_compartir);
        filas = findViewById(R.id.mandos);
        rebobinar = findViewById(R.id.rebobinar);
        aclarar = findViewById(R.id.aclarar);
        historial = findViewById(R.id.historial);
        rebobinar.setOnClickListener(v -> rebobinar());
        aclarar.setOnClickListener(v -> {
            aclarada = !aclarada;
            visor.aclarar(aclarada);
            pintarMandos();
            tocado();
        });
        hablar = findViewById(R.id.hablar);
        hablar.setOnClickListener(v -> hablar(!hablando));
        historial.setOnClickListener(v -> ir(new Intent(this, HistorialActivity.class)));
        todas = findViewById(R.id.todas);
        mas = findViewById(R.id.mas);
        novedad = findViewById(R.id.novedad);
        cerrojo = findViewById(R.id.cerrojo);
        findViewById(R.id.abrir).setOnClickListener(v -> pedirHuella());
        todas.setOnClickListener(v -> mosaico());
        mas.setOnClickListener(this::menu);
        novedad.setOnClickListener(v -> instalar());
        if (tele) {
            // Con el mando solo se pasa por los botones.
            visor.setFocusable(false);
            for (View v : new View[]{foto, grabar, grande}) v.setVisibility(View.GONE);
        } else {
            mas.setVisibility(View.GONE);
        }
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        visor.oyente(this);

        findViewById(R.id.raiz).setOnApplyWindowInsetsListener((v, i) -> {
            margenes = Barras.margenes(i, false);
            colocar();
            return i;
        });
        View.OnLayoutChangeListener alCambiar = (v, l, t, r, a, ol, ot, or, oa) -> {
            if (a - t != oa - ot) v.post(this::ajustar);
        };
        arriba.addOnLayoutChangeListener(alCambiar);
        mandos.addOnLayoutChangeListener(alCambiar);

        findViewById(R.id.menu).setOnClickListener(this::menu);
        sonido.setOnClickListener(v -> {
            boolean si = !almacen.sonido();
            almacen.sonido(si);
            if (directo != null) directo.sonar(si);
            pintarMandos();
            tocado();
        });
        foto.setOnClickListener(v -> {
            hacerFoto();
            tocado();
        });
        grabar.setOnClickListener(v -> {
            if (grabandoDesde != 0) {
                if (directo != null) directo.dejarDeGrabar();
            } else if (directo != null && directo.grabar()) {
                grabandoDesde = SystemClock.elapsedRealtime();
                contar();
            }
            pintarMandos();
            tocado();
        });
        grande.setOnClickListener(v -> girar(!tumbada));
        postura = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int g) {
                soltarPostura(g);
            }
        };
        girada(getResources().getConfiguration());
        pintarMandos();
    }

    // ---- Entrar y salir ----

    @Override protected void onStart() {
        super.onStart();
        Candado.entra();
        visible = true;
        pidiendo = false;
        elegir();
        boolean cerrado = Candado.cerrado(this);
        cerrojo.setVisibility(cerrado ? View.VISIBLE : View.GONE);
        if (!cerrado) empezar();
        Alarma.parar();
        Vigilante.ajustar(this);
        Actualizador.buscar(this, false, this::hayNovedad, null, null);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        porIcono = true;
        String antes = almacen.elegida();
        elegida(i);
        if (!visible || antes.equals(almacen.elegida())) return;
        cambiarA(almacen.elegida());
    }

    /** Un aviso de movimiento abre su cámara. */
    private void elegida(Intent i) {
        String id = i == null ? null : i.getStringExtra("camara");
        if (id != null) almacen.elegir(id);
    }

    private void cambiarA(String id) {
        parar();
        almacen.elegir(id);
        visor.vaciar();
        elegir();
        empezar();
    }

    @Override protected void onResume() {
        super.onResume(); // Aquí ya se sabe con qué se ha vuelto de añadir una cámara.
        delante = this;
        if (cerrojo.getVisibility() == View.VISIBLE) {
            if (!pidiendo) pedirHuella();
            return;
        }
        Intent p = Actualizador.pregunta();
        if (p != null) ir(p);
        seguirConTelegram();
        if (camara != null) return;
        if (preguntado) finish();
        else anadir();
    }

    @Override protected void onStop() {
        super.onStop();
        Candado.sale();
        visible = false;
        postura.disable();
        parar();
        if (!isChangingConfigurations() && delante == null) Actualizador.instalarSinMolestar(this);
    }

    @Override protected void onPause() {
        super.onPause();
        if (delante == this) delante = null;
    }

    private void pedirHuella() {
        pidiendo = true;
        if (peticion != null) peticion.cancel();
        peticion = Candado.pedir(this, () -> {
            cerrojo.setVisibility(View.GONE);
            if (camara == null) anadir();
            else empezar();
            seguirConTelegram();
        }, () -> { });
    }

    /** Quien se ha ido a Telegram a conectar el bot vuelve por el icono: se le deja donde estaba. */
    private void seguirConTelegram() {
        if (!porIcono) return;
        porIcono = false;
        if (camara != null && almacen.telegram().volviendo()) ir(new Intent(this, TelegramActivity.class));
    }

    /** Para ir a otra pantalla sin que se quede la ventana flotante. */
    void ir(Intent i) {
        flotarSola(false);
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION));
    }

    @Override protected void onActivityResult(int que, int como, Intent d) {
        super.onActivityResult(que, como, d);
        // Volver sin haber añadido ninguna es querer salir de la app.
        preguntado = que == ANADIR && como != RESULT_OK;
    }

    private void anadir() {
        preguntado = false;
        flotarSola(false);
        startActivityForResult(new Intent(this, AnadirActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION), ANADIR);
    }

    private void elegir() {
        List<Camara> lista = almacen.camaras();
        String id = almacen.elegida();
        cuantas = lista.size();
        camara = lista.isEmpty() ? null : lista.get(0);
        for (Camara c : lista) if (c.id.equals(id)) camara = c;
        titulo.setText(camara == null ? "" : camara.nombre);
        fichas.removeAllViews();
        findViewById(R.id.fichas_marco).setVisibility(cuantas > 1 ? View.VISIBLE : View.GONE);
        todas.setVisibility(cuantas > 1 ? View.VISIBLE : View.GONE);
        girada(getResources().getConfiguration());
        if (cuantas < 2) return;
        for (Camara c : lista) {
            TextView t = new TextView(this);
            boolean esta = c == camara;
            t.setText(c.nombre);
            t.setTextSize(15);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(getColor(esta ? R.color.sobre_farol : R.color.texto));
            t.setBackgroundResource(R.drawable.ficha);
            t.setSelected(esta);
            t.setMinHeight(dp(44));
            t.setPadding(dp(18), 0, dp(18), 0);
            t.setOnClickListener(v -> {
                if (!esta) cambiarA(c.id);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMarginEnd(dp(8));
            fichas.addView(t, p);
        }
    }

    private void empezar() {
        if (!visible || directo != null || camara == null || visor.lienzo() == null || cerrojo.getVisibility() == View.VISIBLE) return;
        haySonido = false;
        estado(Directo.Estado.CONECTANDO);
        directo = new Directo(this, camara, almacen, visor.lienzo(), almacen.sonido(), false, this);
    }

    private void parar() {
        if (directo != null) guardarUltima();
        hablando = false;
        voz = false;
        if (directo != null) directo.parar();
        directo = null;
        enVivo = false;
        flotarSola(false);
        pintarMandos();
    }

    @Override public void lienzo(Surface s) {
        empezar();
    }

    @Override public void sinLienzo() {
        parar();
    }

    // ---- Lo que cuenta la cámara ----

    @Override public void estado(Directo.Estado e) {
        enVivo = e == Directo.Estado.EN_VIVO;
        visor.ensenar(enVivo);
        espera.setVisibility(enVivo ? View.GONE : View.VISIBLE);
        rueda.setVisibility(e == Directo.Estado.CLAVE_MALA ? View.GONE : View.VISIBLE);
        esperaBoton.setVisibility(e == Directo.Estado.CLAVE_MALA || (e == Directo.Estado.SIN_WIFI && !tele) ? View.VISIBLE : View.GONE);
        switch (e) {
            case CONECTANDO -> esperaTexto.setText(t("Conectando con la cámara…"));
            case SIN_WIFI -> {
                esperaTexto.setText(tele ? t("Conecta la tele al wifi de casa para ver la cámara.") : t("No estás en el wifi de casa. Desde fuera se ve con una VPN."));
                esperaBoton.setText(t("Cómo verla desde fuera"));
                esperaBoton.setOnClickListener(v -> ir(new Intent(this, FueraActivity.class)));
            }
            case CORTADO -> esperaTexto.setText(t("La cámara no contesta. Mira que esté encendida, que estés en el wifi de casa y que no la tengas abierta en otro aparato. Sigo intentándolo."));
            case CLAVE_MALA -> {
                esperaTexto.setText(t("La cámara ya no acepta la contraseña guardada."));
                esperaBoton.setText(t("Escribir la contraseña"));
                esperaBoton.setOnClickListener(v -> cambiarClave());
            }
            default -> { }
        }
        if (enVivo) tocado();
        flotarSola(enVivo);
        pintarMandos();
    }

    @Override public void medida(int ancho, int alto) {
        visor.medida(ancho, alto);
        anchoVideo = ancho;
        altoVideo = alto;
        flotarSola(enVivo);
    }

    @Override public void haySonido(boolean si) {
        haySonido = si;
        pintarMandos();
    }

    @Override public void grabado(Uri uri, boolean fallo) {
        grabandoDesde = 0;
        pintarMandos();
        if (uri == null) avisar(t("No se ha podido guardar el vídeo"), null, null);
        else avisar(fallo ? t("Vídeo guardado hasta el corte") : t("Vídeo guardado"), uri, "video/mp4");
    }

    // ---- Mandos ----

    private void pintarMandos() {
        boolean son = almacen.sonido() && haySonido, graba = grabandoDesde != 0;
        mando(sonido, enVivo && haySonido, son, son ? R.drawable.sonido_si : R.drawable.sonido_no, enVivo && !haySonido ? t("Sin sonido") : t("Sonido"));
        sonido.setContentDescription(son ? t("Sonido activado") : t("Sonido apagado"));
        mando(foto, enVivo, false, R.drawable.foto, t("Foto"));
        mando(grabar, enVivo || graba, false, graba ? R.drawable.parar : R.drawable.grabar, graba ? t("Parar") : t("Grabar"));
        mando(grande, true, false, tumbada ? R.drawable.pequena : R.drawable.grande, tumbada ? t("Reducir") : t("Ampliar"));
        mando(rebobinar, enVivo, false, R.drawable.rebobinar, t("Rebobinar"));
        mando(aclarar, enVivo, aclarada, R.drawable.aclarar, t("Aclarar"));
        mando(historial, true, false, R.drawable.historial, t("Historial"));
        hablar.setVisibility(voz && !tele ? View.VISIBLE : View.GONE);
        mando(hablar, enVivo, hablando, R.drawable.hablar, hablando ? t("Colgar") : t("Hablar"));
        mando(todas, true, false, R.drawable.todas, t("Todas"));
        mando(mas, true, false, R.drawable.mas_mando, t("Más"));
        estado.setVisibility(!flotando && (enVivo || graba) ? View.VISIBLE : View.GONE);
        GradientDrawable p = (GradientDrawable) estadoPunto.getBackground().mutate();
        p.setColor(getColor(graba ? R.color.rojo : R.color.farol));
        if (!graba) estadoTexto.setText(t("En vivo"));
    }

    private void mando(TextView t, boolean vale, boolean puesto, int dibujo, String texto) {
        t.setEnabled(vale);
        t.setActivated(puesto);
        t.setText(texto);
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(0, dibujo, 0, 0);
    }

    private void contar() {
        if (grabandoDesde == 0) return;
        long s = (SystemClock.elapsedRealtime() - grabandoDesde) / 1000;
        estadoTexto.setText(String.format(Locale.ROOT, t("Grabando %02d:%02d"), s / 60, s % 60));
        reloj.postDelayed(this::contar, 500);
    }

    private void hacerFoto() {
        Bitmap b = visor.foto();
        if (b == null) return;
        visor.setAlpha(.3f);
        visor.animate().alpha(1).setDuration(220).start();
        String nombre = camara.nombre;
        new Thread(() -> {
            Uri u = null;
            try {
                u = Galeria.foto(getApplicationContext(), nombre, b);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("MiCamara", "Sin foto", e);
            }
            Uri hecha = u;
            runOnUiThread(() -> avisar(hecha == null ? t("No se ha podido guardar la foto") : t("Foto guardada"), hecha, "image/jpeg"));
        }, "foto").start();
    }

    private final Runnable quitarAviso = () -> aviso.setVisibility(View.GONE);

    private void avisar(String t, Uri u, String tipo) {
        avisoTexto.setText(t);
        aviso.setVisibility(View.VISIBLE);
        avisoVer.setVisibility(u == null ? View.GONE : View.VISIBLE);
        avisoCompartir.setVisibility(u == null || tele ? View.GONE : View.VISIBLE);
        if (u != null) {
            avisoVer.setOnClickListener(v -> {
                try {
                    ir(new Intent(Intent.ACTION_VIEW).setDataAndType(u, tipo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (ActivityNotFoundException e) {
                    avisar(t("Está en la galería, en la carpeta Mi Camara"), null, null);
                }
            });
            avisoCompartir.setOnClickListener(v -> ir(Compartir.con(this, u, tipo.startsWith("video"))));
        }
        reloj.removeCallbacks(quitarAviso);
        reloj.postDelayed(quitarAviso, u == null ? 4000 : 7000);
    }

    // ---- Rebobinar, aclarar e historial ----

    private void rebobinar() {
        if (directo == null) return;
        File d = Proveedor.carpetaTemporal(this);
        File[] viejos = d.listFiles();
        if (viejos != null) for (File x : viejos) if (!x.delete()) break;
        File f = new File(d, "ultimo_" + System.currentTimeMillis() + ".mp4");
        String nombre = camara.nombre;
        rebobinar.setEnabled(false);
        boolean si = directo.rebobinar(f, r -> {
            rebobinar.setEnabled(enVivo);
            if (!visible) return;
            if (r == null) avisar(t("No se ha podido rebobinar"), null, null);
            else ir(new Intent(this, ReproductorActivity.class).putExtra("rebobinado", f.getName()).putExtra("nombre", nombre).putExtra("titulo", nombre + t(", hace un momento")));
        });
        if (si) {
            avisar(t("Preparando el último minuto…"), null, null);
            return;
        }
        rebobinar.setEnabled(true);
        avisar(t("Espera unos segundos: aún no hay nada que rebobinar"), null, null);
    }

    /** Al rehacerse la pantalla puede salir toda negra; una noche de verdad siempre tiene algo de grano. */
    private static boolean vacia(Bitmap b) {
        for (int i = 0; i < 400; i++) {
            int c = b.getPixel((i % 20 * 2 + 1) * b.getWidth() / 40, (i / 20 * 2 + 1) * b.getHeight() / 40);
            if ((c & 0xFCFCFC) != 0) return false;
        }
        return true;
    }

    /** Guarda lo último que se ha visto, para el widget y para elegir la zona. */
    private void guardarUltima() {
        Bitmap b = enVivo ? visor.foto(1280) : null;
        if (b == null || vacia(b)) return;
        File f = Historial.ultima(this, camara.id);
        Context c = getApplicationContext();
        new Thread(() -> {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 80, o);
            try {
                Historial.escribir(f, o.toByteArray());
                Widget.pintar(c);
            } catch (IOException | RuntimeException e) {
                android.util.Log.i("MiCamara", "Sin última imagen: " + e);
            }
        }, "ultima").start();
    }

    // ---- Menú ----

    private void menu(View v) {
        PopupMenu m = new PopupMenu(this, v, Gravity.END);
        if (!tele) {
            m.getMenu().add(0, 5, 0, t("Vigilancia y avisos"));
            m.getMenu().add(0, 10, 1, t("Tele y otros aparatos"));
            if (sePuedeFlotar() && enVivo) m.getMenu().add(0, 6, 1, t("Ventana flotante"));
            if (Candado.sePuede(this)) m.getMenu().add(0, 7, 2, t("Entrar con huella")).setCheckable(true).setChecked(almacen.huella());
            m.getMenu().add(0, 8, 3, t("Verla fuera de casa"));
            if (!voz) m.getMenu().add(0, 13, 3, t("Hablar por la cámara"));
        }
        if (tele) {
            m.getMenu().add(0, 11, 0, t("Conectar con el móvil"));
            m.getMenu().add(0, 5, 1, t("Vigilancia"));
            if (!AvisoPantalla.sePuede(this)) m.getMenu().add(0, 12, 2, t("Permitir avisos en pantalla"));
        }
        if (tele) m.getMenu().add(0, 16, 3, t("Salvapantallas"));
        m.getMenu().add(0, 15, 3, t("Noche y luz"));
        m.getMenu().add(0, 1, 4, t("Cambiar el nombre"));
        m.getMenu().add(0, 2, 5, t("Cambiar la contraseña"));
        m.getMenu().add(0, 4, 6, t("Añadir otra cámara"));
        m.getMenu().add(0, 3, 7, t("Quitar esta cámara"));
        m.getMenu().add(0, 14, 8, "Idioma  ·  اللغة");
        m.getMenu().add(0, 9, 9, t("Buscar versión nueva"));
        m.setOnDismissListener(x -> tocado());
        m.setOnMenuItemClickListener(i -> {
            switch (i.getItemId()) {
                case 1 -> cambiarNombre();
                case 2 -> cambiarClave();
                case 3 -> quitar();
                case 5 -> ir(new Intent(this, VigilanciaActivity.class));
                case 6 -> flotar();
                case 10 -> ir(new Intent(this, AparatosActivity.class));
                case 11 -> ir(new Intent(this, EmparejarActivity.class));
                case 12 -> pedirPantalla();
                case 13 -> probarVoz();
                case 14 -> idioma();
                case 15 -> ir(new Intent(this, NocheActivity.class).putExtra("camara", camara.id));
                case 16 -> salvapantallas();
                case 7 -> almacen.huella(!almacen.huella());
                case 8 -> ir(new Intent(this, FueraActivity.class));
                case 9 -> {
                    avisar(t("Buscando…"), null, null);
                    Actualizador.buscar(this, true, this::hayNovedad, () -> avisar(t("No hay ninguna versión nueva"), null, null), () -> avisar(t("No se ha podido buscar. Mira que haya internet y prueba en un rato."), null, null));
                }
                default -> anadir();
            }
            return true;
        });
        m.show();
    }

    private void salvapantallas() {
        boolean vigila = false;
        for (Camara c : almacen.camaras()) vigila |= c.id.equals(camara.id) && c.vigilar;
        new AlertDialog.Builder(this).setTitle(t("Salvapantallas")).setMessage(t("La cámara sale en grande cuando la tele está un rato sin usarse. En la pantalla que se abre, elige «Mi Cámara».") + (vigila ? "" : "\n\n" + t("Mientras sale, otro aparato no puede vigilar esta cámara. Si quieres las dos cosas, que vigile la tele.")))
                .setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Abrir los ajustes"), (d, w) -> {
                    for (String a : new String[]{Settings.ACTION_DREAM_SETTINGS, Settings.ACTION_SETTINGS}) {
                        try {
                            startActivity(new Intent(a));
                            return;
                        } catch (ActivityNotFoundException | SecurityException e) {
                            android.util.Log.i("MiCamara", "Sin ajustes de salvapantallas");
                        }
                    }
                }).show();
    }

    private void cambiarNombre() {
        EditText e = new EditText(this);
        e.setText(camara.nombre);
        e.setSingleLine();
        e.setSelection(e.length());
        e.setBackgroundResource(R.drawable.campo);
        e.setPadding(dp(14), dp(14), dp(14), dp(14));
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(24), dp(12), dp(24), 0);
        f.addView(e);
        new AlertDialog.Builder(this).setTitle(t("Nombre de la cámara")).setView(f).setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Guardar"), (d, w) -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) return;
            camara.nombre = n;
            almacen.cambiar(camara.id, c -> c.nombre = n);
            String antes = camara.id;
            Camara misma = camara;
            elegir();
            if (camara.id.equals(antes)) camara = misma; // El directo sigue usando la suya.
        }).show();
    }

    private void cambiarClave() {
        Camara c = Camara.de(copia(camara));
        Entrar.pedir(this, c, false, () -> {
            parar();
            elegir();
            empezar();
        });
    }

    private static org.json.JSONObject copia(Camara c) {
        try {
            return c.json();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void quitar() {
        new AlertDialog.Builder(this).setTitle(t("¿Quitar “") + camara.nombre + t("”?")).setMessage(t("Las fotos y los vídeos que hayas guardado se quedan en la galería."))
                .setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Quitar"), (d, w) -> {
                    parar();
                    almacen.quitar(camara.id);
                    visor.vaciar();
                    elegir();
                    Vigilante.ajustar(this);
                    if (camara == null) anadir();
                    else empezar();
                }).show();
    }

    // ---- De pie y tumbada ----

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        girada(c);
    }

    private void girada(Configuration c) {
        tumbada = tele || c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        Barras.esconder(getWindow(), tumbada && !flotando);
        arriba.setVisibility(tumbada || flotando ? View.GONE : View.VISIBLE);
        mandos.setBackgroundResource(tumbada ? R.drawable.sombra : R.color.noche);
        // De pie, dos filas; tumbada, una sola para tapar menos imagen.
        filas.setOrientation(tumbada ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (int i = 0; i < filas.getChildCount(); i++) {
            LinearLayout l = (LinearLayout) filas.getChildAt(i);
            int n = 0;
            for (int k = 0; k < l.getChildCount(); k++) if (l.getChildAt(k).getVisibility() == View.VISIBLE) n++;
            l.setLayoutParams(tumbada ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, n) : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        pintarMandos();
        colocar();
        tocado();
    }

    private void colocar() {
        arriba.setPadding(margenes[0], margenes[1], margenes[2], 0);
        int m = dp(8), v = dp(12);
        mandos.setPadding(margenes[0] + m, tumbada ? dp(28) : v, margenes[2] + m, Math.max(margenes[3], tumbada ? 0 : v) + dp(4));
        ajustar();
    }

    private void ajustar() {
        int a = tumbada || flotando ? 0 : arriba.getHeight(), b = flotando ? 0 : mandos.getHeight();
        visor.hueco(a, tumbada ? 0 : b);
        FrameLayout.LayoutParams e = (FrameLayout.LayoutParams) estado.getLayoutParams();
        e.topMargin = a + dp(14);
        e.setMarginStart(margenes[0] + dp(14));
        estado.setLayoutParams(e);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) aviso.getLayoutParams();
        p.bottomMargin = b + dp(8);
        aviso.setLayoutParams(p);
        FrameLayout.LayoutParams q = (FrameLayout.LayoutParams) novedad.getLayoutParams();
        q.topMargin = Math.max(a, tumbada ? margenes[1] : 0) + dp(56); // Debajo de t("En vivo").
        novedad.setLayoutParams(q);
    }

    private void girar(boolean aTumbada) {
        pedidaTumbada = aTumbada;
        setRequestedOrientation(aTumbada ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        postura.enable();
    }

    /** El botón manda hasta que el móvil se pone de verdad así; desde ahí vuelve a girar solo, si lo tiene activado. */
    private void soltarPostura(int grados) {
        if (grados == OrientationEventListener.ORIENTATION_UNKNOWN) return;
        boolean acostado = (grados > 60 && grados < 120) || (grados > 240 && grados < 300), derecho = grados < 30 || grados > 330;
        // Se compara con lo pedido: la pantalla tarda un momento en girar.
        if (!(pedidaTumbada ? acostado : derecho) || tumbada != pedidaTumbada) return;
        postura.disable();
        // De pie no hay nada que mantener; tumbada, solo se suelta si el móvil gira solo.
        if (!pedidaTumbada || Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    private final Runnable esconderMandos = () -> {
        if (tumbada && !flotando && enVivo && grabandoDesde == 0) mandos.animate().alpha(0).withEndAction(() -> mandos.setVisibility(View.INVISIBLE)).start();
    };

    /** Tumbada, los mandos se van solos a los pocos segundos para no tapar la imagen. */
    private void tocado() {
        reloj.removeCallbacks(esconderMandos);
        mandos.animate().cancel();
        if (flotando) {
            mandos.setVisibility(View.GONE);
            return;
        }
        mandos.setAlpha(1);
        mandos.setVisibility(View.VISIBLE);
        if (tele && mandos.findFocus() == null && cerrojo.getVisibility() != View.VISIBLE) sonidoOMas().requestFocus();
        if (tumbada) reloj.postDelayed(esconderMandos, tele ? 6000 : 4000);
    }

    @Override public void toque() {
        if (tumbada && mandos.getVisibility() == View.VISIBLE && enVivo && grabandoDesde == 0) {
            reloj.removeCallbacks(esconderMandos);
            esconderMandos.run();
        } else {
            tocado();
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (tele && mandos.getVisibility() == View.VISIBLE && enVivo) toque();
        else if (tumbada && !tele && getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) girar(false);
        else super.onBackPressed();
    }

    private void idioma() {
        String[] cuales = {"", "es", "ar"};
        new AlertDialog.Builder(this).setTitle("Idioma  ·  اللغة").setSingleChoiceItems(new String[]{t("Como el aparato"), "Español", "العربية"}, Arrays.asList(cuales).indexOf(Textos.elegido(this)), (d, i) -> {
            d.dismiss();
            Textos.elegir(this, cuales[i]);
            Widget.pintar(this);
            recreate();
        }).setNegativeButton(t("Cancelar"), null).show();
    }

    // ---- Hablar ----

    /** No todas las cámaras lo permiten, y preguntarlo obliga a volver a conectar: por eso solo se hace si se pide. */
    private void probarVoz() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            flotarSola(false);
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MICRO);
            return;
        }
        avisar(t("Preguntando a la cámara…"), null, null);
        probandoVoz = true;
        ponerVoz(true);
    }

    private void ponerVoz(boolean si) {
        almacen.cambiar(camara.id, c -> c.hablar = si);
        parar();
        elegir();
        empezar();
    }

    @Override public void onRequestPermissionsResult(int que, String[] p, int[] r) {
        super.onRequestPermissionsResult(que, p, r);
        if (que != MICRO || r.length == 0) return;
        if (r[0] == PackageManager.PERMISSION_GRANTED) probarVoz();
        else avisar(t("Sin permiso de micrófono no se puede hablar"), null, null);
    }

    @Override public void puedeHablar(boolean si) {
        boolean nueva = probandoVoz;
        probandoVoz = false;
        voz = si;
        pintarMandos();
        girada(getResources().getConfiguration());
        if (si && nueva) avisar(t("Ya puedes hablar: toca Hablar, di lo que quieras y cuelga"), null, null);
        if (si) return;
        ponerVoz(false);
        avisar(t("Esta cámara no deja hablar desde otra app. Hazlo desde la de Tuya."), null, null);
    }

    private void hablar(boolean si) {
        hablando = directo != null && directo.hablar(si);
        pintarMandos();
        tocado();
    }

    // ---- Tele ----

    private View sonidoOMas() {
        return sonido.isEnabled() ? sonido : mas;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (!tele || e.getKeyCode() == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
        boolean baja = e.getAction() == KeyEvent.ACTION_DOWN;
        if (mandos.getVisibility() == View.VISIBLE) {
            if (baja) tocado();
            return super.dispatchKeyEvent(e);
        }
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (baja && cuantas > 1) siguiente(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                else if (baja) tocado();
            }
            case KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> {
                // Al soltar, para que la misma pulsación no toque además un botón.
                if (!baja) tocado();
            }
            default -> {
                return super.dispatchKeyEvent(e);
            }
        }
        return true;
    }

    private void siguiente(int paso) {
        List<Camara> l = almacen.camaras();
        int yo = 0;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(camara.id)) yo = i;
        Camara c = l.get((yo + paso + l.size()) % l.size());
        cambiarA(c.id);
        avisar(c.nombre, null, null);
    }

    private void mosaico() {
        parar(); // Hay cámaras que solo atienden a uno a la vez.
        ir(new Intent(this, MosaicoActivity.class));
    }

    // ---- Ventana flotante ----

    private boolean sePuedeFlotar() {
        return !tele && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private PictureInPictureParams.Builder comoFlota() {
        // Android solo admite ventanas que no sean demasiado alargadas.
        double r = Math.max(.45, Math.min(2.3, altoVideo == 0 ? 1.78 : (double) anchoVideo / altoVideo));
        return new PictureInPictureParams.Builder().setAspectRatio(new Rational((int) (r * 1000), 1000)).setSourceRectHint(flotando ? null : visor.dondeSeVe());
    }

    /** Desde Android 12, al salir con un gesto la ventana aparece sola. */
    private void flotarSola(boolean si) {
        if (Build.VERSION.SDK_INT < 31 || !sePuedeFlotar() || isFinishing() || isDestroyed()) return;
        try {
            setPictureInPictureParams(comoFlota().setAutoEnterEnabled(si).setSeamlessResizeEnabled(false).build());
        } catch (RuntimeException e) {
            android.util.Log.i("MiCamara", "Sin ventana flotante: " + e);
        }
    }

    private void flotar() {
        try {
            if (!enterPictureInPictureMode(comoFlota().build())) avisar(t("Activa la ventana flotante de Mi Cámara en los ajustes del teléfono"), null, null);
        } catch (RuntimeException e) {
            avisar(t("Este teléfono no deja usar la ventana flotante"), null, null);
        }
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT < 31 && enVivo && sePuedeFlotar() && cerrojo.getVisibility() != View.VISIBLE) flotar();
    }

    @Override public void onPictureInPictureModeChanged(boolean si, Configuration c) {
        super.onPictureInPictureModeChanged(si, c);
        flotando = si;
        if (si) aviso.setVisibility(View.GONE);
        novedad.setVisibility(!si && Actualizador.hayLista() ? View.VISIBLE : View.GONE);
        girada(c);
    }

    /** Para que la tele enseñe los avisos encima de lo que se esté viendo. */
    private void pedirPantalla() {
        for (Intent i : new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))}) {
            try {
                ir(i);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                // Cada tele tiene este ajuste en un sitio distinto.
            }
        }
        avisar(t("Actívalo en Ajustes, Aplicaciones, Acceso especial, Mostrar sobre otras apps"), null, null);
    }

    // ---- Versión nueva ----

    private void hayNovedad(String version) {
        novedad.setText(t("Versión ") + version + t(" lista  ·  Instalar"));
        novedad.setVisibility(flotando ? View.GONE : View.VISIBLE);
    }

    private void instalar() {
        if (getPackageManager().canRequestPackageInstalls()) {
            Actualizador.instalar(this);
            avisar(t("Instalando…"), null, null);
            return;
        }
        new AlertDialog.Builder(this).setTitle(t("Permitir instalar")).setMessage(t("La primera vez Android pide permiso para que Mi Cámara se actualice. Actívalo, vuelve aquí y toca Instalar otra vez."))
                .setNegativeButton(t("Ahora no"), null).setPositiveButton(t("Abrir ajustes"), (d, w) -> {
                    try {
                        ir(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException e) {
                        ir(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                    }
                }).show();
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
}
