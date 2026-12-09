"""Génère les images du site de test (pages 1400x2000 et miniatures 150x214) dans img/."""
import os
from PIL import Image, ImageDraw, ImageFont

os.makedirs('img', exist_ok=True)
try:
    big = ImageFont.truetype('DejaVuSans-Bold.ttf', 160); small = ImageFont.truetype('DejaVuSans-Bold.ttf', 40)
except OSError:
    big = small = ImageFont.load_default()
colors = [(200, 60, 60), (60, 140, 200), (60, 170, 90), (190, 150, 40), (140, 80, 180), (40, 160, 160)]
for i, c in enumerate(colors, 1):
    im = Image.new('RGB', (1400, 2000), c); d = ImageDraw.Draw(im)
    for y in range(0, 2000, 200): d.line([(0, y), (1400, y)], fill='white', width=4)
    for x in range(0, 1400, 200): d.line([(x, 0), (x, 2000)], fill='white', width=4)
    d.rectangle([0, 0, 1399, 1999], outline='black', width=20)
    d.text((500, 850), str(i), font=big, fill='white'); d.text((40, 40), 'HI-RES 1400x2000', font=small, fill='white')
    im.save(f'img/p{i}.jpg', quality=85); im.resize((150, 214)).save(f'img/t{i}.jpg', quality=80)
