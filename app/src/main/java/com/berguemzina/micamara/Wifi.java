package com.berguemzina.micamara;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;

import com.berguemzina.micamara.red.Red;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** La red de casa. Ata las conexiones al wifi para que no se vayan por los datos del móvil. */
final class Wifi implements Red {
    private final Network red;
    private final LinkProperties enlace;

    private Wifi(Network red, LinkProperties enlace) {
        this.red = red;
        this.enlace = enlace;
    }

    /** null si el teléfono no está en un wifi (ni por cable). */
    @SuppressWarnings("deprecation")
    static Wifi actual(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities k = m.getNetworkCapabilities(n);
            LinkProperties l = m.getLinkProperties(n);
            if (k == null || l == null || k.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            if (k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || k.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return new Wifi(n, l);
        }
        return null;
    }

    /** Cambia cada vez que el teléfono entra en una red. */
    long numero() {
        return red.getNetworkHandle();
    }

    /** Con la VPN de casa encendida, el sistema ya manda por ella lo que va a la cámara. */
    @SuppressWarnings("deprecation")
    static boolean hayVpn(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities k = m.getNetworkCapabilities(n);
            if (k != null && k.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
        }
        return false;
    }

    /** Por dónde se llega a la cámara: el wifi de casa o, desde fuera, la VPN. null si no hay por dónde. */
    static Red hacia(Context c, Camara camara, String direccion) {
        Wifi w = actual(c);
        boolean vpn = hayVpn(c);
        if (w == null) return vpn || camara.puerto == 0 ? Red.NORMAL : null;
        if (!vpn) return w;
        // Puede ser el wifi de casa o el de otro sitio: solo se sabe llamando a la puerta.
        Matcher m = Pattern.compile("(?i)^rtsp://(?:[^/@]*@)?([^:/?]+)(?::(\\d+))?").matcher(direccion);
        if (!m.find()) return w;
        try {
            w.abrir(m.group(1), m.group(2) == null ? 554 : Integer.parseInt(m.group(2)), 2000).close();
            return w;
        } catch (IOException | RuntimeException e) {
            return Red.NORMAL;
        }
    }

    @Override public Socket socket() throws IOException {
        return red.getSocketFactory().createSocket();
    }

    @Override public DatagramSocket datagrama() throws IOException {
        DatagramSocket s = new DatagramSocket();
        try {
            red.bindSocket(s);
        } catch (IOException e) {
            s.close();
            throw e;
        }
        return s;
    }

    /** La dirección de este aparato en casa, o null. */
    String yo() {
        for (LinkAddress a : enlace.getLinkAddresses()) if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress()) return a.getAddress().getHostAddress();
        return null;
    }

    /** Las direcciones de casa, como mucho las 254 más cercanas. */
    List<String> vecinos() {
        List<String> r = new ArrayList<>();
        for (LinkAddress a : enlace.getLinkAddresses()) {
            InetAddress i = a.getAddress();
            if (!(i instanceof Inet4Address) || i.isLoopbackAddress() || i.isLinkLocalAddress()) continue;
            byte[] b = i.getAddress();
            int yo = b[3] & 255;
            for (int n = 1; n < 255; n++) if (n != yo) r.add((b[0] & 255) + "." + (b[1] & 255) + "." + (b[2] & 255) + "." + n);
        }
        return r;
    }
}
