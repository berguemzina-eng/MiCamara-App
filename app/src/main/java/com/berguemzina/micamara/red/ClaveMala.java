package com.berguemzina.micamara.red;

import java.io.IOException;

/** La cámara ha contestado, pero no acepta el usuario o la contraseña. */
public final class ClaveMala extends IOException {
    public ClaveMala() {
        super("La cámara no acepta la contraseña");
    }
}
