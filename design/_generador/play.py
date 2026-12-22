import sys,os,json; sys.path.insert(0,os.path.dirname(__file__))
from icon import full_svg
OUT=sys.argv[1]; H=OUT+"/html"; os.makedirs(H,exist_ok=True)
ICON=full_svg(512,1.12,'squircle')
CSS="""
*{box-sizing:border-box;margin:0;padding:0}
body{font-family:Inter,sans-serif;-webkit-font-smoothing:antialiased}
.bg{position:absolute;inset:0;background:radial-gradient(1200px 900px at 20% 0%,#0E6E75,#0B5D63 45%,#063E42)}
.spk{position:absolute;width:var(--s);height:var(--s);background:var(--c,#F2A33A);clip-path:polygon(50% 0,61% 39%,100% 50%,61% 61%,50% 100%,39% 61%,0 50%,39% 39%)}
.phone{position:absolute;background:#0f1214;border-radius:64px;padding:16px;box-shadow:0 40px 90px rgba(0,0,0,.45),inset 0 0 0 3px #2a3034}
.screen{width:412px;height:740px;background:#F4F6F7;border-radius:22px;overflow:hidden;position:relative;transform-origin:0 0;color:#14161A;font-size:14px;display:flex;flex-direction:column}
.sb{height:30px;display:flex;justify-content:space-between;align-items:center;padding:0 22px;font-size:13px;font-weight:600;flex:none}
.sb i{font-style:normal;letter-spacing:2px}
.ab{display:flex;align-items:center;gap:10px;padding:6px 16px 10px;flex:none}
.ab .t{font-weight:700;font-size:17px;flex:1}.ab .pg{font-size:12px;color:#5A6168;background:#E6EAEC;border-radius:10px;padding:3px 9px}
.ab .bk{width:28px;height:28px;border-radius:50%;background:#E6EAEC;display:grid;place-items:center;font-weight:700;color:#0B5D63}
.page{background:#fff;margin:0 14px;border-radius:8px;box-shadow:0 2px 8px rgba(0,0,0,.12);padding:18px 18px;position:relative;flex:1;overflow:hidden}
.h1{height:10px;width:55%;background:#14161A;border-radius:3px;margin-bottom:6px;opacity:.85}
.ln{height:6px;background:#DDE2E5;border-radius:3px;margin:7px 0}
.lab{font-size:10px;color:#5A6168;margin:10px 0 3px;font-weight:500}
.f{height:24px;border-radius:5px;border:2px solid #0B5D63;background:#E3F2F2;color:#0B5D63;font-weight:700;font-size:11.5px;display:flex;align-items:center;padding:0 7px;white-space:nowrap;overflow:hidden;position:relative}
.f.w{border-color:#C46A00;background:#FFF1E0;color:#A85700}.f.r{border-color:#B3261E;background:#FDE8E6;color:#B3261E}
.f.e{border-style:dashed;background:transparent;color:#0B5D63;font-weight:500;overflow:visible;padding-left:16px}
.f.sel{box-shadow:0 0 0 4px rgba(242,163,58,.55)}
.two{display:grid;grid-template-columns:1.4fr 1fr;gap:8px}
.num{position:absolute;left:-9px;top:-9px;width:20px;height:20px;border-radius:50%;background:#F2A33A;color:#fff;font-size:11px;font-weight:800;display:grid;place-items:center;box-shadow:0 1px 3px rgba(0,0,0,.25)}
.sheet{background:#fff;border-radius:22px 22px 0 0;box-shadow:0 -6px 20px rgba(0,0,0,.12);padding:10px 16px 14px;margin-top:-26px;position:relative;flex:none}
.grab{width:40px;height:5px;background:#CDD3D7;border-radius:3px;margin:0 auto 10px}
.chips{display:flex;gap:6px;flex-wrap:wrap;margin-bottom:8px}
.chip{font-size:12px;font-weight:600;padding:4px 10px;border-radius:12px;background:#E3F2F2;color:#0B5D63}
.chip.w{background:#FFF1E0;color:#A85700}.chip.r{background:#FDE8E6;color:#B3261E}.chip.n{background:#EEF1F3;color:#5A6168}
.row{display:flex;align-items:center;gap:10px;padding:9px 0;border-bottom:1px solid #EEF1F3;font-size:13.5px}
.row b{font-weight:600;flex:1}.row span{color:#5A6168;font-size:12.5px}
.btn{background:#0B5D63;color:#fff;font-weight:700;text-align:center;border-radius:14px;padding:13px;font-size:15px;margin-top:10px}
.btn.g{background:#E3F2F2;color:#0B5D63}
.doc{display:flex;align-items:center;gap:12px;padding:10px 0;border-bottom:1px solid #EEF1F3}
.th{width:40px;height:30px;border-radius:5px;background:#E3F2F2;border:2px solid #0B5D63;flex:none;position:relative}
.th.pdf{height:40px;width:31px}
.doc b{display:block;font-size:14px}.doc small{color:#5A6168;font-size:12px}
.doc .ok{margin-left:auto;font-size:12px;font-weight:700;color:#1D7A46;background:#E4F4EA;border-radius:10px;padding:3px 9px}
.doc .ld{margin-left:auto;font-size:12px;font-weight:700;color:#A85700}
.bar{height:5px;border-radius:3px;background:#EEF1F3;overflow:hidden;margin-top:5px;width:150px}.bar i{display:block;height:100%;width:62%;background:#F2A33A}
.toast{position:absolute;left:50%;transform:translateX(-50%);bottom:16px;background:#14161A;color:#fff;font-weight:600;border-radius:14px;padding:10px 16px;white-space:nowrap;font-size:13px;display:flex;gap:8px;align-items:center}
.sig{height:44px;border:2px dashed #F2A33A;border-radius:6px;background:rgba(242,163,58,.08);color:#A85700;font-weight:700;font-size:11px;display:grid;place-items:center}
.sig.done{border:2px solid #0B5D63;background:#fff}
.card{background:#fff;border-radius:16px;padding:12px;border:2px solid #EEF1F3;margin-top:8px}
.card.on{border-color:#0B5D63;background:#F3FAFA}
.card .v{font-weight:700;font-size:15px;margin:3px 0}
.src{font-size:11.5px;color:#5A6168}
.radio{width:20px;height:20px;border-radius:50%;border:2px solid #9AA3A8;flex:none}.radio.on{border:6px solid #0B5D63}
"""
SIGN_SVG='<svg viewBox="0 0 120 40" width="110" height="36"><path d="M6,30c8,-24 18,-28 20,-12c2,12 10,12 16,-4c5,-12 12,-11 13,2c1,10 8,10 15,0c5,-7 11,-5 14,2M70,34c10,-2 30,-4 44,-6" fill="none" stroke="#0B3B66" stroke-width="3" stroke-linecap="round"/></svg>'
def sb(): return '<div class="sb"><span>9:41</span><i>▴ ▮</i></div>'
def ab(t,p=None,back=True): return f'<div class="ab">{"<div class=bk>‹</div>" if back else ""}<div class="t">{t}</div>{f"<div class=pg>{p}</div>" if p else ""}</div>'
FORM_FILLED='''<div class="h1"></div><div class="ln" style="width:80%"></div><div class="ln" style="width:65%"></div>
<div class="lab">Nombre y apellidos</div><div class="f">MARÍA LÓPEZ RUIZ</div>
<div class="two"><div><div class="lab">DNI / NIE</div><div class="f">12345678Z</div></div><div><div class="lab">Fecha de nacimiento</div><div class="f">03/05/1985</div></div></div>
<div class="lab">Domicilio</div><div class="f w">2 opciones · revisar</div>
<div class="two"><div><div class="lab">Localidad</div><div class="f">Madrid</div></div><div><div class="lab">C.P.</div><div class="f">28013</div></div></div>
<div class="lab">IBAN</div><div class="f r">Falta · añade un documento</div>
<div class="ln" style="width:90%;margin-top:14px"></div><div class="ln" style="width:75%"></div>'''
S={}
S[1]=sb()+ab("Solicitud.pdf","pág. 1/4")+f'<div class="page">{FORM_FILLED}</div>'+'''<div class="sheet"><div class="grab"></div>
<div class="chips"><span class="chip">18 listos</span><span class="chip w">2 revisar</span><span class="chip r">1 vacío</span></div>
<div class="row"><b>Domicilio</b><span class="chip w">DNI ≠ recibo</span></div>
<div class="row"><b>IBAN</b><span class="chip">+ documento</span></div>
<div class="btn">Siguiente pendiente</div></div>'''
FORM_MARKS='''<div class="h1"></div><div class="ln" style="width:80%"></div><div class="ln" style="width:65%"></div>
<div class="lab">Nombre y apellidos</div><div class="f e"><span class="num">1</span>Nombre completo del titular</div>
<div class="two"><div><div class="lab">DNI / NIE</div><div class="f e"><span class="num">2</span>DNI del titular</div></div><div><div class="lab">Fecha de nacimiento</div><div class="f e"><span class="num">3</span>Fecha</div></div></div>
<div class="lab">Domicilio</div><div class="f e"><span class="num">4</span>Dirección postal</div>
<div class="two"><div><div class="lab">Localidad</div><div class="f e"><span class="num">5</span>Localidad</div></div><div><div class="lab">C.P.</div><div class="f e"><span class="num">6</span>C.P.</div></div></div>
<div class="lab">IBAN</div><div class="f e"><span class="num">7</span>Cuenta bancaria (IBAN)</div>
<div class="lab">Firma del titular</div><div class="f e" style="height:40px"><span class="num">8</span>Firma</div>'''
S[2]=sb()+ab("Formulario-escaneado.pdf","pág. 1/2")+f'<div class="page">{FORM_MARKS}<div class="toast"><span style="color:#F2A33A">✦</span> 24 campos detectados</div></div>'+'''<div class="sheet"><div class="grab"></div>
<div class="row"><b>④ Dirección postal</b><span>Toca para renombrar ✎</span></div>
<div class="btn">Añadir mis documentos</div></div>'''
S[3]=sb()+ab("Solicitud.pdf","pág. 1/4")+'<div class="page" style="flex:none;height:150px">'+FORM_FILLED.split('<div class="lab">Domicilio')[0]+'</div>'+'''<div class="sheet" style="flex:1;margin-top:14px"><div class="grab"></div>
<div style="font-weight:700;font-size:16px;margin-bottom:4px">Documentos</div>
<div class="doc"><div class="th"></div><div><b>DNI (anverso y reverso)</b><small>Nombre, DNI, nacimiento, domicilio</small></div><span class="ok">6 datos</span></div>
<div class="doc"><div class="th pdf"></div><div><b>Certificado bancario.pdf</b><small>Titular e IBAN</small></div><span class="ok">2 datos</span></div>
<div class="doc"><div class="th pdf"></div><div><b>Recibo de la luz.pdf</b><small>Leyendo…</small><div class="bar"><i></i></div></div><span class="ld">62 %</span></div>
<div class="doc"><div class="th" style="border-style:dashed;background:#fff;display:grid;place-items:center;color:#0B5D63;font-weight:800">+</div><div><b style="color:#0B5D63">Añadir documento</b><small>Foto, PDF o captura</small></div></div>
<div class="btn">Ver el PDF relleno</div></div>'''
S[4]=sb()+ab("Solicitud.pdf","pág. 1/4")+'<div class="page" style="flex:none;height:190px"><div class="lab">Domicilio</div><div class="f w sel">2 opciones · revisar</div><div class="two"><div><div class="lab">Localidad</div><div class="f">Madrid</div></div><div><div class="lab">C.P.</div><div class="f">28013</div></div></div><div class="ln" style="width:85%;margin-top:14px"></div><div class="ln" style="width:70%"></div></div>'+'''<div class="sheet" style="flex:1;margin-top:14px"><div class="grab"></div>
<div style="font-weight:700;font-size:17px">Domicilio</div><div class="src" style="margin:2px 0 6px">Los documentos no coinciden. ¿Cuál va aquí?</div>
<div class="card on"><div style="display:flex;gap:10px;align-items:center"><div class="radio on"></div><div><div class="v">C/ Mayor 3, 2.º B</div><div class="src">DNI · reverso</div></div></div></div>
<div class="card"><div style="display:flex;gap:10px;align-items:center"><div class="radio"></div><div><div class="v">Avda. del Sol 8, 1.º A</div><div class="src">Recibo de la luz · pág. 1</div></div></div></div>
<div class="card" style="border-style:dashed"><div style="display:flex;gap:10px;align-items:center"><div style="width:20px;text-align:center;font-weight:800;color:#0B5D63">✎</div><div class="v" style="color:#0B5D63;font-size:14px">Escribir otro valor</div></div></div>
<div class="btn">Usar este domicilio</div></div>'''
S[5]=sb()+ab("Solicitud.pdf","pág. 4/4")+f'''<div class="page"><div class="h1" style="width:40%"></div><div class="ln"></div><div class="ln" style="width:85%"></div><div class="ln" style="width:92%"></div><div class="ln" style="width:60%"></div>
<div class="ln" style="width:88%;margin-top:16px"></div><div class="ln" style="width:70%"></div>
<div class="two" style="margin-top:26px;gap:16px"><div><div class="lab">Firma del titular</div><div class="sig done">{SIGN_SVG}</div></div><div><div class="lab">Fecha</div><div class="f">19/12/2026</div></div></div>
<div class="two" style="margin-top:14px;gap:16px"><div><div class="lab">Firma del cotitular</div><div class="sig">Firmar aquí</div></div><div></div></div>
<div class="ln" style="width:80%;margin-top:22px"></div><div class="lab">Iniciales en cada página</div><div class="sig" style="width:90px;height:34px">✦ Auto</div></div>'''+'''<div class="sheet"><div class="grab"></div>
<div class="row"><b>3 huecos de firma encontrados</b><span>1 firmado</span></div>
<div class="btn">Firmar en todos</div><div class="src" style="text-align:center;margin-top:8px">Mantén pulsado para firmar en cualquier otro sitio</div></div>'''
S[6]=sb()+ab("Listo",None)+'''<div style="flex:1;display:flex;flex-direction:column;align-items:center;padding:16px 22px">
<div style="position:relative;width:200px;height:260px;background:#fff;border-radius:10px;box-shadow:0 10px 30px rgba(0,0,0,.15);padding:18px;margin-top:10px">
<div class="h1"></div><div class="ln"></div><div class="ln" style="width:80%"></div><div class="f" style="height:16px;margin-top:10px;font-size:9px">MARÍA LÓPEZ RUIZ</div><div class="f" style="height:16px;margin-top:6px;font-size:9px">12345678Z</div><div class="ln" style="margin-top:12px"></div><div class="ln" style="width:70%"></div>
<div style="margin-top:14px">'''+SIGN_SVG+'''</div>
<div style="position:absolute;right:-18px;bottom:-18px;width:60px;height:60px;border-radius:50%;background:#0B5D63;display:grid;place-items:center;color:#fff;font-size:30px;font-weight:800;box-shadow:0 4px 12px rgba(0,0,0,.25)">✓</div></div>
<div style="font-weight:800;font-size:22px;margin-top:30px">Solicitud firmada</div>
<div class="src" style="font-size:13.5px;text-align:center;margin-top:6px;line-height:1.4">4 páginas · 24 campos rellenados · 2 firmas<br>Incluye página de auditoría con huella SHA-256</div>
<div style="width:100%;margin-top:auto"><div class="btn">Compartir PDF</div><div class="btn g">Guardar en el móvil</div></div></div>'''
CAP={1:("Rellena cualquier PDF con IA","Sin plantillas: sirve el formulario que tú subas"),
     2:("La IA encuentra cada campo","También en PDFs escaneados o sin casillas"),
     3:("Tus datos salen de tus documentos","DNI, certificado del banco, recibos… se leen solos"),
     4:("Tú tienes la última palabra","Si dos documentos no coinciden, eliges tú"),
     5:("Firma justo donde toca","Huecos detectados, o colócala donde quieras"),
     6:("Listo para enviar","PDF firmado, con página de auditoría")}
