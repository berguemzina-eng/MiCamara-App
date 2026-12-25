"""Un Telegram de mentira en el puerto 8088: guarda lo que le mandan los bots."""
import json, re, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = '123456789:AAEprueba_de_mentira-0123456789abcde'
recibido, novedades = [], []


class Bot(BaseHTTPRequestHandler):
    def do_POST(self):
        cuerpo = self.rfile.read(int(self.headers['Content-Length']))
        raya = re.search('boundary=(.+)', self.headers['Content-Type'])[1].encode()
        campos = {}
        for p in cuerpo.split(b'--' + raya)[1:-1]:
            cab, dato = p.strip(b'\r\n').split(b'\r\n\r\n', 1) if b'\r\n\r\n' in p.strip(b'\r\n') else (p, b'')
            campos[re.search(rb'name="(\w+)"', cab)[1].decode()] = dato
        m = re.fullmatch('/bot(.+)/(\\w+)', self.path)
        if m[1] != TOKEN:
            return self.contestar(401, {'ok': False, 'error_code': 401, 'description': 'Unauthorized'})
        if m[2] == 'getMe':
            return self.contestar(200, {'ok': True, 'result': {'id': 1, 'is_bot': True, 'username': 'casa_de_prueba_bot'}})
        if m[2] == 'getUpdates':
            fin, desde = time.time() + int(campos.get('timeout', b'0')), int(campos.get('offset', b'0'))
            while time.time() < fin and not any(u['update_id'] >= desde for u in novedades):
                time.sleep(.3)
            return self.contestar(200, {'ok': True, 'result': [u for u in novedades if u['update_id'] >= desde]})
        recibido.append((m[2], campos))
        print('   telegram:', m[2], {k: v.decode() if len(v) < 200 else len(v) for k, v in campos.items()}, flush=True)
        self.contestar(200, {'ok': True, 'result': {}})

    def contestar(self, codigo, o):
        b = json.dumps(o).encode()
        self.send_response(codigo)
        self.send_header('Content-Length', str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass


def escribir(texto, chat, nombre, tipo='private'):
    novedades.append({'update_id': 100 + len(novedades), 'message': {'text': texto, 'chat': {'id': chat, 'first_name': nombre, 'type': tipo}}})


def esperar_de(que, segundos, desde=0):
    fin = time.time() + segundos
    while time.time() < fin:
        for q, c in recibido[desde:]:
            if q == que:
                return c
        time.sleep(.5)


threading.Thread(target=ThreadingHTTPServer(('0.0.0.0', 8088), Bot).serve_forever, daemon=True).start()
