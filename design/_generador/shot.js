// usage: node shot.js in.(svg|html) out.png width height [scale]
const {chromium}=require('playwright');const path=require('path');
(async()=>{const [,,inp,out,w,h,s]=process.argv;const b=await chromium.launch();
const p=await b.newPage({viewport:{width:+w,height:+h},deviceScaleFactor:+(s||1)});
await p.goto('file://'+path.resolve(inp));await p.waitForTimeout(300);
await p.screenshot({path:out,omitBackground:out.includes('_alpha')});await b.close();})();
