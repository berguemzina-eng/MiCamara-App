package com.berguemzina.micamara.rtsp;

/** Lee el ancho y el alto de la cabecera (SPS) del vídeo. */
final class Medida {
    private final byte[] b;
    private int pos;

    private Medida(byte[] nal, int desde) {
        // Fuera los bytes 3 que se intercalan para que no aparezca un principio de NAL falso.
        byte[] t = new byte[nal.length];
        int n = 0, ceros = 0;
        for (int i = desde; i < nal.length; i++) {
            if (ceros >= 2 && nal[i] == 3) {
                ceros = 0;
                continue;
            }
            ceros = nal[i] == 0 ? ceros + 1 : 0;
            t[n++] = nal[i];
        }
        b = java.util.Arrays.copyOf(t, n);
    }

    /** {ancho, alto}, o null si no se entiende. */
    static int[] leer(byte[] sps, boolean h265) {
        try {
            int[] r = h265 ? new Medida(sps, 2).h265() : new Medida(sps, 1).h264();
            return r[0] >= 16 && r[1] >= 16 && r[0] <= 16384 && r[1] <= 16384 ? r : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private int[] h264() {
        int perfil = u(8);
        u(16);
        ue();
        int croma = 1;
        if (perfil == 100 || perfil == 110 || perfil == 122 || perfil == 244 || perfil == 44 || perfil == 83 || perfil == 86 || perfil == 118 || perfil == 128) {
            croma = ue();
            if (croma == 3) u(1);
            ue();
            ue();
            u(1);
            if (u(1) == 1) {
                for (int i = 0; i < (croma != 3 ? 8 : 12); i++) {
                    if (u(1) == 0) continue;
                    int ultimo = 8, sig = 8;
                    for (int j = 0; j < (i < 6 ? 16 : 64); j++) {
                        if (sig != 0) sig = (ultimo + se() + 256) % 256;
                        if (sig != 0) ultimo = sig;
                    }
                }
            }
        }
        ue();
        int orden = ue();
        if (orden == 0) {
            ue();
        } else if (orden == 1) {
            u(1);
            se();
            se();
            for (int n = ue(); n > 0; n--) se();
        }
        ue();
        u(1);
        int an = (ue() + 1) * 16, al = ue() + 1, marcos = u(1);
        al = al * 16 * (2 - marcos);
        if (marcos == 0) u(1);
        u(1);
        if (u(1) == 1) {
            int x = croma == 1 || croma == 2 ? 2 : 1, y = (croma == 1 ? 2 : 1) * (2 - marcos);
            an -= x * (ue() + ue());
            al -= y * (ue() + ue());
        }
        return new int[]{an, al};
    }

    private int[] h265() {
        u(4);
        int capas = u(3);
        u(1);
        pos += 88; // perfil general
        pos += 8;  // nivel general
        boolean[] pf = new boolean[capas], nv = new boolean[capas];
        for (int i = 0; i < capas; i++) {
            pf[i] = u(1) == 1;
            nv[i] = u(1) == 1;
        }
        if (capas > 0) pos += 2 * (8 - capas);
        for (int i = 0; i < capas; i++) {
            if (pf[i]) pos += 88;
            if (nv[i]) pos += 8;
        }
        ue();
        int croma = ue();
        if (croma == 3) u(1);
        int an = ue(), al = ue();
        if (u(1) == 1) {
            int x = croma == 1 || croma == 2 ? 2 : 1, y = croma == 1 ? 2 : 1;
            an -= x * (ue() + ue());
            al -= y * (ue() + ue());
        }
        return new int[]{an, al};
    }

    private int u(int n) {
        int r = 0;
        for (; n > 0; n--, pos++) r = r << 1 | (b[pos >> 3] >> (7 - (pos & 7)) & 1);
        return r;
    }

    private int ue() {
        int ceros = 0;
        while (u(1) == 0) if (++ceros > 31) throw new IllegalStateException();
        return (1 << ceros) - 1 + u(ceros);
    }

    private int se() {
        int k = ue();
        return (k & 1) == 1 ? (k + 1) / 2 : -(k / 2);
    }
}
