package com.berguemzina.micamara.red;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pregunta a la cámara quién es y en qué dirección da el vídeo. */
public final class Onvif {
    /** El primero es el de la Nivian; los demás, los que suelen usar otras cámaras. */
    public static final int[] PUERTOS = {8000, 80, 8080, 8899, 2020};
    static final String RUTA = "/onvif/device_service";

    /** Lo que se sabe de una cámara después de entrar en ella. */
    public static final class Ficha {
        public String nombre = "", serie = "", video = "";
        /** El de menos detalle; el mismo que video si la cámara solo da uno. */
        public String videoBajo = "";
        public int puerto;
        public int ancho, alto;
    }

    private static final String DISPOSITIVO = "http://www.onvif.org/ver10/device/wsdl";
    private static final String MEDIOS = "http://www.onvif.org/ver10/media/wsdl";
    private static final String IMAGEN = "http://www.onvif.org/ver20/imaging/wsdl";

    private final Red red;
    private final String host, usuario, clave;
    private final int puerto, espera;
    private long desfase;
    private Digest digest;

    private Onvif(Red red, String host, int puerto, String usuario, String clave, int espera) {
        this.red = red;
        this.host = host;
        this.puerto = puerto;
        this.usuario = usuario;
        this.clave = clave;
        this.espera = espera;
    }

    /** ¿Contesta algo que hable ONVIF en ese puerto? No hace falta contraseña. */
    public static boolean responde(Red red, String host, int puerto, int espera) {
        try {
            Http.Respuesta r = Http.post(red, host, puerto, RUTA, sobre("", "<GetSystemDateAndTime xmlns=\"" + DISPOSITIVO + "\"/>"), null, espera);
            return r.cuerpo.contains("GetSystemDateAndTimeResponse") || r.cuerpo.contains("www.onvif.org")
                    || (r.codigo == 401 && r.cuerpo.contains("Envelope"));
        } catch (IOException e) {
            return false;
        }
    }

    public static Ficha conectar(Red red, String host, int puerto, String usuario, String clave) throws IOException {
        Onvif o = new Onvif(red, host, puerto, usuario, clave, 6000);
        o.ponerHora();
        Ficha f = new Ficha();
        f.puerto = puerto;

        String quien = o.pedir(RUTA, "<GetDeviceInformation xmlns=\"" + DISPOSITIVO + "\"/>");
        String marca = valor(quien, "Manufacturer"), modelo = valor(quien, "Model");
        f.serie = valor(quien, "SerialNumber");
        f.nombre = modelo.isEmpty() ? marca : modelo;

        String medios = RUTA;
        try {
            String c = o.pedir(RUTA, "<GetCapabilities xmlns=\"" + DISPOSITIVO + "\"><Category>Media</Category></GetCapabilities>");
            medios = ruta(valor(trozo(c, "Media"), "XAddr"), RUTA);
        } catch (ClaveMala e) {
            throw e;
        } catch (IOException e) {
            // Hay cámaras que no saben contestar a esto y lo atienden todo en la misma dirección.
        }

        String perfiles = o.pedir(medios, "<GetProfiles xmlns=\"" + MEDIOS + "\"/>");
        String mejor = null, menor = null;
        long pequeno = Long.MAX_VALUE;
        Matcher m = Pattern.compile("<(?:[\\w-]+:)?Profiles\\b([^>]*)>(.*?)</(?:[\\w-]+:)?Profiles>", Pattern.DOTALL).matcher(perfiles);
        while (m.find()) {
            Matcher t = Pattern.compile("\\btoken\\s*=\\s*[\"']([^\"']+)[\"']").matcher(m.group(1));
            if (!t.find()) continue;
            String r = trozo(trozo(m.group(2), "VideoEncoderConfiguration"), "Resolution");
            int an = numero(valor(r, "Width")), al = numero(valor(r, "Height"));
            if (mejor == null || (long) an * al > (long) f.ancho * f.alto) {
                mejor = t.group(1);
                f.ancho = an;
                f.alto = al;
            }
            if (an > 0 && (long) an * al < pequeno) {
                menor = t.group(1);
                pequeno = (long) an * al;
            }
        }
        if (mejor == null) throw new IOException("La cámara no ofrece ningún vídeo");

        f.video = o.direccion(medios, mejor);
        f.videoBajo = f.video;
        if (menor != null && !menor.equals(mejor)) {
            try {
                f.videoBajo = o.direccion(medios, menor);
            } catch (ClaveMala e) {
                throw e;
            } catch (IOException e) {
                // Con el grande basta.
            }
        }
        return f;
    }

    private String direccion(String medios, String perfil) throws IOException {
        String d = pedir(medios, "<GetStreamUri xmlns=\"" + MEDIOS + "\"><StreamSetup>"
                + "<Stream xmlns=\"http://www.onvif.org/ver10/schema\">RTP-Unicast</Stream>"
                + "<Transport xmlns=\"http://www.onvif.org/ver10/schema\"><Protocol>RTSP</Protocol></Transport>"
                + "</StreamSetup><ProfileToken>" + escapar(perfil) + "</ProfileToken></GetStreamUri>");
        return conHost(valor(d, "Uri"), host);
    }

