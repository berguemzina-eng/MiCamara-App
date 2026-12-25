"""Dos cámaras, ventana flotante, huella (aquí, PIN) y avisos de movimiento."""
from comun import *


def avisos():
    return len(re.findall(r'MiCamara: Movimiento en', sh('logcat -d -s MiCamara')))


def ajustes():
    return sh('dumpsys activity activities')


escena('/tmp/patio.mp4')
escena('/tmp/guardia.mp4', 'persona')
despertar()
puerta = encender('--fuente', '/tmp/guardia.mp4', '--uno')
patio = encender('--onvif', '8080', '--rtsp', '8655', '--serie', 'PATIO2')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('primera cámara')

# La segunda, escrita a mano.
tocar('Opciones de la cámara')
time.sleep(3)
captura('menu')
tocar('Añadir otra cámara')
tocar('Escribir la dirección a mano')
esperar('Dirección')
time.sleep(1)
sh('input text 10.0.2.2:8080')
tecla('TAB')
sh('input text secreta1')
time.sleep(.5)
captura('a-mano')
tocar('(?i)^Conectar$')
en_vivo('segunda cámara')
captura('dos-camaras')
tocar('^Todas$')
time.sleep(12)
captura('todas')
t = [n.get('text') for n in pantalla() if n.get('text')]
comprobar('las dos en directo a la vez', 'Mi cámara' in t and 'Cámara 2' in t and not [x for x in t if 'Conectando' in x or 'contesta' in x], str(t))
tocar('Ver Mi cámara en grande')
en_vivo('al elegir una')
comprobar('ha elegido la que toca', bool(buscar('^Mi cámara$')))

# Ventana flotante.
tecla('HOME', pausa=3)
time.sleep(2)
captura('flotante')
comprobar('se queda flotando', 'pinned' in ajustes())
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al volver de la ventana flotante')
time.sleep(1)
captura('vuelta-de-flotante')

# Con bloqueo de pantalla, pide huella o PIN.
print(sh('locksettings set-pin 1234'))
sh(f'am force-stop {APP}')
sh(f'am start -W -n {APP}/.PrincipalActivity')
time.sleep(5)
captura('cerrada')
comprobar('no se ve nada sin entrar', not buscar('^En vivo$'))
sh('input text 1234')
tecla('ENTER')
en_vivo('después del PIN')
tecla('HOME', pausa=8)
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al volver enseguida no lo pide otra vez')
print(sh('locksettings clear --old 1234'))

sh('svc wifi disable')
sh(f'am start -W -n {APP}/.PrincipalActivity')
esperar('No estás en el wifi', 30)
captura('fuera-de-casa')
tocar('Cómo verla desde fuera')
esperar('10.0.2.0/24')
captura('pasos-vpn')
sh('svc wifi enable')
tecla('BACK', pausa=1)
en_vivo('al volver a casa', 60)
apagar(puerta)
apagar(patio)
acabar()
