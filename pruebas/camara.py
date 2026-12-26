"""Una cámara de mentira que se porta como una de verdad: ONVIF con contraseña y vídeo RTSP.

Los paquetes de vídeo los hace ffmpeg, así que el formato es el real. Uso:
  python3 pruebas/camara.py --onvif 8000 --rtsp 8554 --video h265 --audio pcmu
"""
import argparse, base64, hashlib, os, re, signal, socket, socketserver, struct, subprocess, sys, threading, time
from datetime import datetime, timedelta, timezone

a = argparse.ArgumentParser()
a.add_argument('--onvif', type=int, default=8000)
a.add_argument('--rtsp', type=int, default=8554)
a.add_argument('--video', default='h265')
a.add_argument('--audio', default='pcmu')
a.add_argument('--clave', default='secreta1')
a.add_argument('--medida', default='2304x1296')
a.add_argument('--fps', default='15')
a.add_argument('--fuente', help='vídeo o imagen que se repite')
a.add_argument('--copiar', action='store_true', help='la fuente ya está en H.265: se manda tal cual, sin gastar procesador')
a.add_argument('--hablar', action='store_true', help='deja hablar por ella')
a.add_argument('--uno', action='store_true', help='solo atiende a uno a la vez, como la Nivian')
a.add_argument('--noche', action='store_true', help='deja cambiar la visión nocturna y encender la luz')
a.add_argument('--serie', default='NIV0012345')
a.add_argument('--solo-udp', action='store_true')
a.add_argument('--wsse', action='store_true', help='contraseña en el mensaje, no en la cabecera')
a.add_argument('--reloj-mal', action='store_true')
a.add_argument('--cortar', type=float, default=0, help='corta la conexión a los N segundos')
a.add_argument('--sin-cabeceras', action='store_true', help='el SDP no trae VPS/SPS/PPS')
a = a.parse_args()
REALM, SERIE = 'camara', a.serie
desfase = timedelta(days=-900) if a.reloj_mal else timedelta(0)
nonces = set()
luz = {'modo': 'AUTO'}


def retar():
    n = os.urandom(8).hex()
    nonces.add(n)
    return f'Digest realm="{REALM}", nonce="{n}", qop="auth", algorithm=MD5'


def vale(cab, metodo):
    if not cab or not cab.startswith('Digest'):
        return False
    c = {k: v.strip('"') for k, v in re.findall(r'(\w+)=("[^"]*"|[^,\s]+)', cab)}
    h = lambda t: hashlib.md5(t.encode()).hexdigest()
    esperado = h(f"{h(f'admin:{REALM}:{a.clave}')}:{c['nonce']}:{c['nc']}:{c['cnonce']}:auth:{h(metodo + ':' + c['uri'])}")
    return c['username'] == 'admin' and c['nonce'] in nonces and c['response'] == esperado


def vale_wsse(x):
    try:
        u, p, n, t = (re.search(rf'<{e}(?: [^>]*)?>([^<]*)<', x).group(1) for e in ('Username', 'Password', 'Nonce', 'Created'))
    except AttributeError:
        return False
    hora = datetime.fromisoformat(t.replace('Z', '+00:00'))
    if abs(hora - datetime.now(timezone.utc) - desfase) > timedelta(seconds=10):
        return False
    return u == 'admin' and p == base64.b64encode(hashlib.sha1(base64.b64decode(n) + t.encode() + a.clave.encode()).digest()).decode()


def sobre(x):
    return ('<?xml version="1.0"?><SOAP-ENV:Envelope xmlns:SOAP-ENV="http://www.w3.org/2003/05/soap-envelope" xmlns:tt="http://www.onvif.org/ver10/schema" '
            'xmlns:tds="http://www.onvif.org/ver10/device/wsdl" xmlns:trt="http://www.onvif.org/ver10/media/wsdl"><SOAP-ENV:Body>' + x + '</SOAP-ENV:Body></SOAP-ENV:Envelope>')


