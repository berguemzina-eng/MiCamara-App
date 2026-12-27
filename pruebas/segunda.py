"""Velocidad, recortar un trozo, y la visión nocturna y la luz si la cámara deja."""
from comun import *


def tiempo():
    for n in pantalla():
        m = re.match(r'(\d+):(\d\d) / ', n.get('text', ''))
        if m:
            return int(m[1]) * 60 + int(m[2])
    return -1


def ha_dicho(que, segundos=10):
    fin = time.time() + segundos
    while time.time() < fin:
        if any(que in x for x in dicho):
            return True
        time.sleep(.5)
    return False


escena('/tmp/patio.mp4')
despertar()
cam = encender('--uno', '--noche')
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
tocar('^10\\.0\\.2\\.2')
escribir_clave()
tocar('(?i)^Conectar$')
en_vivo('primera cámara')
time.sleep(30)
tocar('^Rebobinar$')
fin = time.time() + 70
while 'Sonido grabado' not in sh('logcat -d -s MiCamara') and time.time() < fin:
    time.sleep(1)
time.sleep(4)
sh('input tap 540 1100') # En pausa: con el vídeo en marcha no se puede leer la pantalla.
esperar('hace un momento', 20)


def avanza():
    """Segundos de vídeo que pasan en ocho de reloj."""
    a = tiempo()
    sh('input tap 540 1100; sleep 8; input tap 540 1100')
    time.sleep(1)
    return tiempo() - a


normal = avanza()
tocar('^Velocidad$|^1×$')
tocar('^Velocidad$|^2×$')
captura('velocidad')
comprobar('pone 4×', bool(buscar('^4×$')))
rapido = avanza()
comprobar('va más deprisa', rapido >= 2 * normal, f'{normal} s a 1× y {rapido} s a 4×')
tocar('^Recortar$')
time.sleep(1)
comprobar('dice qué trozo', bool(buscar('solo este trozo')), str([n.get('text') for n in pantalla() if ' – ' in n.get('text', '')]))
n = buscar('^Trozo del vídeo$')
x0, y0, x1, y1 = map(int, re.findall(r'\d+', n['bounds']))
captura('recortar')
tocar('^Guardar$')
time.sleep(5)
print(sh('logcat -d -s MiCamara')[-900:])
comprobar('recorta', 'Recortado:' in sh('logcat -d -s MiCamara'))
f = sh('ls -t "/sdcard/Movies/Mi Camara/" | head -1').strip()
adb('pull', f'/sdcard/Movies/Mi Camara/{f}', '/tmp/trozo.mp4')
d = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=codec_name,start_time:format=duration', '-of', 'csv=p=0', '/tmp/trozo.mp4'], capture_output=True, text=True).stdout.split()
comprobar('el trozo dura lo suyo y tiene sonido', len(d) == 3 and 8 <= float(d[-1]) <= 14 and all(float(x.split(',')[1]) < .3 for x in d[:2]), str(d))
e = subprocess.run(['ffmpeg', '-v', 'error', '-i', '/tmp/trozo.mp4', '-fps_mode', 'passthrough', '-f', 'null', '-'], capture_output=True, text=True).stderr
e = '\n'.join(l for l in e.splitlines() if 'monotonically' not in l) # Eso es del formato de salida, no del vídeo.
comprobar('se ve entero sin errores', not e.strip(), e[:300])
y = (y0 + y1) // 2
sh(f'input swipe {x1 - 70} {y} {x0 + 500} {y} 600')
time.sleep(2)
sh('input tap 540 1100')
time.sleep(1)
captura('recortar-movido')
tocar('^Compartir$')
time.sleep(4)
captura('compartir-trozo')
tecla('BACK', pausa=1.5)
tecla('BACK', pausa=2)
en_vivo('después del recorte')
tocar('Opciones de la cámara')
tocar('^Noche y luz$')
esperar('^✓  Automática$')
captura('noche')
tocar('^Siempre de noche$')
esperar('^✓  Siempre de noche$')
comprobar('la cámara cambia a noche', ha_dicho('NOCHE OFF'))
tocar('^Encender$')
comprobar('enciende la luz', ha_dicho('LUZ tt:WhiteLight|On'))
apagar(cam)
cam = encender('--uno')
tecla('BACK', pausa=3)
en_vivo('otra vez')
tocar('Opciones de la cámara')
tocar('^Noche y luz$')
esperar('no deja cambiar la visión nocturna')
captura('noche-no-se-puede')
apagar(cam)
acabar()
