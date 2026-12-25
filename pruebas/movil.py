"""La app en un móvil emulado, con la cámara de mentira corriendo en el ordenador."""
from comun import *


def bajar(carpeta, a):
    l = [x for x in sh(f'ls -t "/sdcard/{carpeta}/Mi Camara/"').splitlines() if x and 'No such' not in x and not x.startswith('.')]
    print('guardado:', l, flush=True)
    if not l:
        return None
    adb('pull', f'/sdcard/{carpeta}/Mi Camara/{l[0]}', a)
    return a


def mirar_video(que, minimo):
    f = bajar('Movies', f'/tmp/{que}.mp4')
    if not f:
        return mal(f'{que}: no hay vídeo')
    j = json.loads(subprocess.run(['ffprobe', '-v', 'error', '-show_streams', '-show_format', '-of', 'json', f], capture_output=True, text=True).stdout or '{}')
    s = {x['codec_type']: x for x in j.get('streams', [])}
    v, a = s.get('video', {}), s.get('audio', {})
    dura = float(j.get('format', {}).get('duration', 0))
    comprobar(f'{que}: vídeo original', (v.get('codec_name'), v.get('width'), v.get('height')) == ('hevc', 2304, 1296), str(v.get('codec_name')))
    comprobar(f'{que}: con sonido', a.get('codec_name') == 'aac', f"{a.get('sample_rate')} Hz, {a.get('duration')} s")
    comprobar(f'{que}: el sonido empieza con la imagen', float(a.get('start_time', 9)) < .5, f"a los {a.get('start_time')} s")
    r = re.findall(r'Sonido grabado: (\d+) de (\d+) ms', sh('logcat -d -s MiCamara'))
    comprobar(f'{que}: no se pierde sonido', bool(r) and abs(int(r[-1][0]) - int(r[-1][1])) < 300, str(r[-1:]))
    comprobar(f'{que}: dura', dura >= minimo, f'{dura} s')
    e = subprocess.run(['ffmpeg', '-v', 'error', '-i', f, '-f', 'null', '-'], capture_output=True, text=True).stderr
    # Aquí solo importan los fallos del vídeo, no los avisos de ffmpeg sobre horas muy seguidas.
    e = '\n'.join(l for l in e.splitlines() if l.strip() and 'monotonically' not in l and 'repeated' not in l)
    comprobar(f'{que}: sin fallos al reproducir', not e, e[:500])


escena('/tmp/patio.mp4')
despertar()
cam = encender()
print(adb('install', '-r', 'app.apk', tiempo=180))
sh(f'am start -W -n {APP}/.PrincipalActivity')
esperar('^10\\.0\\.2\\.2', 40)
time.sleep(1)
captura('anadir')
tocar('^10\\.0\\.2\\.2')
esperar('Contraseña de ONVIF')
time.sleep(1)
sh('input text otra')
time.sleep(.5)
captura('contrasena')
tocar('(?i)^Conectar$')
esperar('no acepta esa contraseña', 20)
captura('contrasena-mala')
for _ in range(4):
    sh('input keyevent KEYCODE_DEL')
n = [x for x in pantalla() if x.get('password') == 'true']
if n:
    sh('input tap %d %d' % centro(n[0]))
    sh('input keyevent KEYCODE_MOVE_END')
    for _ in range(4):
        sh('input keyevent KEYCODE_DEL')
sh('input text secreta1')
tocar('(?i)^Conectar$')
en_vivo('primera vez')
captura('directo')

# Sonido, foto y vídeo.
tocar('^Sonido')
tocar('^Foto$')
esperar('Foto guardada')
captura('foto')
f = bajar('Pictures', '/tmp/foto.jpg')
if f:
    i = Image.open(f)
    comprobar('la foto tiene todo el detalle', i.size == (2304, 1296), str(i.size))
    i.save(os.path.join(CAPTURAS, 'foto-guardada.jpg'))
