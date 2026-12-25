"""La app en una tele emulada, solo con el mando."""
from comun import *


def hasta(texto, tecla_, veces=12):
    """Mueve el foco hasta el botón que se busca."""
    for _ in range(veces):
        if re.search(texto, con_foco()):
            return True
        tecla(tecla_, pausa=.5)
    comprobar(f'el mando llega a {texto}', False, con_foco())
    return False


escena('/tmp/patio.mp4')
despertar()
cam = encender('--uno')
otra = encender('--onvif', '8080', '--rtsp', '8655', '--serie', 'PATIO2')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
esperar('^10\\.0\\.2\\.2', 60)
time.sleep(1)
captura('tele-anadir')
hasta('10\\.0\\.2\\.2', 'DPAD_DOWN') or hasta('10\\.0\\.2\\.2', 'DPAD_UP')
captura('tele-foco')
tecla('DPAD_CENTER', pausa=2)
escribir_clave()
captura('tele-contrasena')

tecla('ENTER')
en_vivo('en la tele', 60)
captura('tele-directo')
time.sleep(8)
captura('tele-sin-mandos')
comprobar('los mandos se esconden', not buscar('^Más$'))
tecla('DPAD_CENTER', pausa=1.5)
comprobar('los mandos vuelven con el foco puesto', bool(con_foco()), con_foco())
captura('tele-mandos')
sh('input keyevent DPAD_CENTER; sleep 1; input keyevent DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER')
time.sleep(2)
captura('tele-menu')
tecla(*['DPAD_DOWN'] * 5, 'DPAD_CENTER', pausa=1)
hasta('a mano', 'DPAD_DOWN')
tecla('DPAD_CENTER', pausa=2)
esperar('Dirección')
sh('input text 10.0.2.2:8080')
tecla('TAB')
sh('input text secreta1')
tecla('ENTER')
en_vivo('la segunda en la tele', 60)
time.sleep(8)
tecla('DPAD_RIGHT', pausa=1)
en_vivo('la flecha cambia de cámara', 60)
captura('tele-cambio')
time.sleep(8)
# De un tirón: los mandos se esconden a los pocos segundos.
sh('input keyevent DPAD_CENTER; sleep 1; input keyevent DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_CENTER')
time.sleep(12)
captura('tele-todas')
t = [n.get('text') for n in pantalla() if n.get('text')]
comprobar('las dos a la vez en la tele', 'Mi cámara' in t and 'Cámara 2' in t and 'En vivo' not in t, str(t))
tecla('DPAD_RIGHT', 'DPAD_CENTER')
en_vivo('elegida desde todas', 60)
tecla('BACK', pausa=1)
tecla('BACK', pausa=2)
comprobar('atrás sale de la app', APP not in sh('dumpsys activity activities | grep -E "ResumedActivity"'))
apagar(cam)
apagar(otra)
acabar()
