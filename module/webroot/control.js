'use strict';
const $=id=>document.getElementById(id);
const base='/system/bin/sh /data/adb/modules/songyuan_relay/ctl.sh ';
const commands=Object.freeze({audio_read:base+'audio_read',audio_on:base+'audio_on',audio_off:base+'audio_off',audio_clear:base+'audio_clear',status:base+'status',refresh:base+'refresh',allow:base+'allow',refuse:base+'refuse',take:base+'take',recover:base+'recover',auto:base+'auto',watch:base+'watch',pause:base+'pause'});
const descriptions={
  guarded:['小米服务和辅助连接都在线','断开后，蓝牙系统会在 iPhone 可用时尝试回连。','ok'],
  online:['小米服务已连接','检测到小米互联服务持有低功耗蓝牙连接。','ok'],
  paused:['已暂停守护','已停止检查和自动保连。'],
  disabled:['模块已停用','启用后重启本机即可恢复。'],
  lost:['未检测到蓝牙连接','当前仅观察。请确认两机在附近，蓝牙已开启。','warn'],
  waiting:['等待 iPhone 回到附近','正在等待蓝牙系统建立低功耗连接。'],
  partial:['等待小米服务接入','蓝牙已连上，尚未确认小米互联服务接入。'],
  needs_app:['小米服务尚未接入','蓝牙已连接，正在保留连接等待小米服务接入。可在 iPhone 打开一次「小米互联服务」。','warn'],
  native_wait:['未检测到小米服务注册','蓝牙已连接，正在等待本机小米互联服务注册。请检查两台手机的互联开关。','warn'],
  renew:['小米服务接入超时','已释放本模块的辅助连接，稍后自动重试。','warn'],
  gatt_error:['辅助连接请求异常','系统报告蓝牙连接错误，稍后自动重试。','warn'],
  le_timeout:['辅助蓝牙连接超时'],le_remote:['辅助连接断开 · 对端结束'],le_local:['辅助连接断开 · 本机结束'],le_lost:['辅助蓝牙连接中断'],
  no_target:['未识别到已配对的 iPhone','请确认已完成小米互联配对，打开 iPhone 上的「小米互联服务」后复检。','warn'],
  multiple:['暂未确认互联设备','已暂停辅助连接。请检查小米互联和蓝牙配对记录后复检。','warn'],
  other_owner:['小米服务连接的设备不明确','无法确认当前连接属于这台 iPhone，暂不干预。请检查小米互联配对。','warn'],
  format:['蓝牙状态格式暂不支持','未识别到所需的低功耗蓝牙或音频状态，暂不干预。','warn'],
  service:['未检测到小米互联服务','请检查系统是否安装并支持小米互联服务。','warn'],
  changed:['已更换配对设备','请切到「只观察」并等待状态刷新，确认连接后再选「自动保连」。'],
  settings:['互联开关未就绪','请确认飞行模式已关闭，小米互联和 iPhone 通知同步已开启。','warn'],
  bt_off:['蓝牙未开启','模块不会自行打开蓝牙。'],
  busy:['暂缓调整连接','正在通话或无法确认空闲，稍后自动检查。'],
  retry:['等待自动重试','本机运行时最多等待 2 分钟再尝试辅助连接。休眠时可能延后。'],
  unknown:['无法判断连接','系统暂未提供明确的连接状态，稍后会自动复检。','warn'],
  starting:['正在启动','等待系统提供蓝牙服务。'],
  conflict:['原作者模块仍在运行','请停用 bt_auto_reconnect 并重启本机。','warn'],
  launcher:['工作进程未启动','KernelSU 未能切换到普通 shell 环境。','warn'],
  device:['暂不支持这台设备','需要小米或 REDMI 的澎湃 OS 4，Android API 33～37。','warn'],
  no_feed:['未收到运行模式','已停止辅助连接。','warn'],
  denied:['系统拒绝访问','请停用并核对系统版本，无需调整系统权限。','warn'],
  error:['服务出现异常','稍后会自动重试。','warn'],
  offline:['等待状态更新','安装后请重启。若刚开机，请解锁后稍候。']
};
const row=/^([a-z_]+) ([01x]) ([01x]) ([012])$/;
let seq=0,pending=false,current='',token='-',manual=false,noticeUntil=0;
const modes=[...document.querySelectorAll('.choice')];
function invoke(action){
  return new Promise((resolve,reject)=>{
    if(!Object.hasOwn(commands,action)||!window.ksu||typeof window.ksu.exec!=='function')return reject();
    const key='linkCallback'+(++seq);
    let timer;
    function clear(){clearTimeout(timer);delete window[key];}
    window[key]=(rc,out)=>{clear();Number(rc)===0?resolve(String(out).trim()):reject();};
    timer=setTimeout(()=>{clear();reject();},6000);
    let cmd=commands[action];
    if(action==='take'||action==='recover'){
      if(!/^[a-f0-9]{16}$/.test(token)){clear();return reject();}
      cmd+=' '+token;
    }
    try{window.ksu.exec(cmd,'{}',key);}catch(e){clear();reject(e);}
  });
}
function render(title,hint,level='idle'){
  $('panel').dataset.level=level;$('state').textContent=title;$('hint').textContent=hint;
}
function show(id,text,ok){
  $(id).textContent=text;$(id).className=ok?'ok':'off';
}
function time(stamp){
  const d=new Date(stamp*1000);
  return String(d.getMonth()+1)+'/'+d.getDate()+' '+[d.getHours(),d.getMinutes(),d.getSeconds()].map(x=>String(x).padStart(2,'0')).join(':');
}
let previousHistory=null;
function duration(seconds){
  const h=Math.floor(seconds/3600),m=Math.floor(seconds%3600/60),s=seconds%60;
  return [h&&h+' 小时',m&&m+' 分钟',s&&s+' 秒'].filter(Boolean).join(' ')||'不足 1 秒';
}
function log(lines){
  const key=lines.join('\n');
  if(previousHistory===key)return;
  const node=$('events');node.replaceChildren();
  let down=0,seen=false,partial=false,recovered='';
  const entries=[];
  for(const line of lines.slice(-512)){
    const [stamp,...fields]=line.split(' '),m=row.exec(fields.join(' '));
    if(!m||!Object.hasOwn(descriptions,m[1])||!/^\d{9,11}$/.test(stamp))continue;
    const tag=m[1],t=Number(stamp);
    let title=descriptions[tag][0];
    // Measure the whole MiLink outage, including periods with BLE only.
    if(tag.startsWith('le_')){
      // A callback can be followed by immediate recovery. It is not proof of a MiLink outage.
    }else if(m[2]==='x'){
      down=0;seen=false;recovered='';
    }else if(m[3]==='0'&&!down){
      down=t;partial=!seen;
    }else if(m[3]==='1'){
      if(down&&t>=down){
        const span=(partial?'至少 ':'约 ')+duration(t-down);
        title+=' · 恢复用时'+span;
        recovered='小米服务上次恢复用时'+span;
      }
      down=0;seen=true;
    }
    entries.push([stamp,title]);
  }
  $('recent').textContent=down?'从 '+time(down)+' 起未检测到小米服务接入':recovered||'最近记录中暂无完整断线周期';
  for(const [stamp,title] of entries.reverse()){
    const item=document.createElement('div'),when=document.createElement('span'),event=document.createElement('span');
    item.className='line';when.className='when';when.textContent=time(stamp);event.textContent=title;
    item.append(when,event);node.append(item);
  }
  if(!node.childElementCount)node.textContent='暂无记录';
  previousHistory=key;
}
const labels={
  off:'手动接力已关闭。',
  waiting:'等待小米互联和通话控制就绪。',connecting:'正在预连通话控制，请稍候。',
  ready:'通话控制已连接，待机标记已核验。iPhone 拨号接通后，等下方出现「转到本机」再选音频。',
  checking:'正在核对通话状态，请稍候。',blocked:'当前没有可转接的单路通话，请等待系统更新通话状态。',
  recover:'小米互联已接入，通话控制未连接，系统策略未确定。请在两机空闲时手动恢复。',
  recovering:'正在恢复通话连接，请留意两台手机的配对提示。',
  recover_failed:'暂未建立通话连接。若刚完成配对，请点「立即复检」，等恢复按钮再次出现后重试。若没有弹窗，请检查 iPhone 的电话同步。',
  policy_live:'通话蓝牙已连接，暂时无法核实与互联设备的对应关系。请打开小米互联服务后复检。',
  forbidden:'系统已禁止这台 iPhone 的通话连接。请检查小米互联的电话同步设置。模块不会强行开启。',
  policy_error:'系统未返回可识别的通话连接策略，已暂停接力。',
  no_gateway:'系统还未识别到 iPhone 的蓝牙通话服务。请先在小米互联服务完成电话同步。',
  not_idle:'暂时无法确认连接和通话空闲状态。请等两机空闲后再试。',
  expired:'连接状态已变化或操作已过期，本次没有发起连接。',
  sim_busy:'本机 SIM 正在通话或暂时无法确认空闲，已暂停转接。',
  incoming:'iPhone 来电由小米互联处理，请使用系统通话界面。',
  multi:'多路通话或会议通话期间暂停接力。',
  route_off:'系统暂未允许这通电话切换音频。',
  select:'可在 iPhone 的「音频」列表选择这台小米或红米，也可以点下面的按钮。本次操作将改变听筒和麦克风位置。',
  routed:'本机语音通道已建立，请确认双方能听清。',asking:'已请求转移，正在核对语音通道。',
  failed:'没有确认语音通道建立。请先用 iPhone 继续通话，并核对插件及作用域。本次不会自动重试。',
  returned:'本机语音通道已释放，本次不会自动切回。',
  standby_error:'通话控制已连接，接力待机检查未完成。约 30 秒后复查，无需重新配对。',
  error:'通话状态检查遇到异常，将自动复查。互联保活仍在运行。'
};
const notes={
  version:'未确认插件版本。请覆盖安装 0.5.5 APK，并在 LSPosed 中只勾选蓝牙后重启。',
  plugin:'没有检测到插件。请先安装 APK，在 LSPosed 中只勾选「蓝牙」并重启。',
  changed:'兼容性已变化，正在重新检查。',mode:'请先选择自动保连。',stale:'通话已变化，请重新确认。',
  sent:'已提交本次请求，请等实际语音连接建立。'
};
function notice(text){
  $('info').hidden=!text;$('info').textContent=text||'';noticeUntil=Date.now()+9500;
}
const capabilities={
  pending:['正在检测','等待守护程序启动并完成检查。'],
  matched:['插件已加载 · 两项提速可用','拨号时补查通话状态，接通后提前刷新。'],
  setup:['插件已加载 · 拨号补查可用','可在拨号时补查通话状态。接通后沿用系统刷新速度。'],
  early:['插件已加载 · 接通提速可用','拨号时沿用系统刷新速度。接通后可提前刷新通话状态。'],
  standard:['插件已加载 · 标准接力可用','本机通话接口已通过检查。使用系统原有刷新速度，实际通话效果需验证。'],
  starting_bt:['等待蓝牙进程','请确认蓝牙已开启，稍等片刻后点「立即复检」。'],
  unreadable:['仅保活 · 无法读取插件状态','无法确认当前蓝牙进程中的检测结果。请确认蓝牙已启动，再点「立即复检」。'],
  inactive:['仅保活 · 未检测到插件加载','在 LSPosed 启用 0.5.5 插件，作用域只选「蓝牙」，重启后点「立即复检」。'],
  path:['仅保活 · 未确认系统蓝牙来源','插件仅支持系统自带的蓝牙组件。'],
  classes:['仅保活 · 缺少通话类','系统蓝牙组件没有提供所需的 HFP 通话类。'],
  fields:['仅保活 · 通话字段不兼容','通话设备或接管状态字段与插件要求不符。'],
  methods:['仅保活 · 通话方法不兼容','通话列表、状态或音频事件处理方法与插件要求不符。'],
  events:['仅保活 · 蓝牙事件不兼容','系统通话事件编号与插件要求不符。'],
  hook:['仅保活 · 插件注册失败','已找到通话接口，但 LSPosed 未能注册回调。请检查框架日志。'],
  plugin:['仅保活 · 未安装插件','需要接力时，请安装同版 LSPosed 插件并重启。保活可独立使用。'],
  version:['仅保活 · 需要更新插件','请覆盖安装 0.5.5 APK，核对 LSPosed 作用域后重启。保活可独立使用。'],
  profile:['等待核验通话控制','请选择自动保连，等小米互联接入后点「立即复检」。'],
  no_proxy:['仅保活 · 通话服务未就绪','未能绑定系统蓝牙免提客户端。请确认原生通话流转可用，再点「立即复检」。'],
  bad_proxy:['仅保活 · 通话接口异常','系统未能返回有效的连接策略、设备列表或通话控制状态。'],
  proxy_denied:['仅保活 · 通话接口访问被拒','系统拒绝查询蓝牙通话控制。保活可继续使用，无需重新配对。'],
  android:['仅保活 · 系统版本不支持接力','通话插件需要 Android API 36 或 37 及匹配的蓝牙组件。'],
  device:['系统暂不支持','需要小米或 REDMI 的澎湃 OS 4。'],
  service:['缺少小米互联服务','请核对系统自带的互联功能。']
};
const stages={
  bind:'连接蓝牙通话服务',policy:'读取连接策略',state:'读取通话控制状态',precheck:'核对配对与互联状态',
  connect:'请求通话控制连接',devices:'读取通话设备',calls:'读取通话列表',idle:'核对待机条件',
  boot:'读取系统启动计数',standby:'写入待机标记',verify:'核验待机标记',
  route:'读取音频路径',permit:'核验本次接力许可',audio:'读取音频状态',transfer:'请求转接音频'
};
const causes={denied:'系统拒绝访问',api:'接口不匹配',io:'读写或校验失败',value:'返回值异常',
  exception:'执行异常',rejected:'系统未接受请求',unavailable:'服务未就绪或绑定超时'};
