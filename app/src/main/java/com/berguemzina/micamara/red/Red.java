package com.berguemzina.micamara.red;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Por dónde salen las conexiones. En el móvil se atan al wifi, aunque el wifi no tenga internet. */
public interface Red {
    Socket socket() throws IOException;

    DatagramSocket datagrama() throws IOException;

    default Socket abrir(String host, int puerto, int espera) throws IOException {
        Socket s = socket();
        try {
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(host, puerto), espera);
            s.setSoTimeout(espera);
            return s;
        } catch (IOException | RuntimeException e) {
            s.close();
            throw e;
        }
    }

    Red NORMAL = new Red() {
        @Override public Socket socket() {
            return new Socket();
        }

        @Override public DatagramSocket datagrama() throws IOException {
            return new DatagramSocket();
        }
    };
}
