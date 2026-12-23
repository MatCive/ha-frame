const {chromium}=require('playwright-core');(async()=>{
const b=await chromium.launch({channel:'chrome'});
const p=await b.newPage({viewport:{width:360,height:640},deviceScaleFactor:3,isMobile:true,hasTouch:true,locale:process.env.L=='it'?'it-IT':'en-US'});
await p.goto('http://127.0.0.1:8080/');await p.fill('#pinInput','2580');await p.press('#pinInput','Enter');await p.waitForTimeout(4000);await p.evaluate(()=>document.activeElement.blur());
await p.screenshot({path:process.env.OUT+'/4-phone-upload.jpg',type:'jpeg',quality:92});await b.close()})().catch(e=>{console.error(e)})
