'use strict';
const $=id=>document.getElementById(id);
const base='/system/bin/sh /data/adb/modules/songyuan_relay/ctl.sh ';
const commands=Object.freeze({status:base+'status',refresh:base+'refresh',allow:base+'allow',refuse:base+'refuse',take:base+'take',auto:base+'auto',watch:base+'watch',pause:base+'pause'});
const descriptions={
  guarded:['小米服务和辅助连接都在线','断开后，蓝牙系统会在 iPhone 可用时尝试回连。','ok'],
  online:['小米服务已连接','红米检测到小米互联服务持有低功耗蓝牙连接。','ok'],
  paused:['已暂停守护','已停止检查和自动保连。'],
  disabled:['模块已停用','启用后重启红米即可恢复。'],
  lost:['未检测到蓝牙连接','当前仅观察。请确认两机在附近，蓝牙已开启。','warn'],
  waiting:['等待 iPhone 回到附近','正在等待蓝牙系统建立低功耗连接。'],
  partial:['等待小米服务接入','蓝牙已连上，尚未确认小米互联服务接入。'],
  needs_app:['请打开小米互联服务','低功耗蓝牙已连上，但未看到小米接入。请在 iPhone 上打开一次应用。','warn'],
  no_target:['没有唯一匹配的 iPhone','请核对蓝牙配对名称是否为 iPhone 17 Pro Max。','warn'],
  changed:['已更换配对设备','已释放之前的辅助连接，稍后会重新检查。'],
  settings:['互联开关未就绪','请确认飞行模式已关闭，小米互联和 iPhone 通知同步已开启。','warn'],
  bt_off:['蓝牙未开启','模块不会自行打开蓝牙。'],
  busy:['暂缓调整连接','正在通话或无法确认空闲，稍后自动检查。'],
  retry:['稍后再试','已释放辅助连接，等待系统恢复。'],
  unknown:['无法判断连接','系统状态不完整或多个设备同时使用小米服务，暂不干预。','warn'],
  starting:['正在启动','等待系统提供蓝牙服务。'],
  conflict:['原作者模块仍在运行','请停用 bt_auto_reconnect 并重启红米。','warn'],
  launcher:['工作进程未启动','KernelSU 未能切换到普通 shell 环境。','warn'],
  device:['暂不支持这台设备','仅适用于 songyuan 的 Android 17。','warn'],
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
    if(action==='take'){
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
function log(lines){
  const node=$('events');node.replaceChildren();
  let down=0,recovered=0;
  for(const line of lines){
    const [stamp,...fields]=line.split(' '),m=row.exec(fields.join(' '));
    if(!m||!/^\d{9,11}$/.test(stamp)) continue;
    if(m[2]==='x'){down=0;continue;}
    if(m[2]==='0'&&!down)down=Number(stamp);
    if(down&&m[2]==='1'&&m[3]==='1'){recovered=Number(stamp)-down;down=0;}
  }
  $('recent').textContent=down?'低功耗连接从 '+time(down)+' 起中断':recovered>0?'上次检测到断开至小米服务重新接入约 '+recovered+' 秒':'最近记录中暂无完整断线周期';
  for(const line of lines.slice(-32).reverse()){
    const [stamp,...fields]=line.split(' '),m=row.exec(fields.join(' '));
    if(!m||!Object.hasOwn(descriptions,m[1])||!/^\d{9,11}$/.test(stamp))continue;
    const item=document.createElement('div'),when=document.createElement('span'),event=document.createElement('span');
    item.className='line';when.className='when';when.textContent=time(stamp);event.textContent=descriptions[m[1]][0];
    item.append(when,event);node.append(item);
  }
  if(!node.childElementCount)node.textContent='暂无记录';
}
const labels={
  off:'需单独启用 LSPosed 插件。默认关闭，正常保连不受影响。',
  waiting:'等待小米互联和通话控制就绪。',connecting:'正在预连通话控制，请稍候。',
  ready:'通话控制已连接。iPhone 拨号接通后，等下方出现「本次转到红米」再选音频。',
  checking:'正在核对通话状态，请稍候。',blocked:'设备或通话条件不符合，已跳过。本机 SIM 通话时不切换。',
  select:'可在 iPhone 的「音频」列表选择红米，也可以点下面的按钮。本次操作将改变听筒和麦克风位置。',
  routed:'红米语音通道已建立，请确认双方能听清。',asking:'已请求转移，正在核对语音通道。',
  failed:'没有确认语音通道建立。请先用 iPhone 继续通话，并核对插件及作用域。本次不会自动重试。',
  returned:'红米语音通道已释放，本次不会自动切回。',
  error:'通话组件暂不可用，连接守护继续工作。'
};
const notes={
  version:'未确认插件版本。请覆盖安装 0.3.3 APK，并在 LSPosed 中只勾选蓝牙后重启。',
  plugin:'没有检测到插件。请先安装 APK，在 LSPosed 中只勾选「蓝牙」并重启。',
  firmware:'当前系统并非已核对的版本，手动接力不可用。',mode:'请先选择自动保连。',stale:'通话已变化，请重新确认。',
  sent:'已提交本次请求，请等实际语音连接建立。'
};
function notice(text){
  $('info').hidden=!text;$('info').textContent=text||'';noticeUntil=Date.now()+9500;
}
let checking=false;
function voice(line,action){
  const parts=/^V (on|off) ([a-z_]+) (-|[a-f0-9]{16}) ([a-z_]+)$/.exec(line);
  if(!parts||!Object.hasOwn(labels,parts[2]))throw Error();
  const [,sw,state,id,reply]=parts;
  manual=sw==='on';token=id;
  checking=manual&&state==='checking';
  $('enable').disabled=current!=='auto'&&!manual;
  $('enable').setAttribute('aria-checked',String(manual));
  $('voiceHint').textContent=current!=='auto'?'仅自动保连模式可开启。':labels[manual?state:'off'];
  $('take').hidden=!manual||state!=='select';$('take').disabled=$('take').hidden||token==='-'||reply==='sent';
  if(Object.hasOwn(notes,reply))notice(notes[reply]);
  else if(action==='refresh')notice('已申请重新检测，结果会自动刷新。');
  else if(action!=='status'||Date.now()>noticeUntil)notice('');
}
async function update(action='status'){
  if(pending)return;
  pending=true;$('refresh').disabled=true;$('enable').disabled=true;$('take').disabled=true;modes.forEach(b=>b.disabled=true);
  try{
    const [head,call,...lines]=(await invoke(action)).split(/\r?\n/);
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
    log(lines);voice(call,action);
    if(['offline','disabled','denied','launcher','device','error','conflict'].includes(s)){
      $('take').disabled=true;$('enable').disabled=!manual;
    }
    modes.forEach(b=>{b.disabled=false;b.setAttribute('aria-pressed',String(b.dataset.mode===current));});
  }catch(e){
    render('无法读取模块','请从 KernelSU 模块页面打开。','warn');
    for(const id of ['ble','owner','helper'])show(id,'—',false);
    $('stamp').textContent='';$('enable').disabled=true;$('take').disabled=true;
  }finally{pending=false;$('refresh').disabled=false;}
}
$('refresh').onclick=()=>update(current==='pause'?'status':'refresh');
$('enable').onclick=()=>manual?update('refuse'):$('consent').showModal();
$('cancel').onclick=()=>$('consent').close();
$('agree').onclick=()=>{$('consent').close();update('allow');};
$('take').onclick=()=>update('take');
modes.forEach(b=>b.onclick=()=>{if(current!==b.dataset.mode)update(b.dataset.mode);});
async function poll(){
  if(!document.hidden&&!$('consent').open)await update();
  setTimeout(poll,checking&&!document.hidden?300:manual?1600:6000);
}
document.addEventListener('visibilitychange',()=>{if(!document.hidden)update();});
poll();
