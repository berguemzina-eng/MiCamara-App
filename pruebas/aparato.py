"""El otro aparato de la casa, hecho en Python para comprobar que la conversación cifrada es la que es."""
import hashlib, hmac, json, os, socket, struct
from cryptography.hazmat.primitives.ciphers.aead import AESGCM


class Canal:
    def __init__(self, s, clave, cliente, saber=None):
        self.s = s
        s.settimeout(30)
        yo = os.urandom(16)
        if cliente:
            s.sendall(b'MCA1' + hashlib.sha256(clave).digest()[:8] + yo)
            c, v = yo, self.leer(16)
        else:
            assert self.leer(4) == b'MCA1'
            assert self.leer(8) == hashlib.sha256(clave).digest()[:8], 'otra clave'
            c, v = self.leer(16), yo
            s.sendall(yo)
        k = lambda l: AESGCM(hmac.new(clave, l + c + v, 'sha256').digest())
        self.mia, self.suya = (k(b'c'), k(b's')) if cliente else (k(b's'), k(b'c'))
        self.van = self.vienen = 0

    def leer(self, n):
        b = b''
        while len(b) < n:
            x = self.s.recv(n - len(b))
            if not x:
                raise EOFError
            b += x
        return b

    def enviar(self, o, datos=b''):
        t = json.dumps(o).encode()
        c = self.mia.encrypt(struct.pack('>IQ', 0, self.van), struct.pack('>I', len(t)) + t + datos, None)
        self.van += 1
        self.s.sendall(struct.pack('>I', len(c)) + c)

    def recibir(self):
        n, = struct.unpack('>I', self.leer(4))
        b = self.suya.decrypt(struct.pack('>IQ', 0, self.vienen), self.leer(n), None)
        self.vienen += 1
        t, = struct.unpack('>I', b[:4])
        return json.loads(b[4:4 + t]), b[4 + t:]

    def pedir(self, o, datos=b''):
        self.enviar(o, datos)
        return self.recibir()[0]


def llamar(clave, puerto=7979):
    return Canal(socket.create_connection(('127.0.0.1', puerto), 10), clave, True)
