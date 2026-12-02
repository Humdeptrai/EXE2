const {test}=require('node:test'),assert=require('node:assert/strict'),path=require('node:path'),Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'),{build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'),req=Module.createRequire(path.join(root,'package.json'));
async function bundle(){
 const built=await build({stdin:{contents:`export {default as Bulk} from './src/features/management/components/BulkIdentityApproval';export {default as Page} from './src/features/management/pages/IdentityReviewPage';export {AuthContext} from './src/context/AuthContext';export {default as PrivateFields} from './src/features/identity/components/IdentityPrivateFields';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom','react-router-dom'],define:{'import.meta.env':'{}'},loader:{'.css':'empty'},plugins:[{name:'fixture',setup(b){b.onResolve({filter:/(?:^|\/)config\/axios$/},()=>({path:'api',namespace:'fixture'}));b.onLoad({filter:/.*/,namespace:'fixture'},()=>({contents:'export default globalThis.selectionApi;'}));}}]});
 const mod=new Module(path.join(root,'selection-fixture.cjs'));mod.filename=path.join(root,'selection-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);return mod.exports;
}
function setup(){const dom=new JSDOM('<div id="root"></div>',{url:'http://localhost/admin/identities'});for(const k of ['window','document','HTMLElement','HTMLInputElement','HTMLTextAreaElement','Event','CustomEvent','localStorage'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;return dom;}
test('select all never approves immediately; exclusions survive pages and every approval batch uses the same snapshot',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client');
 const cutoff='2026-11-29T01:00:00Z',calls=[],gets=[];let completed=0,refreshed=0;
 const accounts=Array.from({length:12},(_,i)=>({id:'u'+i,fullName:'User '+i,email:`user${i}@example.test`,cutoff}));
 global.selectionApi={async get(url,{params}){gets.push(params);const records=completed===2?accounts.filter(a=>['u2','u11'].includes(a.id)):accounts;return {data:{result:{content:records.slice(params.page*10,params.page*10+10),totalElements:records.length}}};},async post(url,data){calls.push({url,data});completed++;return {data:{result:{approved:5,remaining:completed===1?5:0}}};}};
 const {Bulk}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const click=text=>act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent===text).click());
 const check=name=>document.querySelector(`input[aria-label="Chọn ${name}"]`);
 try{
  await act(async()=>renderer.render(React.createElement(Bulk,{onApproved(){refreshed++;}})));
  await click('Chọn tất cả');assert.equal(calls.length,0);assert.equal(check('User 2').checked,true);
  await act(async()=>check('User 2').click());await click('Trang sau');assert.equal(check('User 11').checked,true);
  await act(async()=>check('User 11').click());await click('Trang trước');assert.equal(check('User 2').checked,false);assert.equal(check('User 1').checked,true);
  assert.match(document.body.textContent,/trừ 2 tài khoản/);await click('Duyệt 10 đã chọn');assert.equal(calls.length,0);assert.match(document.querySelector('[role=dialog]').textContent,/loại trừ 2/);
  assert.equal([...document.querySelectorAll('button')].find(b=>b.textContent==='Xác nhận duyệt').disabled,true);
  await act(async()=>{const el=document.querySelector('textarea');Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(el,'Đã kiểm tra và phê duyệt');el.dispatchEvent(new Event('input',{bubbles:true}));});
  await click('Xác nhận duyệt');assert.equal(calls.length,2);
  for(const call of calls){assert.equal(call.url,'/admin/identities/approve-selection');assert.equal(call.data.all,true);assert.equal(call.data.cutoff,cutoff);assert.deepEqual(new Set(call.data.excludedUserIds),new Set(['u2','u11']));}
  assert.ok(gets.filter(g=>g.cutoff).every(g=>g.cutoff===cutoff));assert.equal(refreshed,1);assert.match(document.querySelector('.hf-user-notice-success').textContent,/Đã xác thực 10/);
  assert.ok(check('User 2'));assert.ok(check('User 11'));assert.equal(check('User 2').checked,false);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});
test('an admin-approved account without evidence is shown verified and opens approval details without fetching missing images',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom'),requests=[];
 global.selectionApi={async get(url){requests.push(url);return {data:{result:{content:url==='/staff/identity-accounts'?[{userId:'approved-no-evidence',accountName:'Admin Approved User',status:'VERIFIED',reason:'ADMIN đã duyệt xác thực tài khoản.',adminApproved:true,hasDossier:false}]:[],page:0,size:10,totalElements:url==='/staff/identity-accounts'?1:0,totalPages:1,last:true,first:true}}};}};
 const {Page,AuthContext}=await bundle(),renderer=createRoot(document.getElementById('root'));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(AuthContext.Provider,{value:{user:{id:'admin',role:'ADMIN'}}},React.createElement(Page)))));
  await act(async()=>new Promise(r=>setTimeout(r,40)));
  const row=[...document.querySelectorAll('tbody tr')].find(r=>r.textContent.includes('Admin Approved User'));assert.ok(row);assert.match(row.textContent,/Đã xác thực/);assert.match(row.textContent,/Xem CCCD/);
  await act(async()=>[...row.querySelectorAll('button')].find(b=>b.textContent==='Xem thông tin duyệt').click());assert.match(document.querySelector('[role=dialog]').textContent,/ADMIN phê duyệt/);
  assert.equal(requests.some(url=>url.includes('/images/')||url.includes('/admin/identities/approved-no-evidence')),false);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});
test('a partial batch failure remains visible after refreshing the pending list and still refreshes approved accounts',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client');let posts=0,refreshed=0;
 global.selectionApi={async get(){return {data:{result:{content:[{id:'remaining',fullName:'Remaining user',email:'remaining@example.test',cutoff:'2026-11-29T01:00:00Z'}],totalElements:2}}};},async post(){posts++;if(posts===2)throw new Error('offline');return {data:{result:{approved:1,remaining:1}}};}};
 const {Bulk}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const click=text=>act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent===text).click());
 try{
  await act(async()=>renderer.render(React.createElement(Bulk,{onApproved(){refreshed++;}})));await click('Chọn tất cả');await click('Duyệt 2 đã chọn');
  await act(async()=>{const el=document.querySelector('textarea');Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(el,'Đã kiểm tra');el.dispatchEvent(new Event('input',{bubbles:true}));});
  await click('Xác nhận duyệt');assert.equal(posts,2);assert.equal(refreshed,1);assert.match(document.querySelector('[role=alert]').textContent,/Đã duyệt 1 tài khoản/);assert.ok(document.querySelector('[role=dialog]'));assert.equal(document.querySelector('.hf-user-notice-success'),null);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});
test('all 99 accounts are listed through the full-account endpoint, with unsubmitted accounts distinct from admin-approved ones',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom'),requests=[];
 const records=Array.from({length:99},(_,i)=>({userId:'account-'+i,accountName:'Account '+i,status:i===98?'NOT_SUBMITTED':'VERIFIED',reason:i===98?'Chưa gửi hồ sơ':'ADMIN đã duyệt xác thực tài khoản.',adminApproved:i<98,hasDossier:false}));
 global.selectionApi={async get(url){requests.push(url);const content=url==='/staff/identity-accounts'?records:[];return {data:{result:{content,page:0,size:100,totalElements:content.length,totalPages:1,last:true,first:true}}};}};
 const {Page,AuthContext}=await bundle(),renderer=createRoot(document.getElementById('root'));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,{initialEntries:['/admin/identities?size=100']},React.createElement(AuthContext.Provider,{value:{user:{id:'admin',role:'ADMIN'}}},React.createElement(Page)))));
  await act(async()=>new Promise(r=>setTimeout(r,40)));
  const table=[...document.querySelectorAll('table')].find(t=>t.textContent.includes('Account 98'));
  assert.ok(table);assert.equal(table.querySelectorAll('tbody tr').length,99);assert.equal([...table.querySelectorAll('tbody tr')].filter(r=>r.textContent.includes('Đã xác thực')).length,98);
  assert.match([...table.querySelectorAll('tbody tr')].at(-1).textContent,/Chưa gửi/);assert.match(table.closest('.op-table-card').textContent,/99 kết quả/);
  assert.ok(requests.includes('/staff/identity-accounts'));assert.equal(requests.includes('/staff/identities'),false);assert.equal(table.querySelectorAll('tbody tr:last-child button').length,0);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});

test('bulk duplicate warning pauses approval until admin acknowledges this evidence snapshot',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),calls=[];
 const warning={userId:'new-account',accountName:'New Account',email:'new@example.test',incomplete:false,message:'Trùng số CCCD và nghi trùng khuôn mặt với tài khoản khác.',token:'current-evidence',conflicts:[{userId:'old-account',accountName:'Old Account',email:'old@example.test',kind:'DOCUMENT',similarity:null},{userId:'old-account',accountName:'Old Account',email:'old@example.test',kind:'FACE',similarity:.91}]};
 global.selectionApi={async get(){return {data:{result:{content:[{id:'new-account',fullName:'New Account',email:'new@example.test',cutoff:'2026-12-02T00:00:00Z'}],totalElements:1}}};},async post(url,data){calls.push({url,data});return {data:{result:calls.length===1?{approved:0,remaining:1,warnings:[warning]}:{approved:1,remaining:0,warnings:[]}}};}};
 const {Bulk}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const click=text=>act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent===text).click());
 try{
  await act(async()=>renderer.render(React.createElement(Bulk)));await act(async()=>document.querySelector('input[aria-label="Chọn New Account"]').click());await click('Duyệt 1 đã chọn');
  await act(async()=>{const el=document.querySelector('textarea');Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set.call(el,'Đã đối chiếu');el.dispatchEvent(new Event('input',{bubbles:true}));});
  await click('Xác nhận duyệt');assert.equal(calls.length,1);assert.deepEqual(calls[0].data.warningTokens,{});
  const dialog=document.querySelector('[role=dialog]');assert.match(dialog.textContent,/Trùng số CCCD/);assert.match(dialog.textContent,/Nghi trùng khuôn mặt/);assert.match(dialog.textContent,/Old Account/);assert.match(dialog.textContent,/old@example.test/);
  assert.equal([...dialog.querySelectorAll('button')].find(b=>b.textContent==='Xác nhận duyệt').disabled,true);assert.equal(document.querySelector('.hf-user-notice-success'),null);
  await act(async()=>dialog.querySelector('input[type=checkbox]').click());await click('Xác nhận duyệt');assert.equal(calls.length,2);assert.deepEqual(calls[1].data.warningTokens,{'new-account':'current-evidence'});assert.match(document.querySelector('.hf-user-notice-success').textContent,/Đã xác thực 1/);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});

test('single dossier shows related name and email and cannot approve until warning is acknowledged',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom'),calls=[];
 const check={userId:'subject',accountName:'New Account',email:'new@example.test',incomplete:false,message:'Trùng số CCCD với tài khoản khác.',token:'dossier-snapshot',conflicts:[{userId:'old',accountName:'Old Account',email:'old@example.test',kind:'DOCUMENT',similarity:null}]};
 global.selectionApi={async get(url){if(url.includes('/images/'))return new Promise(()=>{});if(url.endsWith('/approval-check'))return {data:{result:check}};if(url==='/admin/identities/subject')return {data:{result:{verification:{userId:'subject',status:'REVIEW_REQUIRED',reason:'Trùng CCCD',submittedAt:'2026-12-02T00:00:00Z'},fullName:'New Account',version:5,selfiePresent:true,pending:true}}};return {data:{result:{content:url==='/staff/identity-accounts'?[{userId:'subject',accountName:'New Account',status:'REVIEW_REQUIRED',hasDossier:true}]:[],totalElements:1,page:0,size:10,totalPages:1,last:true}}};},async post(url,data){calls.push({url,data});return {data:{result:{}}};}};
 const {Page,AuthContext}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const click=text=>act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent===text).click());
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(AuthContext.Provider,{value:{user:{id:'admin',role:'ADMIN'}}},React.createElement(Page)))));await act(async()=>new Promise(r=>setTimeout(r,30)));await click('Xem CCCD & khuôn mặt');
  const dialog=document.querySelector('[role=dialog]');assert.match(dialog.textContent,/Old Account/);assert.match(dialog.textContent,/old@example.test/);
  await act(async()=>{for(const [el,val] of [[dialog.querySelector('section:last-child input'),'New Account'],[dialog.querySelector('section:last-child textarea'),'Đã kiểm tra ảnh']]){Object.getOwnPropertyDescriptor(el.tagName==='INPUT'?HTMLInputElement.prototype:HTMLTextAreaElement.prototype,'value').set.call(el,val);el.dispatchEvent(new Event('input',{bubbles:true}));}});
  const approve=[...dialog.querySelectorAll('button')].find(b=>b.textContent.includes('Tôi đã kiểm tra hồ sơ'));assert.equal(approve.disabled,true);assert.equal(calls.length,0);
  await act(async()=>dialog.querySelector('input[type=checkbox]').click());assert.equal(approve.disabled,false);await act(async()=>approve.click());assert.equal(calls.length,1);assert.equal(calls[0].data.warningToken,'dossier-snapshot');
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});

test('admin opens four clearly marked demo images for an approved account without a real dossier and can zoom them',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom'),requests=[];
 dom.window.HTMLDialogElement.prototype.showModal=function(){this.setAttribute('open','');};dom.window.HTMLDialogElement.prototype.close=function(){this.removeAttribute('open');};
 const fields=['face','selfie','front','back','fullName','documentNumber'];
 global.selectionApi={async get(url){requests.push(url);if(url.includes('/images/'))return {data:new Blob(['<svg xmlns="http://www.w3.org/2000/svg"><text>DEMO</text></svg>'],{type:'image/svg+xml'})};
  if(url==='/admin/identities/approved-demo')return {data:{result:{verification:{userId:'approved-demo',status:'VERIFIED',reason:'ADMIN đã duyệt'},fullName:'ADMIN APPROVED USER',documentNumber:'DEMO-ACCOUNT',pending:false,version:0,selfiePresent:false,activeVerified:false,demoFields:fields}}};
  return {data:{result:{content:url==='/staff/identity-accounts'?[{userId:'approved-demo',accountName:'Admin Approved User',status:'VERIFIED',adminApproved:true,hasDossier:false}]:[],page:0,size:10,totalElements:url==='/staff/identity-accounts'?1:0,totalPages:1,last:true,first:true}}};}};
 const {Page,AuthContext}=await bundle(),renderer=createRoot(document.getElementById('root'));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(AuthContext.Provider,{value:{user:{id:'admin',role:'ADMIN'}}},React.createElement(Page)))));await act(async()=>new Promise(r=>setTimeout(r,40)));
  await act(async()=>[...document.querySelectorAll('button')].find(b=>b.textContent==='Xem CCCD & khuôn mặt').click());
  const dialog=document.querySelector('[role=dialog]');assert.match(dialog.textContent,/dữ liệu DEMO/);assert.match(dialog.textContent,/DEMO-ACCOUNT/);assert.equal(dialog.querySelectorAll('figure img').length,4);assert.equal(requests.filter(url=>url.includes('/images/')).length,4);
  assert.equal(dialog.querySelectorAll('figure figcaption').length,4);for(const label of dialog.querySelectorAll('figcaption'))assert.match(label.textContent,/Ảnh minh hoạ DEMO/);
  assert.equal(requests.some(url=>url.endsWith('/approval-check')),false);
  await act(async()=>dialog.querySelector('[aria-label="Xem ảnh face"]').click());assert.ok(document.querySelector('dialog[open] .hf-identity-viewer-stage img'));
  await act(async()=>document.querySelector('[aria-label="Phóng to"]').click());assert.equal(document.querySelector('dialog select').value,'1.25');
  await act(async()=>document.querySelector('[aria-label="Đóng ảnh"]').click());assert.equal(document.querySelector('dialog[open]'),null);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;}
});

test('user profile displays four demo previews, sample name and code without claiming biometric verification',async()=>{
 const dom=setup(),React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{MemoryRouter}=req('react-router-dom');
 global.IntersectionObserver=class{constructor(callback){this.callback=callback;}observe(){queueMicrotask(()=>this.callback([{isIntersecting:true}]));}disconnect(){}};
 localStorage.setItem('accessToken','synthetic-token');localStorage.setItem('authSessionId','synthetic-session');
 global.selectionApi={async get(){return {data:new Blob(['<svg xmlns="http://www.w3.org/2000/svg"><text>DEMO</text></svg>'],{type:'image/svg+xml'})};}};
 const state={verification:{userId:'demo-user',status:'VERIFIED'},documentFullName:'NGUYEN VAN DEMO',documentNumber:'DEMO-USER-001',demoFields:['face','selfie','front','back','fullName','documentNumber'],faceUrl:'/identity/me/images/face',selfieUrl:'/identity/me/images/selfie',frontUrl:'/identity/me/images/front',backUrl:'/identity/me/images/back',selfieUploaded:false,selfieVerified:false,documentConfirmed:false,imageRevision:'demo-v1'};
 const {PrivateFields}=await bundle(),renderer=createRoot(document.getElementById('root'));
 try{
  await act(async()=>renderer.render(React.createElement(MemoryRouter,null,React.createElement(PrivateFields,{state}))));
  assert.equal(document.querySelectorAll('img').length,4);assert.equal(document.getElementById('private-document-name').value,'NGUYEN VAN DEMO');assert.equal(document.getElementById('private-document-number').value,'DEMO-USER-001');
  assert.match(document.body.textContent,/dữ liệu DEMO/);assert.match(document.body.textContent,/Không phải số CCCD/);assert.doesNotMatch(document.body.textContent,/✓ Đã xác nhận/);assert.match(document.querySelector('a[href="/face-comparison"]').textContent,/Bổ sung hồ sơ xác minh thật/);assert.equal([...document.querySelectorAll('button')].some(b=>b.textContent==='Chụp lại selfie'),false);
 }finally{await act(async()=>renderer.unmount());dom.window.close();delete global.selectionApi;delete global.IntersectionObserver;}
});
