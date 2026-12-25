"""Maneja el emulador como lo haría una persona: mira la pantalla, toca y pulsa el mando."""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = 'com.berguemzina.micamara'
RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CAPTURAS = os.path.join(RAIZ, 'capturas')
os.makedirs(CAPTURAS, exist_ok=True)
fallos = []
_n = 0


def adb(*a, binario=False, tiempo=60):
    r = subprocess.run(['adb', *a], capture_output=True, timeout=tiempo)
    return r.stdout if binario else (r.stdout + r.stderr).decode(errors='replace').strip()


def sh(orden, **k):
    return adb('shell', orden, **k)


def captura(nombre):
    global _n
    _n += 1
    ruta = os.path.join(CAPTURAS, f'{_n:02d}-{nombre}.png')
    with open(ruta, 'wb') as f:
        f.write(adb('exec-out', 'screencap', '-p', binario=True))
    print('captura', os.path.basename(ruta), flush=True)


def tecla(*teclas, pausa=.35):
    for k in teclas:
        sh(f'input keyevent KEYCODE_{k}')
        time.sleep(pausa)


def pantalla():
    """Los textos que se ven y dónde están."""
    for _ in range(4):
        sh('uiautomator dump /sdcard/ventana.xml')
        x = adb('exec-out', 'cat', '/sdcard/ventana.xml', binario=True).decode(errors='replace')
        try:
            return [n.attrib for n in ET.fromstring(x[x.index('<?xml'):]).iter('node')]
        except (ValueError, ET.ParseError):
            time.sleep(.5)
    return []


def buscar(texto):
    for n in pantalla():
        if re.search(texto, n.get('text', '')) or re.search(texto, n.get('content-desc', '')):
            return n
    return None


def esperar(texto, segundos=15):
    fin = time.time() + segundos
    while time.time() < fin:
        n = buscar(texto)
        if n:
            return n
        time.sleep(.4)
    mal(f'no aparece "{texto}"')
    print('   se ve:', [n.get('text') for n in pantalla() if n.get('text')], flush=True)
    return None


def tocar(texto, segundos=15):
    n = esperar(texto, segundos)
    if n:
        x0, y0, x1, y1 = map(int, re.findall(r'\d+', n['bounds']))
        sh(f'input tap {(x0 + x1) // 2} {(y0 + y1) // 2}')
        time.sleep(.6)
    return n


def con_foco():
    """El texto de lo que tiene el foco del mando, incluido lo que lleva dentro."""
    x = pantalla()
    for i, n in enumerate(x):
        if n.get('focused') == 'true':
            b = list(map(int, re.findall(r'\d+', n['bounds'])))
            dentro = [m.get('text') or m.get('content-desc') for m in x[i:] if _dentro(m, b)]
            return ' | '.join(t for t in dentro if t)
    return ''


def _dentro(m, b):
    c = list(map(int, re.findall(r'\d+', m['bounds'])))
    return c[0] >= b[0] and c[1] >= b[1] and c[2] <= b[2] and c[3] <= b[3]


def comprobar(que, bien, detalle=''):
    print(('bien  ' if bien else 'MAL   ') + que, detalle, flush=True)
    if not bien:
        fallos.append(que)


def mal(que):
    comprobar(que, False)


def despertar():
    # En una máquina tan lenta Android se queja de sí mismo: que no tape la pantalla.
    sh('settings put global hide_error_dialogs 1')
    sh('settings put secure immersive_mode_confirmations confirmed')
    for _ in range(40):
        # Android 9 no deja leer /proc/loadavg, pero uptime dice lo mismo.
        carga = re.search(r'load average: *([\d.]+)', sh('uptime'))
        if carga and float(carga[1]) < 4:
            break
        time.sleep(3)
    print('emulador listo:', sh('uptime'), flush=True)
    for b in ('^Wait$', '^Close app$'):
        if buscar(b):
            tocar(b, 1)
    for a in ('window_animation_scale', 'transition_animation_scale'):
        sh(f'settings put global {a} 0')
    sh('input keyevent KEYCODE_WAKEUP')
    sh('wm dismiss-keyguard')
    sh('settings put system screen_off_timeout 1800000')


def acabar():
    muertes = sh('logcat -d -b crash')
    comprobar('la app no se ha cerrado sola', APP not in muertes, muertes[-3000:] if APP in muertes else '')
    print('\nRESULTADO:', 'todo bien' if not fallos else f'{len(fallos)} fallos: {fallos}', flush=True)
    with open(os.path.join(CAPTURAS, 'resultado.txt'), 'w') as f:
        f.write('\n'.join(fallos) or 'todo bien')
    sys.exit(1 if fallos else 0)
