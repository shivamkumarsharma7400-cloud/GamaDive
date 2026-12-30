from pathlib import Path
from PIL import Image
dest = Path('branding')
dest.mkdir(exist_ok=True)
icons = Path('android/src/main/res/drawable-nodpi')
icons.mkdir(parents=True,exist_ok=True)
logo = Image.open('Transparent/logo/gamadive.png')
icon = logo.crop((305,175,1743,1613)).resize((512,512),Image.Resampling.LANCZOS)
icon.save(dest/'gamadive.ico', sizes=[(n,n) for n in (16,32,48,64,128,256)])
icon.save(icons/'gamadive.png')
logo.thumbnail((300,300))
logo.save(dest/'logo.png')
for i,p in enumerate(sorted(Path('Transparent/Dots').glob('*.png')),1):
    dot = Image.open(p)
    dot.thumbnail((128,128))
    dot.save(dest/f'dot{i}.png')
