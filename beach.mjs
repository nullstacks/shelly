import { ensureBrowser } from '@remotion/renderer'; import { chromium } from 'playwright-core';
const b=await chromium.launch({executablePath:(await ensureBrowser()).path});
await Promise.all([[0,0],[1,0],[0,1],[1,1]].map(async([night,tall])=>{const p=await b.newPage({viewport:tall?{width:1080,height:1920}:{width:1920,height:1080}});await p.goto('https://nullstacks.github.io/shelly/');
await p.addStyleTag({content:`body *{visibility:hidden!important}.hero .scene,.hero .scene *{visibility:visible!important}.hero{height:${tall?1920:1080}px!important;min-height:0!important;max-height:none!important}`});
if(night)for(const k of ['ArrowUp','ArrowUp','ArrowDown','ArrowDown','ArrowLeft','ArrowRight','ArrowLeft','ArrowRight','b','a'])await p.keyboard.press(k);
await p.waitForTimeout(2500);await p.screenshot({path:`public/brand/beach-${night?'night':'day'}${tall?'-tall':''}.png`})}));await b.close();
