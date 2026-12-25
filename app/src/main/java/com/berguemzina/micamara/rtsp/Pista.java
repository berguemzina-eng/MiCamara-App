package com.berguemzina.micamara.rtsp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Una pista (vídeo o sonido) tal como la anuncia la cámara en su SDP. */
public final class Pista {
    public boolean esVideo;
    /** Es para hablar: el sonido va hacia la cámara. */
    public boolean haciaCamara;
    /** H264, H265, PCMU, PCMA o AAC; null si no se entiende. */
    public String codec;
    public int reloj, canales = 1, tipo;
    /** Solo en AAC: la configuración que necesita el decodificador. */
    public byte[] config = new byte[0];
    final List<byte[]> parametros = new ArrayList<>();
    String control = "";
    int bitsLargo = 13, bitsIndice = 3;

    static final class Sdp {
        String control = "";
        final List<Pista> pistas = new ArrayList<>();
    }

    static Sdp leer(String sdp) {
        Sdp r = new Sdp();
        Pista p = null;
        Map<String, String> fmtp = new HashMap<>();
        for (String cruda : (sdp + "\nm=fin 0 fin 0").split("\r?\n")) {
            String l = cruda.trim();
            if (l.startsWith("m=")) {
                if (p != null) p.acabar(fmtp);
                fmtp.clear();
                p = null;
                String[] t = l.substring(2).split("\\s+");
                if (t.length < 4 || !(t[0].equals("video") || t[0].equals("audio"))) continue;
                p = new Pista();
                p.esVideo = t[0].equals("video");
                p.tipo = entero(t[3], -1);
                if (p.tipo == 0) p.poner("PCMU/8000");
                if (p.tipo == 8) p.poner("PCMA/8000");
                r.pistas.add(p);
            } else if (l.startsWith("a=control:")) {
                if (p == null) r.control = l.substring(10).trim();
                else p.control = l.substring(10).trim();
            } else if (p != null && l.equals("a=sendonly")) {
                p.haciaCamara = !p.esVideo;
            } else if (p != null && l.startsWith("a=rtpmap:")) {
                String[] t = l.substring(9).split("\\s+", 2);
                if (t.length == 2 && entero(t[0], -2) == p.tipo) p.poner(t[1].trim());
            } else if (p != null && l.startsWith("a=fmtp:")) {
                String[] t = l.substring(7).split("\\s+", 2);
                if (t.length == 2 && entero(t[0], -2) == p.tipo) {
                    for (String c : t[1].split(";")) {
                        int i = c.indexOf('=');
                        if (i > 0) fmtp.put(c.substring(0, i).trim().toLowerCase(Locale.ROOT), c.substring(i + 1).trim());
                    }
                }
            }
        }
        return r;
    }

    private void poner(String mapa) {
        String[] t = mapa.split("/");
        String n = t[0].toUpperCase(Locale.ROOT);
        reloj = t.length > 1 ? entero(t[1], 0) : 0;
        canales = !esVideo && t.length > 2 ? Math.max(1, entero(t[2], 1)) : 1;
        if (n.equals("H264") || n.equals("H265") || n.equals("PCMU") || n.equals("PCMA")) codec = n;
        else if (n.equals("HEVC")) codec = "H265";
        else if (n.equals("MPEG4-GENERIC")) codec = "AAC";
        else codec = null;
        if (reloj <= 0) reloj = esVideo ? 90000 : 8000;
    }

    private void acabar(Map<String, String> f) {
        if ("H264".equals(codec)) {
            for (String s : f.getOrDefault("sprop-parameter-sets", "").split(",")) nal(s);
        } else if ("H265".equals(codec)) {
            for (String k : new String[]{"sprop-vps", "sprop-sps", "sprop-pps"}) for (String s : f.getOrDefault(k, "").split(",")) nal(s);
        } else if ("AAC".equals(codec)) {
            String h = f.getOrDefault("config", "");
            try {
                config = new byte[h.length() / 2];
                for (int i = 0; i < config.length; i++) config[i] = (byte) Integer.parseInt(h.substring(2 * i, 2 * i + 2), 16);
            } catch (NumberFormatException e) {
                config = new byte[0];
            }
            bitsLargo = entero(f.get("sizelength"), 13);
            bitsIndice = entero(f.get("indexlength"), 3);
            if (config.length < 2) codec = null;
        }
    }

    private void nal(String s) {
        if (s.isEmpty()) return;
        try {
            byte[] b = java.util.Base64.getMimeDecoder().decode(s);
            if (b.length > 2) parametros.add(b);
        } catch (IllegalArgumentException e) {
            // Si vienen mal aquí, llegarán con el propio vídeo.
        }
    }

    private static int entero(String t, int siNo) {
        try {
            return Integer.parseInt(t.trim());
        } catch (RuntimeException e) {
            return siNo;
        }
    }
}
