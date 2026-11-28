window.__submenuCounts={leaf:0,cancel:0,followupCancel:0};
window.__openSubmenuProbe=()=>goMarkingMenu(600,450,[{
    text:'More',angle:90,children:[{text:'Deeper',angle:90,children:[{
        text:'Leaf',angle:90,callback:()=>{
            window.__submenuCounts.leaf++;
            goMarkingMenu(600,450,[{text:'Follow-up',angle:90,callback:()=>{}}],null,()=>window.__submenuCounts.followupCancel++);
        }
    }]}]
}],null,()=>window.__submenuCounts.cancel++);

window.__edgeMenuSelections = 0;
window.__openEdgeMenu = (x, y, event = null) => goMarkingMenu(x, y, [
    {text: 'North', angle: 180, radius: 2, callback: () => window.__edgeMenuSelections++},
    {text: 'East — a longer label on the outside ring', angle: 90, radius: 2, callback: () => window.__edgeMenuSelections++},
    {text: 'South', angle: 0, callback: () => window.__edgeMenuSelections++},
    {text: 'West', angle: 270, children: [
        {text: 'Far west', angle: 270, radius: 2, callback: () => window.__edgeMenuSelections++},
        {text: 'Far north', angle: 180, radius: 2, callback: () => window.__edgeMenuSelections++},
    ]},
], event, () => {});
window.__edgeMenuFits = () => {
    const targets = [...document.querySelectorAll('.markingButton, .markingButtonBackground')];
    return targets.length > 0 && targets.every(el => {
        const rect = el.getBoundingClientRect();
        return rect.left >= 0 && rect.top >= 0 && rect.right <= innerWidth && rect.bottom <= innerHeight;
    });
};
const edgeTrigger = document.createElement('div');
edgeTrigger.dataset.markingEdgeFixture = 'true';
edgeTrigger.style.cssText = 'position:fixed; left:0; top:0; width:16px; height:16px; z-index:21';
edgeTrigger.addEventListener('pointerdown', event => {
    window.__openEdgeMenu(event.clientX, event.clientY, event);
});
document.body.append(edgeTrigger);
return {ok:true};
