"""La tele recibe las cámaras por QR, enseña avisos y vigila. El móvil es aparato.py."""
import base64
import urllib.parse
from comun import *
from aparato import llamar
import falsogram as tg
import subprocess
from pyzbar.pyzbar import decode

escena('/tmp/patio.mp4')
escena('/tmp/guardia.mp4', 'persona')
despertar()
cam = encender('--fuente', '/tmp/guardia.mp4', '--uno')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'appops set {APP} SYSTEM_ALERT_WINDOW allow')
sh(f'am start -W -n {APP}/.PrincipalActivity')
esperar('Añadir cámara', 40)
sh(f'am start -n {APP}/.EmparejarActivity') # No está exportada: debe fallar.
comprobar('nadie de fuera abre el QR', not buscar('Conectar con el móvil'))
esperar('Toca tu cámara para entrar', 60) # Mientras busca, la lista crece y el foco se mueve.
time.sleep(3)
for _ in range(25):
    if 'Traerlas de otro' in con_foco():
        break
    tecla('DPAD_DOWN', pausa=.4)
for _ in range(3): # En un emulador lento el foco puede haber seguido bajando.
    time.sleep(1)
    if 'Traerlas de otro' in con_foco():
        break
    tecla('DPAD_UP', pausa=.6)
tecla('DPAD_CENTER', pausa=3)
captura('qr')
r = decode(Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p', binario=True))))
comprobar('el QR se lee', bool(r))
q = urllib.parse.parse_qs(urllib.parse.urlparse(r[0].data.decode()).query)
print('dirección del QR', q['h'], q['p'])
clave = base64.urlsafe_b64decode(q['k'][0] + '=' * (-len(q['k'][0]) % 4))
adb('forward', 'tcp:7979', 'tcp:7979')
try:
    llamar(os.urandom(32))
    comprobar('un desconocido no entra', False)
except (EOFError, OSError):
    comprobar('un desconocido no entra', True)
c = llamar(clave)
h = c.pedir({'que': 'hola', 'nombre': 'Galaxy de prueba'})
comprobar('saluda y dice que es una tele', h.get('que') == 'bien' and h.get('tele') is True, str(h))
time.sleep(1)
captura('conectada')
camara = {'id': 'abc-1', 'nombre': 'Puerta Entrada', 'host': '10.0.2.2', 'puerto': 8000, 'usuario': 'admin', 'clave': 'secreta1', 'serie': 'NIV0012345',
          'video': 'rtsp://10.0.2.2:8654/main', 'videoBajo': 'rtsp://10.0.2.2:8654/sub', 'vigilar': False, 'zona': ''}
comprobar('acepta las cámaras', c.pedir({'que': 'camaras', 'lista': [camara]}).get('que') == 'bien')
en_vivo('en la tele, sin escribir la contraseña', 60)
captura('tele-en-vivo')

# El móvil vigila y la tele enseña el aviso mientras se ve otra cosa.
tecla('HOME', pausa=3)
foto = open('/tmp/persona.jpg', 'rb').read() if os.path.exists('/tmp/persona.jpg') else None
if not foto:
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', '33', '-i', '/tmp/guardia.mp4', '-frames:v', '1', '-vf', 'scale=1280:-1', '/tmp/persona.jpg'], check=True)
    foto = open('/tmp/persona.jpg', 'rb').read()
c = llamar(clave)
comprobar('recibe el aviso', c.pedir({'que': 'aviso', 'nombre': 'Puerta Entrada'}, foto).get('que') == 'bien')
time.sleep(2)
captura('aviso-en-la-tele')
comprobar('sale en pantalla', 'Aviso en pantalla' in sh('logcat -d -s MiCamara'))

# Ahora vigila la tele.
c = llamar(clave)
camara['vigilar'] = True
comprobar('acepta vigilar', c.pedir({'que': 'vigilar', 'lista': [camara], 'ajustes': {'clips': True}}).get('que') == 'bien')
e = llamar(clave)
e.enviar({'que': 'escuchar', 'desde': 0})
e.s.settimeout(200)
visto = {}
while len(visto) < 2:
    try:
        o, d = e.recibir()
    except (OSError, EOFError) as x:
        print('fin', x)
        break
    print('llega', o, len(d), flush=True)
    if o['que'] in ('aviso', 'video'):
        visto[o['que']] = (o, d)
    if o['que'] == 'aviso':
        captura('aviso-propio')
comprobar('la tele avisa al móvil con foto', 'aviso' in visto and visto['aviso'][1][:2] == b'\xff\xd8' and visto['aviso'][0]['nombre'] == 'Puerta Entrada')
if 'video' in visto:
    open('/tmp/v.mp4', 'wb').write(visto['video'][1])
    d = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_name:format=duration', '-of', 'csv=p=0', '/tmp/v.mp4'], capture_output=True, text=True).stdout
    comprobar('y le manda el vídeo', 'hevc' in d and 'aac' in d, d.replace('\n', ' '))
else:
    comprobar('y le manda el vídeo', False)

# Quien se conecta tarde recibe lo que se perdió.
e = llamar(clave)
e.enviar({'que': 'escuchar', 'desde': 0})
o, d = e.recibir()
comprobar('se recupera lo perdido', o['que'] == 'aviso' and o['viejo'] is True)

# Telegram: solo si ningún móvil de la casa dice que ha recibido el aviso.
def vigilar(siempre):
    k = llamar(clave)
    bot = {'token': tg.TOKEN, 'bot': 'casa_de_prueba_bot', 'quien': 'Berguem', 'chat': 4242, 'siempre': siempre}
    r = k.pedir({'que': 'vigilar', 'lista': [camara], 'ajustes': {'clips': True}, 'telegram': bot}).get('que') == 'bien'
    k.s.close()
    return r


def siguiente_aviso(e, contestar):
    e.s.settimeout(200)
    try:
        while True:
            o, d = e.recibir()
            if o['que'] == 'aviso' and not o['viejo']:
                if contestar:
                    e.enviar({'que': 'recibido', 'hora': o['hora']})
                return True
    except (OSError, EOFError) as x:
        print('fin', x)
        return False


comprobar('la tele acepta el bot', vigilar(False))
e.s.close()
e = llamar(clave)
e.enviar({'que': 'escuchar', 'desde': 9 * 10 ** 15})
n = len(tg.recibido)
comprobar('llega un aviso con el móvil en casa', siguiente_aviso(e, True))
comprobar('y entonces no se manda por Telegram', tg.esperar_de('sendPhoto', 25, n) is None)
# El móvil se va: la conexión parece viva, pero nadie contesta.
comprobar('pasa algo con el móvil fuera', siguiente_aviso(e, False))
m = tg.esperar_de('sendPhoto', 40, n)
comprobar('la tele lo manda por Telegram', bool(m) and m['chat_id'] == b'4242' and 'Puerta Entrada' in m['caption'].decode())
m = tg.esperar_de('sendVideo', 60, n)
comprobar('con su vídeo', bool(m) and len(m['video']) > 100000)
e.s.close()
n = len(tg.recibido)
comprobar('sin ningún móvil conectado, también', tg.esperar_de('sendPhoto', 120, n) is not None)

# Pedirle cosas al bot desde fuera.
def duracion_de(m):
    open('/tmp/v.mp4', 'wb').write(m['video'])
    r = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', '/tmp/v.mp4'], capture_output=True, text=True).stdout
    return float(r or 0)


def llega(que, segundos, desde, texto=''):
    """Lo pedido, sin confundirlo con un aviso que salte justo entonces."""
    fin = time.time() + segundos
    while time.time() < fin:
        for q, c in tg.recibido[desde:]:
            pie = c.get('caption', c.get('text', b'')).decode()
            if q == que and 'Movimiento' not in pie and 'persona' not in pie and texto in pie and (que != 'sendVideo' or ', ' in pie):
                return c
        time.sleep(.5)


time.sleep(5)
n = len(tg.recibido)
tg.escribir('📷 Foto', 666, 'Curioso')
comprobar('a un desconocido no le contesta', llega('sendPhoto', 15, n) is None and not any(c.get('chat_id') == b'666' for q, c in tg.recibido))
tg.escribir('📷 Foto', 4242, 'Berguem')
t0 = time.time()
m = llega('sendPhoto', 40, n)
comprobar('manda la foto que se le pide', bool(m) and m['photo'][:2] == b'\xff\xd8' and b'keyboard' in m['reply_markup'], f'{time.time() - t0:.0f} s, ' + (m['caption'].decode() if m else ''))
n = len(tg.recibido)
tg.escribir('فيديو', 4242, 'Berguem')
t0 = time.time()
m = llega('sendVideo', 80, n)
d = duracion_de(m) if m else 0
comprobar('y el vídeo de diez segundos', 8 < d < 17, f'{d:.1f} s de vídeo en {time.time() - t0:.0f} s')
n = len(tg.recibido)
tg.escribir('hola', 4242, 'Berguem')
comprobar('explica qué se puede pedir', llega('sendMessage', 20, n, 'foto') is not None)
# El aviso de la esquina, en directo.
sh('logcat -c')
fin = time.time() + 150
while 'Aviso en directo' not in sh('logcat -d -s MiCamara') and time.time() < fin:
    time.sleep(1)
time.sleep(1)
captura('aviso-en-directo')
comprobar('el aviso de la tele enseña el vídeo', 'Aviso en directo' in sh('logcat -d -s MiCamara'), sh('logcat -d -s MiCamara')[-600:])
time.sleep(4)
captura('aviso-en-directo-despues')
comprobar('el token no sale en el registro', tg.TOKEN not in sh('logcat -d'))
comprobar('la app no se ha cerrado sola en la tele', 'FATAL EXCEPTION' not in sh('logcat -d -s AndroidRuntime'))
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('la vigilancia de la tele deja sitio', 60)
apagar(cam)
acabar()
