package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;

/** Pide la huella (o el PIN del teléfono) al entrar en la app. */
final class Candado {
    /** Salir un momento y volver no la pide otra vez. */
    private static final long GRACIA = 20_000;

    private static int pantallas;
    private static long salida;
    private static boolean abierto;

    private Candado() {}

    /** Las pantallas de la app avisan al aparecer y al irse; entre ellas no se cierra. */
    static void entra() {
        if (pantallas++ == 0 && SystemClock.elapsedRealtime() - salida > GRACIA) abierto = false;
    }

    static void sale() {
        if (--pantallas == 0) salida = SystemClock.elapsedRealtime();
    }

    /** Sin bloqueo de pantalla en el teléfono no hay huella que pedir. */
    static boolean sePuede(Context c) {
        return !Aparato.tele(c) && c.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    static boolean cerrado(Context c) {
        return !abierto && sePuede(c) && new Almacen(c).huella();
    }

    @SuppressWarnings("deprecation")
    static CancellationSignal pedir(Activity a, Runnable alAbrir, Runnable alFallar) {
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(a).setTitle("Mi Cámara").setSubtitle(t("Entra para ver tus cámaras")).setConfirmationRequired(false);
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        else b.setDeviceCredentialAllowed(true);
        CancellationSignal s = new CancellationSignal();
        b.build().authenticate(s, a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                abierto = true;
                salida = SystemClock.elapsedRealtime();
                alAbrir.run();
            }

            @Override public void onAuthenticationError(int codigo, CharSequence t) {
                alFallar.run();
            }
        });
        return s;
    }
}