    /** Lo que la cámara deja cambiar de la visión nocturna y la luz. */
    public static final class Noche {
        /** AUTO, OFF (de noche) u ON (de día): así llama ONVIF al filtro que quita los infrarrojos. */
        public String modo = "";
        public final List<String> modos = new ArrayList<>();
        /** Las de encender y apagar una luz: "tt:WhiteLight|On"… */
        public final List<String> ordenes = new ArrayList<>();
    }

    /** Si modo u orden no son null, primero los cambia. Después pregunta cómo ha quedado. */
    public static Noche noche(Red red, String host, int puerto, String usuario, String clave, String modo, String orden) throws IOException {
        Onvif o = new Onvif(red, host, puerto, usuario, clave, 6000);
        o.ponerHora();
        Noche n = new Noche();
        String c = o.pedir(RUTA, "<GetCapabilities xmlns=\"" + DISPOSITIVO + "\"><Category>All</Category></GetCapabilities>");
        if (orden != null) o.pedir(RUTA, "<SendAuxiliaryCommand xmlns=\"" + DISPOSITIVO + "\"><AuxiliaryCommand>" + escapar(orden) + "</AuxiliaryCommand></SendAuxiliaryCommand>");
        o.luces(c, n);
        String imagen = ruta(valor(trozo(c, "Imaging"), "XAddr"), "");
        if (imagen.isEmpty()) return n;
        try {
            String f = o.pedir(ruta(valor(trozo(c, "Media"), "XAddr"), RUTA), "<GetVideoSources xmlns=\"" + MEDIOS + "\"/>");
            Matcher m = Pattern.compile("<(?:[\\w-]+:)?VideoSources\\b[^>]*\\btoken\\s*=\\s*[\"']([^\"']+)[\"']").matcher(f);
            if (!m.find()) return n;
            String cual = "<VideoSourceToken>" + escapar(m.group(1)) + "</VideoSourceToken>";
            if (modo != null) o.pedir(imagen, "<SetImagingSettings xmlns=\"" + IMAGEN + "\">" + cual + "<ImagingSettings><IrCutFilter xmlns=\"http://www.onvif.org/ver10/schema\">" + escapar(modo)
                    + "</IrCutFilter></ImagingSettings><ForcePersistence>true</ForcePersistence></SetImagingSettings>");
            n.modo = valor(o.pedir(imagen, "<GetImagingSettings xmlns=\"" + IMAGEN + "\">" + cual + "</GetImagingSettings>"), "IrCutFilter");
            if (n.modo.isEmpty()) return n;
            m = Pattern.compile("<(?:[\\w-]+:)?IrCutFilterModes[^>]*>\\s*(ON|OFF|AUTO)\\s*<").matcher(o.pedir(imagen, "<GetOptions xmlns=\"" + IMAGEN + "\">" + cual + "</GetOptions>"));
            while (m.find()) if (!n.modos.contains(m.group(1))) n.modos.add(m.group(1));
            if (n.modos.size() < 2) n.modos.clear(); // No hay nada que elegir.
            n.modos.sort((a, b) -> "AUTO,OFF,ON".indexOf(a) - "AUTO,OFF,ON".indexOf(b));
        } catch (ClaveMala e) {
            throw e;
        } catch (IOException e) {
            if (modo != null) throw e;
            // Dice que sabe, pero no contesta: es como si no supiera.
        }
        return n;
    }

    private void luces(String capacidades, Noche n) throws IOException {
        List<String> l = new ArrayList<>();
        Matcher m = Pattern.compile("<(?:[\\w-]+:)?AuxiliaryCommands[^>]*>([^<]+)<").matcher(capacidades);
        while (m.find()) l.add(m.group(1).trim());
        try {
            m = Pattern.compile("\\bAuxiliaryCommands\\s*=\\s*[\"']([^\"']*)[\"']").matcher(pedir(RUTA, "<GetServiceCapabilities xmlns=\"" + DISPOSITIVO + "\"/>"));
            if (m.find()) l.addAll(List.of(m.group(1).trim().split("\\s+")));
        } catch (ClaveMala e) {
            throw e;
        } catch (IOException e) {
            // Las antiguas no saben contestar a esto.
        }
        for (String x : l) if (x.matches("(?i).*(WhiteLight|IRLamp).*\\|(On|Off|Auto)") && !n.ordenes.contains(x)) n.ordenes.add(x);
    }

    /** Sin contraseña no se puede saber si es la misma cámara; con ella, el número de serie lo dice. */
    public static String serie(Red red, String host, int puerto, String usuario, String clave) throws IOException {
        Onvif o = new Onvif(red, host, puerto, usuario, clave, 4000);
        o.ponerHora();
        return valor(o.pedir(RUTA, "<GetDeviceInformation xmlns=\"" + DISPOSITIVO + "\"/>"), "SerialNumber");
    }

