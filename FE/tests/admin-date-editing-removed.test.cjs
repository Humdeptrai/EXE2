const {test}=require('node:test'),assert=require('node:assert/strict'),path=require('node:path'),Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'),{build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'),req=Module.createRequire(path.join(root,'package.json'));
test('management lists and detail drawers have no date editors and audit filters omit retired events',async()=>{
 const dom=new JSDOM('<div id="root"></div>',{url:'http://localhost/admin'});for(const k of ['window','document','HTMLElement','HTMLInputElement','Event','CustomEvent','localStorage'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom');
 global.removedDatesApi={async get(){return {data:{result:{content:[{id:'m1',orderCode:123,title:'Synthetic matching',ownerName:'Synthetic user',consumerName:'Consumer',providerName:'Provider',status:'PAID',paymentStatus:'PAID',consumerPaymentStatus:'PAID',providerPaymentStatus:'PAID',kind:'CONNECTION_FEE',amount:-10000,occurredAt:'2026-11-28T01:00:00Z',createdAt:'2026-11-28T01:00:00Z',action:'ADMIN_WALLET_CREDIT',actorName:'Admin',actorEmail:'admin@example.test'}],page:0,size:10,totalElements:1,totalPages:1,last:true,first:true}}};}};
 const built=await build({stdin:{contents:`export {default as Page} from './src/features/management/pages/ManagementPage';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom','react-router-dom'],define:{'import.meta.env':'{}'},loader:{'.css':'empty'},plugins:[{name:'fixture',setup(b){b.onResolve({filter:/(?:^|\/)config\/axios$/},()=>({path:'api',namespace:'fixture'}));b.onLoad({filter:/.*/,namespace:'fixture'},()=>({contents:'export default globalThis.removedDatesApi;'}));}}]});
 const mod=new Module(path.join(root,'removed-dates-fixture.cjs'));mod.filename=path.join(root,'removed-dates-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);const renderer=createRoot(document.getElementById('root'));
 const noDateControls=()=>{assert.equal(document.querySelector('input[type=datetime-local]'),null);assert.equal([...document.querySelectorAll('button')].some(b=>/Chỉnh ngày|Chỉnh lịch/.test(b.textContent)),false);};
 try{
  for(const panel of ['matches','topups','ledger','audit']){
   await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(mod.exports.Page,{key:panel,panel}))));await act(async()=>new Promise(r=>setTimeout(r,40)));
   assert.equal(document.querySelectorAll('tbody tr').length,1);noDateControls();
   if(panel==='matches')assert.ok([...document.querySelectorAll('button')].some(b=>b.textContent==='Hoàn phí'));
   if(panel==='audit')for(const event of ['TOPUP_DATE_CHANGE','CONNECTION_DATE_CHANGE','LEDGER_DATE_CHANGE','MATCH_SCHEDULE_CHANGE'])assert.equal([...document.querySelectorAll('option')].some(o=>o.value===event),false);
   await act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Chi tiết').click());assert.ok(document.querySelector('[role=dialog]'));noDateControls();
  }
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.removedDatesApi;}
});
