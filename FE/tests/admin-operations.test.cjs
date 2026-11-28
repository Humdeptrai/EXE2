const {test}=require('node:test'),assert=require('node:assert/strict'),path=require('node:path'),Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'),{build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'),req=Module.createRequire(path.join(root,'package.json'));
test('date editing uses latest timestamp and bulk approval requires explicit confirmation and reason',async()=>{
 const dom=new JSDOM('<div id="root"></div>',{url:'http://localhost/admin'});for(const k of ['window','document','HTMLElement','HTMLInputElement','HTMLTextAreaElement','Event','CustomEvent','localStorage'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client');let patches=[],approvals=[],saved=0;
 global.opsApi={async get(url){return {data:{result:url.includes('/payment-dates')?{consumerAt:'2026-11-28T08:00:00',providerAt:'2026-11-28T09:00:00',expectedConsumerAt:'2026-11-28T01:00:00Z',expectedProviderAt:'2026-11-28T02:00:00Z',timeZone:'Asia/Ho_Chi_Minh'}:url.includes('/date')?{orderCode:123,transactionAt:'2026-11-28T08:00:00',creditedAt:'2026-11-28T01:00:00Z',timeZone:'Asia/Ho_Chi_Minh'}:{content:[{id:'u1',cutoff:'2026-11-28T01:00:00Z',fullName:'User one',email:'one@example.test'}],totalElements:1}}};},async patch(url,data){patches.push({url,data});},async post(url,data){approvals.push({url,data});return {data:{result:{approved:1,remaining:0}}};}};
 const built=await build({stdin:{contents:`export {default as DateForm} from './src/features/management/components/AdminTopUpDateForm';export {default as ConnectionForm} from './src/features/management/components/AdminConnectionDatesForm';export {default as Bulk} from './src/features/management/components/BulkIdentityApproval';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom','react-router-dom'],define:{'import.meta.env':'{}'},loader:{'.css':'empty'},plugins:[{name:'fixture',setup(b){b.onResolve({filter:/(?:^|\/)config\/axios$/},()=>({path:'api',namespace:'fixture'}));b.onLoad({filter:/.*/,namespace:'fixture'},()=>({contents:'export default globalThis.opsApi;'}));}}]});
 const mod=new Module(path.join(root,'ops-fixture.cjs'));mod.filename=path.join(root,'ops-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);const renderer=createRoot(document.getElementById('root'));
 const change=async(el,value)=>act(async()=>{Object.getOwnPropertyDescriptor(el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value').set.call(el,value);el.dispatchEvent(new Event('input',{bubbles:true}));});
 try{
  await act(async()=>renderer.render(React.createElement(mod.exports.DateForm,{order:'123',onClose(){},onSaved(){saved++;}})));
  await change(document.querySelector('input[type=datetime-local]'),'2026-10-01T08:00');await change(document.querySelector('textarea'),'Chuyển ngày thống kê');
  await act(async()=>document.querySelector('form').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true})));
  assert.equal(saved,1);assert.equal(patches[0].data.expectedCreditedAt,'2026-11-28T01:00:00Z');assert.match(patches[0].data.transactionAt,/2026-10-01/);
  await act(async()=>renderer.render(React.createElement(mod.exports.Bulk)));
  assert.match(document.body.textContent,/User one/);await act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Chọn tất cả').click());assert.equal(approvals.length,0);await act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Duyệt 1 đã chọn').click());
  assert.equal(approvals.length,0);assert.match(document.querySelector('[role=dialog]').textContent,/các trang chưa mở/);
  const confirm=[...document.querySelectorAll('button')].find(b=>b.textContent==='Xác nhận duyệt');assert.equal(confirm.disabled,true);
  await change(document.querySelector('textarea'),'Cho phép tham gia');await act(async()=>confirm.click());
  assert.equal(approvals.length,1);assert.equal(approvals[0].data.all,true);assert.equal(approvals[0].data.reason,'Cho phép tham gia');assert.match(document.body.textContent,/Đã xác thực 1/);
  await act(async()=>renderer.render(React.createElement(mod.exports.ConnectionForm,{matchId:'m1',onClose(){},onSaved(){saved++;}})));
  await change(document.querySelector('input[aria-label="Người thuê thanh toán"]'),'2026-10-01T08:00');
  await change(document.querySelector('input[aria-label="Người nhận thanh toán"]'),'2026-10-01T09:00');
  await change(document.querySelector('textarea'),'Chỉnh ngày phí kết nối');
  await act(async()=>document.querySelector('form').dispatchEvent(new Event('submit',{bubbles:true,cancelable:true})));
  assert.equal(saved,2);assert.equal(patches[1].url,'/admin/matches/m1/payment-dates');
  assert.equal(patches[1].data.expectedConsumerAt,'2026-11-28T01:00:00Z');assert.equal(patches[1].data.expectedProviderAt,'2026-11-28T02:00:00Z');
  assert.match(patches[1].data.consumerAt,/2026-10-01T08:00/);assert.match(patches[1].data.providerAt,/2026-10-01T09:00/);assert.equal(patches[1].data.reason,'Chỉnh ngày phí kết nối');
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.opsApi;}
});
