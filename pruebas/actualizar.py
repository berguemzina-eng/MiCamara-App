"""Una versión vieja encuentra la publicada, la descarga y se cambia por ella."""
from comun import *


def version():
    m = re.search(r'versionCode=(\d+)', sh(f'dumpsys package {APP}'))
    return int(m[1]) if m else 0


escena('/tmp/patio.mp4')
despertar()
cam = encender()
print(adb('install', '-r', 'vieja.apk', tiempo=180))
vieja = version()
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('versión vieja')
n = esperar('^Versión .* lista', 90)
captura('version-nueva')
tocar('^Versión .* lista')
esperar('Permitir instalar')
captura('permiso-instalar')
tocar('(?i)^Abrir ajustes$')
time.sleep(3)
captura('ajustes-instalar')
tocar('(?i)allow from this source|permission')
time.sleep(1)
tecla('BACK', pausa=2)
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al volver de los ajustes')
tocar('^Versión .* lista')
time.sleep(6)
captura('instalando')
b = buscar('(?i)^(Update|Install)$')
print('Android pregunta:', bool(b))
if b:
    tocar('(?i)^(Update|Install)$')
fin = time.time() + 60
while version() == vieja and time.time() < fin:
    time.sleep(2)
comprobar('se ha actualizado', version() > vieja, f'{vieja} -> {version()}')
print(sh('logcat -d -s MiCamara')[-600:])
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('versión nueva, con la cámara guardada')
apagar(cam)
acabar()
