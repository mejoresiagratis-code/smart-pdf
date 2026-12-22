import sys,os; sys.path.insert(0,os.path.dirname(__file__))
from shapes import *
LINE="#C9D3D6"
def blob():  # soft background shape
    return [P("M120,22c38,0 78,18 84,58c6,42 -26,78 -80,78c-50,0 -92,-22 -92,-66c0,-40 40,-70 88,-70Z",fill=TINT),
            P(circ(38,40,5),fill=TINT2),P(circ(206,138,4),fill=TINT2)]
def paper(x,y,w,h,lines=True):
    e=[P(doc(x+4,y+5,w,h,16,8),fill=TEAL,alpha=0.12),
       P(doc(x,y,w,h,16,8),fill=WHITE,stroke=TEAL,sw=3),
       P(foldp(x,y,w,16,4),fill=TINT2,stroke=TEAL,sw=3)]
    return e
def empty_pdf():
    x,y,w,h=84,30,72,96
    e=blob()+paper(x,y,w,h)
    e+=[P(f"M{x+12},{y+24}H{x+36}",stroke=LINE,sw=4),
        P(rr(x+12,y+32,48,11,4),fill=TINT,stroke=TEAL,sw=2),
        P(f"M{x+12},{y+56}H{x+30}",stroke=LINE,sw=4),
        P(rr(x+12,y+64,48,11,4),fill=TINT,stroke=TEAL,sw=2),
        P(circ(158,122,19),fill=AMBER),
        P("M158,113V131M149,122H167",stroke=WHITE,sw=4.5),
        P(sparkfat(64,50,9,0.3),fill=AMBER),P(sparkfat(180,44,6,0.3),fill=TEAL_L)]
    return e
def add_docs():
    e=blob()
    # back card: bank (teal)
    e+=[P(rr(98,38,96,62,10),fill=TEAL),
        P(rr(98,52,96,10,0),fill=TEAL_D),
        P(rr(110,76,30,6,3),fill=TEAL_L),P(rr(146,76,20,6,3),fill=TEAL_L)]
    # front card: ID
    x,y=50,72
    e+=[P(rr(x+4,y+5,104,66,10),fill=TEAL,alpha=0.12),
        P(rr(x,y,104,66,10),fill=WHITE,stroke=TEAL,sw=3),
        P(rr(x+10,y+12,28,36,6),fill=TINT2),
        P(circ(x+24,y+25,6),fill=TEAL),P(f"M{x+14},{y+46}c0,-8 4,-12 10,-12s10,4 10,12Z",fill=TEAL),
        P(f"M{x+48},{y+18}H{x+90}",stroke=LINE,sw=4),P(f"M{x+48},{y+30}H{x+80}",stroke=LINE,sw=4),
        P(f"M{x+48},{y+42}H{x+86}",stroke=LINE,sw=4),P(f"M{x+10},{y+56}H{x+60}",stroke=TINT2,sw=3,cap="butt"),
        P(circ(184,128,17),fill=AMBER),P(sparkfat(184,128,10,0.3),fill=WHITE),
        P(sparkfat(52,48,8,0.3),fill=AMBER)]
    return e
def signature():
    e=blob()+[P(rr(46,44,148,96,10),fill=TEAL,alpha=0.12),P(rr(42,38,148,96,10),fill=WHITE,stroke=TEAL,sw=3),
        P("M58,56H120",stroke=LINE,sw=4),P("M58,68H100",stroke=LINE,sw=4),
        P("M58,112H170",stroke=TEAL_L,sw=2.5,cap="butt"),
        P("M62,104c6,-18 14,-22 16,-10c2,10 8,10 13,-2c4,-9 10,-9 11,1c1,8 6,8 12,0c4,-5 9,-4 12,2",stroke=TEAL,sw=3.5)]
    T=(127,100)
    def tr(pts): return [(T[0]+x,T[1]+y) for x,y in rot(pts,0,0,-40)]
    e+=[P(poly(tr([(10,-5.5),(58,-5.5),(58,5.5),(10,5.5)])),fill=AMBER),
        P(poly(tr([(58,-5.5),(68,-5.5),(68,5.5),(58,5.5)])),fill=AMBER_D),
        P(poly(tr([(0,0),(10,-5.5),(10,5.5)])),fill=INK),
        P(sparkfat(186,40,7,0.3),fill=AMBER),P(sparkfat(40,140,5,0.3),fill=TEAL_L)]
    # pen tip ends at (206,92); move pen so tip touches end of signature (134,~106)
    return e
def done():
    x,y,w,h=72,28,72,96
    e=blob()+paper(x,y,w,h)
    e+=[P(f"M{x+12},{y+26}H{x+50}",stroke=LINE,sw=4),P(f"M{x+12},{y+40}H{x+44}",stroke=LINE,sw=4),
        P(f"M{x+12},{y+54}H{x+52}",stroke=LINE,sw=4),
        P(f"M{x+12},{y+80}c4,-10 8,-12 9,-5c1,6 5,6 8,-1c2,-5 6,-5 7,1",stroke=TEAL,sw=3),
        P(circ(156,112,24),fill=TEAL),P("M145,112l8,8l15,-16",stroke=WHITE,sw=5.5),
        P(circ(60,52,4),fill=AMBER),P(circ(186,58,5),fill=AMBER),P(sparkfat(194,86,7,0.3),fill=TEAL_L),
        P(rr(50,96,8,8,2),fill=TEAL_L),P(sparkfat(170,34,6,0.3),fill=AMBER)]
    return e
def no_fields():
    x,y,w,h=70,28,72,96
    e=blob()+paper(x,y,w,h)
    e+=[P(f"M{x+12},{y+26}H{x+50}",stroke=LINE,sw=4),P(f"M{x+12},{y+40}H{x+40}",stroke=LINE,sw=4),
        P(f"M{x+12},{y+54}H{x+52}",stroke=LINE,sw=4),P(f"M{x+12},{y+68}H{x+34}",stroke=LINE,sw=4),
        P("M168,128l22,22",stroke=TEAL,sw=9),
        P(circ(150,108,26),fill=WHITE,alpha=0.85),P(circ(150,108,26),stroke=TEAL,sw=6),
        P("M142,101c0,-6 4,-9 8,-9s8,3 8,8c0,6 -8,6 -8,12",stroke=AMBER,sw=4.5),P(circ(150,121,2.8),fill=AMBER)]
    return e
ALL={"ilus_empty_pdf":empty_pdf,"ilus_add_documents":add_docs,"ilus_signature":signature,"ilus_done":done,"ilus_no_fields":no_fields}
if __name__=="__main__":
    out=sys.argv[1]; os.makedirs(out+"/android-res/drawable",exist_ok=True); os.makedirs(out+"/illustrations",exist_ok=True)
    for n,fn in ALL.items():
        els=fn()
        open(f"{out}/android-res/drawable/{n}.xml","w").write(to_vd(els,240,180))
        open(f"{out}/illustrations/{n}.svg","w").write(to_svg(els,240,180,size=480))