class Onvif(socketserver.StreamRequestHandler):
    def handle(self):
        linea = self.rfile.readline().decode()
        if not linea.strip():
            return
        cab = {}
        while (l := self.rfile.readline().decode().strip()):
            k, v = l.split(':', 1)
            cab[k.lower()] = v.strip()
        x = self.rfile.read(int(cab.get('content-length', 0))).decode()
        cuerpo = re.search(r'<s:Body><(\w+)', x)
        que = cuerpo.group(1) if cuerpo else ''
        an, al = a.medida.split('x')
        if que != 'GetSystemDateAndTime' and not (vale_wsse(x) if a.wsse else vale(cab.get('authorization'), 'POST')):
            if a.wsse:
                return self.dar(400, sobre('<SOAP-ENV:Fault><SOAP-ENV:Code><SOAP-ENV:Subcode><SOAP-ENV:Value>ter:NotAuthorized</SOAP-ENV:Value></SOAP-ENV:Subcode></SOAP-ENV:Code></SOAP-ENV:Fault>'))
            return self.dar(401, '', f'WWW-Authenticate: {retar()}\r\n')
        perfil = lambda t, w, h: (f'<trt:Profiles fixed="true" token="{t}"><tt:Name>{t}</tt:Name><tt:VideoSourceConfiguration token="v"><tt:Bounds height="1" width="1" y="0" x="0"/></tt:VideoSourceConfiguration>'
                                  f'<tt:VideoEncoderConfiguration token="e"><tt:Encoding>H264</tt:Encoding><tt:Resolution><tt:Width>{w}</tt:Width><tt:Height>{h}</tt:Height></tt:Resolution></tt:VideoEncoderConfiguration></trt:Profiles>')
        n = datetime.now(timezone.utc) + desfase
        r = {
            'GetSystemDateAndTime': f'<tds:GetSystemDateAndTimeResponse><tds:SystemDateAndTime><tt:UTCDateTime><tt:Time><tt:Hour>{n.hour}</tt:Hour><tt:Minute>{n.minute}</tt:Minute><tt:Second>{n.second}</tt:Second></tt:Time><tt:Date><tt:Year>{n.year}</tt:Year><tt:Month>{n.month}</tt:Month><tt:Day>{n.day}</tt:Day></tt:Date></tt:UTCDateTime></tds:SystemDateAndTime></tds:GetSystemDateAndTimeResponse>',
            'GetDeviceInformation': f'<tds:GetDeviceInformationResponse><tds:Manufacturer>Nivian</tds:Manufacturer><tds:Model>NVS-IPC-02-L</tds:Model><tds:SerialNumber>{SERIE}</tds:SerialNumber></tds:GetDeviceInformationResponse>',
            'GetCapabilities': f'<tds:GetCapabilitiesResponse><tds:Capabilities><tt:Media><tt:XAddr>http://10.99.0.1:{a.onvif}/onvif/media_service</tt:XAddr></tt:Media></tds:Capabilities></tds:GetCapabilitiesResponse>',
            'GetProfiles': '<trt:GetProfilesResponse>' + perfil('sub', 320, 180) + perfil('main', an, al) + '</trt:GetProfilesResponse>',
            # La IP es falsa a propósito: hay cámaras que lo hacen.
            'GetStreamUri': f'<trt:GetStreamUriResponse><trt:MediaUri><tt:Uri>rtsp://10.99.0.1:{a.rtsp}/{re.search("ProfileToken>([^<]*)", x).group(1) if "ProfileToken" in x else ""}?a=1&amp;b=2</tt:Uri></trt:MediaUri></trt:GetStreamUriResponse>',
        }.get(que)
        if a.noche and que == 'GetCapabilities':
            r = r.replace('</tds:Capabilities>', f'<tt:Imaging><tt:XAddr>http://10.99.0.1:{a.onvif}/onvif/imaging_service</tt:XAddr></tt:Imaging></tds:Capabilities>')
        if a.noche and que == 'SendAuxiliaryCommand':
            print('LUZ', re.search('AuxiliaryCommand>([^<]*)', x).group(1), flush=True)
            r = '<tds:SendAuxiliaryCommandResponse/>'
        if a.noche and que == 'SetImagingSettings' and 'VideoSourceToken>v<' in x:
            luz['modo'] = re.search('IrCutFilter[^>]*>([A-Z]+)<', x).group(1)
            print('NOCHE', luz['modo'], flush=True)
            r = '<timg:SetImagingSettingsResponse xmlns:timg="x"/>'
        if a.noche and que in ('GetServiceCapabilities', 'GetVideoSources', 'GetImagingSettings', 'GetOptions'):
            r = {'GetServiceCapabilities': '<tds:GetServiceCapabilitiesResponse><tds:Capabilities><tds:Misc AuxiliaryCommands="tt:WhiteLight|On tt:WhiteLight|Off tt:Wiper|On"/></tds:Capabilities></tds:GetServiceCapabilitiesResponse>',
                 'GetVideoSources': '<trt:GetVideoSourcesResponse><trt:VideoSources token="v"><tt:Framerate>15</tt:Framerate></trt:VideoSources></trt:GetVideoSourcesResponse>',
                 'GetImagingSettings': f'<timg:GetImagingSettingsResponse xmlns:timg="x"><timg:ImagingSettings><tt:Brightness>50</tt:Brightness><tt:IrCutFilter>{luz["modo"]}</tt:IrCutFilter></timg:ImagingSettings></timg:GetImagingSettingsResponse>',
                 'GetOptions': '<timg:GetOptionsResponse xmlns:timg="x"><timg:ImagingOptions><tt:IrCutFilterModes>ON</tt:IrCutFilterModes><tt:IrCutFilterModes>OFF</tt:IrCutFilterModes><tt:IrCutFilterModes>AUTO</tt:IrCutFilterModes></timg:ImagingOptions></timg:GetOptionsResponse>'}[que]
        self.dar(200 if r else 500, sobre(r or '<SOAP-ENV:Fault/>'))

    def dar(self, codigo, cuerpo, extra=''):
        b = cuerpo.encode()
        self.wfile.write(f'HTTP/1.1 {codigo} X\r\nServer: gSOAP/2.8\r\n{extra}Content-Type: application/soap+xml\r\nContent-Length: {len(b)}\r\n\r\n'.encode() + b)