const speechLabels={
  idle:'待机 · 未建立语音',active:'语音通道已建立',pending:'语音连接中',
  transfer:'转接时语音连接持续 15 秒，仍未建立',standby:'待机时语音连接持续 30 秒，可能卡住',
  unconfirmed:'语音状态与系统通道不一致，待复查',unknown:'暂时无法核实',
  down:'未检测到已连接的通话控制',off:'监测已关闭'
};
function speechInfo(lines,call){
  const el=$('speech');
  el.hidden=true;
  if(!manual)return;
  const entry=lines.find(l=>l.startsWith('B '));
  let key=entry?entry.slice(2):'unknown';
  if(!Object.hasOwn(speechLabels,key))key='unknown';
  const state=call.split(' ')[2];
  // A call transition may precede the next monitor sample.
  if(key!=='off'){
    if(key==='standby'&&state!=='ready')key='unknown';
    if(key==='transfer'&&!['asking','failed'].includes(state))key='unknown';
    if(key==='active'&&!['routed','incoming','multi'].includes(state))key='unknown';
    if(key==='down'&&['ready','select','asking','routed'].includes(state))key='unknown';
    if(key==='idle'&&!['ready','select'].includes(state))key='unknown';
  }
  const warn=key==='standby'||key==='transfer';
  if(key==='standby')$('voiceHint').textContent='通话控制已连接。';
  if(key==='transfer')$('voiceHint').textContent='通话控制已连接，尚未确认音频转接。';
  el.className=warn?'warn':'muted';
  el.textContent='语音监测 · '+(key==='idle'&&state==='select'?'本机未接入语音':speechLabels[key])+(warn?'。请先用 iPhone 通话。模块不会强制重连。':'');
  el.hidden=false;
}
function diagnosis(lines){
  const el=$('diagnosis');el.hidden=true;el.textContent='';
  if(!manual)return;
  const m=/^D (\d{9,11}) ([a-z_]+) ([a-z_]+)$/.exec(lines[0]||'');
  if(!m||!Object.hasOwn(stages,m[2])||!Object.hasOwn(causes,m[3]))return;
  el.textContent='最近异常　'+time(m[1])+'　'+stages[m[2]]+' · '+causes[m[3]];
  el.hidden=false;
}
let checking=false;
function voice(line,action,compat,status){
  const fields=/^C ([a-z_]+) (auto|pinned|multiple|missing)$/.exec(compat);
  if(!fields||!Object.hasOwn(capabilities,fields[1]))throw Error();
  const [,cap,peer]=fields,matched=['matched','early','setup','standard'].includes(cap);
  const live=!['disabled','offline','device','service','conflict','launcher','denied','error','paused','settings','bt_off','starting','no_feed'].includes(status);
  const known=live&&['auto','pinned'].includes(peer);
  $('compat').textContent=capabilities[cap][0];
  $('compat').className=matched?'match':cap==='pending'?'muted':'warn';
  const parts=/^V (on|off) ([a-z_]+) (-|[a-f0-9]{16}) ([a-z_]+)$/.exec(line);
  if(!parts||!Object.hasOwn(labels,parts[2]))throw Error();
  const [,sw,state,id,reply]=parts;
  manual=matched&&sw==='on';token=manual?id:'-';
  checking=manual&&state==='checking';
  const canEnable=matched&&current==='auto'&&known&&!['format','unknown','other_owner','changed','no_target','multiple'].includes(status);
  $('enable').disabled=!manual&&!canEnable;
  $('enable').setAttribute('aria-checked',String(manual));
  $('voiceHint').textContent=!matched?capabilities[cap][1]:current!=='auto'?'仅自动保连模式可开启。':manual?labels[state]:!canEnable?'请先确认小米互联的连接状态。':capabilities[cap][1];
  $('take').hidden=!canEnable||!manual||state!=='select';$('take').disabled=$('take').hidden||token==='-'||reply==='sent';
  $('recover').hidden=!canEnable||!manual||state!=='recover'||!['online','guarded'].includes(status);
  $('recover').disabled=$('recover').hidden||token==='-'||reply==='sent';
  if(reply==='sent'&&action==='recover')notice('已提交恢复请求。这里只连接通话控制，不会切换音频。');
  else if(['error','standby_error','recover_failed','recovering','ready','routed'].includes(state)&&action==='status')notice('');
  else if(Object.hasOwn(notes,reply))notice(notes[reply]);
  else if(action==='refresh')notice('已申请重新检测，结果会自动刷新。');
  else if(action!=='status'||Date.now()>noticeUntil)notice('');
}
async function update(action='status'){
  if(pending)return;
  pending=true;$('refresh').disabled=true;$('enable').disabled=true;$('take').disabled=true;modes.forEach(b=>b.disabled=true);
  try{
    const [head,call,compat,...lines]=(await invoke(action)).split(/\r?\n/);
    const cols=head.split(' '),m=row.exec(cols.slice(1,5).join(' '));
    if(cols.length!==6||!m||!Object.hasOwn(descriptions,m[1])||!/^\d{1,11}$/.test(cols[5])||!['watch','auto','pause'].includes(cols[0]))throw new Error();
    current=cols[0];
    const [_,s,b,o,h]=m;
    if(current===action&&!['offline','disabled','conflict','launcher','error','device'].includes(s))
      render('模式已保存','通常在 6 秒内切换，以下为最近一次检测结果。');
    else render(...descriptions[s]);
    show('ble',b==='1'?'已连接':b==='0'?'未连接':'—',b==='1');
    show('owner',o==='1'?'已接入':o==='0'?'未检测到':'—',o==='1');
    show('helper',h==='2'?'已连接':h==='1'?'等待回连':'未启用',h==='2');
    $('stamp').textContent=cols[5]==='0'?'':'最近检测　'+time(cols[5]);
    const direct=lines[0]==='H direct';
    if(direct)lines.shift();
    const eventLines=lines.filter(l=>!l.startsWith('B '));
    log(eventLines);voice(call,action,compat,s);diagnosis(eventLines);speechInfo(lines,call);
    if(direct)$('compat').textContent+=' · 通话接口直检通过';
    if(['offline','disabled','denied','launcher','device','error','conflict'].includes(s)){
      $('take').disabled=true;$('enable').disabled=!manual;
    }
    modes.forEach(b=>{b.disabled=false;b.setAttribute('aria-pressed',String(b.dataset.mode===current));});
  }catch(e){
    render('无法读取模块','请从 KernelSU 模块页面打开。','warn');
    for(const id of ['ble','owner','helper'])show(id,'—',false);
    $('compat').textContent='未获取到兼容性状态';$('voiceHint').textContent='';$('take').hidden=true;
    $('recover').hidden=true;$('recover').disabled=true;token='-';
    $('speech').hidden=true;$('diagnosis').hidden=true;$('stamp').textContent='';$('enable').disabled=true;$('take').disabled=true;
  }finally{pending=false;$('refresh').disabled=false;}
}
$('refresh').onclick=()=>update(current==='pause'?'status':'refresh');
$('enable').onclick=()=>manual?update('refuse'):$('consent').showModal();
$('cancel').onclick=()=>$('consent').close();
$('agree').onclick=()=>{$('consent').close();update('allow');};
$('take').onclick=()=>update('take');
let recoveryGate='-';
$('recover').onclick=()=>{if(!pending){recoveryGate=token;$('recovery').showModal();}};
$('abortRecovery').onclick=()=>$('recovery').close();
$('tryRecovery').onclick=()=>{
  $('recovery').close();
  if(!pending&&!$('recover').disabled&&token===recoveryGate)update('recover');
  else notice('连接状态已变化，请重新确认。');
};
modes.forEach(b=>b.onclick=()=>{if(current!==b.dataset.mode)update(b.dataset.mode);});
async function poll(){
  if(!document.hidden&&!$('consent').open&&!$('recovery').open)await update();
  setTimeout(poll,checking&&!document.hidden?300:manual?1600:6000);
}
document.addEventListener('visibilitychange',()=>{if(!document.hidden)update();});
poll();

