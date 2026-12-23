// An action hangs. The page says so once, later changes go through, and a running box still stops.
const {send}=await import('./afield.mjs');
const delay=ms=>new Promise(r=>setTimeout(r,ms));
const wait=async(f,message,ms=8000)=>{const end=performance.now()+ms;while(performance.now()<end){const v=f();if(v)return v;await delay(50);}throw Error(message);};
const box=name=>[...document.querySelectorAll('.box')].find(b=>b.name===name);
const act=(id,...boxes)=>send('perform-action',{uid_currentSelection:boxes.map(b=>b.uid),uid_action:id});
const toasts=()=>[...document.querySelectorAll('.bubble')].filter(b=>/^stall-/.test(b.cat||''));
const ticks=()=>Number(document.querySelector('.stall-tick')?.textContent||0);
window.setAutoDisplayEditor(false);
const [sketch,one,two,gone,looper]=['Sketch','One','Two','Gone','Looper'].map(n=>box(n)||(()=>{throw Error('Missing box '+n);})());
const code=`var n = 0\nanimate { if (n++ % 10 == 0) display("tick", "<b class='stall-tick'>$n</b>") }`;
send('launch-all',{uid:looper.uid,type:'code',line:0,code,singleLine:false});
// A first compile, with an edit and a change to the document sent behind it, is slow and not a stall.
send('set-rect',{uid:looper.uid,property:'frame',value:{x:560,y:262,w:160,h:60}});
act('-connect',sketch,looper);
await wait(()=>ticks()>20,'The looping box never ran',30000);
// Neither is a run that takes longer than Field waits for a handler.
send('execute-fragment',{uid:two.uid,type:'fragment',line:0,code:'Thread.sleep(11500)',singleLine:true});
await delay(200);
act('-connect',one,looper);
send('set-rect',{uid:one.uid,property:'frame',value:{x:320,y:82,w:160,h:60}});
await delay(13500);
if(toasts().length)throw Error('A slow compile or a long run was called a stall: '+toasts()[0].textContent);
const ran=ticks();await wait(()=>ticks()>ran+20,'The looping box did not go on after the long run');

const started=performance.now();
act('tidy',sketch);
await delay(4000);
if(toasts().length)throw Error('Nothing was waiting, and a toast appeared');
act('-connect',one,two);
act('-delete-box',gone);
// The stop waits for no action, so it works before Field has given up on the one that hangs.
send('stop-box',{uid:looper.uid});
await delay(1000);const at=ticks();await delay(1000);
if(ticks()!==at)throw Error('The box was still running after its stop');
const toast=await wait(()=>toasts()[0],'No toast for the action that hangs',12000);
const noticed=performance.now()-started;
if(!/Action 'Tidy the sketch' on 'Sketch' has been running since/.test(toast.textContent))throw Error('Toast: '+toast.textContent);
await wait(()=>document.querySelector(`path[data-connection-from="${one.uid}"][data-connection-to="${two.uid}"]`),'The connection waited for the action that hangs');
// The page takes a deleted box off its canvas by itself; the server's own notification says that it has done it.
await wait(()=>[...document.querySelectorAll('.bubble')].some(t=>/^Deleted 1 box/.test(t.textContent)),'The deletion waited for the action that hangs');
const through=performance.now()-started;
if(through>16000)throw Error('Later changes took '+through+' ms');
act('-disconnect',one,two);
await wait(()=>!document.querySelector(`path[data-connection-from="${one.uid}"][data-connection-to="${two.uid}"]`),'A change sent after the toast did not go through',3000);
act('-connect',one,two);
// Later notifications do not push out one about something still going on.
for(let i=0;i<5;i++)window.notify('Later notification '+i,'later-'+i);
await delay(700);
if(toasts().length!==1)throw Error(toasts().length+' toasts for one stall');
const seen=toasts()[0],at2=seen.getBoundingClientRect();
if(Number(getComputedStyle(seen).opacity)<0.7||at2.left<0||at2.top<0||at2.right>innerWidth||at2.bottom>innerHeight)throw Error('The toast is out of sight');
window.__wsStall={started,noticed,through};
return {ok:true,noticedAfterMs:Math.round(noticed),throughAfterMs:Math.round(through),noToastForSlowRun:true,toast:toast.textContent};
