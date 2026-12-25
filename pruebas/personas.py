"""Avisar solo si es una persona: pasa un gato y no avisa; pasa una persona y sí."""
from comun import *


def registro():
    return sh('logcat -d -s MiCamara')


def esperar_registro(que, segundos):
    fin = time.time() + segundos
    while que not in registro() and time.time() < fin:
        time.sleep(2)
    return que in registro()


escena('/tmp/reales.mp4', 'reales')
despertar()
puerta = encender('--fuente', '/tmp/reales.mp4', '--uno')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('primera cámara')
tocar('Opciones de la cámara')
tocar('Vigilancia y avisos')
tocar('Avisar si se mueve algo')
time.sleep(2)
if buscar('(?i)^Allow$'): # Antes de Android 13 no se pregunta.
    tocar('(?i)^Allow$')
esperar('Para que no se duerma')
tocar('(?i)^Permitir$')
time.sleep(2)
tocar('(?i)^Allow$')
time.sleep(2)
bajar_hasta('^Solo personas$')
esperar('Lo demás queda en el historial')
captura('solo-personas')
sh('logcat -c') # Lo que haya pasado antes de activarlo no cuenta.
tecla('BACK', pausa=1.5)
tecla('BACK', pausa=2)
comprobar('el gato se queda callado', esperar_registro('no es una persona', 200))
comprobar('avisa de la persona', esperar_registro('Una persona en', 200))
comprobar('no avisa de nada más', 'Movimiento en' not in registro())
comprobar('el detector funciona aquí', 'no se pueden reconocer' not in registro())
print(registro()[-3500:])
sh('cmd statusbar expand-notifications')
time.sleep(3)
captura('aviso')
sh('cmd statusbar collapse')
time.sleep(12)
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('después del aviso')
tocar('^Historial$')
time.sleep(4)
captura('historial')
comprobar('el gato está en el historial', bool(buscar('Sin personas')))
comprobar('la app no se ha cerrado sola', 'FATAL EXCEPTION' not in sh('logcat -d -s AndroidRuntime'))
apagar(puerta)
acabar()
