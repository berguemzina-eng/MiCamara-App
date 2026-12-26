"""Un patio de noche para que la cámara de mentira enseñe algo.

escena.py salida.mp4          un gato que pasea siempre
escena.py salida.mp4 persona  30 segundos sin nadie y 6 con una persona que cruza
escena.py salida.mp4 reales   un gato y una persona de foto, para el detector
"""
import subprocess, sys
from PIL import Image, ImageDraw, ImageFilter

W, H = 2304, 1296
im = Image.new('RGB', (W, H), (17, 24, 31))
d = ImageDraw.Draw(im)
for y in range(620):
    d.line([(0, y), (W, y)], fill=(14 + y // 40, 22 + y // 28, 34 + y // 18))
d.polygon([(0, 700), (W, 640), (W, H), (0, H)], fill=(46, 50, 48))
for i in range(12):
    x = 1152 + (i - 6) * 420
    d.line([(1152 + (i - 6) * 130, 670), (x, H)], fill=(38, 41, 40), width=6)
for y in (720, 800, 920, 1090):
    d.line([(0, y + 20), (W, y - 20)], fill=(38, 41, 40), width=6)
d.rectangle([1420, 180, W, 760], fill=(84, 78, 70))
d.polygon([(1360, 190), (1560, 70), (W, 40), (W, 190)], fill=(58, 44, 40))
d.rectangle([1640, 380, 1830, 752], fill=(62, 40, 28))
d.ellipse([1796, 560, 1814, 578], fill=(200, 170, 90))
d.rectangle([1960, 360, 2190, 560], fill=(226, 176, 96))
d.line([(2075, 360), (2075, 560)], fill=(70, 56, 44), width=10)
d.line([(1960, 460), (2190, 460)], fill=(70, 56, 44), width=10)
d.rectangle([90, 420, 1000, 700], fill=(38, 52, 44))
for x in range(90, 1000, 46):
    d.polygon([(x, 430), (x + 23, 360 + (x * 7) % 50), (x + 46, 430)], fill=(34, 60, 44))
d.rectangle([560, 640, 700, 780], fill=(120, 66, 44))
d.ellipse([500, 470, 760, 670], fill=(44, 84, 54))
im = im.filter(ImageFilter.GaussianBlur(1.6))
luz = Image.new('L', (W // 8, H // 8), 0)
l = ImageDraw.Draw(luz)
for r in range(120, 0, -2):
    l.ellipse([192 - r * 1.3, 50 - r * .6, 192 + r * 1.3, 50 + r], fill=int(150 * (1 - r / 120) ** 1.4))
im = Image.composite(Image.new('RGB', (W, H), (255, 206, 130)), im, luz.resize((W, H), Image.BICUBIC))
ImageDraw.Draw(im).ellipse([1508, 300, 1552, 352], fill=(255, 238, 200))
im.save('/tmp/escena.png')
gato = Image.new('RGBA', (220, 130), (0, 0, 0, 0))
g = ImageDraw.Draw(gato)
c = (20, 20, 22, 255)
g.ellipse([40, 40, 160, 95], fill=c)
g.ellipse([140, 18, 196, 70], fill=c)
g.polygon([(148, 30), (152, 4), (168, 22)], fill=c)
g.polygon([(172, 22), (188, 4), (192, 32)], fill=c)
for x in (54, 74, 128, 146):
    g.rectangle([x, 80, x + 11, 124], fill=c)
g.arc([4, 10, 70, 80], 90, 230, fill=c, width=10)
gato.save('/tmp/gato.png')
persona = Image.new('RGBA', (190, 460), (0, 0, 0, 0))
g = ImageDraw.Draw(persona)
g.ellipse([62, 0, 128, 78], fill=(196, 150, 120, 255))
g.rounded_rectangle([30, 78, 160, 270], 40, fill=(150, 40, 46, 255))
g.rounded_rectangle([44, 250, 90, 456], 18, fill=(34, 44, 70, 255))
g.rounded_rectangle([100, 250, 146, 456], 18, fill=(34, 44, 70, 255))
persona.save('/tmp/persona.png')
if len(sys.argv) > 2 and sys.argv[2] == 'quieta':
    # La persona de verdad entra a los 25 segundos y se queda plantada hasta los 120.
    import os
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-loop', '1', '-r', '15', '-i', '/tmp/escena.png', '-loop', '1', '-r', '15', '-i', os.path.dirname(os.path.abspath(__file__)) + '/persona-real.png',
                    '-filter_complex', "[0][1]overlay=x='if(between(t,25,120),900+12*sin(t),-900)':y=700,noise=alls=5:allf=t",
                    '-t', '145', '-c:v', 'libx265', '-preset', 'veryfast', '-b:v', '1500k', '-tag:v', 'hvc1',
                    '-x265-params', 'keyint=30:min-keyint=30:scenecut=0:bframes=0:repeat-headers=1:log-level=error', '-pix_fmt', 'yuv420p', sys.argv[1]], check=True)
    sys.exit()
if len(sys.argv) > 2 and sys.argv[2] == 'reales':
    # Un gato de verdad a los 20 segundos y una persona de verdad (una astronauta, foto libre de la NASA) a los 46.
    import os
    aqui = os.path.dirname(os.path.abspath(__file__))
    subprocess.run(['ffmpeg', '-v', 'error', '-y'] + [x for f in ('/tmp/escena.png', aqui + '/gato-real.png', aqui + '/persona-real.png') for x in ('-loop', '1', '-r', '15', '-i', f)] +
                   ['-filter_complex', "[0][1]overlay=x='if(between(t,20,28),100+(t-20)*200,-900)':y=800[a];[a][2]overlay=x='if(between(t,46,54),200+(t-46)*200,-900)':y=700,noise=alls=5:allf=t",
                    '-t', '110', '-c:v', 'libx265', '-preset', 'veryfast', '-b:v', '1500k', '-tag:v', 'hvc1',
                    '-x265-params', 'keyint=30:min-keyint=30:scenecut=0:bframes=0:repeat-headers=1:log-level=error', '-pix_fmt', 'yuv420p', sys.argv[1]], check=True)
    sys.exit()
hay_persona = len(sys.argv) > 2
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-loop', '1', '-r', '15', '-i', '/tmp/escena.png', '-loop', '1', '-r', '15', '-i', '/tmp/persona.png' if hay_persona else '/tmp/gato.png',
                '-filter_complex', "[0][1]overlay=x='if(lt(t,30),-400,200+(t-30)*300)':y='640+8*sin(t*9)',noise=alls=5:allf=t" if hay_persona else "[0][1]overlay=x='300+t*190':y='850+6*sin(t*9)',noise=alls=5:allf=t",
                '-t', '36' if hay_persona else '8', '-c:v', 'libx265', '-preset', 'veryfast', '-b:v', '1500k', '-tag:v', 'hvc1',
                '-x265-params', 'keyint=30:min-keyint=30:scenecut=0:bframes=0:repeat-headers=1:log-level=error', '-pix_fmt', 'yuv420p', sys.argv[1]], check=True)
