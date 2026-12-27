"""El sitio y el tamaño del aviso, y el salvapantallas, con la tele vigilando."""
from comun import *


def hasta(texto, tecla_, veces=40):
    for _ in range(veces):
        if re.search(texto, con_foco()):
            time.sleep(.5)
            if re.search(texto, con_foco()):
                return True
        tecla(tecla_, pausa=.4)
    comprobar(f'el mando llega a {texto}', False, con_foco())
    return False


def registro():
    return sh('logcat -d -s MiCamara')


def espera_registro(que, segundos):
    fin = time.time() + segundos
    while que not in registro() and time.time() < fin:
        time.sleep(2)
    return que in registro()


def menu():
    time.sleep(7) # Que se escondan los mandos; después, de un tirón, que duran poco.
    sh('input keyevent DPAD_CENTER; sleep 1; input keyevent DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER')
    time.sleep(2)


def a_la_vigilancia():
    sh(f'am start -W -n {APP}/.PrincipalActivity')
    en_vivo('en la tele', 60)
    menu()


def sonar():
    """Pone el salvapantallas como si la tele llevara un rato sin usarse."""
    sh('logcat -c')
    tecla('HOME', pausa=3)
    print(sh('cmd dreams start-dreaming'))
    time.sleep(3)
    if 'Salvapantallas puesto' not in registro():
        print(sh('am start -n com.android.systemui/.Somnambulator'))
    if espera_registro('Salvapantallas puesto', 15):
        return True
    print(sh('dumpsys dreams')[:2500])
    print(sh('dumpsys power | grep -iE "dream|wakefulness|stay|plugged|isPowered"')[:2500])
    sh('svc power stayon false; settings put secure screensaver_activate_on_sleep 1; settings put system screen_off_timeout 10000')
    r = espera_registro('Salvapantallas puesto', 90)
    sh('settings put system screen_off_timeout 1800000')
    return r


escena('/tmp/guardia.mp4', 'persona')
despertar()
cam = encender('--fuente', '/tmp/guardia.mp4', '--uno')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'appops set {APP} SYSTEM_ALERT_WINDOW allow')
sh('pm disable-user com.google.android.inputmethod.latin') # Ese teclado tumba el emulador de Android 10; aquí se escribe sin él.
sh('settings put secure screensaver_enabled 1')
sh(f'settings put secure screensaver_components {APP}/.Salvapantallas')
sh(f'settings put secure screensaver_default_component {APP}/.Salvapantallas')
for _ in range(4): # La tele con Android 10, recién encendida, pone su inicio encima cuando quiere.
    sh(f'am start -W -n {APP}/.PrincipalActivity')
    esperar('Toca tu cámara para entrar', 90) # Mientras busca, la lista crece y el foco se mueve.
    time.sleep(3)
    for t in ['DPAD_DOWN'] * 10 + ['DPAD_UP'] * 10:
        if re.search('10\\.0\\.2\\.2', con_foco()):
            break
        tecla(t, pausa=.4)
    tecla('DPAD_CENTER', pausa=3)
    if buscar('Contraseña de ONVIF'):
        break
    captura('no-entra')
    print(sh('dumpsys activity activities | grep -E "ResumedActivity"'), sh('logcat -d -b crash')[-7000:], sh('logcat -d -b main,system | grep -iE "Fatal signal|FATAL EXCEPTION|WATCHDOG|Exit zygote" -A 25')[:5000])
fallos.clear()
escribir_clave()
tecla('ENTER')
a_la_vigilancia()
captura('menu')
tocar('^Salvapantallas$')
time.sleep(1)
captura('salvapantallas-explica')
tecla('BACK', pausa=1)
menu()
tocar('^Vigilancia$')
esperar('Avisar si se mueve algo')
hasta('Avisar si se mueve algo', 'DPAD_DOWN')
tecla('DPAD_CENTER', pausa=1.5)
if buscar('Para que no se duerma'):
    tecla('BACK', pausa=1)
hasta('^Dónde sale', 'DPAD_DOWN')
captura('aviso-en-la-tele')
tecla('DPAD_CENTER', pausa=1)
tocar('^Abajo a la izquierda$')
time.sleep(1)
comprobar('guarda el sitio', bool(buscar('^Abajo a la izquierda$')))
hasta('^Tamaño', 'DPAD_DOWN')
tecla('DPAD_CENTER', pausa=1)
tocar('^Grande$')
time.sleep(1)
hasta('^Ver cómo queda', 'DPAD_DOWN')
tecla('DPAD_CENTER', pausa=1)
comprobar('lo enseña', espera_registro('Aviso en pantalla', 15))
time.sleep(1)
captura('aviso-abajo-grande')
time.sleep(14)
comprobar('el salvapantallas se pone', sonar())
comprobar('con lo que recibe la vigilancia', espera_registro('Salvapantallas con lo que recibe la vigilancia', 60), registro()[-800:])
time.sleep(4)
captura('salvapantallas')
comprobar('se ve la cámara', se_ve())
comprobar('y sigue vigilando', espera_registro('Movimiento en', 120) or 'Una persona en' in registro())
time.sleep(3)
captura('salvapantallas-con-aviso')
tecla('BACK', pausa=3)
# Sin vigilar, se conecta él.
a_la_vigilancia()
tocar('^Vigilancia$')
esperar('Avisar si se mueve algo')
hasta('Avisar si se mueve algo', 'DPAD_DOWN')
tecla('DPAD_CENTER', pausa=2)
comprobar('se pone sin vigilar', sonar())
comprobar('se conecta él', espera_registro('Salvapantallas en directo', 60), registro()[-800:])
time.sleep(4)
captura('salvapantallas-directo')
comprobar('se ve la cámara', se_ve())
tecla('BACK', pausa=3)
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al salir del salvapantallas', 60)
comprobar('la app no se ha cerrado sola', 'FATAL EXCEPTION' not in sh('logcat -d -s AndroidRuntime'))
apagar(cam)
acabar()