    /** La contraseña va firmada con la hora: si el reloj de la cámara está mal, hay que usar el suyo. */
    private void ponerHora() throws IOException {
        Http.Respuesta r = Http.post(red, host, puerto, RUTA, sobre("", "<GetSystemDateAndTime xmlns=\"" + DISPOSITIVO + "\"/>"), null, espera);
        String u = trozo(r.cuerpo, "UTCDateTime");
        if (u.isEmpty()) return;
        try {
            LocalDateTime t = LocalDateTime.of(Integer.parseInt(valor(u, "Year")), Integer.parseInt(valor(u, "Month")), Integer.parseInt(valor(u, "Day")),
                    Integer.parseInt(valor(u, "Hour")), Integer.parseInt(valor(u, "Minute")), Math.min(59, Integer.parseInt(valor(u, "Second"))));
            desfase = t.toEpochSecond(ZoneOffset.UTC) - System.currentTimeMillis() / 1000;
        } catch (RuntimeException ignorada) {
            desfase = 0;
        }
    }

    private String pedir(String ruta, String cuerpo) throws IOException {
        Http.Respuesta r = enviar(ruta, cuerpo);
        if (r.codigo == 401) {
            Digest nuevo = Digest.de(r.permisos, false);
            if (nuevo == null) throw new ClaveMala();
            digest = nuevo;
            r = enviar(ruta, cuerpo);
        }
        if (r.codigo == 401 || r.cuerpo.contains("NotAuthorized") || r.cuerpo.contains("FailedAuthentication")) throw new ClaveMala();
        if (r.codigo != 200 || r.cuerpo.contains(":Fault>")) throw new IOException("La cámara ha contestado con un error (" + r.codigo + ")");
        return r.cuerpo;
    }

    private Http.Respuesta enviar(String ruta, String cuerpo) throws IOException {
        String permiso = digest == null ? null : digest.cabecera("POST", ruta, usuario, clave);
        return Http.post(red, host, puerto, ruta, sobre(digest == null ? firma() : "", cuerpo), permiso, espera);
    }

    private String firma() {
        byte[] azar = Digest.azar(16);
        String hora = Instant.ofEpochSecond(System.currentTimeMillis() / 1000 + desfase).toString();
        byte[] h = hora.getBytes(StandardCharsets.UTF_8), c = clave.getBytes(StandardCharsets.UTF_8);
        byte[] t = new byte[azar.length + h.length + c.length];
        System.arraycopy(azar, 0, t, 0, azar.length);
        System.arraycopy(h, 0, t, azar.length, h.length);
        System.arraycopy(c, 0, t, azar.length + h.length, c.length);
        String w = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-";
        return "<s:Header><Security s:mustUnderstand=\"1\" xmlns=\"" + w + "wssecurity-secext-1.0.xsd\"><UsernameToken><Username>" + escapar(usuario)
                + "</Username><Password Type=\"" + w + "username-token-profile-1.0#PasswordDigest\">" + Digest.base64(Digest.resumen("SHA-1", t))
                + "</Password><Nonce EncodingType=\"" + w + "soap-message-security-1.0#Base64Binary\">" + Digest.base64(azar)
                + "</Nonce><Created xmlns=\"" + w + "wssecurity-utility-1.0.xsd\">" + hora + "</Created></UsernameToken></Security></s:Header>";
    }

    private static String sobre(String cabecera, String cuerpo) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">"
                + cabecera + "<s:Body>" + cuerpo + "</s:Body></s:Envelope>";
    }

    // Cada marca pone prefijos distintos a las etiquetas, así que se buscan sin mirar el prefijo.
    static String trozo(String xml, String etiqueta) {
        Matcher m = Pattern.compile("<(?:[\\w-]+:)?" + etiqueta + "(?:\\s[^>]*)?>(.*?)</(?:[\\w-]+:)?" + etiqueta + "\\s*>", Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(1) : "";
    }

    static String valor(String xml, String etiqueta) {
        String t = trozo(xml, etiqueta).trim();
        if (t.startsWith("<![CDATA[") && t.endsWith("]]>")) return t.substring(9, t.length() - 3).trim();
        return t.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String escapar(String t) {
        return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static int numero(String t) {
        try {
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String ruta(String url, String siNo) {
        try {
            String r = new URI(url).getRawPath();
            return r == null || r.isEmpty() ? siNo : r;
        } catch (Exception e) {
            return siNo;
        }
    }

    /** Hay cámaras que dan una IP antigua en la dirección del vídeo: vale la que ha contestado. */
    static String conHost(String rtsp, String host) throws IOException {
        Matcher m = Pattern.compile("(?i)^(rtsp://)(?:[^/@]*@)?(\\[[^\\]]*\\]|[^:/?]+)(.*)$", Pattern.DOTALL).matcher(rtsp);
        if (!m.matches()) throw new IOException("La cámara no da la dirección del vídeo");
        return "rtsp://" + host + m.group(3);
    }
}
