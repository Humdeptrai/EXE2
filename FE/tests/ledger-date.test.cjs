const {test}=require('node:test'),assert=require('node:assert/strict'),path=require('node:path'),Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'),{build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'),req=Module.createRequire(path.join(root,'package.json'));
test('ledger rows open a date editor, prevent duplicate submits, reload the table and preserve conflict details for retry',async()=>{
 const dom=new JSDOM('<div id="root"></div>',{url:'http://localhost/admin/ledger'});for(const k of ['window','document','HTMLElement','HTMLInputElement','HTMLTextAreaElement','Event','CustomEvent','localStorage'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom');
 let patches=[],release,fail=false,lists=0;
 const old='2026-11-28T01:00:00Z';let occurredAt=old;
 global.ledgerApi={async get(url){if(url.endsWith('/date'))return {data:{result:{kind:'CONNECTION_FEE',amount:-10000,transactionAt:'2026-11-28T08:00:00',expectedOccurredAt:occurredAt,originalOccurredAt:null,timeZone:'Asia/Ho_Chi_Minh'}}};lists++;return {data:{result:{content:['CONNECTION_FEE','TOPUP','REFUND','ADMIN_CREDIT'].map((kind,i)=>({id:`e${i}`,kind,ownerName:'User fixture',amount:10000,balanceAfter:70000,occurredAt})),totalElements:4,totalPages:1,size:10,page:0,last:true,first:true}}};},async patch(url,data){patches.push({url,data});if(fail)throw {isAxiosError:true,response:{status:409,data:{code:40990,message:'Dữ liệu bị xung đột với trạng thái hiện tại'}}};await new Promise(r=>{release=r;});occurredAt='2026-10-01T01:00:00Z';}};
 const built=await build({stdin:{contents:`export {default as Page} from './src/features/management/pages/ManagementPage';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom','react-router-dom'],define:{'import.meta.env':'{}'},loader:{'.css':'empty'},plugins:[{name:'fixture',setup(b){b.onResolve({filter:/(?:^|\/)config\/axios$/},()=>({path:'api',namespace:'fixture'}));b.onLoad({filter:/.*/,namespace:'fixture'},()=>({contents:'export default globalThis.ledgerApi;'}));}}]});
 const mod=new Module(path.join(root,'ledger-fixture.cjs'));mod.filename=path.join(root,'ledger-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);const renderer=createRoot(document.getElementById('root'));
 const settle=()=>act(async()=>new Promise(r=>setTimeout(r,65)));
 const change=(el,value)=>act(async()=>{Object.getOwnPropertyDescriptor(el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value').set.call(el,value);el.dispatchEvent(new Event('input',{bubbles:true}));});
 const edit=()=>act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Chỉnh ngày giờ').click());
 const submit=()=>document.querySelector('[role=dialog] form').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(mod.exports.Page,{panel:'ledger'}))));await settle();
  assert.equal([...document.querySelectorAll('button')].filter(b=>b.textContent==='Chỉnh ngày giờ').length,4);
  await edit();assert.match(document.querySelector('[role=dialog]').textContent,/Chỉnh ngày giờ giao dịch ví/);
  await change(document.querySelector('input[type=datetime-local]'),'2026-10-01T08:00');await change(document.querySelector('textarea'),'Chỉnh ngày thống kê');
  await act(async()=>{submit();submit();});assert.equal(patches.length,1);assert.equal(patches[0].url,'/admin/ledger/e0/date');assert.equal(patches[0].data.expectedOccurredAt,old);assert.match(patches[0].data.transactionAt,/2026-10-01/);
  assert.equal(document.querySelector('fieldset').disabled,true);
  await act(async()=>release());await settle();assert.equal(document.querySelector('[role=dialog]'),null);assert.ok(lists>=2);assert.match(document.querySelector('.op-notice[role=status]').textContent,/Đã cập nhật ngày giao dịch/);
  fail=true;await edit();await change(document.querySelector('textarea'),'Sửa lại');await act(async()=>submit());
  assert.match(document.querySelector('[role=alert]').textContent,/Thông tin đã thay đổi|tải lại/);assert.ok(document.querySelector('[role=dialog]'));assert.equal(document.querySelector('textarea').value,'Sửa lại');
  await act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Tải lại ngày mới nhất').click());assert.equal(document.querySelector('[role=alert]'),null);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.ledgerApi;}
});
