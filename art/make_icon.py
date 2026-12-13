from PIL import Image, ImageDraw
S=1024
img=Image.new("RGBA",(S,S),(0,0,0,0))
# diagonal gradient: Tailscale indigo -> Surfshark teal
grad=Image.new("RGBA",(S,S))
px=grad.load()
a,b=(74,92,247),(22,196,180)
for y in range(S):
    for x in range(S):
        t=(x+y)/(2*S-2)
        px[x,y]=tuple(int(a[i]+(b[i]-a[i])*t) for i in range(3))+(255,)
mask=Image.new("L",(S,S),0)
ImageDraw.Draw(mask).rounded_rectangle((0,0,S-1,S-1),radius=230,fill=255)
img.paste(grad,(0,0),mask)
d=ImageDraw.Draw(img)
# shield
cx=S/2
pts=[(cx,180),(790,290),(790,520),(cx,860),(234,520),(234,290)]
d.polygon([(cx,180),(790,290),(790,540)]+[(cx+(790-cx)*(1-t)**0.55, 540+320*t) for t in [i/20 for i in range(1,21)]]+[(cx-(cx-234)*(t)**0.55, 860-320*t) for t in [i/20 for i in range(0,20)]]+[(234,290)],fill=(255,255,255,240))
# power symbol
col=(60,140,220,255)
d.arc((372,370,652,650),start=-60,end=240,fill=col,width=56)
d.rounded_rectangle((484,320,540,520),radius=28,fill=col)
img.save("art/icon.png")
img.resize((256,256),Image.LANCZOS).save("windows/Vuppienne/logo.png")
img.save("windows/Vuppienne/icon.ico",sizes=[(16,16),(24,24),(32,32),(48,48),(64,64),(128,128),(256,256)])
