// Exact virtual substitution over R. Pure JS, shared by Web Worker and Node tests.
'use strict'
function eliminate(source, emit = () => {}) {
  let serial=0, work=0, chars=0
  const fail=m=>{throw Error(m)}
  function record(rule,text,parents=[],span=null) {
    if(serial>=3000 || (chars+=text.length)>900000) fail('Trace budget reached. Reduce the sentence.')
    const id=++serial
    emit({id,rule,text,parents:[...new Set(parents.filter(Boolean))],span})
    return id
  }
  // Canonical sparse polynomials. A monomial key is a sorted multiset of names.
  const constP=n=>n?new Map([['',BigInt(n)]]):new Map()
  const zero=constP(0),one=constP(1),neg=p=>mul(constP(-1),p)
  function put(p,k,v) {
    if(v) p.set(k,v); else p.delete(k)
    if(p.size>500 || k.length>1000 || v.toString(2).length>4096) fail('Polynomial budget reached')
  }
  function add(...ps) {
    const r=new Map()
    for(const p of ps) for(const [k,v] of p) put(r,k,(r.get(k)||0n)+v)
    return r
  }
  function mul(...ps) {
    return ps.reduce((a,b)=>{
      const r=new Map()
      for(const [i,u] of a) for(const [j,v] of b) {
        if(++work>500000) fail('Product budget reached')
        const k=i&&j?(i+' '+j).split(' ').sort().join(' '):i||j
        put(r,k,(r.get(k)||0n)+u*v)
      }
      return r
    })
  }
  const sq=p=>mul(p,p)
  function show(p) {
    return [...p].sort(([a],[b])=>b.split(' ').length-a.split(' ').length||Number(!a)-Number(!b)||a.localeCompare(b))
      .map(([k,v],i)=>{
        const vars=k?k.split(' '):[],m=[...new Set(vars)].map(x=>{
          const n=vars.filter(y=>y===x).length
          return x+(n>1?'^'+n:'')
        }).join('*')
        const a=v<0n?-v:v
        return (v<0n?(i?' - ':'-'):i?' + ':'')+(m?(a===1n?'':a+'*')+m:String(a))
      }).join('')||'0'
  }
  const flip={'=':'!=','!=':'=','>':'<=','<=':'>','<':'>=','>=':'<'}
  const rev={'=':'=','!=':'!=','>':'<','<=':'>=','<':'>','>=':'<='}
  const T={s:'true'},F={s:'false'}
  const truth=a=>a.s==='true'||a.s==='false'
  function atom(p,op) {
    if(p.size===Number(p.has(''))) {
      const v=p.get('')||0n
      return ({'=':v===0n,'!=':v!==0n,'>':v>0n,'<':v<0n,'>=':v>=0n,'<=':v<=0n})[op]?T:F
    }
    let g=0n
    for(let n of p.values()){if(n<0n)n=-n;while(n)[g,n]=[n,g%n]}
    if(g>1n)p=new Map([...p].map(([k,v])=>[k,v/g]))
    if(show(p).startsWith('-')) {p=neg(p);op=rev[op]}
    return {p,op,s:show(p)+' '+op+' 0'}
  }
  function join(op,items) {
    const and=op==='and',args=[],keys=new Set()
    for(const a of items.flatMap(x=>x.args&&x.op===op?x.args:[x])) {
      if(truth(a)){if((a.s==='true')!==and)return and?F:T;continue}
      if(keys.has(a.s))continue
      if(a.p&&keys.has(show(a.p)+' '+flip[a.op]+' 0'))return and?F:T
      keys.add(a.s);args.push(a)
    }
    if(args.length<2)return args[0]||(and?T:F)
    const s='('+args.map(a=>a.s).join(' '+op+' ')+')'
    if(s.length>32000)fail('Formula budget reached')
    return {op,args,s}
  }
  const all=(...a)=>join('and',a),any=(...a)=>join('or',a)
  function not(a) {
    return a.p?atom(a.p,flip[a.op]):a.args?join(a.op==='and'?'or':'and',a.args.map(not)):a.s==='true'?F:T
  }
  const mark=(a,id)=>({...a,id})
  if(source.length>2048)fail('Maximum input length is 2048')
  const tokens=[...source.matchAll(/[A-Za-z_]\w*|\d+|>=|<=|!=|==|->|\S/g)]
  let i=0
  const aliases={'∃':'exists','∀':'forall','∧':'and','∨':'or','¬':'not','≥':'>=','≤':'<=','≠':'!=','==':'=','→':'->','−':'-'}
  const value=t=>Object.hasOwn(aliases,t)?aliases[t]:t
  const peek=()=>value(tokens[i]?.[0]),pos=()=>tokens[i]?.index??source.length
  const end=()=>tokens[i-1].index+tokens[i-1][0].length
  function take(x) {
    if(peek()!==x) fail('Expected '+x+' at column '+(pos()+1))
    i++;return x
  }
  const name=s=>!!s&&/^[a-zA-Z_]\w*$/.test(s)&&!['exists','forall','and','or','not','true','false'].includes(s)
  function poly(min=0) {
    let t=peek(),p
    if(t==='-'||t==='+'){i++;p=poly(3);if(t==='-')p=neg(p)}
    else if(t==='('){i++;p=poly();take(')')}
    else if(name(t)){i++;p=new Map([[t,1n]])}
    else if(t&&/^\d+$/.test(t)){i++;p=constP(BigInt(t))}
    else fail('Expected polynomial at column '+(pos()+1))
    while(true){
      t=peek()
      const prec=t==='^'?4:t==='*'?2:t==='+'||t==='-'?1:-1
      if(prec<min)break
      i++
      if(t==='^'){
        const d=peek()
        if(!d||!/^\d+$/.test(d)||+d>32)fail('Use integer powers 0 through 32')
        i++;let r=one;for(let j=0;j<+d;j++)r=mul(r,p)
        p=r;if(peek()==='^')fail('Parenthesize nested powers')
      }else{
        const q=poly(prec+1)
        p=t==='*'?mul(p,q):add(p,t==='-'?neg(q):q)
      }
    }
    return p
  }
  // Prenex prefix, then a Boolean expression with polynomial comparisons.
  const qs=[]
  while(['exists','forall'].includes(peek())){
    let start=pos();const q=peek();i++
    do{
      if(!name(peek()))fail('Expected a variable at column '+(pos()+1))
      const x=peek();i++
      if(qs.some(a=>a.x===x))fail('Use distinct bound names')
      qs.push({x,q,id:record('bind',q+' '+x,[],[start,end()])})
      if(peek()!==',')break
      i++;start=pos()
    }while(true)
    take(':')
  }
  function parse(min=0){
    const start=pos()
    let a
    if(peek()==='not'){
      i++;const arg=parse(4),r=not(arg)
      a=mark(r,record('not',r.s,[arg.id],[start,start+tokens.find(t=>t.index===start)[0].length]))
    }else if(['true','false'].includes(peek())){
      const r=peek()==='true'?T:F;i++;a=mark(r,record('literal',r.s,[],[start,end()]))
    }else{
      let group=false
      if(peek()==='('){
        let j=i,level=0
        do{const t=tokens[j++]?.[0];if(!t)fail('Missing )');level+=(t==='(')-(t===')')}while(level)
        const t=value(tokens[j]?.[0]);group=!['+','-','*','^'].includes(t)&&!Object.hasOwn(flip,t)
      }
      if(group){i++;a=parse();take(')')}
      else{
        const p=poly(),op=peek()
        if(!Object.hasOwn(flip,op))fail('Expected a comparison at column '+(pos()+1))
        i++;const r=atom(add(p,neg(poly())),op)
        a=mark(r,record('normalize',r.s,[],[start,end()]))
      }
    }
    while(true){
      const op=peek(),prec=op==='->'?1:op==='or'?2:op==='and'?3:-1
      if(prec<min)break
      const left=pos();i++;const right=end(),b=parse(prec+(op==='->'?0:1))
      const r=op==='->'?any(not(a),b):join(op,[a,b])
      a=mark(r,record(op,r.s,[a.id,b.id],[left,right]))
    }
    return a
  }
  let body=parse()
  if(i!==tokens.length)fail('Unexpected token at column '+(pos()+1))
  // Compare U + V sqrt(D) under D >= 0. Squaring is guarded by signs.
  function radical(U,V,D,op){
    if(!V.size||!D.size)return atom(U,op)
    const diff=add(sq(U),neg(mul(sq(V),D)))
    const eq=all(atom(diff,'='),atom(mul(U,V),'<='))
    if(op==='='||op==='!=')return op==='='?eq:not(eq)
    if(op==='<'||op==='>='){U=neg(U);V=neg(V)}
    const gt=any(all(atom(U,'>'),any(atom(V,'>='),atom(diff,'>'))),
                 all(atom(V,'>'),atom(diff,'<')))
    return op==='>'||op==='<'?gt:not(gt)
  }
  for(const {x,q,id:bind} of qs.reverse()){
    const parts=new Map(),sites=[{id:record('left tail',x+' → −∞',[bind]),guard:T}]
    function collect(a,origin){
      origin=a.id||origin
      if(a.args){a.args.forEach(b=>collect(b,origin));return}
      if(!a.p||parts.has(a))return
      const coeff=[new Map(),new Map(),new Map()]
      for(const [k,v] of a.p){
        const names=k?k.split(' '):[],rest=names.filter(y=>y!==x)
        const d=names.length-rest.length
        if(d>2)fail('Degree '+d+' in '+x+' exceeds quadratic substitution at #'+origin)
        coeff[d].set(rest.join(' '),v)
      }
      const [C,B,A]=coeff
      const id=record('collect '+x,'A = '+show(A)+' · B = '+show(B)+' · C = '+show(C),[origin,bind])
      parts.set(a,{A,B,C,id})
      function root(N,S,D,H,guard,label,parent){
        if(guard.s==='false')return
        const rid=record('root',x+' = '+label+'  if  '+guard.s,[id,parent])
        sites.push({N,S,D,H,guard,id:rid},{N,S,D,H,guard,eps:true,id:record('right interval',label+' + ε',[rid])})
      }
      if(A.size){
        const D=add(sq(B),neg(mul(constP(4),A,C)))
        const did=record('discriminant','Δ = '+show(D),[id])
        for(const sign of [1,-1])root(neg(B),constP(sign),D,mul(constP(2),A),
          all(atom(A,'!='),atom(D,'>=')),'(−('+show(B)+') '+(sign>0?'+':'−')+' √('+show(D)+')) / (2*('+show(A)+'))',did)
      }
      if(B.size)root(neg(C),zero,zero,B,all(atom(A,'='),atom(B,'!=')),'−('+show(C)+') / ('+show(B)+')',id)
    }
    collect(body,body.id)
    const cases=[]
    for(const site of sites){
      function visit(a){
        if(a.args){
          const children=a.args.map(visit),r=join(a.op,children)
          return mark(r,record('reduce '+a.op,r.s,children.map(v=>v.id)))
        }
        if(!a.p)return a
        const {A,B,C,id}=parts.get(a),{N,S,H,D}=site
        function test(op){
          // H² times p(root) and p'(root), so signs survive negative denominators.
          const U=add(mul(A,add(sq(N),mul(sq(S),D))),mul(B,N,H),mul(C,sq(H)))
          const V=mul(S,add(mul(constP(2),A,N),mul(B,H)))
          const value=o=>radical(U,V,D,o)
          if(!site.eps)return value(op)
          const slope=o=>radical(add(mul(constP(2),A,N,H),mul(B,sq(H))),mul(constP(2),A,S,H),D,o)
          return first(value,slope,op)
        }
        function first(f,g,op){
          return any(all(f('!='),f(op)),all(f('='),any(all(g('!='),g(op)),all(g('='),atom(A,op)))))
        }
        const r=H?test(a.op):any(all(atom(A,'!='),atom(A,a.op)),all(atom(A,'='),
          any(all(atom(B,'!='),atom(neg(B),a.op)),all(atom(B,'='),atom(C,a.op)))))
        return mark(r,record('substitute',r.s,[id,site.id]))
      }
      const v=visit(body)
      const r=q==='exists'?all(site.guard,v):any(not(site.guard),v)
      cases.push(mark(r,record('guard',r.s,[site.id,v.id,body.id])))
    }
    const result=join(q==='exists'?'or':'and',cases)
    body=mark(result,record('eliminate '+x,result.s,[bind,body.id,...cases.map(v=>v.id)]))
  }
  return body.s
}
if(typeof module!=='undefined') module.exports=eliminate
else self.onmessage=({data})=>{
  try{
    const result=eliminate(data,node=>self.postMessage({node}))
    self.postMessage({result})
  }catch(e){self.postMessage({error:e.message})}
}