g = centro(esperar('^Grabar$'))
sh('input tap %d %d' % g)
time.sleep(8)
captura('grabando')
sh('input tap %d %d' % g)
time.sleep(1.5)
captura('video-guardado')
mirar_video('grabación', 7)

# Zoom y pantalla completa.
x, y = 540, 1000
m = re.search(r'(\d+)x(\d+)', sh('wm size'))
x, y = int(m[1]) // 2, int(m[2]) // 2
def dos_toques():
    sh(f'input tap {x} {y} & sleep 0.12; input tap {x} {y}; wait')


def alto_de_la_imagen():
    """Cuánto ocupa la imagen a lo alto: por encima del marco normal solo hay algo si se ha acercado."""
    i = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p', binario=True))).convert('RGB')
    return sum(max(i.getpixel((x, k))) - 32 > 12 for k in range(y - 700, y + 700, 10)) * 10


antes = alto_de_la_imagen()
for _ in range(6): # En una máquina lenta, los dos toques pueden llegar demasiado separados.
    dos_toques()
    time.sleep(1.5)
    if alto_de_la_imagen() > antes * 1.5:
        break
comprobar('dos toques acercan', alto_de_la_imagen() > antes * 1.5, f'{antes} -> {alto_de_la_imagen()}')
captura('zoom')
for _ in range(3): # En un emulador lento a veces no cuenta como doble toque.
    if alto_de_la_imagen() > antes * 1.2:
        dos_toques()
        time.sleep(1.5)
comprobar('dos toques alejan', alto_de_la_imagen() < antes * 1.2)
tocar('^Ampliar$')
time.sleep(2)
captura('pantalla-completa')
time.sleep(5)
captura('pantalla-completa-sin-mandos')
comprobar('sigue en directo al girar', se_ve())
sh('input keyevent KEYCODE_BACK')
time.sleep(2)
en_vivo('al volver de pantalla completa')
print(sh('logcat -d -s MiCamara')[-1500:])
for k in range(6): # Que no se quede gris más de lo que tarda la siguiente imagen entera.
    print('   se ve', k, se_ve(), flush=True)
    time.sleep(1)

# La cámara se apaga mientras se graba.
sh('input tap %d %d' % centro(esperar('^Grabar$')))
time.sleep(6)
apagar(cam)
time.sleep(10)
mirar_video('grabación cortada', 4)
esperar('no contesta', 60)
captura('cortado')
cam = encender()
en_vivo('después de un corte', 60)

# El router le cambia la dirección (aquí, el puerto): la encuentra por su número de serie.
apagar(cam)
cam = encender('--onvif', '8080', '--rtsp', '9554')
en_vivo('después de cambiar de dirección', 150)

# Cerrar y volver a abrir: entra directa.
sh(f'am force-stop {APP}')
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al abrir otra vez')

# Salir y volver sin cerrar.
sh('input keyevent KEYCODE_HOME')
time.sleep(8) # La ventana flotante tarda en ponerse en un emulador.
sh(f'am start -W -n {APP}/.PrincipalActivity')
en_vivo('al volver a la app')

tocar('Opciones de la cámara')
time.sleep(1)
captura('menu')
tocar('Añadir otra cámara')
esperar('Ya la tienes', 40)
captura('otra-camara')
sh('input keyevent KEYCODE_BACK')
en_vivo('al volver de añadir')
sh('settings put system font_scale 1.3')
time.sleep(4)
en_vivo('con letra grande')
captura('letra-grande')
sh('settings put system font_scale 1.0')
time.sleep(3)

# Sin wifi.
sh('svc wifi disable')
esperar('wifi de casa', 40)
captura('sin-wifi')
sh('svc wifi enable')
en_vivo('al volver el wifi', 60)
tocar('Opciones de la cámara')
tocar('Quitar esta cámara')
tocar('(?i)^Quitar$')
esperar('Añadir cámara', 20)
apagar(cam)
acabar()