def shot_html(i):
    t,s=CAP[i]; sc=1.75
    return f'''<!doctype html><html><head><meta charset=utf-8><style>{CSS}
.cap{{position:absolute;left:80px;right:80px;top:110px;color:#fff;text-align:center}}
.cap h1{{font-family:"Inter Display",Inter;font-size:84px;line-height:1.04;font-weight:800;letter-spacing:-1.5px}}
.cap p{{font-size:38px;color:#CFE8E9;margin-top:22px;line-height:1.25}}
</style></head><body style="width:1080px;height:1920px;position:relative;overflow:hidden">
<div class="bg"></div>
<span class="spk" style="--s:46px;left:40px;top:36px"></span><span class="spk" style="--s:28px;right:40px;top:470px;--c:#5FC3C9"></span>
<div class="cap"><h1>{t}</h1><p>{s}</p></div>
<div class="phone" style="left:{(1080-412*sc-32)/2}px;top:520px;width:{412*sc+32}px;height:{740*sc+32}px"><div class="screen" style="transform:scale({sc})">{S[i]}</div></div>
</body></html>'''
for i in S: open(f"{H}/shot{i}.html","w").write(shot_html(i))
# feature graphic
fg=f'''<!doctype html><html><head><meta charset=utf-8><style>{CSS}
.tx{{position:absolute;left:64px;top:0;bottom:0;width:560px;display:flex;flex-direction:column;justify-content:center;color:#fff}}
.tx h1{{font-family:"Inter Display",Inter;font-size:58px;line-height:1.05;font-weight:800;letter-spacing:-1px}}
.tx p{{font-size:24px;color:#CFE8E9;margin-top:16px;line-height:1.3}}
.brand{{display:flex;align-items:center;gap:14px;margin-bottom:26px;font-weight:800;font-size:30px}}
.brand svg{{width:64px;height:64px}}
</style></head><body style="width:1024px;height:500px;position:relative;overflow:hidden">
<div class="bg"></div>
<span class="spk" style="--s:34px;left:560px;top:52px"></span><span class="spk" style="--s:22px;left:600px;top:410px;--c:#5FC3C9"></span>
<div class="tx"><div class="brand">{ICON.replace('width="512" height="512"','')}SmartPDF</div><h1>Rellena y firma cualquier PDF con IA</h1><p>Tus datos salen solos del DNI y del banco</p></div>
<div class="phone" style="left:680px;top:46px;width:{412*0.78+20}px;height:{740*0.78+20}px;padding:10px;border-radius:40px;transform:rotate(6deg)"><div class="screen" style="transform:scale(.78)">{S[1]}</div></div>
</body></html>'''
open(f"{H}/feature.html","w").write(fg)
open(f"{H}/icon512.html","w").write(f'<!doctype html><html><body style="margin:0">{full_svg(512,1.42)}</body></html>')
