package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaFormat;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiManager;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.rtsp.Pista;
import com.berguemzina.micamara.rtsp.Rtsp;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Mira las cámaras elegidas mientras el teléfono está en casa y avisa, con foto, si se mueve algo. */
public final class Vigilante extends Service implements Escucha.Casero {
    private static final String FONDO = "vigilando", AVISOS = "movimiento";
    private static final long ENTRE_AVISOS = 60_000;
    private static final int FIJO = 1;
    static final String DESPERTAR = "com.berguemzina.micamara.DESPERTAR", CALLAR = "com.berguemzina.micamara.CALLAR";

    private final Map<String, Guardia> guardias = new HashMap<>();
    private PowerManager.WakeLock despierto;
    private WifiManager.WifiLock antena;
    private ConnectivityManager.NetworkCallback alCambiarRed;
    private int activos;
    private volatile Escucha escucha;
    private volatile Estacion estacion;
    private Ordenes ordenes;
    private final Object siesta = new Object();
    private String texto = "";

    /** Lo pone en marcha o lo para, según haya cámaras que vigilar. */
    static void ajustar(Context c) {
        Intent i = new Intent(c, Vigilante.class);
        Almacen a = new Almacen(c);
        // Otros aparatos pueden llamar en cualquier momento, y si vigila otro hay que esperar sus avisos.
        boolean hay = Estacion.ofrecida != null;
        for (Enlace e : a.enlaces()) hay |= !e.llamo;
        if (!a.vigilancia().pausada) for (Camara x : a.camaras()) hay |= x.vigilar;
        try {
            if (hay) c.startForegroundService(i);
            else c.stopService(i);
        } catch (IllegalStateException e) {
            Log.w("MiCamara", "Android no deja vigilar ahora", e);
        }
    }

