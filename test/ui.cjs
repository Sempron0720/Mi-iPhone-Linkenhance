const {chromium}=require('playwright');
const assert=require('node:assert/strict'),path=require('node:path'),{pathToFileURL}=require('node:url');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true,args:['--disable-background-networking','--disable-sync','--no-first-run']});
 try{
 const page=await browser.newPage({viewport:{width:393,height:865}});const errors=[];
 page.on('pageerror',e=>errors.push(String(e)));
 await page.addInitScript(()=>{
    window.calls=[];window.compat='matched auto';window.event='';
    window.mode='auto';window.mockVoice='off off - ok';
    window.ksu={exec(cmd,opts,key){
      if(!/^\/system\/bin\/sh \/data\/adb\/modules\/songyuan_relay\/ctl.sh (audio_(read|clear|on|off)|auto|watch|pause|status|refresh|allow|refuse|(take|recover) [a-f0-9]{16})$/.test(cmd))throw Error('unexpected command');
      const action=cmd.split(' ')[2];
      window.calls.push(action);
      if(action.startsWith('audio_')){
        return window[key](0,action==='audio_clear'?'A starting':(action==='audio_off'?'A off':'A ok')+'\naudio.previous\n12-25 23:17:46.123 a2dp off\naudio.log\n12-25 23:20:10 speech standby\n12-25 23:20:11 sample mismatch bt speaker 1 11 30 150 1 0 ready','');
      }
      if(['auto','watch','pause'].includes(action)){window.mode=action;window.mockVoice='off off - ok';}
      if(action==='allow')window.mockVoice='on select 1122334455667788 ok';
      if(action==='take')window.mockVoice='on asking - sent';
      if(action==='recover')window.mockVoice='on recovering - sent';
      if(action==='refuse')window.mockVoice='off off - ok';
      window[key](0,window.mode+' '+(window.event||({auto:'guarded 1 1 2',watch:'online 1 1 0',pause:'paused x x 0'}[window.mode]))+' 1797740249\nV '+window.mockVoice+'\nC '+window.compat+'\n'+(window.issue||'')+(window.mockSpeech||'')+(window.logFixture||'1797740225 waiting 0 0 1\n1797740249 guarded 1 1 2'),'');
    }};
 });
 await page.goto(pathToFileURL(path.resolve(__dirname,'../module/webroot/index.html')).href);
 assert.equal(await page.locator('h1').textContent(),'Mi-iPhone-Linkenhance');
 assert.match(await page.locator('footer').textContent(),/Sempron闪龙/);
 if(process.argv.includes('recovery')){
   const state=async(state,token='-')=>{
     await page.evaluate(([state,t])=>{window.mockVoice='on '+state+' '+t+' ok'},[state,token]);
     await page.locator('#refresh').click();
   };
   for (const width of [320,393]){
     await page.setViewportSize({width,height:690});
     await state('recover','123456789abcdef0');
     const recovery=page.locator('#recover');
     assert(await recovery.isEnabled()&&await recovery.isVisible());
     assert(await page.locator('#take').isHidden());
     await recovery.click();
     assert(await page.locator('#recovery').isVisible());
     assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
     await page.locator('#abortRecovery').click();
     assert.equal(await page.evaluate(()=>window.calls.filter(x=>x==='recover').length),width===320?0:1);
     await recovery.click();await page.locator('#tryRecovery').click();
     assert(await recovery.isHidden());
     assert((await page.locator('#info').textContent()).includes('只连接通话控制'));
     await page.evaluate(()=>{window.issue='D 1797740249 standby denied\n';});
     await state('standby_error');
     assert((await page.locator('#diagnosis').textContent()).includes('写入待机标记 · 系统拒绝访问'));
     assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
     await page.evaluate(()=>{window.issue='D 1797740249 invalid value\n';});
     await state('error');assert(await page.locator('#diagnosis').isHidden());
     await page.evaluate(()=>{window.issue='';});

     for(const s of ['recover_failed','forbidden','policy_live','policy_error','no_gateway','not_idle','expired','sim_busy','incoming','multi','route_off','ready']){
       await state(s);
       assert(await recovery.isHidden()&&await page.locator('#take').isHidden());
       assert((await page.locator('#voiceHint').textContent()).length>5);
       assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
     }
   }
   assert.deepEqual(await page.evaluate(()=>window.calls.filter(x=>['take','recover'].includes(x))),['recover','recover']);
   assert.deepEqual(errors,[]);
   console.log('Recovery UI passed at 320 and 393 px');return;
 }
 const btn=m=>page.locator('[data-mode="'+m+'"]');
 assert.equal(await btn('auto').getAttribute('aria-pressed'),'true');
 assert.equal(await page.locator('#helper').textContent(),'已连接');
 await page.screenshot({path:path.join(__dirname,'../build/preview.png'),fullPage:true});
 assert.equal(await page.locator('#pairHelp,#peer').count(),0);
 const simpleUI=async()=>assert.doesNotMatch(await page.locator('body').textContent(),/多台|配对目标|别名|MiLink-iPhone/);
 await simpleUI();
 await page.locator('details:not(#audioPanel) summary').click();assert.equal(await page.locator('#events>.line').count(),2);
 assert.match(await page.locator('#recent').textContent(),/24 秒/);
 await page.locator('#refresh').click();assert.equal((await page.evaluate(()=>window.calls)).at(-1),'refresh');
 await page.locator('#enable').click();await page.locator('#cancel').click();assert.equal(await page.locator('#enable').getAttribute('aria-checked'),'false');
 await page.locator('#enable').click();await page.locator('#agree').click();
 assert.equal(await page.locator('#enable').getAttribute('aria-checked'),'true');
 assert(await page.locator('#take').isVisible());await page.locator('#take').click();
 assert.equal((await page.evaluate(()=>window.calls)).at(-1),'take');assert(!await page.locator('#take').isVisible());
 await page.locator('#enable').click();assert.equal(await page.locator('#enable').getAttribute('aria-checked'),'false');
 await btn('watch').click();assert.equal(await page.evaluate(()=>window.mode),'watch');
 assert.equal(await page.locator('#helper').textContent(),'未启用');
 await btn('pause').click();assert.equal(await page.evaluate(()=>window.mode),'pause');
 await btn('auto').click();assert.equal(await page.evaluate(()=>window.mode),'auto');
 await page.setViewportSize({width:320,height:670}); await page.emulateMedia({colorScheme:'dark'});
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
 for(const [cap,word] of Object.entries({matched:'两项提速',standard:'标准接力',setup:'拨号补查',early:'接通提速'})){
   await page.evaluate(c=>{window.compat=c+' auto';window.mockVoice='off off - ok';},cap);
   await page.locator('#refresh').click();
   assert(await page.locator('#enable').isEnabled());
   assert((await page.locator('#compat').textContent()).includes(word));
   await page.evaluate(()=>{window.issue='H direct\n';});
   await page.locator('#refresh').click();
   assert((await page.locator('#compat').textContent()).includes('直检通过'));
   await page.evaluate(()=>{window.issue='';});
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 }
 for(const cap of ['starting_bt','unreadable','inactive','path','classes','fields','methods','events','hook','profile','bad_proxy','no_proxy','proxy_denied','plugin','version','android','device','service','pending']){
   await page.evaluate(c=>{window.compat=c+' auto';window.mockVoice='on select 1122334455667788 ok';},cap);
   await page.locator('#refresh').click();
   assert(await page.locator('#enable').isDisabled());assert(await page.locator('#take').isHidden());
   if(cap==='version')assert((await page.locator('#voiceHint').textContent()).includes('0.5.5 APK'));
   assert.equal(await page.locator('#enable').getAttribute('aria-checked'),'false');
   assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
 }
 await page.evaluate(()=>{window.compat='matched multiple';window.event='multiple x x 0';window.mockVoice='off off - ok'});
 await page.locator('#refresh').click();
 assert.match(await page.locator('#state').textContent(),/暂未确认互联设备/);
 assert(await page.locator('#enable').isDisabled());
 await simpleUI();
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
 await page.evaluate(()=>{window.compat='matched pinned';window.event='';});
 await page.locator('#refresh').click();
 await simpleUI();
 assert(!await page.locator('#enable').isDisabled());
 await page.evaluate(()=>{window.compat='matched missing';window.event='no_target x x 0';});
 await page.locator('#refresh').click();
 await simpleUI();assert(await page.locator('#enable').isDisabled());
 await page.evaluate(()=>{
   window.compat='matched auto';window.event='native_wait 1 0 2';
   window.logFixture='1797740200 guarded 1 1 2\n1797740225 le_timeout x x 0\n1797740225 partial 1 0 2\n1797740345 native_wait 1 0 2\n1797740720 renew 1 0 0\n1797740750 retry 0 0 0\n1797746787 online 1 1 0';
 });
 await page.locator('#refresh').click();
 assert.match(await page.locator('#state').textContent(),/未检测到小米服务注册/);
 assert.match(await page.locator('#recent').textContent(),/约 1 小时 49 分钟 22 秒/);
 assert.match(await page.locator('#events').textContent(),/辅助蓝牙连接超时/);
 assert.match(await page.locator('#events').textContent(),/小米服务接入超时/);
 await page.evaluate(()=>{window.logFixture='1797740225 partial 1 0 2\n'.repeat(511)+'1797746787 guarded 1 1 2';});
 await page.locator('#refresh').click();
 assert.equal(await page.locator('#events>.line').count(),512);
 assert.match(await page.locator('#recent').textContent(),/至少 1 小时 49 分钟 22 秒/);
 await page.evaluate(()=>{window.logFixture='1797740225 partial 1 0 2\n1797740230 paused x x 0\n1797746787 online 1 1 0';});
 await page.locator('#refresh').click();
 assert.match(await page.locator('#recent').textContent(),/暂无完整/);
 await page.evaluate(()=>{window.logFixture='';});
 const checkSpeech=async(state,signal,pattern)=>{
   await page.evaluate(([state,signal])=>{
     window.compat='matched auto';window.event='';window.mockVoice='on '+state+' - ok';
     window.mockSpeech='B '+signal+'\n';
   },[state,signal]);
   await page.locator('#refresh').click();
   assert(await page.locator('#speech').isVisible());
   assert.match(await page.locator('#speech').textContent(),pattern);
 };
 await checkSpeech('ready','standby',/30 秒/);
 assert.doesNotMatch(await page.locator('#voiceHint').textContent(),/待机/);
 await checkSpeech('failed','transfer',/15 秒/);
 await checkSpeech('select','transfer',/无法核实/);
 await checkSpeech('select','idle',/未接入语音/);
 await checkSpeech('routed','active',/通道已建立/);
 await checkSpeech('ready','idle',/未建立语音/);
 assert.equal(await page.locator('#speech').getAttribute('class'),'muted');
 await page.evaluate(()=>{window.mockVoice='off off - ok';});
 await page.locator('#refresh').click();
 assert(await page.locator('#speech').isHidden());
 await page.locator('#audioPanel summary').click();
 await page.waitForFunction(()=>document.getElementById('audioState').textContent==='监测中');
 assert.match(await page.locator('#audioAlert').textContent(),/输出不一致/);
 assert.match(await page.locator('#audioLines').textContent(),/扬声器 11.*蓝牙 30.*上限 150/);
 assert.match(await page.locator('#audioLines').textContent(),/语音监测.*30 秒/);
 await page.locator('#audioBoot').selectOption('previous');
 assert.match(await page.locator('#audioLines').textContent(),/蓝牙媒体输出 取消/);
 await page.locator('#audioSwitch').click();
 assert.equal(await page.locator('#audioState').textContent(),'监测已关闭');
 await page.locator('#audioSwitch').click();
 await page.locator('#audioClear').click();await page.locator('#keepAudio').click();
 assert.equal(await page.evaluate(()=>window.calls.includes('audio_clear')),false);
 await page.locator('#audioClear').click();await page.locator('#eraseAudio').click();
 assert.equal(await page.locator('#audioLines').textContent(),'暂无记录');
 assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
 await page.evaluate(()=>delete window.ksu);await page.locator('#refresh').click();
 assert(await btn('auto').isDisabled());assert.deepEqual(errors,[]);
 console.log('WebUI passed including history, observation, pause, narrow screen, no bridge.');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
