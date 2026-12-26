"""Vigilancia: aviso, vídeo, historial, zona, alarma, rebobinar, aclarar y cámara apagada."""
from comun import *


def avisos(que='(?:Movimiento|Una persona) en'):
    return len(re.findall(f'MiCamara: {que}', sh('logcat -d -s MiCamara')))


def esperar_aviso(que, antes, segundos):
    fin = time.time() + segundos
    while avisos(que) == antes and time.time() < fin:
        time.sleep(3)
    return avisos(que) > antes


def segundos(t):
    m, s = t.split('/')[1].split(':')
    return int(m) * 60 + int(s)


def subir():
    sh('input swipe 540 1700 540 700 300')
    time.sleep(1)


escena('/tmp/patio.mp4')
escena('/tmp/guardia.mp4', 'persona')
despertar()
puerta = encender('--fuente', '/tmp/guardia.mp4', '--uno')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('primera cámara')
captura('mandos')
tocar('^Aclarar$')
time.sleep(1)
captura('aclarada')
tocar('^Aclarar$')
time.sleep(20)
tocar('^Rebobinar$')
time.sleep(1)
captura('preparando')
fin = time.time() + 70
while 'Sonido grabado' not in sh('logcat -d -s MiCamara') and time.time() < fin:
    time.sleep(1)
time.sleep(7)
captura('rebobinado')
sh('input tap 540 1100') # En pausa: con el vídeo en marcha no se puede leer la pantalla.
esperar('hace un momento', 20)
t = [n.get('text') for n in pantalla() if re.match(r'\d+:\d\d / ', n.get('text', ''))]
comprobar('rebobina más de 20 segundos', bool(t) and segundos(t[0]) >= 20, str(t))
tocar('^Guardar$')
time.sleep(4)
comprobar('se guarda en la galería', '.mp4' in sh('ls "/sdcard/Movies/Mi Camara/"'))
tocar('^Compartir$')
time.sleep(4)
captura('compartir')
tecla('BACK', pausa=1.5)
tecla('BACK', pausa=1.5)
en_vivo('al volver de rebobinar')
tocar('^Foto$')
esperar('Foto guardada')
captura('foto')

tocar('Opciones de la cámara')
tocar('Vigilancia y avisos')
esperar('Avisar si se mueve algo')
captura('vigilancia-apagada')
tocar('Avisar si se mueve algo')
time.sleep(2)
if buscar('(?i)^Allow$'): # Antes de Android 13 no se pregunta.
    tocar('(?i)^Allow$')
esperar('Para que no se duerma')
tocar('(?i)^Permitir$')
time.sleep(2)
tocar('(?i)^Allow$')
time.sleep(2)
esperar('Solo a unas horas')
captura('vigilancia-1')
tocar('Mira toda la imagen')
time.sleep(1.5)
captura('zona')
n = [x for x in pantalla() if 'Cuadrícula' in x.get('content-desc', '')]
if comprobar('hay cuadrícula', bool(n)) is not False and n:
    x0, y0, x1, y1 = map(int, re.findall(r'\d+', n[0]['bounds']))
    # Se tapa el cielo, donde no pasa nadie.
    sh(f'input swipe {x0 + 40} {y0 + 40} {x1 - 40} {y0 + 40} 1200')
    time.sleep(1)
    captura('zona-pintada')
tocar('^Guardar$')
esperar('Hay zonas que no mira')
bajar_hasta('Alarma fuerte')
time.sleep(1.5)
subir()
captura('vigilancia-2')
esperar('Acaba a las 07:00', 5)
tecla('BACK', pausa=1.5)
antes = avisos()
tecla('BACK', pausa=2)
comprobar('avisa de la persona', esperar_aviso('(?:Movimiento|Una persona) en', antes, 150))
sh('cmd statusbar expand-notifications')
time.sleep(3)
captura('aviso')
sh('cmd statusbar collapse')
time.sleep(18)
comprobar('guarda el vídeo', 'Vídeo de movimiento: true' in sh('logcat -d -s MiCamara'), sh('logcat -d -s MiCamara')[-500:])

# Con la cámara apagada, a los tres minutos avisa.
apagar(puerta)
tecla('SLEEP')
comprobar('avisa de que la cámara no contesta', esperar_aviso('Caída', 0, 300))
puerta = encender('--fuente', '/tmp/guardia.mp4', '--uno')
comprobar('avisa de que ha vuelto', esperar_aviso('Vuelve', 0, 120))
antes = avisos()
comprobar('sigue vigilando con la pantalla apagada', esperar_aviso('(?:Movimiento|Una persona) en', antes, 150))
despertar()
sh('wm dismiss-keyguard')
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('la vigilancia deja sitio a la app')
tocar('^Historial$')
time.sleep(3)
captura('historial')
n = [x for x in pantalla() if 'Vídeo' in x.get('text', '')]
comprobar('hay movimientos con vídeo en el historial', bool(n), str(len(n)))
tocar('Vídeo')
time.sleep(5)
captura('movimiento')
sh('input tap 540 1100')
time.sleep(1)
t = [n.get('text') for n in pantalla() if re.match(r'\d+:\d\d / ', n.get('text', ''))]
comprobar('el vídeo dura lo suyo', bool(t) and segundos(t[0]) >= 10, str(t))
tocar('^Borrar$')
time.sleep(2)
captura('tras-borrar')
tecla('BACK', pausa=1.5)
en_vivo('al volver del historial')
sh(f'cmd statusbar add-tile {APP}/.BotonRapido')
tecla('BACK', pausa=1)
sh('cmd statusbar expand-settings')
time.sleep(3)
captura('boton-rapido')
sh(f'cmd statusbar click-tile {APP}/.BotonRapido')
time.sleep(4)
comprobar('el botón rápido apaga la vigilancia', 'Vigilante' not in sh(f'dumpsys activity services {APP}'))
sh(f'cmd statusbar click-tile {APP}/.BotonRapido')
time.sleep(4)
comprobar('y la enciende', 'Vigilante' in sh(f'dumpsys activity services {APP}'))
sh('cmd statusbar collapse')
apagar(puerta)
acabar()