    @Override public IBinder onBind(Intent i) {
        return null;
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager n = getSystemService(NotificationManager.class);
        NotificationChannel f = new NotificationChannel(FONDO, t("Vigilancia en marcha"), NotificationManager.IMPORTANCE_LOW);
        f.setShowBadge(false);
        n.createNotificationChannel(f);
        n.createNotificationChannel(new NotificationChannel(AVISOS, t("Avisos de movimiento"), NotificationManager.IMPORTANCE_HIGH));
        texto = t("Empezando…");
        startForeground(FIJO, fija(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);

        for (java.io.File d : new java.io.File[]{Historial.carpeta(this), Continua.carpeta(this), Resumen.carpeta(this)}) Continua.limpiarRestos(d);
        despierto = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MiCamara:vigilar");
        despierto.setReferenceCounted(false);
        antena = getApplicationContext().getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MiCamara:vigilar");
        antena.setReferenceCounted(false);
        alCambiarRed = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network r) {
                avisarGuardias();
            }

            @Override public void onLost(Network r) {
                avisarGuardias();
            }

            @Override public void onLinkPropertiesChanged(Network r, LinkProperties l) {
                avisarGuardias();
            }
        };
        getSystemService(ConnectivityManager.class).registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), alCambiarRed);
        EnUso.oyente(this::avisarGuardias);
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        startForeground(FIJO, fija(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        boolean calidad = new Almacen(this).vigilancia().calidad;
        Map<String, Camara> quiere = new HashMap<>();
        Almacen a = new Almacen(this);
        Enlace otro = a.vigilante();
        boolean pausada = a.vigilancia().pausada, alguna = false;
        for (Camara c : a.camaras()) if (c.vigilar && !pausada) {
            alguna = true;
            if (otro == null) quiere.put(c.id, c);
        }
        // Si vigila otro aparato, aquí solo se le escucha.
        if (escucha != null && (otro == null || !alguna || !java.util.Arrays.equals(otro.clave, escucha.enlace.clave))) {
            escucha.parar();
            escucha = null;
        }
        if (escucha == null && otro != null && alguna) escucha = new Escucha(this, otro, this);
        // Quien vigila es quien atiende al bot: solo puede haber uno.
        boolean bot = otro == null && alguna(a) && a.telegram().listo();
        if (ordenes != null && !(bot && ordenes.viva())) {
            ordenes.parar();
            ordenes = null;
        }
        if (bot && ordenes == null) ordenes = new Ordenes(this);
        boolean espero = Estacion.ofrecida != null;
        for (Enlace e : a.enlaces()) espero |= !e.llamo;
        if (espero && estacion == null) estacion = new Estacion(this);
        if (!espero && estacion != null) {
            estacion.parar();
            estacion = null;
        }
        synchronized (guardias) {
            guardias.entrySet().removeIf(e -> {
                Camara c = quiere.get(e.getKey());
                // Si ha cambiado la contraseña o la dirección, se empieza de nuevo.
                boolean igual = c != null && c.vigilaIgual(e.getValue().camara) && calidad == e.getValue().calidad && !e.getValue().acabado;
                if (!igual) e.getValue().parar();
                return !igual;
            });
            for (Camara c : quiere.values()) guardias.computeIfAbsent(c.id, k -> new Guardia(c, calidad));
        }
        avisarGuardias();
        if (quiere.isEmpty() && escucha == null && estacion == null) stopSelf();
        contar();
        return START_STICKY;
    }

    private static boolean alguna(Almacen a) {
        for (Camara c : a.camaras()) if (c.vigilar) return true;
        return false;
    }

    List<Guardia> guardias() {
        synchronized (guardias) {
            return new ArrayList<>(guardias.values());
        }
    }

    @Override public void onDestroy() {
        super.onDestroy();
        if (ordenes != null) ordenes.parar();
        EnUso.oyente(null);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(alCambiarRed);
        synchronized (guardias) {
            for (Guardia g : guardias.values()) g.parar();
            guardias.clear();
        }
        despierto.release();
        antena.release();
        if (escucha != null) escucha.parar();
        if (estacion != null) estacion.parar();
        avisarGuardias();
    }

    @Override public void aviso(String camara, String nombre, long hora, byte[] jpeg, boolean viejo, Que q) {
        despierto.acquire(20_000);
        Widget.pintar(this);
        if (viejo && System.currentTimeMillis() - hora > 10 * 60_000) return; // Ya está en el historial; no hace falta sonar por algo de hace rato.
        Almacen.Vigilancia v = new Almacen(this).vigilancia();
        Camara c = new Camara();
        c.id = camara;
        c.nombre = nombre;
        movimiento(c, jpeg, q, v.alarma && Horario.dentro(Horario.ahora(), v.alarmaDesde, v.alarmaHasta));
    }

    @Override public void caida(String camara, String nombre, boolean si) {
        Camara c = new Camara();
        c.id = camara;
        c.nombre = nombre;
        caida(c, si);
    }

    @Override public void cambio() {
        contar();
    }

    @Override public void descansar(Escucha e, long ms) {
        if (ms > 60_000) despertarEn("escucha", ms);
        synchronized (siesta) {
            try {
                siesta.wait(ms);
            } catch (InterruptedException x) {
                e.parar();
            }
        }
    }

    private void avisarGuardias() {
        synchronized (siesta) {
            siesta.notifyAll();
        }
        synchronized (guardias) {
            for (Guardia g : guardias.values()) g.despertar();
        }
    }

    private Notification fija() {
        PendingIntent abrir = PendingIntent.getActivity(this, 0, new Intent(this, PrincipalActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, FONDO).setSmallIcon(R.drawable.camara_aviso).setContentTitle("Mi Cámara").setContentText(texto)
                .setContentIntent(abrir).setOngoing(true).setShowWhen(false).setColor(getColor(R.color.farol)).build();
    }

    /** La antena y el procesador solo se mantienen despiertos si alguien está mirando o intentando conectar. */
    private synchronized void sumar(int n) {
        activos += n;
        if (activos > 0) {
            despierto.acquire();
            antena.acquire();
        } else {
            despierto.release();
            antena.release();
        }
    }

    /** Con el teléfono dormido, los hilos también duermen: para despertar a una hora hace falta el reloj de Android. */
    private void despertarEn(String id, long ms) {
        Intent i = new Intent(this, Arranque.class).setAction(DESPERTAR);
        getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + ms,
                PendingIntent.getBroadcast(this, id.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    private void contar() {
        List<String> si = new ArrayList<>(), no = new ArrayList<>();
        Almacen.Vigilancia v = new Almacen(this).vigilancia();
        boolean fuera = Wifi.actual(this) == null;
        synchronized (guardias) {
            for (Guardia g : guardias.values()) (g.mirando ? si : no).add(g.camara.nombre);
        }
        Escucha e = escucha;
        boolean nadie;
        synchronized (guardias) {
            nadie = guardias.isEmpty();
        }
        String t = e != null ? (e.conectada ? t("Vigila ") + e.enlace.nombre : t("Esperando a ") + e.enlace.nombre) : nadie ? t("Lista para tus otros aparatos") : !v.toca(Horario.ahora()) ? t("Descansando hasta las ") + Horario.texto(v.desde) : !si.isEmpty() ? String.join(", ", si)
                : fuera ? t("En pausa hasta que vuelvas al wifi de casa") : no.isEmpty() ? "" : t("Esperando a ") + String.join(", ", no);
        synchronized (this) {
            if (t.equals(texto)) return;
            texto = t;
        }
        getSystemService(NotificationManager.class).notify(FIJO, fija());
    }

    private PendingIntent abrir(Camara c, int que) {
        return PendingIntent.getActivity(this, c.id.hashCode() + que, new Intent(this, PrincipalActivity.class).putExtra("camara", c.id).setAction(c.id + que), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void movimiento(Camara c, byte[] jpeg, Que q, boolean alarma) {
        alarma |= q.quieto > 0 && !Aparato.tele(this);
        Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (b != null && b.getWidth() > 1280) b = Bitmap.createScaledBitmap(b, 1280, b.getHeight() * 1280 / b.getWidth(), true);
        // Con el teléfono bloqueado se avisa, pero la foto no se enseña si el dueño oculta lo privado.
        Notification sinFoto = new Notification.Builder(this, AVISOS).setSmallIcon(R.drawable.camara_aviso).setContentTitle(Que.corto(q.tipo)).setContentText(c.nombre).setColor(getColor(R.color.farol)).build();
        Notification.Builder n = new Notification.Builder(this, AVISOS).setSmallIcon(R.drawable.camara_aviso).setContentTitle(q.texto(c.nombre)).setContentText(t("Toca para ver la cámara"))
                .setLargeIcon(b).setStyle(new Notification.BigPictureStyle().bigPicture(b).bigLargeIcon((Bitmap) null)).setContentIntent(abrir(c, 0)).setAutoCancel(true)
                .setCategory(alarma ? Notification.CATEGORY_ALARM : Notification.CATEGORY_EVENT).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(sinFoto).setShowWhen(true).setColor(getColor(R.color.farol));
        PendingIntent historial = PendingIntent.getActivity(this, 2, new Intent(this, HistorialActivity.class), PendingIntent.FLAG_IMMUTABLE);
        n.addAction(new Notification.Action.Builder(null, t("Ver el historial"), historial).build());
        if (alarma) {
            PendingIntent callar = PendingIntent.getBroadcast(this, 3, new Intent(this, Arranque.class).setAction(CALLAR), PendingIntent.FLAG_IMMUTABLE);
            n.addAction(new Notification.Action.Builder(null, t("Parar alarma"), callar).build());
            n.setDeleteIntent(callar);
        }
        getSystemService(NotificationManager.class).notify(c.id, 2, n.build());
        Log.i("MiCamara", (q.quieto > 0 ? "Alguien se queda en " : q.tipo == Que.PERSONA ? "Una persona en " : q.tipo == Que.COCHE ? "Un coche en " : q.tipo == Que.ANIMAL ? "Un animal en " : "Movimiento en ") + c.nombre + (q.sitio.isEmpty() ? "" : ": " + q.sitio));
        if (alarma) Alarma.sonar(this);
    }

    private void caida(Camara c, boolean si) {
        NotificationManager n = getSystemService(NotificationManager.class);
        Log.i("MiCamara", (si ? "Caída " : "Vuelve ") + c.nombre);
        if (!si) {
            n.cancel(c.id, 4);
            return;
        }
        n.notify(c.id, 4, new Notification.Builder(this, AVISOS).setSmallIcon(R.drawable.camara_aviso).setContentTitle(c.nombre + t(" no contesta")).setContentText(t("Puede haberse apagado o quedado sin wifi."))
                .setStyle(new Notification.BigTextStyle().bigText(t("Puede haberse apagado o quedado sin wifi. La vigilancia sigue sola en cuanto vuelva."))).setContentIntent(abrir(c, 4)).setAutoCancel(true).setColor(getColor(R.color.farol)).build());
    }

    private void claveMala(Camara c) {
        PendingIntent abrir = PendingIntent.getActivity(this, 1, new Intent(this, PrincipalActivity.class).putExtra("camara", c.id), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        getSystemService(NotificationManager.class).notify(c.id, 3, new Notification.Builder(this, AVISOS).setSmallIcon(R.drawable.camara_aviso).setContentTitle(t("No puedo vigilar ") + c.nombre)
                .setContentText(t("La cámara ya no acepta la contraseña. Toca para cambiarla.")).setContentIntent(abrir).setAutoCancel(true).build());
    }

    /** El que mira una cámara. */
    final class Guardia implements Rtsp.Oyente {
        private static final long INSISTIR = 10 * 60_000, CAIDA = 3 * 60_000;

        volatile Camara camara;
        final boolean calidad;
        volatile boolean mirando, acabado;
        private final Object timbre = new Object();
        private final Movimiento ojo = new Movimiento();
        private final Carrete carrete = new Carrete(6, 12 << 20);
        private final Almacen almacen = new Almacen(Vigilante.this);
        private volatile boolean parado, avisoCaida;
        private boolean llamado, activo;
        private volatile Rtsp rtsp;
        private Fotograma fotograma;
        private MediaFormat formato;
        private Pista sonido;
        private String mime;
        private byte[] csd0, csd1;
        private int ancho, alto;
        private Personas personas;
        private boolean sinDetector;
        /** Lo último que se guardó sin avisar: si luego aparece una persona, pasa a ser un aviso. */
        private Historial.Suceso callado;
        private long ultimoCallado = -1, ultimaDuda = -1;
        /** Cuándo se avisó por última vez de cada cosa. */
        private final long[] porTipo = {-1, -1, -1};
        private boolean calladaPersona;
        /** Se avisó sin saber qué era: mientras se graba, se sigue intentando. */
        private Historial.Suceso dudoso;
        private long ultimoAviso = -1, ultimaFoto = -1, ultimaVez = SystemClock.elapsedRealtime(), redBuena = -1;
        private Grabador grabador;
        private long empiezaClip, acabaClip;
        private Grabador continua;
        private long empiezaTrozo = -1, ultimoResumen = -1;
        /** Desde cuándo hay alguien, dónde se le vio la última vez y si ya se ha avisado de que no se va. */
        private long vistoDesde = -1, ultimaPersona = -1, ultimaMirada = -1;
        private float[] caja;
        private boolean quietoAvisado;
        /** Lo que piden por Telegram. */
        private volatile CompletableFuture<byte[]> quiereFoto;
        private volatile CompletableFuture<File> quiereVideo;
        private volatile long invitado = -1;
        private Grabador pedida;
        private long acabaPedida;

        Guardia(Camara c, boolean calidad) {
            camara = c;
            this.calidad = calidad;
            new Thread(this::seguir, "guardia").start();
        }

        void parar() {
            parado = true;
            despertar();
        }

        void despertar() {
            Rtsp r = rtsp;
            if (r != null && (parado || EnUso.ahora(camara.id))) r.close();
            synchronized (timbre) {
                llamado = true;
                timbre.notifyAll();
            }
        }

        CompletableFuture<byte[]> pedirFoto() {
            CompletableFuture<byte[]> f = new CompletableFuture<>();
            quiereFoto = f;
            atender(EnUso.ahora(camara.id) ? f : null);
            return f;
        }

        CompletableFuture<File> pedirVideo() {
            CompletableFuture<File> f = new CompletableFuture<>();
            quiereVideo = f;
            atender(EnUso.ahora(camara.id) ? f : null);
            return f;
        }

        /** Aunque no sea hora de vigilar, se conecta un momento para atender. imposible: lo que ya se sabe que no va a poder ser. */
        private void atender(CompletableFuture<?> imposible) {
            if (imposible != null) {
                imposible.complete(null);
                return;
            }
            invitado = SystemClock.elapsedRealtime() + 60_000;
            if (!mirando) despertar();
        }

        private boolean toca(Almacen.Vigilancia v) {
            return v.toca(Horario.ahora()) || SystemClock.elapsedRealtime() < invitado;
        }

        private void esperar(long ms) {
            synchronized (timbre) {
                if (!llamado && !parado) {
                    try {
                        timbre.wait(ms);
                    } catch (InterruptedException e) {
                        parado = true;
                    }
                }
                llamado = false;
            }
        }

        private void activar(boolean si) {
            if (si == activo) return;
            activo = si;
            sumar(si ? 1 : -1);
        }

        /** Descansar de verdad: el teléfono puede dormirse y Android nos llamará. */
        private void dormirHasta(long ms) {
            activar(false);
            despertarEn(camara.id, ms);
            esperar(ms);
        }

        private void seguir() {
            long pausa = 3000;
            while (!parado) {
                contar();
                if (EnUso.ahora(camara.id)) {
                    ultimaVez = SystemClock.elapsedRealtime();
                    activar(false);
                    esperar(600_000);
                    if (!EnUso.ahora(camara.id)) dormir(2500); // Que la pantalla suelte del todo la cámara.
                    continue;
                }
                Almacen.Vigilancia v = almacen.vigilancia();
                int m = Horario.ahora();
                if (!toca(v)) {
                    ultimaVez = SystemClock.elapsedRealtime();
                    redBuena = -1;
                    dormirHasta(Horario.falta(m, v.desde) * 60_000L);
                    continue;
                }
                // La app puede haberla encontrado en otra dirección mientras tanto.
                for (Camara c : almacen.camaras()) if (c.id.equals(camara.id)) camara = c;
                Wifi red = Wifi.actual(Vigilante.this);
                if (red == null) {
                    redBuena = -1; // Se ha salido de casa: que no conteste es lo normal.
                    activar(false);
                    esperar(600_000);
                    continue;
                }
                activar(true);
                long empezo = SystemClock.elapsedRealtime();
                try {
                    if (!calidad && camara.videoBajo.isEmpty()) Directo.preguntarPequeno(Vigilante.this, camara, almacen);
                    // En un wifi ajeno puede contestar cualquiera: la contraseña nunca va sin cifrar.
                    Rtsp r = new Rtsp(red, calidad || camara.videoBajo.isEmpty() ? camara.video : camara.videoBajo, camara.usuario, camara.clave, false, this);
                    rtsp = r;
                    ojo.zona(camara.zona);
                    if (!parado && !EnUso.ahora(camara.id)) r.correr();
                } catch (ClaveMala e) {
                    if (!parado) claveMala(camara);
                    break;
                } catch (IOException | RuntimeException e) {
                    Log.i("MiCamara", "Vigilancia cortada: " + e);
                } finally {
                    rtsp = null;
                    if (mirando) {
                        ultimaVez = SystemClock.elapsedRealtime();
                        redBuena = red.numero();
                    }
                    soltar();
                }
                if (parado) break;
                if (EnUso.ahora(camara.id) || !toca(almacen.vigilancia())) continue;
                long ahora = SystemClock.elapsedRealtime();
                // Solo es una avería si hace un rato contestaba en este mismo wifi.
                if (!avisoCaida && red.numero() == redBuena && ahora - ultimaVez > CAIDA && almacen.vigilancia().caida) {
                    avisoCaida = true;
                    averia(true);
                }
                contar();
                if (ahora - ultimaVez > INSISTIR) {
                    dormirHasta(15 * 60_000);
                } else {
                    pausa = ahora - empezo > 60_000 ? 3000 : Math.min(45_000, pausa * 2);
                    esperar(pausa);
                }
            }
            activar(false);
            if (personas != null) personas.cerrar();
            personas = null;
            acabado = true;
            contar();
        }

        private void dormir(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                parado = true;
            }
        }

        private void averia(boolean si) {
            caida(camara, si);
            Estacion e = estacion;
            long hora = System.currentTimeMillis();
            if (e != null) e.caida(camara, hora, si);
            Mensajero.caida(Vigilante.this, e, camara.nombre, hora, si);
        }

        private void soltar() {
            mirando = false;
            Reparto.acaba(camara.id);
            if (grabador != null) grabador.acabar();
            grabador = null;
            if (continua != null) continua.acabar();
            continua = null;
            if (pedida != null) pedida.acabar();
            pedida = null;
            carrete.vaciar();
            if (fotograma != null) fotograma.cerrar();
            fotograma = null;
        }

        @Override public void conectado(Pista video, Pista sonido) {
            this.sonido = sonido;
            mirando = true;
            if (avisoCaida) {
                avisoCaida = false;
                averia(false);
            }
            contar();
        }

        @Override public void formato(Pista video, byte[] csd0, byte[] csd1, int ancho, int alto) {
            mime = video.codec.equals("H265") ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC;
            this.csd0 = csd0;
            this.csd1 = csd1;
            this.ancho = ancho;
            this.alto = alto;
            formato = Directo.formatoVideo(mime, csd0, csd1, ancho, alto);
            Reparto.empieza(new AvisoPantalla.Fuente(camara.id, mime, csd0, csd1, ancho, alto));
            if (grabador != null) grabador.acabar();
            grabador = null;
            if (continua != null) continua.acabar();
            continua = null;
            if (pedida != null) pedida.acabar();
            pedida = null;
            carrete.vaciar();
            if (fotograma != null) fotograma.cerrar();
            fotograma = null;
        }

        @Override public void imagen(byte[] d, boolean clave, long us) {
            if (parado) return;
            carrete.video(d, clave, us);
            if (grabador != null) {
                grabador.video(d, clave, us);
                if (SystemClock.elapsedRealtime() > acabaClip) {
                    grabador.acabar();
                    grabador = null;
                }
            }
            AvisoPantalla.imagen(camara.id, d, clave, us);
            Reparto.imagen(camara.id, d, clave, us);
            if (clave) mirar(d);
            if (continua != null) continua.video(d, clave, us);
            pedido(d, clave, us);
            // Con una imagen entera cada poco basta, y gasta mucho menos que verlas todas.
        }

        /** Diez segundos de vídeo para quien los ha pedido. */
        private void pedido(byte[] d, boolean clave, long us) {
            if (pedida != null) {
                pedida.video(d, clave, us);
                if (SystemClock.elapsedRealtime() > acabaPedida) {
                    pedida.acabar();
                    pedida = null;
                }
                return;
            }
            CompletableFuture<File> f = quiereVideo;
            if (f == null || !clave) return;
            quiereVideo = null;
            File a = new File(Proveedor.carpetaTemporal(Vigilante.this), "pedido-" + System.currentTimeMillis() + ".mp4");
            pedida = new Grabador(Vigilante.this, a, formato, sonido, (uri, fallo) -> f.complete(uri == null ? null : a));
            carrete.volcar(pedida, false);
            acabaPedida = SystemClock.elapsedRealtime() + 10_000;
        }

        private void mirar(byte[] d) {
            Almacen.Vigilancia v = almacen.vigilancia();
            if (!toca(v)) {
                Rtsp r = rtsp;
                if (r != null) r.close();
                return;
            }
            try {
                if (fotograma == null) fotograma = new Fotograma(mime, csd0, csd1, ancho, alto);
                Fotograma.Imagen i = fotograma.sacar(d);
                if (i == null) return;
                CompletableFuture<byte[]> f = quiereFoto;
                if (f != null) {
                    quiereFoto = null;
                    f.complete(i.jpeg());
                }
                if (!v.toca(Horario.ahora())) return; // Solo se ha conectado para enseñarla.
                long ahora = SystemClock.elapsedRealtime();
                ojo.sensible(v.sensible);
                boolean mueve = ojo.mirar(i.luz);
                trozos(i, ahora, v);
                if (ultimoResumen < 0 || ahora - ultimoResumen >= Resumen.CADA) {
                    ultimoResumen = ahora;
                    Resumen.anadir(Vigilante.this, camara.id, mime, csd0, csd1, ancho, alto, d, i.jpeg());
                }
                if (mueve || ultimaFoto < 0 || ahora - ultimaFoto > 5 * 60_000) {
                    ultimaFoto = ahora;
                    Historial.escribir(Historial.ultima(Vigilante.this, camara.id), i.jpeg());
                    Widget.pintar(Vigilante.this);
                }
                List<float[]> gente = gente(i, mueve, ahora, v);
                if (!mueve) return;
                AvisoPantalla.alargar(Vigilante.this, camara.id);
                if (grabador != null) acabaClip = Math.min(empiezaClip + 60_000, ahora + 10_000);
                boolean reciente = ultimoAviso >= 0 && ahora - ultimoAviso < ENTRE_AVISOS;
                if (reciente) {
                    if (ahora - ultimaDuda < 3000) return;
                    ultimaDuda = ahora;
                }
                if (gente == null) gente = buscar(i, ojo.donde(), Encuadre.recorte(ojo.donde(), i.ancho(), i.alto()), v.sensible);
                Que q = new Que();
                boolean fuera = false, encontrado = false, avisa = gente == null || (!v.elige() && camara.sitios.isEmpty()); // Si el detector no funciona aquí, mejor avisar de todo.
                if (gente != null) {
                    for (int tipo = 0; tipo < 3 && !encontrado; tipo++) for (float[] g : gente) {
                        if ((int) g[4] != tipo) continue;
                        if (q.tipo == Que.NADA) q.tipo = Que.TIPOS[tipo];
                        // Con líneas o zonas y sin elegir nada, se avisa de personas.
                        if (v.elige() ? !v.quiere(tipo) : !camara.sitios.isEmpty() && tipo > 0) continue;
                        Sitio s = camara.pisa(g, i.ancho(), i.alto());
                        if (!camara.sitios.isEmpty() && s == null) {
                            q.tipo = Que.TIPOS[tipo];
                            fuera = true;
                            continue;
                        }
                        q.tipo = Que.TIPOS[tipo];
                        if (s != null) q.sitio = s.nombre;
                        encontrado = avisa = true;
                        break;
                    }
                    if (encontrado) fuera = false;
                }
                if (reciente && !otraCosa(q, encontrado, ahora, v)) return;
                if (avisa) {
                    ultimoAviso = ahora;
                    apuntado(q.tipo, ahora);
                } else {
                    // Una persona se apunta aunque un momento antes se haya apuntado una rama.
                    if (ultimoCallado >= 0 && ahora - ultimoCallado < ENTRE_AVISOS && (calladaPersona || q.tipo == Que.NADA)) return;
                    ultimoCallado = ahora;
                    calladaPersona = q.tipo != Que.NADA;
                }
                suceso(i.jpeg(), ahora, v, avisa, q, fuera);
            } catch (IOException | RuntimeException e) {
                Log.w("MiCamara", "No se ha podido mirar la imagen", e);
                if (fotograma != null) fotograma.cerrar();
                fotograma = null;
            }
        }

        /** Se llama con cada imagen entera, que es donde se puede cortar un vídeo y empezar otro. */
        private void trozos(Fotograma.Imagen i, long ahora, Almacen.Vigilancia v) throws IOException {
            if (continua != null && (!v.siempre || ahora - empiezaTrozo >= Continua.TROZO)) {
                continua.acabar();
                continua = null;
            }
            if (continua != null || !v.siempre) return;
            Historial.Suceso s = Continua.nuevo(Vigilante.this, camara.id, v.gigas);
            if (s == null) return;
            Historial.escribir(s.foto, i.jpeg());
            empiezaTrozo = ahora;
            continua = new Grabador(Vigilante.this, s.video, formato, sonido, (uri, fallo) -> {
                Log.i("MiCamara", "Trozo grabado: " + (uri != null));
                if (uri == null) Historial.borrar(s);
            });
        }

        /** Hace poco que se avisó. ¿Hay que avisar otra vez, porque después del gato ha venido una persona? */
        private boolean otraCosa(Que q, boolean encontrado, long ahora, Almacen.Vigilancia v) throws IOException {
            if (q.tipo == Que.NADA) return false;
            if (dudoso != null) { // Lo que al principio era solo movimiento se ve mejor un momento después.
                if (grabador != null) {
                    q.apuntar(dudoso);
                    Cuentas.apuntar(Vigilante.this, dudoso.hora, q.tipo);
                    apuntado(q.tipo, ahora);
                    Log.i("MiCamara", "Era " + q.tipo);
                }
                dudoso = null;
                return false;
            }
            if (!encontrado || (!v.elige() && q.tipo != Que.PERSONA)) return false;
            for (int i = 0; i < 3; i++) if (Que.TIPOS[i] == q.tipo) return porTipo[i] < 0 || ahora - porTipo[i] >= ENTRE_AVISOS;
            return false;
        }

        private void apuntado(char tipo, long ahora) {
            for (int i = 0; i < 3; i++) if (Que.TIPOS[i] == tipo) porTipo[i] = ahora;
        }

        /** null si este aparato no puede reconocer personas. */
        private List<float[]> buscar(Fotograma.Imagen i, boolean[] donde, int[] cerca, int sensible) {
            if (sinDetector) return null;
            try {
                if (personas == null) personas = new Personas(Vigilante.this);
                return personas.buscar(i, donde, cerca, sensible);
            } catch (IOException | RuntimeException | LinkageError e) {
                Log.w("MiCamara", "Aquí no se pueden reconocer personas", e);
                sinDetector = true;
                return null;
            }
        }

        /** Lleva la cuenta de cuánto tiempo lleva alguien ahí. Devuelve lo que ha visto, o null si no ha hecho falta mirar. */
        private List<float[]> gente(Fotograma.Imagen i, boolean mueve, long ahora, Almacen.Vigilancia v) {
            if (v.quieto == 0) {
                vistoDesde = -1;
                return null;
            }
            // Quien está quieto casi no se mueve: si había alguien, se sigue mirando aunque no haya movimiento.
            if (!mueve && vistoDesde < 0 || ultimaMirada >= 0 && ahora - ultimaMirada < 5000) return null;
            ultimaMirada = ahora;
            List<float[]> todos = vistoDesde >= 0 ? buscar(i, null, Encuadre.alrededor(caja, i.ancho(), i.alto()), v.sensible) : buscar(i, ojo.donde(), Encuadre.recorte(ojo.donde(), i.ancho(), i.alto()), v.sensible);
            if (todos == null) return null;
            float[] alguien = null;
            for (float[] g : todos) if (g[4] == 0 && !Encuadre.tapado(camara.zona, g, i.ancho(), i.alto()) && (camara.sitios.isEmpty() || camara.pisa(g, i.ancho(), i.alto()) != null)) alguien = g;
            if (alguien != null) {
                caja = alguien;
                ultimaPersona = ahora;
                if (vistoDesde < 0) vistoDesde = ahora;
                AvisoPantalla.alargar(Vigilante.this, camara.id);
                if (!quietoAvisado && ahora - vistoDesde >= v.quieto * 60_000L) {
                    quietoAvisado = true;
                    ultimoAviso = ahora;
                    Sitio s = camara.pisa(alguien, i.ancho(), i.alto());
                    suceso(i.jpeg(), ahora, v, true, new Que(Que.PERSONA, s == null ? "" : s.nombre, v.quieto), false);
                }
            } else if (vistoDesde >= 0 && ahora - ultimaPersona > 25_000) {
                vistoDesde = -1;
                quietoAvisado = false;
            }
            return mueve ? todos : null;
        }

        private void suceso(byte[] jpeg, long ahora, Almacen.Vigilancia v, boolean avisa, Que q, boolean fuera) {
            try {
                Historial.Suceso s;
                if (avisa && callado != null && grabador != null) {
                    s = callado; // Ya se estaba grabando: es el mismo suceso, pero ahora importa.
                    Historial.escribir(s.foto, jpeg);
                    if (!s.nadie.delete()) Log.i("MiCamara", "Ya estaba avisado");
                } else {
                    if (avisa && grabador != null) { // Lo anterior acaba aquí: esto lleva su propio vídeo.
                        grabador.acabar();
                        grabador = null;
                    }
                    s = Historial.nuevo(Vigilante.this, camara.id, jpeg);
                    if (!avisa) Historial.escribir(s.nadie, new byte[fuera ? 1 : 0]);
                }
                callado = avisa ? null : s;
                q.apuntar(s);
                Cuentas.apuntar(Vigilante.this, s.hora, q.tipo);
                dudoso = q.tipo == Que.NADA ? s : null;
                Estacion e = estacion;
                if (e != null && avisa) e.aviso(s, jpeg, q);
                if (avisa) Mensajero.aviso(Vigilante.this, e, camara.nombre, s, jpeg, q);
                if (v.clips && grabador == null) {
                    grabador = new Grabador(Vigilante.this, s.video, formato, sonido, (uri, fallo) -> {
                        Log.i("MiCamara", "Vídeo de movimiento: " + (uri != null));
                        if (uri != null && !s.nadie.exists()) {
                            if (e != null) e.video(s);
                            Mensajero.video(Vigilante.this, camara.nombre, s);
                        }
                    });
                    carrete.volcar(grabador, true); // Lo de unos segundos antes también.
                    empiezaClip = ahora;
                    acabaClip = ahora + 10_000;
                }
            } catch (IOException e) {
                Log.w("MiCamara", "No se ha podido guardar el movimiento", e);
            }
            if (!avisa) {
                Log.i("MiCamara", fuera ? "Una persona, pero no cruza la línea" : "Se mueve algo, pero no es una persona. Tipo " + q.tipo);
                return;
            }
            boolean tele = Aparato.tele(Vigilante.this);
            if (tele) AvisoPantalla.ensenar(Vigilante.this, camara.nombre, jpeg, q, v.directo ? new AvisoPantalla.Fuente(camara.id, mime, csd0, csd1, ancho, alto) : null, v.esquina, v.tamano);
            Casa.avisarEnPantallas(Vigilante.this, camara.nombre, jpeg, q);
            movimiento(camara, jpeg, q, !tele && v.alarma && Horario.dentro(Horario.ahora(), v.alarmaDesde, v.alarmaHasta));
        }

        @Override public void sonido(byte[] d, long us) {
            carrete.sonido(d, us);
            if (grabador != null) grabador.sonido(d, us);
            if (continua != null) continua.sonido(d, us);
            if (pedida != null) pedida.sonido(d, us);
        }
    }
}
