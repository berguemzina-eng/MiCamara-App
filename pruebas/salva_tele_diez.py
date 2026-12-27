"""Sitio del aviso y salvapantallas en una tele con Android 10. Sin escribir nada: los cuadros de texto tumban ese emulador."""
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



def espera_registro(que, segundos):
    fin = time.time() + segundos
    while que not in sh('logcat -d -s MiCamara') and time.time() < fin:
        time.sleep(2)
    return que in sh('logcat -d -s MiCamara')


def vigilar(si):
    c = llamar(clave)
    camara['vigilar'] = si
    comprobar(f'acepta vigilar: {si}', c.pedir({'que': 'vigilar', 'lista': [camara], 'ajustes': {'clips': True, 'esquina': 3, 'tamano': 2}}).get('que') == 'bien')


def salvapantallas():
    sh('logcat -c')
    tecla('HOME', pausa=3)
    sh('am start -n com.android.systemui/.Somnambulator')
    return espera_registro('Salvapantallas puesto', 30)


sh('settings put secure screensaver_enabled 1')
sh(f'settings put secure screensaver_components {APP}/.Salvapantallas')
tecla('HOME', pausa=3)
vigilar(True)
comprobar('el salvapantallas se pone', salvapantallas())
comprobar('con lo que recibe la vigilancia', espera_registro('Salvapantallas con lo que recibe la vigilancia', 60), sh('logcat -d -s MiCamara')[-600:])
time.sleep(3)
captura('salvapantallas')
comprobar('se ve la cámara', se_ve())
comprobar('y sigue vigilando', espera_registro('Aviso en directo', 150))
time.sleep(1)
captura('salvapantallas-con-aviso')
tecla('BACK', pausa=3)
vigilar(False)
comprobar('se pone sin vigilar', salvapantallas())
comprobar('se conecta él', espera_registro('Salvapantallas en directo', 60), sh('logcat -d -s MiCamara')[-600:])
time.sleep(3)
captura('salvapantallas-directo')
comprobar('se ve la cámara', se_ve())
tecla('BACK', pausa=3)
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al salir del salvapantallas', 60)
apagar(cam)
acabar()
