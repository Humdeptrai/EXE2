const {test}=require('node:test'),assert=require('node:assert/strict'),path=require('node:path'),Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'),{build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'),req=Module.createRequire(path.join(root,'package.json'));
test('ledger role filters reach server and successful credits display as ordinary user topups',async()=>{
 const dom=new JSDOM('<div id="root"></div>',{url:'http://localhost/admin/ledger'});
 for(const k of ['window','document','HTMLElement','HTMLInputElement','HTMLSelectElement','Event','CustomEvent','localStorage'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom');let requests=[];
 const entry={id:'e1',ownerName:'User A',kind:'TOPUP',description:'Nạp tiền thành công #123',amount:10000,balanceAfter:10000,occurredAt:'2026-11-10T01:00:00Z'};
 const order={orderCode:123,amount:10000,status:'PAID',createdAt:entry.occurredAt,creditedAt:entry.occurredAt};
 const page=content=>({content,totalElements:content.length,page:0,size:10,totalPages:1,last:true,first:true});
 global.walletTopupApi={async get(url,config){requests.push({url,params:config?.params});let result;
  if(url==='/wallet')result={balance:10000,minTopUp:1000,maxTopUp:1000000,topUpEnabled:false};
  else if(url==='/wallet/topups')result=page([order]);else if(url==='/wallet/entries')result=page([entry]);else result=page([entry]);
  return {data:{result}};
 }};
 const built=await build({stdin:{contents:`export {default as Management} from './src/features/management/pages/ManagementPage';export {default as Wallet} from './src/features/payment/pages/WalletPage';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom','react-router-dom'],define:{'import.meta.env':'{}'},loader:{'.css':'empty'},plugins:[{name:'fixture',setup(b){b.onResolve({filter:/(?:^|\/)config\/axios$/},()=>({path:'api',namespace:'fixture'}));b.onLoad({filter:/.*/,namespace:'fixture'},()=>({contents:'export default globalThis.walletTopupApi;'}));}}]});
 const mod=new Module(path.join(root,'wallet-topup-fixture.cjs'));mod.filename=path.join(root,'wallet-topup-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);const renderer=createRoot(document.getElementById('root'));
 const settle=()=>act(async()=>new Promise(r=>setTimeout(r,50)));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(mod.exports.Management,{panel:'ledger'}))));await settle();
  const filter=[...document.querySelectorAll('select')].find(s=>[...s.options].some(o=>o.value==='CONSUMER'));
  assert.ok(filter);assert.equal([...filter.options].find(o=>o.value==='CONSUMER').textContent,'Người thuê');assert.equal([...filter.options].find(o=>o.value==='PROVIDER').textContent,'Người nhận');assert.equal([...filter.options].some(o=>o.value==='ADMIN_CREDIT'),false);
  for(const role of ['CONSUMER','PROVIDER']){
   await act(async()=>{filter.value=role;filter.dispatchEvent(new Event('change',{bubbles:true}));});await settle();
   assert.equal(requests.filter(r=>r.url==='/admin/ledger').at(-1).params.state,role);
  }
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(mod.exports.Wallet))));await settle();
  assert.match(document.body.textContent,/Nạp thành công/);assert.match(document.body.textContent,/Nạp tiền thành công #123/);assert.doesNotMatch(document.body.textContent,/ADMIN cộng/);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.walletTopupApi;}
});
