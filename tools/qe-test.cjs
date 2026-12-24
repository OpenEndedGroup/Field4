const assert=require('node:assert/strict')
const qe=require('../src/commonMain/resources/qe-engine.js')
const trace=[]
assert.equal(qe('∃ x: x^2 = a ∧ x > 1',n=>trace.push(n)),'(a >= 0 and a - 1 > 0)')
for(const n of trace)assert(n.parents.every(p=>p>0&&p<n.id))
const disc=trace.find(n=>n.rule==='discriminant')
const origins=n=>n.span?[n.span]:n.parents.flatMap(p=>origins(trace[p-1]))
assert.deepEqual(origins(disc),[[5,12],[0,3]])
assert.equal(qe('exists x: x^2+a*x+b=0'),'a^2 - 4*b >= 0')
for(const [sentence,value] of [
 ['forall a: exists x: x^2=a',false],['forall x: exists y: y>x',true],
 ['exists y: forall x: y>x',false],['exists x,y: x^2 + y^2 < 0',false],
 ['exists x: (x-1)^2=0 and x!=1',false],['exists x: x<0 and x^2=2',true],
 ['forall x: not (x*x<0) and (x=0 -> x^2=0)',true],
 ['exists x: x^2 > 4 and x^2 < 9',true],['exists x: (x-2)*(x-2)<=0',true],
 ['exists x: 99999999999999999999999*x=1 and x>0',true]
])assert.equal(qe(sentence),String(value),sentence)
for(const bad of ['exists x: x^3=0','exists x: x=0 garbage','forall y: y<','exists x: x=1/2'])assert.throws(()=>qe(bad))
// Compile once with symbolic parameters. Specialize its output by parsing it
// again, checking against the independent elementary discriminant criterion.
const symbolic=qe('exists x: a*x^2+b*x+c=0')
for(let a=-3;a<=3;a++)for(let b=-3;b<=3;b++)for(let c=-3;c<=3;c++){
 const instance=symbolic.replace(/\b[abc]\b/g,v=>'('+({a,b,c})[v]+')')
 assert.equal(qe(instance),String(a?b*b>=4*a*c:b!==0||c===0),instance)
}
console.log('QE trace checks passed')
