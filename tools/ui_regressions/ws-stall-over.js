const delay=ms=>new Promise(r=>setTimeout(r,ms));
const toasts=()=>[...document.querySelectorAll('.bubble')].filter(b=>/^stall-/.test(b.cat||''));
for(let i=0;i<400&&!/finished after/.test(toasts()[0]?.textContent||'');i++)await delay(50);
if(toasts().length!==1||!/finished after 2\d s/.test(toasts()[0].textContent))throw Error('Toasts: '+toasts().map(t=>t.textContent).join(' | '));
return {ok:true,...window.__wsStall,overAfterMs:Math.round(performance.now()-window.__wsStall.started),toast:toasts()[0].textContent};
