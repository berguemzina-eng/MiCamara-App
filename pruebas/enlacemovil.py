"""El móvil pasa sus cámaras a la tele y recibe sus avisos. La tele es aparato.py."""
import base64
from comun import *
from aparato import Canal
import socket as so

clave = os.urandom(32)
recibido, escuchando = [], []


def tele():
    s = so.create_server(('0.0.0.0', 7979))
    while True:
        x, _ = s.accept()
        threading.Thread(target=visita, args=(x,), daemon=True).start()


def visita(x):
    try:
        c = Canal(x, clave, False)
        c.s.settimeout(None)
        while True:
            o, d = c.recibir()
            print('   tele recibe', o.get('que'), len(d), flush=True)
            recibido.append((o, d))
            if o['que'] == 'escuchar':
                escuchando.append(c)
                continue
            r = {'que': 'bien'}
            if o['que'] == 'hola':
                r.update(nombre='Tele del salón', tele=True)
            c.enviar(r)
    except (EOFError, OSError, AssertionError) as e:
        print('   visita acaba', type(e).__name__, flush=True)


def de(que):
    return [o for o in recibido if o[0]['que'] == que]


threading.Thread(target=tele, daemon=True).start()
escena('/tmp/patio.mp4')
escena('/tmp/guardia.mp4', 'persona')
despertar()
cam = encender('--fuente', '/tmp/guardia.mp4', '--uno')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'pm grant {APP} android.permission.POST_NOTIFICATIONS')
sh(f'dumpsys deviceidle whitelist +{APP}')
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('en el móvil')
tocar('Opciones de la cámara')
tocar('Tele y otros aparatos')
esperar('Leer un código QR')
captura('sin-aparatos')
tocar('Leer un código QR')
time.sleep(2)
captura('permiso-camara')
tocar('(?i)while using the app|^Allow$')
time.sleep(4)
captura('escaner')
tecla('BACK', pausa=1.5)
k = base64.urlsafe_b64encode(clave).decode().rstrip('=')
sh(f"am start -a android.intent.action.VIEW -d 'micamara://enlace?h=8.8.8.8&p=7979&k={k}'")
time.sleep(3)
comprobar('no manda nada fuera de casa', not buscar('¿Conectar con este aparato'), '')
tecla('BACK', pausa=1.5)
sh(f"am start -a android.intent.action.VIEW -d 'micamara://enlace?h=10.0.2.2&p=7979&k={k}'")
esperar('¿Conectar con este aparato')
captura('confirmar')
comprobar('no manda nada sin permiso', not recibido)
tocar('(?i)^Conectar$')
esperar('Tele del salón', 25)
captura('aparato')
l = de('camaras')
comprobar('la tele recibe la cámara con su contraseña', bool(l) and l[0][0]['lista'][0]['clave'] == 'secreta1' and l[0][0]['lista'][0]['serie'] == 'NIV0012345')

# Vigila la tele.
tocar('Vigila en vez de este móvil')
esperar('Avisar si se mueve algo', 20)
captura('vigila-la-tele')
tocar('Avisar si se mueve algo')
time.sleep(4)
v = de('vigilar')
comprobar('la tele sabe qué vigilar', bool(v) and v[-1][0]['lista'][0]['vigilar'] is True, str(len(v)))
tecla('BACK', 'BACK', 'BACK', pausa=1.5)
fin = time.time() + 40
while not escuchando and time.time() < fin:
    time.sleep(1)
comprobar('el móvil escucha a la tele', bool(escuchando))
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', '33', '-i', '/tmp/guardia.mp4', '-frames:v', '1', '-vf', 'scale=1280:-1', '/tmp/persona.jpg'], check=True)
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', '29', '-t', '7', '-i', '/tmp/guardia.mp4', '-c', 'copy', '/tmp/clip.mp4'], check=True)
tecla('SLEEP', pausa=5)
cid = de('camaras')[0][0]['lista'][0]['id']
hora = int(time.time() * 1000)
c = escuchando[-1]
c.enviar({'que': 'aviso', 'camara': cid, 'nombre': 'Mi cámara', 'hora': hora, 'viejo': False}, open('/tmp/persona.jpg', 'rb').read())
c.enviar({'que': 'video', 'camara': cid, 'nombre': 'Mi cámara', 'hora': hora}, open('/tmp/clip.mp4', 'rb').read())
c.enviar({'que': 'aviso', 'camara': '../../x', 'nombre': 'mala', 'hora': 1, 'viejo': False}, b'x')
time.sleep(4)
r = sh('logcat -d -s MiCamara')
comprobar('avisa con la pantalla apagada', 'Movimiento en Mi cámara' in r)
comprobar('guarda el vídeo de la tele', 'Vídeo recibido de Tele del salón' in r)
comprobar('no vigila por su cuenta', 'Vídeo de movimiento' not in r)
despertar()
sh('wm dismiss-keyguard')
sh('cmd statusbar expand-notifications')
time.sleep(3)
captura('aviso-de-la-tele')
sh('cmd statusbar collapse')
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('con la tele vigilando')
tocar('^Historial$')
time.sleep(3)
captura('historial')
comprobar('está en el historial con vídeo', bool(buscar('Mi cámara  ·  Vídeo')))
apagar(cam)
acabar()
