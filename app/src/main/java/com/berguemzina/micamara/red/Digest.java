package com.berguemzina.micamara.red;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Respuesta a la petición de contraseña (Digest o Basic) de HTTP y RTSP. La clave no viaja en claro con Digest. */
public final class Digest {
    private static final Pattern CAMPO = Pattern.compile("(\\w+)\\s*=\\s*(?:\"([^\"]*)\"|([^\\s,]+))");

    private final Map<String, String> campos;
    private final boolean basic;
    private int veces;

    private Digest(Map<String, String> campos, boolean basic) {
        this.campos = campos;
        this.basic = basic;
    }

    /** Elige el mejor de los métodos que ofrece la cámara, o null si no se entiende ninguno. */
    public static Digest de(Collection<String> cabeceras, boolean dejarBasic) {
        Digest mejor = null;
        for (String c : cabeceras) {
            String t = c.trim();
            if (t.regionMatches(true, 0, "Digest", 0, 6)) {
                Map<String, String> m = new HashMap<>();
                Matcher x = CAMPO.matcher(t.substring(6));
                while (x.find()) m.put(x.group(1).toLowerCase(Locale.ROOT), x.group(2) != null ? x.group(2) : x.group(3));
                String a = m.getOrDefault("algorithm", "MD5").toUpperCase(Locale.ROOT);
                if (!a.equals("MD5") && !a.equals("SHA-256") && !a.equals("MD5-SESS") && !a.equals("SHA-256-SESS")) continue;
                if (mejor == null || mejor.basic || a.startsWith("SHA")) mejor = new Digest(m, false);
            } else if (dejarBasic && mejor == null && t.regionMatches(true, 0, "Basic", 0, 5)) {
                mejor = new Digest(new HashMap<>(), true);
            }
        }
        return mejor;
    }

    public synchronized String cabecera(String metodo, String uri, String usuario, String clave) {
        if (basic) {
            return "Basic " + base64((usuario + ":" + clave).getBytes(StandardCharsets.UTF_8));
        }
        String realm = campos.getOrDefault("realm", ""), nonce = campos.getOrDefault("nonce", "");
        String algoritmo = campos.getOrDefault("algorithm", "MD5");
        String h = algoritmo.toUpperCase(Locale.ROOT).startsWith("SHA") ? "SHA-256" : "MD5";
        boolean qop = false;
        for (String q : campos.getOrDefault("qop", "").split(",")) if (q.trim().equalsIgnoreCase("auth")) qop = true;
        String nc = String.format(Locale.ROOT, "%08x", ++veces), cnonce = hex(azar(8));

        String ha1 = resumen(h, usuario + ":" + realm + ":" + clave);
        boolean sesion = algoritmo.toUpperCase(Locale.ROOT).endsWith("-SESS");
        if (sesion) ha1 = resumen(h, ha1 + ":" + nonce + ":" + cnonce);
        String ha2 = resumen(h, metodo + ":" + uri);
        String r = resumen(h, qop ? ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":auth:" + ha2 : ha1 + ":" + nonce + ":" + ha2);

        StringBuilder s = new StringBuilder("Digest username=\"").append(usuario).append("\", realm=\"").append(realm)
                .append("\", nonce=\"").append(nonce).append("\", uri=\"").append(uri).append("\", response=\"").append(r).append('"');
        if (campos.containsKey("algorithm")) s.append(", algorithm=").append(algoritmo);
        if (campos.containsKey("opaque")) s.append(", opaque=\"").append(campos.get("opaque")).append('"');
        if (qop) s.append(", qop=auth, nc=").append(nc);
        if (qop || sesion) s.append(", cnonce=\"").append(cnonce).append('"');
        return s.toString();
    }

    static byte[] azar(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }

    static byte[] resumen(String algoritmo, byte[] datos) {
        try {
            return MessageDigest.getInstance(algoritmo).digest(datos);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String resumen(String algoritmo, String t) {
        return hex(resumen(algoritmo, t.getBytes(StandardCharsets.UTF_8)));
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    static String base64(byte[] b) {
        return java.util.Base64.getEncoder().encodeToString(b);
    }
}
