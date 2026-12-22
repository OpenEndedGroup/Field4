const box = [...document.querySelectorAll('.box')].find(b => b.name === 'ChatIncremental');
const shown = () => box.querySelector('.ai-chat-messages')?.textContent || '';
for (let i = 0; i < 100 && !shown().includes('three'); i++) await new Promise(r => setTimeout(r, 50));
if (!shown().includes('One two 😀 three')) throw new Error(`the server's changes did not reach the panel: ${shown().slice(-200)}`);
if (box.querySelector('.ai-chat-replying')) throw new Error('a finished reply is still marked as running');
return {ok: true};
