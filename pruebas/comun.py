"""Lo que comparten las pruebas en emulador: la cámara de mentira y mirar si se ve la imagen."""
import io
import json
import threading
from mando import *
from PIL import Image

CAM = [sys.executable, os.path.join(RAIZ, 'pruebas', 'camara.py'), '--fuente', '/tmp/patio.mp4', '--copiar', '--rtsp', '8654']


dicho = [] # Lo que va diciendo la cámara.


def escena(*a):
    subprocess.run([sys.executable, os.path.join(RAIZ, 'pruebas', 'escena.py'), *a], check=True)


def encender(*mas):
    p = subprocess.Popen([*CAM, *mas], stdout=subprocess.PIPE, text=True, start_new_session=True)
    while p.stdout.readline().strip() != 'LISTA':
        assert p.poll() is None, 'la cámara de mentira no arranca'
    threading.Thread(target=lambda: [(dicho.append(l), print('   cámara:', l.strip(), flush=True)) for l in p.stdout], daemon=True).start()
    return p


def apagar(p):
    os.killpg(p.pid, 9)
    p.wait()


def se_ve():
    """¿Hay imagen de verdad en el centro de la pantalla?"""
    i = Image.open(io.BytesIO(adb('exec-out', 'screencap', '-p', binario=True))).convert('L')
    w, h = i.size
    v = list(i.crop((w // 4, h // 2 - h // 20, 3 * w // 4, h // 2 + h // 20)).resize((60, 30)).tobytes())
    return max(v) - min(v) > 40


def en_vivo(que, segundos=40):
    esperar('^En vivo$', segundos)
    time.sleep(1.5)
    bien = se_ve()
    comprobar(f'se ve la imagen: {que}', bien)
    if not bien:
        captura('negro')


def bajar_hasta(texto, veces=6):
    """En una lista larga, sube la lista hasta que aparece."""
    for _ in range(veces):
        n = buscar(texto)
        if n and int(re.findall(r'\d+', n['bounds'])[3]) < 2150:
            break
        sh('input swipe 540 1700 540 1100 400')
        time.sleep(1)
    return tocar(texto)


def centro(n):
    x0, y0, x1, y1 = map(int, re.findall(r'\d+', n['bounds']))
    return (x0 + x1) // 2, (y0 + y1) // 2


def escribir_clave(clave='secreta1'):
    esperar('Contraseña de ONVIF')
    time.sleep(1)
    sh(f'input text {clave}')
    time.sleep(.5)
