const {test}=require('node:test'), assert=require('node:assert/strict'), path=require('node:path'), Module=require('node:module');
const {JSDOM}=require(process.env.JSDOM_MODULE||'jsdom'), {build}=require(process.env.ESBUILD_MODULE||'esbuild');
const root=path.resolve(__dirname,'..'), req=Module.createRequire(path.join(root,'package.json'));
async function bundle(){
 const built=await build({stdin:{contents:`export {default as Chart} from './src/features/management/components/RevenueChart';export * from './src/features/management/components/revenueModel';`,resolveDir:root,loader:'tsx'},bundle:true,platform:'node',format:'cjs',jsx:'automatic',write:false,external:['react','react-dom'],loader:{'.css':'empty'}});
 const mod=new Module(path.join(root,'revenue-fixture.cjs'));mod.filename=path.join(root,'revenue-fixture.cjs');mod.paths=Module._nodeModulePaths(root);mod._compile(built.outputFiles[0].text,mod.filename);return mod.exports;
}
const month=()=>Array.from({length:30},(_,i)=>({date:`2026-11-${String(i+1).padStart(2,'0')}`,fees:0,refunds:0,topups:0}));
test('daily bars show 185000 while cumulative line and month total show 240000 on the same VNĐ scale',async()=>{
 const dom=new JSDOM('<div id="root"></div>');for(const k of ['window','document','HTMLElement','Event','MouseEvent','KeyboardEvent'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{Chart}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const days=month();days[25].fees=30000;days[26].fees=25000;days[27].fees=195000;days[27].refunds=10000;days[25].topups=540000;days[27].topups=40000;
 try{
  await act(async()=>renderer.render(React.createElement(Chart,{days,today:'2026-11-28'})));
  const fees=document.querySelector('[data-revenue-metric=fees]'),topups=document.querySelector('[data-revenue-metric=topups]');
  assert.ok(fees);assert.ok(topups);
  const text=id=>fees.querySelector(`[data-testid=${id}]`).textContent.replace(/\s/g,'');
  assert.match(text('chart-month-total'),/240\.000/);assert.match(text('chart-selected-daily'),/185\.000/);assert.match(text('chart-selected-cumulative'),/240\.000/);assert.match(text('chart-point-label'),/240\.000/);
  const bar=fees.querySelector('rect[data-series=daily][data-date="2026-11-28"]'),point=fees.querySelector('g[data-date="2026-11-28"] circle');
  assert.equal(Number(bar.dataset.value),185000);assert.equal(Number(point.dataset.value),240000);
  // Axis maximum is 250000: 185000 and 240000 must have different proportional heights.
  assert.ok(Math.abs(Number(bar.getAttribute('height'))-185000/250000*220)<.001);assert.ok(Math.abs(Number(point.getAttribute('cy'))-(256-240000/250000*220))<.001);
  await act(async()=>fees.querySelector('g[data-date="2026-11-26"]').dispatchEvent(new MouseEvent('click',{bubbles:true})));
  assert.match(text('chart-selected-daily'),/30\.000/);assert.match(text('chart-selected-cumulative'),/30\.000/);
  await act(async()=>fees.querySelector('g[data-date="2026-11-27"]').dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',bubbles:true})));
  assert.match(text('chart-selected-cumulative'),/55\.000/);
  assert.match(topups.querySelector('[data-testid=chart-month-total]').textContent,/580\.000/);assert.equal(topups.querySelectorAll('circle[data-series=cumulative-point]').length,28);
  assert.equal([...fees.querySelectorAll('.op-chart-days button')].find(b=>b.textContent==='29').disabled,true);
  assert.match(fees.querySelector('tfoot').textContent,/240\.000/);assert.match(topups.querySelector('tfoot').textContent,/580\.000/);
  assert.doesNotMatch(fees.querySelector('.op-day-breakdown').textContent,/Nạp vào ví/);assert.doesNotMatch(topups.querySelector('.op-day-breakdown').textContent,/Phí thuần/);
  assert.equal(document.querySelector('.op-revenue-chart-nav a:last-child').getAttribute('href'),'#'+topups.id);
 }finally{await act(async()=>renderer.unmount());dom.window.close();}
});
test('a 50000 top-up moved to November 22 plots 50000 there immediately, alongside a separately labelled zero-fee chart',async()=>{
 const dom=new JSDOM('<div id="root"></div>');for(const k of ['window','document','HTMLElement','Event','MouseEvent','KeyboardEvent'])global[k]=dom.window[k];global.IS_REACT_ACT_ENVIRONMENT=true;
 const React=req('react'),{act}=React,{createRoot}=req('react-dom/client'),{Chart}=await bundle(),renderer=createRoot(document.getElementById('root'));
 const days=month();days[25].fees=30000;days[26].fees=25000;days[27].fees=195000;days[27].refunds=10000;days[27].topups=50000;
 try{
  await act(async()=>renderer.render(React.createElement(Chart,{days,today:'2026-11-28'})));
  const panel=metric=>document.querySelector(`[data-revenue-metric=${metric}]`);
  const text=(metric,id)=>panel(metric).querySelector(`[data-testid=${id}]`).textContent.replace(/\s/g,'');
  await act(async()=>panel('fees').querySelector('g[data-date="2026-11-22"]').dispatchEvent(new MouseEvent('click',{bubbles:true})));
  assert.match(text('topups','chart-selected-daily'),/^0/);
  // Simulate refreshed analytics after the transaction is corrected from the 28th to the 22nd.
  const edited=days.map((day,i)=>({...day,topups:i===21?50000:0}));
  await act(async()=>renderer.render(React.createElement(Chart,{days:edited,today:'2026-11-28'})));
  assert.match(panel('topups').querySelector('h3').textContent,/Tiền nạp vào ví/);
  assert.match(text('topups','chart-selected-daily'),/50\.000/);assert.match(text('topups','chart-selected-cumulative'),/50\.000/);assert.match(text('topups','chart-point-label'),/50\.000/);
  const moved=panel('topups').querySelector('rect[data-series=daily][data-date="2026-11-22"]');assert.equal(Number(moved.dataset.value),50000);assert.ok(Number(moved.getAttribute('height'))>0);
  assert.equal(panel('topups').querySelector('rect[data-series=daily][data-date="2026-11-28"]').dataset.value,'0');
  assert.equal(panel('fees').querySelector('rect[data-series=daily][data-date="2026-11-22"]').dataset.value,'0');assert.match(text('fees','chart-selected-daily'),/^0/);assert.match(text('fees','chart-month-total'),/240\.000/);
  assert.match(text('topups','chart-month-total'),/50\.000/);assert.match(panel('topups').querySelector('.op-day-breakdown').textContent,/50\.000/);
  assert.match(panel('topups').querySelector('g[data-date="2026-11-22"] title').textContent,/Tiền nạp vào ví.*50\.000/);
  // The same selection drives both charts, including keyboard selection in the top-up plot.
  await act(async()=>panel('topups').querySelector('g[data-date="2026-11-28"]').dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',bubbles:true})));
  assert.match(text('fees','chart-selected-daily'),/185\.000/);assert.match(text('topups','chart-selected-daily'),/^0/);
 }finally{await act(async()=>renderer.unmount());dom.window.close();}
});
test('refund-only days, real future entries, reordered dates and empty periods keep accurate totals and finite axes',async()=>{
 const {buildRevenueSeries,revenueScale}=await bundle();
 const days=month();days[0].refunds=10000;days[2].fees=30000;days[29].fees=5000;
 const result=buildRevenueSeries([...days].reverse(),'2026-11-28');
 assert.equal(result.totalFees,25000);assert.equal(result.rows[0].netFees,-10000);assert.equal(result.rows[0].cumulativeFees,-10000);assert.equal(result.rows[28].available,false);assert.equal(result.rows[29].available,true);assert.equal(result.rows[29].cumulativeFees,25000);
 const scale=revenueScale(result.rows.flatMap(d=>[d.netFees,d.cumulativeFees]));assert.ok(scale.min<=-10000);assert.ok(scale.max>=30000);assert.ok(scale.ticks.includes(0));
 for(const values of [[],[0,0],[-10000],[-5000,5000],[1]]){const s=revenueScale(values);assert.ok(s.max>s.min);assert.ok(s.ticks.every(Number.isFinite));}
});
