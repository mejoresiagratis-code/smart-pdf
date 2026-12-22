import sys,os; sys.path.insert(0,os.path.dirname(__file__))
from shapes import *
X,Y,W,H,FO,R=37,29,32,50,10,4
SC=1.12
def fg(scale=1.0):
    els=[
      P(doc(X,Y,W,H,FO,R),fill=WHITE),
      P(foldp(X,Y,W,FO),fill=TINT2),
      P("M42,42H51",stroke=TINT2,sw=2.4),
      P(rr(42,45,22,5.2,1.8),fill=TEAL),
      P("M42,56H49",stroke=TINT2,sw=2.4),
      P(rr(42,59,22,5.2,1.8),fill=TINT2),
      P("M42.5,73.5c1.6,-4.5 3.6,-5 3.8,-1.6c0.2,2.6 1.8,2.6 3.2,-0.6c1,-2.2 2.6,-2 2.6,0.4",stroke=TEAL,sw=2),
      P(circ(68,70,9),fill=AMBER),
      P(sparkfat(68,70,5.6,0.3),fill=WHITE),
      P(sparkfat(31.5,38,4.2,0.3),fill=AMBER),
      P(sparkfat(76.5,33.5,2.6,0.3),fill=WHITE,alpha=0.85),
    ]
    return els
def mono():
    d=doc(X,Y,W,H,FO,R)+rr(42,45,22,5.2,1.8)+rr(42,59,22,5.2,1.8)+sparkfat(57,71,4.2,0.3)
    return [P(d,fill="#FFFFFF",evenodd=True),P(sparkfat(31.5,38,4.2,0.3),fill="#FFFFFF"),P(sparkfat(76.5,33.5,2.6,0.3),fill="#FFFFFF")]
GRAD_SVG=f'<linearGradient id="g" x1="0" y1="0" x2="108" y2="108" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="{TEAL_M}"/><stop offset="1" stop-color="{TEAL_D}"/></linearGradient>'
BG_VD=f'''    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="0" android:startY="0" android:endX="108" android:endY="108">
                <item android:offset="0" android:color="{TEAL_M}" />
                <item android:offset="1" android:color="{TEAL_D}" />
            </gradient>
        </aapt:attr>
    </path>
'''
def full_svg(size=512,zoom=1.0,mask=None):
    # zoom around center for store icon
    t=f'translate(54 54) scale({zoom}) translate(-54 -54)'
    inner=to_svg(fg(),108,108).split("\n")[1:-1]
    clip=''
    if mask=='circle': clip='<clipPath id="m"><circle cx="54" cy="54" r="54"/></clipPath>'
    if mask=='squircle': clip='<clipPath id="m"><rect x="0" y="0" width="108" height="108" rx="30"/></clipPath>'
    g='clip-path="url(#m)"' if mask else ''
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="{size}" height="{size}"><defs>{GRAD_SVG}{clip}</defs>'
            f'<g {g}><rect width="108" height="108" fill="url(#g)"/><g transform="{t}">'+"".join(inner)+'</g></g></svg>')
if __name__=="__main__":
    out=sys.argv[1]
    os.makedirs(out+"/android-res/drawable",exist_ok=True); os.makedirs(out+"/android-res/mipmap-anydpi-v26",exist_ok=True)
    os.makedirs(out+"/android-res/values",exist_ok=True); os.makedirs(out+"/brand",exist_ok=True)
    open(out+"/android-res/drawable/ic_launcher_foreground.xml","w").write(to_vd(fg(),108,108,scale=SC))
    open(out+"/android-res/drawable/ic_launcher_monochrome.xml","w").write(to_vd(mono(),108,108,scale=SC))
    open(out+"/android-res/drawable/ic_launcher_background.xml","w").write(to_vd([],108,108,bg_xml=BG_VD))
    adaptive='''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
'''
    for n in ("ic_launcher","ic_launcher_round"): open(f"{out}/android-res/mipmap-anydpi-v26/{n}.xml","w").write(adaptive)
    open(out+"/brand/icon-foreground.svg","w").write(to_svg(fg(),108,108,size=432,scale=SC))
    open(out+"/brand/icon-monochrome.svg","w").write(to_svg(mono(),108,108,size=432,scale=SC))
    open(out+"/brand/icon-full.svg","w").write(full_svg(512,SC))
    open(out+"/brand/icon-play.svg","w").write(full_svg(512,1.42))
    open(out+"/brand/icon-circle.svg","w").write(full_svg(512,SC,'circle'))
    open(out+"/brand/icon-squircle.svg","w").write(full_svg(512,SC,'squircle'))