clientes, cerrojo = [], threading.Lock()


class Cliente(socketserver.StreamRequestHandler):
    def setup(self):
        super().setup()
        self.pistas, self.tocando, self.escribe = {}, False, threading.Lock()
        self.connection.settimeout(60)

    def mandar(self, pista, b):
        d = self.pistas.get(pista)
        if d is None or not self.tocando:
            return
        if isinstance(d, tuple):
            udp.sendto(b, d)
        else:
            with self.escribe:
                self.connection.sendall(b'$' + struct.pack('>BH', d, len(b)) + b)

    def handle(self):
        with cerrojo:
            clientes.append(self)
        try:
            while True:
                p = self.rfile.read(1)
                if not p:
                    return
                if p == b'$':
                    c, n = struct.unpack('>BH', self.rfile.read(3))
                    self.oir(c, self.rfile.read(n))
                    continue
                l = (p + self.rfile.readline()).decode()
                if not l.strip():
                    continue
                metodo, uri = l.split()[:2]
                cab = {}
                while (l := self.rfile.readline().decode().strip()):
                    k, v = l.split(':', 1)
                    cab[k.lower()] = v.strip()
                print('RTSP', metodo, uri, flush=True)
                self.contestar(metodo, uri, cab)
                if metodo == 'TEARDOWN':
                    return
        except (OSError, ValueError):
            pass
        finally:
            self.tocando = False
            with cerrojo:
                clientes.remove(self)

    oido = 0

    def oir(self, canal, b):
        if self.pistas.get(9) != canal or b[0] != 0x80 or b[1] != 8:
            return print('VOZ RARA', canal, b[:2], flush=True)
        self.oido += len(b) - 12
        if self.oido // 8000 != (self.oido - len(b) + 12) // 8000:
            print('VOZ', self.oido, flush=True)

    def contestar(self, metodo, uri, cab):
        cs = f"CSeq: {cab.get('cseq')}\r\n"
        cod, extra, cuerpo = '200 OK', '', ''
        if metodo != 'OPTIONS' and not vale(cab.get('authorization'), metodo):
            cod, extra = '401 Unauthorized', f'WWW-Authenticate: {retar()}\r\n'
        elif metodo == 'DESCRIBE':
            cuerpo = SDP + (VOZ if a.hablar and 'backchannel' in cab.get('require', '') else '')
            extra = f'Content-Base: {uri}/\r\nContent-Type: application/sdp\r\n'
        elif metodo == 'SETUP':
            t = cab['transport']
            i = int(re.search(r'track(\d)', uri).group(1))
            if 'TCP' in t:
                if a.solo_udp:
                    cod = '461 Unsupported Transport'
                else:
                    self.pistas[i] = int(re.search(r'interleaved=(\d+)', t).group(1))
                    extra = f'Transport: {t}\r\nSession: 1234;timeout=20\r\n'
            else:
                self.pistas[i] = (self.client_address[0], int(re.search(r'client_port=(\d+)', t).group(1)))
                extra = f'Transport: {t};server_port={udp.getsockname()[1]}-1\r\nSession: 1234;timeout=20\r\n'
        elif metodo == 'PLAY' and a.uno and any(c.tocando for c in list(clientes) if c is not self):
            cod = '453 Not Enough Bandwidth'
        elif metodo == 'PLAY':
            extra = 'Session: 1234\r\nRTP-Info: x\r\n'
        with self.escribe:
            self.wfile.write((f'RTSP/1.0 {cod}\r\n{cs}{extra}' + (f'Content-Length: {len(cuerpo)}\r\n' if cuerpo else '') + '\r\n' + cuerpo).encode())
        if metodo == 'PLAY' and cod.startswith('200'):
            self.tocando = True
            if a.cortar:
                threading.Timer(a.cortar, lambda: self.connection.shutdown(2)).start()


