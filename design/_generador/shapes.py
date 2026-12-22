import math
TEAL="#0B5D63"; TEAL_D="#084A4F"; TEAL_M="#0E6E75"; TEAL_L="#5FC3C9"; TINT="#E3F2F2"; TINT2="#BFE0E1"
AMBER="#F2A33A"; AMBER_D="#D9861C"; INK="#14161A"; GRAY="#D9DDE1"; WHITE="#FFFFFF"
def f(n): 
    s=f"{n:.2f}".rstrip('0').rstrip('.'); return s if s!='-0' else '0'
def rr(x,y,w,h,r):
    r=min(r,w/2,h/2)
    return (f"M{f(x+r)},{f(y)}H{f(x+w-r)}A{f(r)},{f(r)} 0 0 1 {f(x+w)},{f(y+r)}V{f(y+h-r)}A{f(r)},{f(r)} 0 0 1 {f(x+w-r)},{f(y+h)}"
            f"H{f(x+r)}A{f(r)},{f(r)} 0 0 1 {f(x)},{f(y+h-r)}V{f(y+r)}A{f(r)},{f(r)} 0 0 1 {f(x+r)},{f(y)}Z")
def circ(cx,cy,r):
    return f"M{f(cx-r)},{f(cy)}A{f(r)},{f(r)} 0 1 0 {f(cx+r)},{f(cy)}A{f(r)},{f(r)} 0 1 0 {f(cx-r)},{f(cy)}Z"
def spark(cx,cy,R):
    return (f"M{f(cx)},{f(cy-R)}Q{f(cx)},{f(cy)} {f(cx+R)},{f(cy)}Q{f(cx)},{f(cy)} {f(cx)},{f(cy+R)}"
            f"Q{f(cx)},{f(cy)} {f(cx-R)},{f(cy)}Q{f(cx)},{f(cy)} {f(cx)},{f(cy-R)}Z")
def sparkfat(cx,cy,R,k=0.28):
    # 4-point star with fatter waist (reads better small)
    i=R*k
    pts=[]
    for a in range(8):
        ang=math.pi/2*(a/2)-math.pi/2
        rad=R if a%2==0 else i
        ang=-math.pi/2+a*math.pi/4
        pts.append((cx+rad*math.cos(ang),cy+rad*math.sin(ang)))
    d=f"M{f(pts[0][0])},{f(pts[0][1])}"
    for j in range(1,9):
        p=pts[j%8]; d+=f"L{f(p[0])},{f(p[1])}"
    return d+"Z"
def doc(x,y,w,h,fold,r):
    return (f"M{f(x+r)},{f(y)}H{f(x+w-fold)}L{f(x+w)},{f(y+fold)}V{f(y+h-r)}A{f(r)},{f(r)} 0 0 1 {f(x+w-r)},{f(y+h)}"
            f"H{f(x+r)}A{f(r)},{f(r)} 0 0 1 {f(x)},{f(y+h-r)}V{f(y+r)}A{f(r)},{f(r)} 0 0 1 {f(x+r)},{f(y)}Z")
def foldp(x,y,w,fold,r=2.5):
    return f"M{f(x+w-fold)},{f(y)}V{f(y+fold-r)}A{f(r)},{f(r)} 0 0 0 {f(x+w-fold+r)},{f(y+fold)}H{f(x+w)}Z"
def poly(pts):
    return "M"+"L".join(f"{f(a)},{f(b)}" for a,b in pts)+"Z"
def rot(pts,cx,cy,deg):
    a=math.radians(deg); c,s=math.cos(a),math.sin(a)
    return [(cx+(x-cx)*c-(y-cy)*s, cy+(x-cx)*s+(y-cy)*c) for x,y in pts]

def P(d,fill=None,stroke=None,sw=None,cap="round",join="round",alpha=None,evenodd=False):
    return dict(d=d,fill=fill,stroke=stroke,sw=sw,cap=cap,join=join,alpha=alpha,evenodd=evenodd)

def to_svg(els,w,h,bg=None,size=None,extra_defs="",scale=None):
    out=[f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{size or w}" height="{(size or w)*h/w:.0f}">']
    if extra_defs: out.append(f"<defs>{extra_defs}</defs>")
    if bg: out.append(bg)
    if scale: out.append(f'<g transform="translate({w/2} {h/2}) scale({scale}) translate({-w/2} {-h/2})">')
    for e in els:
        a=[f'd="{e["d"]}"']
        a.append(f'fill="{e["fill"] or "none"}"')
        if e["evenodd"]: a.append('fill-rule="evenodd"')
        if e["stroke"]: a+= [f'stroke="{e["stroke"]}"',f'stroke-width="{e["sw"]}"',f'stroke-linecap="{e["cap"]}"',f'stroke-linejoin="{e["join"]}"']
        if e["alpha"] is not None: a.append(f'opacity="{e["alpha"]}"')
        out.append("<path "+" ".join(a)+"/>")
    if scale: out.append("</g>")
    out.append("</svg>"); return "\n".join(out)

def to_vd(els,w,h,dp_w=None,dp_h=None,tint=None,bg_xml="",scale=None):
    head=('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"'
          + (' xmlns:aapt="http://schemas.android.com/aapt"' if 'aapt' in bg_xml else '') +
          f'\n    android:width="{dp_w or w}dp" android:height="{dp_h or h}dp"\n    android:viewportWidth="{w}" android:viewportHeight="{h}"' +
          (f'\n    android:tint="{tint}"' if tint else '') + '>\n')
    body=bg_xml
    if scale: body+=f'    <group android:scaleX="{scale}" android:scaleY="{scale}" android:pivotX="{w/2}" android:pivotY="{h/2}">\n'
    for e in els:
        a=[f'android:pathData="{e["d"]}"']
        if e["fill"]: a.append(f'android:fillColor="{e["fill"]}"')
        if e["evenodd"]: a.append('android:fillType="evenOdd"')
        if e["stroke"]:
            a+=[f'android:strokeColor="{e["stroke"]}"',f'android:strokeWidth="{e["sw"]}"',f'android:strokeLineCap="{e["cap"]}"',f'android:strokeLineJoin="{e["join"]}"']
        if e["alpha"] is not None:
            a.append(f'android:fillAlpha="{e["alpha"]}"' if e["fill"] else f'android:strokeAlpha="{e["alpha"]}"')
        body+="    <path\n        "+"\n        ".join(a)+" />\n"
    if scale: body+="    </group>\n"
    return head+body+"</vector>\n"