// Separate, on-demand view. Audio controls never use relay authorization tokens.
const audioLabels={
  speaker:'扬声器',bt:'蓝牙',le:'低功耗耳机',wired:'有线',other:'其他',both:'蓝牙和扬声器',multi:'多个输出','-':'未知',
  failed:'未转接',checking:'核对中',ready:'待机',routed:'已转接',select:'可转接',incoming:'来电',asking:'转接中',connecting:'连接中',
  waiting:'等待',returned:'已返回',off:'关闭',blocked:'受限',recovering:'恢复中',unknown:'未知',
  started:'播放开始',paused:'播放暂停',stopped:'播放停止',released:'播放器释放',
  mismatch:'输出不一致',fallback:'蓝牙转外放',check:'蓝牙可用时外放'
};
const audioStates={starting:'等待首次采样',ok:'监测中',paused:'守护已暂停',disabled:'模块已停用',off:'监测已关闭',stale:'采样超时',unavailable:'无法读取媒体输出'};
let audioBusy=false,audioEnabled=true,audioLogs={log:[],previous:[]};
function drawAudio(){
  let warning='';
  const out=[],label=v=>audioLabels[v]||'未知';
  for(const line of audioLogs[$('audioBoot').value].slice().reverse()){
    const [date,clock,event,v,system,player,bt,sp,vol,max,play,mute,relay]=line.split(' ');
    const stamp=date+' '+clock;
    let text='';
    if(event==='speech'&&Object.hasOwn(speechLabels,v)){
      const flag=v==='transfer'||v==='standby';
      text=(flag?'⚠ ':'')+'语音监测 · '+speechLabels[v];
      if(flag&&!warning)warning='最近需核对　'+stamp+' '+speechLabels[v];
    }else if(event==='sample'){
      if(v==='unknown')text='系统未提供媒体输出';
      else{
        if(['mismatch','fallback','check'].includes(v)){
          text='⚠ '+label(v)+'\n';
          if(!warning)warning='最近需核对　'+stamp+' '+label(v)+'。也可能是手动切换。';
        }
        text+=(play==='1'?'播放中':'未见媒体播放')+' · 系统 '+label(system)+' · 播放器 '+(play==='1'?label(player):'—');
        text+='\n扬声器 '+sp+'　蓝牙 '+vol+'　上限 '+max+(mute==='1'?' · 静音':'');
        text+='\n蓝牙媒体设备 '+({'1':'可用','0':'未列出'}[bt]||'未知')+' · 接力 '+label(relay);
      }
    }else if(event==='jump'){
      text='⚠ '+label(v)+'音量突升 '+system+' → '+player+' / '+bt;
      if(!warning)warning='最近需核对　'+stamp+' '+text;
    }else if(event==='transition'){
      text='⚠ 蓝牙输出后出现扬声器播放记录';
      if(!warning)warning='最近需核对　'+stamp+' '+text;
    }else if(event==='a2dp')text='蓝牙媒体输出 '+({off:'取消',on:'启用',change:'切换'}[v]||'变化');
    else if(event==='player')text=label(v);
    else if(event==='output')text='播放器输出更新 · '+label(v);
    else if(event==='avrcp')text='蓝牙音量指令 · '+v;
    else if(event==='request')text='媒体音量请求 · '+v;
    if(text)out.push(stamp+'　'+text);
  }
  $('audioAlert').hidden=!warning;$('audioAlert').textContent=warning;
  $('audioLines').textContent=out.join('\n\n')||'暂无记录';
  $('audioLines').scrollTop=0;
}
async function refreshAudio(action='audio_read'){
  if(audioBusy)return;
  audioBusy=true;
  $('audioSwitch').disabled=$('audioRefresh').disabled=$('audioClear').disabled=true;
  try{
    const [head,...lines]=(await invoke(action)).split('\n');
    const state=head.split(' ')[1];
    if(!head.startsWith('A ')||!Object.hasOwn(audioStates,state))throw Error();
    audioEnabled=state!=='off';
    $('audioState').textContent=audioStates[state];
    $('audioSwitch').textContent=audioEnabled?'关闭监测':'开启监测';
    $('audioSwitch').disabled=state==='disabled';
    let section='';
    audioLogs={log:[],previous:[]};
    for(const l of lines){
      if(l==='audio.log'||l==='audio.previous')section=l.slice(6);
      else if(section&&/^\d\d-\d\d [0-9:.]+ [a-z_0-9 -]+$/.test(l))audioLogs[section].push(l);
    }
    $('audioClear').disabled=!(audioLogs.log.length+audioLogs.previous.length);
    drawAudio();
  }catch(e){$('audioState').textContent='读取失败，请检查 KernelSU 和模块版本';}
  finally{audioBusy=false;$('audioRefresh').disabled=false;}
}
$('audioPanel').ontoggle=()=>{if($('audioPanel').open)refreshAudio();};
$('audioBoot').onchange=drawAudio;
$('audioRefresh').onclick=()=>refreshAudio();
$('audioSwitch').onclick=()=>refreshAudio(audioEnabled?'audio_off':'audio_on');
$('audioClear').onclick=()=>$('audioConfirm').showModal();
$('keepAudio').onclick=()=>$('audioConfirm').close();
$('eraseAudio').onclick=()=>{$('audioConfirm').close();refreshAudio('audio_clear');};