def repartir(pista, s):
    while True:
        b = s.recv(65535)
        with cerrojo:
            todos = list(clientes)
        for c in todos:
            try:
                c.mandar(pista, b)
            except OSError:
                pass


def descubrir():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(('', 3702))
    s.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, struct.pack('4sl', socket.inet_aton('239.255.255.250'), socket.INADDR_ANY))
    while True:
        b, de = s.recvfrom(65535)
        if b'Probe' in b:
            s.sendto(sobre(f'<d:ProbeMatches><d:ProbeMatch><d:Scopes>onvif://www.onvif.org/name/Nivian%20Patio onvif://www.onvif.org/location/x</d:Scopes><d:XAddrs>http://127.0.0.1:{a.onvif}/onvif/device_service</d:XAddrs></d:ProbeMatch></d:ProbeMatches>').encode(), de)


class Servidor(socketserver.ThreadingTCPServer):
    allow_reuse_address = daemon_threads = True


udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
udp.bind(('', 0))
entradas = []
for i in range(2):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 4 << 20)
    s.bind(('127.0.0.1', 0))
    entradas.append(s)
fuente = (['-stream_loop', '-1', '-re', '-i', a.fuente] if a.fuente else ['-re', '-f', 'lavfi', '-i', f'testsrc2=s={a.medida}:r={a.fps}'])
video = {'h265': ['-c:v', 'libx265', '-preset', 'ultrafast', '-x265-params', 'keyint=30:bframes=0:repeat-headers=1:log-level=error'],
         'h264': ['-c:v', 'libx264', '-preset', 'ultrafast', '-tune', 'zerolatency', '-g', '30']}[a.video]
if a.copiar:
    video = ['-c:v', 'copy', '-bsf:v', 'hevc_mp4toannexb']
audio = {'pcmu': ['-c:a', 'pcm_mulaw', '-ar', '8000', '-ac', '1'], 'pcma': ['-c:a', 'pcm_alaw', '-ar', '8000', '-ac', '1'],
         'aac': ['-c:a', 'aac', '-ar', '16000', '-ac', '1'], 'no': None}[a.audio]


def emitir(entrada, salida, n):
    """Un ffmpeg por pista: con los dos juntos, a veces anuncia solo una."""
    sdp = f'/tmp/camara-{a.rtsp}-{n}.sdp'
    if os.path.exists(sdp):
        os.remove(sdp)
    p = subprocess.Popen(['ffmpeg', '-v', 'error', '-nostdin'] + entrada + salida + ['-flags', '+global_header', '-f', 'rtp', f'rtp://127.0.0.1:{entradas[n].getsockname()[1]}?pkt_size=1400', '-sdp_file', sdp])
    procesos.append(p)
    while not os.path.exists(sdp) or 'm=' not in open(sdp).read():
        time.sleep(.1)
        if p.poll() is not None:
            sys.exit('ffmpeg se ha cerrado')
    time.sleep(.3)
    t = open(sdp).read()
    return t if n == 0 else t[t.index('m='):]


procesos = []
anuncio = emitir(fuente, ['-map', '0:v'] + video + ([] if a.copiar else ['-pix_fmt', 'yuv420p', '-b:v', '1500k']), 0)
if audio:
    anuncio += '\n' + emitir(['-re', '-f', 'lavfi', '-i', 'sine=440:beep_factor=4'], audio, 1)
n = -1
lineas = []
for l in filter(None, anuncio.splitlines()):
    if l.startswith('m='):
        n += 1
        l = re.sub(r'=(\w+) \d+', r'=\1 0', l)
    if a.sin_cabeceras and l.startswith('a=fmtp') and 'sprop' in l:
        continue
    lineas.append(l)
    if l.startswith('m='):
        lineas.append(f'a=control:track{n}')
SDP = '\r\n'.join(lineas) + '\r\n'
VOZ = 'm=audio 0 RTP/AVP 8\r\na=control:track9\r\na=rtpmap:8 PCMA/8000\r\na=sendonly\r\n'
for i, s in enumerate(entradas):
    threading.Thread(target=repartir, args=(i, s), daemon=True).start()
try:
    threading.Thread(target=descubrir, daemon=True).start()
except OSError:
    pass
threading.Thread(target=Servidor(('', a.onvif), Onvif).serve_forever, daemon=True).start()
threading.Thread(target=Servidor(('', a.rtsp), Cliente).serve_forever, daemon=True).start()
signal.signal(signal.SIGTERM, lambda *_: sys.exit())
print('LISTA', flush=True)
try:
    procesos[0].wait()
finally:
    for p in procesos:
        p.kill()
