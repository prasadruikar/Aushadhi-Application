const $=s=>document.querySelector(s), main=$('main'), modal=$('dialog');
const esc=x=>String(x??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const money=n=>Number(n).toLocaleString('en-IN',{style:'currency',currency:'INR'});
const day=n=>new Date(Date.now()+19800000+n*86400000).toISOString().slice(0,10);
const date=s=>s.slice(0,10).split('-').reverse().join('/');
const sum=(rows,f)=>rows.reduce((n,x)=>n+f(x),0);
const gross=x=>Math.round(x.price*100)*x.qty/100;
const baseRate=x=>x.standardDiscount===false?0:10;
const discount=x=>Object.hasOwn(x,'discount')?(x.discount??0):Math.round(Math.round(x.price*100)*x.qty*(baseRate(x)*100+Math.round((x.extraPercent||0)*100))/10000)/100;
const amount=x=>gross(x)-discount(x);
const total=b=>sum(b.lines,amount);
const glyphs={
 stock:'M3 6l9-4 9 4v12l-9 4-9-4z M3 6l9 4 9-4 M12 10v12 M8 4l9 4',
 bill:'M5 3h14v18l-3-2-4 2-4-2-3 2z M9 8h6 M9 12h6 M9 16h3',
 summary:'M3 3v18h18 M8 16v-4 M13 16V6 M18 16V9',
 check:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0 M7 12l3 3 7-7',
 warn:'M12 3L2 21h20z M12 9v5 M12 17v.3',
 soon:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0 M12 6v6l4 2',
 expired:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0 M9 9l6 6M9 15l6-6',
 search:'M18 10a8 8 0 1 1-16 0 8 8 0 1 1 16 0 M16 16l6 6',
 exit:'M10 3H4v18h6 M10 12h12 M17 7l5 5-5 5'
};
const icon=k=>'<svg class="icon" aria-hidden="true" viewBox="0 0 24 24"><path d="'+glyphs[k]+'"/></svg>';
document.querySelectorAll('nav a').forEach(a=>a.insertAdjacentHTML('afterbegin',icon(a.hash.slice(1))));
document.querySelector('header button')?.insertAdjacentHTML('afterbegin',icon('exit'));
const todayLabel=new Intl.DateTimeFormat('en-IN',{timeZone:'Asia/Kolkata',weekday:'long',day:'numeric',month:'long',year:'numeric'}).format(new Date());
const cards=(values,interactive=false)=>'<div class="grid metrics">'+Object.entries(values).map(([k,v],i)=>{
 const tag=interactive?'button':'div';
 return '<'+tag+' class="card metric" style="--i:'+i+'"><span>'+icon(['stock','check','warn','soon','expired'][i])+'</span><div>'+k+'<strong>'+esc(v)+'</strong></div></'+tag+'>';
}).join('')+'</div>';
const table=(headers,rows)=>'<div class="scroll"><table><thead><tr>'+headers.map(x=>'<th>'+x+'</th>').join('')+'</tr></thead><tbody>'+rows.join('')+'</tbody></table></div>';
const row=(cells,index)=>'<tr'+(index==null?'':' data-index="'+index+'"')+'>'+cells.map(x=>'<td>'+x+'</td>').join('')+'</tr>';
const heading=(title,hint,action='')=>'<div class="row pageTitle"><div><span class="eyebrow">'+todayLabel+'</span><h1>'+title+'</h1><p>'+hint+'</p></div>'+action+'</div>';
let token,stock,generation=0;
async function api(url,body,method=body?'POST':'GET'){
 const res=await fetch(url,{method,headers:{'Content-Type':'application/json','X-CSRF-TOKEN':token||''},body:JSON.stringify(body)});
 if(res.redirected||res.status===403){location.href='/login.html';throw Error('Please sign in again.')}
 const data=await res.json().catch(()=>null);
 if(!res.ok)throw Error(data?.message||'Could not complete the request. Check entries and refresh before retrying.');
 return data;
}
window.onunhandledrejection=e=>alert(e.reason.message);
function popup(html){
 modal.innerHTML=html;
 if(!modal.open)modal.showModal();
 $('#close').onclick=()=>modal.close();
}
const closeBtn='<button type="button" class="light" id="close">Close</button>';
const expired=x=>x.expiry<day(0);
const saleTypes={TABLET:'Tablet',OIL_LOOSE:'Oil / loose',OIL_BOTTLE:'Oil / bottle',SYRUP_BOTTLE:'Syrup / bottle'};
const unit=x=>x.saleType==='OIL_LOOSE'?'mL':x.bottleMl?'bottle':'tablet';
const kind=x=>saleTypes[x.saleType||'TABLET']+(x.bottleMl?' / '+x.bottleMl+' mL':'');
const quantity=x=>x.qty+' '+unit(x)+(unit(x)!=='mL'&&x.qty!==1?'s':'');
const low=x=>x.qty<=10;
const soon=x=>!expired(x)&&x.expiry<=day(30);
const stockView={page:0,term:'',filter:0,sort:'nameAsc'};
const nameOrder=new Intl.Collator('en-IN',{sensitivity:'base',numeric:true});
function inventory(){
 main.innerHTML=heading('Master stock','Track batch quantities and expiry dates.','<button id="add">+ Add medicine</button>')+
 cards({'Total batches':stock.length,'Available batches':stock.filter(x=>!expired(x)&&x.qty>0).length,'Low or empty':stock.filter(low).length,'Expiring in 30 days':stock.filter(soon).length,'Expired':stock.filter(expired).length},true)+
 '<section class="card stockTable"><div class="row"><h2>Medicine inventory</h2><div class="finder"><input type="search" id="search" aria-label="Search stock" placeholder="Search name, batch or maker"><select id="filter" aria-label="Filter stock"><option>All batches</option><option>Available</option><option>Low or empty</option><option>Expiring soon</option><option>Expired</option></select><select id="stockSort" aria-label="Sort stock"><option value="nameAsc">Medicine name: A to Z</option><option value="nameDesc">Medicine name: Z to A</option><option value="expiryAsc">Expiry: earliest first</option><option value="expiryDesc">Expiry: latest first</option></select></div></div><div id="results"></div><div id="stockNav" class="pager" aria-live="polite"></div></section>';
 $('#search').value=stockView.term;
 $('#filter').selectedIndex=stockView.filter;
 $('#stockSort').value=stockView.sort;
 function list(page=0){
  Object.assign(stockView,{term:$('#search').value,filter:$('#filter').selectedIndex,sort:$('#stockSort').value});
  const byExpiry=stockView.sort.startsWith('expiry'),direction=stockView.sort.endsWith('Asc')?1:-1;
  document.querySelectorAll('button.metric').forEach((el,i)=>el.setAttribute('aria-pressed',String(i===$('#filter').selectedIndex)));
  const term=$('#search').value.toLowerCase();
  const matches=stock.filter([()=>true,x=>x.qty&&!expired(x),low,soon,expired][$('#filter').selectedIndex])
    .filter(x=>[x.name,x.batch,x.maker].join(' ').toLowerCase().includes(term.trim()))
    .sort((a,b)=>{
     const name=nameOrder.compare(a.name,b.name),expiry=a.expiry.localeCompare(b.expiry);
     return (byExpiry?direction*expiry||name:direction*name||expiry)
       ||nameOrder.compare(a.batch,b.batch)||a.id.localeCompare(b.id);
    });
  stockView.page=Math.min(page,Math.max(0,Math.ceil(matches.length/perPage)-1));
  const start=stockView.page*perPage,items=matches.slice(start,start+perPage);
  const nav=$('#stockNav');
  nav.replaceChildren();
  if(matches.length)pager(nav,matches.length,stockView.page,next=>{
   list(next);
   $('.stockTable').scrollIntoView({block:'start'});
  },'batches');
  $('#results').innerHTML=items.length?table(['Medicine','Batch','Expiry','Units','Unit price','Status'],items.map((x,i)=>row([
   '<button>'+esc(x.name)+'</button><br>'+kind(x)+(x.maker?' &middot; '+esc(x.maker):''),esc(x.batch),date(x.expiry),quantity(x),money(x.price)+' / '+unit(x),
   expired(x)?'<small class="danger">Expired</small>':!x.qty?'<small class="danger">Out of stock</small>':soon(x)?'<small class="warn">Expiring soon</small>':low(x)?'<small class="warn">Low stock</small>':'<small>In stock</small>'],i))):'<div class="blank">'+icon(stock.length?'search':'stock')+'<h2>'+(stock.length?'No matching medicines':'Add your first medicine')+'</h2><p>'+(stock.length?'Try another name or stock filter.':'Your batches, quantities and expiry dates will appear here.')+'</p><button class="light" id="emptyAction">'+(stock.length?'Clear filters':'+ Add medicine')+'</button></div>';
  for(const [column,key,label] of [[1,'name','Medicine'],[3,'expiry','Expiry']]){
   const header=$('#results th:nth-child('+column+')');
   if(!header)continue;
   const active=stockView.sort.startsWith(key);
   header.setAttribute('aria-sort',active?(direction===1?'ascending':'descending'):'none');
   header.innerHTML='<button class="sortHead">'+label+' '+(active?(direction===1?'&uarr;':'&darr;'):'&#8597;')+'</button>';
   header.firstChild.onclick=()=>{
    $('#stockSort').value=key+(active&&direction===1?'Desc':'Asc');
    list();
   };
  }
  if($('#emptyAction'))$('#emptyAction').onclick=()=>{if(!stock.length)return edit({});$('#search').value='';$('#filter').selectedIndex=0;list()};
  $('#results').onclick=e=>{const tr=e.target.closest('[data-index]');if(tr)edit(items[tr.dataset.index])};
 }
 document.querySelectorAll('button.metric').forEach((el,i)=>el.onclick=()=>{$('#filter').selectedIndex=i;list()});
 $('#search').oninput=$('#filter').onchange=$('#stockSort').onchange=()=>list();
 $('#add').onclick=()=>edit({});
 list(stockView.page);
}
function edit(x){
 const isNew=!x.id;
 const extra=[
  ['bottleMl','Bottle size (mL)','number','min="1" max="1000000"'],
  ['purchaseDate','Purchase date','date'],
  ['tabletGrams','Tablet weight (g)','number','min=".0001" step=".0001"'],
  ['purchaseGrams','Purchased weight (g)','number','min="0" step=".0001"']
 ];
 const fields=[['name','Medicine name','text','maxlength="120"'],['maker','Manufacturer','text','maxlength="120"'],['batch','Batch number','text','maxlength="60"'],['expiry','Expiry date','date'],...extra];
 const prices=[['purchaseRate','Purchase rate'],['purchaseRateGst','Purchase with GST'],['packMrp','Product MRP'],['price','Medical selling price']];
 const initial={...x,purchaseRate:x.purchaseRate??x.cost,purchaseRateGst:x.purchaseRate==null?x.cost:x.purchaseRateGst};
 popup(heading(isNew?'Add medicine':'Medicine details','Use an existing batch to receive more stock.',closeBtn)+
 '<form id="medicine"><p id="medicineError" role="alert"></p><label>Medicine type and sale unit<select name="saleType">'+Object.entries(saleTypes).map(([k,v])=>'<option value="'+k+'" '+(k===(x.saleType||"TABLET")?"selected":"")+'>'+v+'</option>').join('')+'</select></label><p id="rateHint"></p><div class="grid">'+
 fields.map(([key,title,type,attrs])=>'<label>'+title+'<input name="'+key+'" type="'+type+'" value="'+esc(x[key])+'" '+(attrs||'')+(key==='maker'||extra.some(f=>f[0]===key)?'':' required')+'></label>').join('')+
 '</div><h2>Stock movement</h2><div class="grid movement"><label>Opening stock<input id="opening" readonly value="'+(x.qty||0)+'"></label><label>Purchased stock<input name="received" type="number" min="0" max="999999999" required value="0"></label><label>Total stock<input id="balance" readonly></label></div>'+
 '<h2 id="rates"></h2><div class="grid prices">'+prices.map(([key,label])=>'<label>'+label+'<input type="number" name="'+key+'" min="0" max="99999999.99" step=".01" required value="'+esc(initial[key])+'"></label>').join('')+'</div>'+
 '<div class="row"><button>Save medicine</button>'+(isNew?'':'<button class="danger" type="button" id="remove">Delete batch</button>')+'</div></form>');
 const form=$('#medicine'),controls=form.elements;
 let matched=null;
 function balance(){
  matched=isNew&&stock.find(m=>m.name.trim().toLowerCase()===controls.namedItem('name').value.trim().toLowerCase()&&m.batch.trim().toLowerCase()===controls.batch.value.trim().toLowerCase());
  const available=matched?matched.qty:(x.qty||0);
  $('#opening').value=available;
  $('#balance').value=available+Number(controls.received.value);
  controls.received.max=999999999-available;
  if(isNew){
   $('#medicineError').textContent=matched?'This batch exists. ':'';
   if(matched){
    const open=document.createElement('button');
    open.type='button';open.className='light';open.textContent='Load existing batch';
    open.onclick=()=>{const n=controls.received.value;edit(matched);$('#medicine [name=received]').value=n;$('#medicine [name=received]').dispatchEvent(new Event('input'))};
    $('#medicineError').append(open);
   }
  }
 }
 controls.received.oninput=controls.namedItem('name').oninput=controls.batch.oninput=balance;
 balance();
 function updateUnit(){
  const type=controls.saleType.value,isBottle=type.endsWith('_BOTTLE'),u=unit({saleType:type,bottleMl:isBottle?1:null});
  for(const key of ['tabletGrams','purchaseGrams','bottleMl']){
   const field=controls[key],show=key==='bottleMl'?isBottle:type==='TABLET';
   field.disabled=!show;
   field.closest('label').hidden=!show;
   field.required=show&&key==='bottleMl';
  }
  $('#rates').textContent='Prices per '+u+' (INR)';
  $('#rateHint').textContent='Count stock in '+(isBottle?'whole bottles':u==='mL'?'whole mL':'whole tablets')+'. Purchase with GST is the unit cost for profit reporting.';
 }
 controls.saleType.onchange=updateUnit;
 updateUnit();
 form.onsubmit=async e=>{
  e.preventDefault();
  if(matched){$('#medicineError').scrollIntoView();return}
  const data=Object.fromEntries(new FormData(form));
  for(const [key,,type] of extra)data[key]=!data[key]?null:type==='number'?Number(data[key]):data[key];
  for(const key of ['received',...prices.map(p=>p[0])])data[key]=Number(data[key]);
  if(data.purchaseRateGst>data.price && !confirm('Purchase with GST exceeds the selling price per '+unit(data)+'. Save anyway?'))return;
  e.submitter.disabled=true;
  try{await api('/api/stock',{id:x.id,revision:x.revision,...data});modal.close();render()}
  catch(err){const box=$('#medicineError');box.textContent=err.message;box.scrollIntoView({block:'nearest'})}
  finally{e.submitter.disabled=false}
 };
 if(x.id)$('#remove').onclick=async()=>{if(confirm('Delete '+x.name+' batch '+x.batch+'? Past invoices will be kept.')){
  await api('/api/stock/'+x.id+'/'+x.revision,undefined,'DELETE');modal.close();render()
 }};
}
function billing(original=null){
 const id=original?.id||crypto.randomUUID();
 const old=new Map((original?.lines||[]).map(x=>[x.id,x]));
 const available=k=>stock.find(x=>x.id===k);
 const cartLine=x=>{
  const current=available(x.id),saved=old.get(x.id);
  const line={...(saved||x),max:(current?.qty||0)+(saved?.qty||0),qty:saved?.qty||1,revision:current?.revision,standardDiscount:saved?.standardDiscount??true,extraPercent:saved?.extraPercent||0};
  delete line.discount;
  return line;
 };
 const cart=(original?.lines||[]).map(cartLine);
 main.innerHTML=heading(original?'Edit invoice #'+number(original):'Patient bill',
  original?'Reduce quantities or remove returned items. Saving restores returned stock.':'Each medicine starts with 10% off.',
  original?'<button id="back" class="light">Discard changes</button>':'')+
 '<form id="order" class="card"><h2>Patient details</h2><p id="billError" role="alert"></p><div class="grid">'+
 '<label>Bill date<input type="date" name="billDate" required max="'+day(0)+'" value="'+(original?.issued.slice(0,10)||day(0))+'"></label>'+
 '<label>Patient name<input required name="patient" maxlength="120"></label><label>OPD number<input name="opd" maxlength="40"></label><label>Phone (optional)<input name="phone" type="tel" maxlength="32" placeholder="+91 98765 43210"></label><label>Payment<select name="payment"><option value="Cash">Cash</option><option value="UPI">UPI</option><option value="Card">Card</option></select></label></div><hr><h2>Medicines</h2>'+
 '<p>Uncheck 10% to remove the standard discount for a medicine. Extra % applies separately.</p><div class="row"><select aria-label="Medicine batch" id="choice"></select></div>'+
 '<div id="cart"></div><hr><div class="row total"><b id="sum"></b><button id="issue">'+(original?'Save bill changes':'Create bill')+'</button></div></form>';
 const form=$('#order'),fields=form.elements;
 if(original){
  for(const k of ['patient','opd','phone','payment'])fields[k].value=original[k]||'';
  $('#back').onclick=()=>render();
 }
 function options(){
  const choices=stock.filter(x=>(x.qty||old.has(x.id))&&x.expiry>=fields.billDate.value);
  $('#choice').innerHTML='<option value="">'+(choices.length?'Choose medicine...':'No stock available on this date')+'</option>'+choices.map((x,i)=>'<option value="'+i+'">'+esc(x.name+' / '+kind(x)+' / '+x.batch+' / '+date(x.expiry)+' / '+quantity(x)+' left / '+money(old.get(x.id)?.price??x.price)+' per '+unit(x))+'</option>').join('');
  $('#choice').onchange=e=>{
   const x=choices[e.target.value];e.target.value='';
   if(!x)return;
   const found=cart.find(y=>x.id===y.id);
   if(found)found.qty=Math.min(found.max,found.qty+1);
   else cart.push(cartLine(x));
   draw();
  };
 }
 fields.billDate.onchange=options;
 options();
 function tally(){
  const net=sum(cart,amount),change=original?net-total(original):0;
  $('#sum').textContent='Before discount '+money(sum(cart,gross))+' / Discount '+money(sum(cart,discount))+' / Total '+money(net)+(original?' / '+(change<0?'To refund ':'To collect ')+money(Math.abs(change)):'');
  $('#issue').disabled=!cart.length;
 }
 function draw(){
  $('#cart').innerHTML=cart.length?table(['Medicine / batch','Rate','Quantity','Discount options','Discount','Net amount',''],cart.map((x,i)=>row([esc(x.name+' / '+x.batch)+'<br>'+kind(x),money(x.price)+' / '+unit(x),'<input aria-label="Quantity" data-key="qty" type="number" min="1" required max="'+x.max+'" value="'+x.qty+'">','<div class="discountRow"><label class="baseDiscount"><input data-key="standardDiscount" type="checkbox" '+(x.standardDiscount?'checked':'')+'><span>10% off</span></label><label class="extraDiscount">Extra %<input aria-label="Extra discount percent" data-key="extraPercent" type="number" min="0" max="90" step=".01" value="'+x.extraPercent+'"></label></div>',money(discount(x)),money(amount(x)),'<button type="button" class="danger">Remove</button>'],i))):original?'<button type="button" class="danger" id="cancelFull">Cancel entire bill</button>':'<p>Choose a medicine to start.</p>';
  if($('#cancelFull'))$('#cancelFull').onclick=()=>confirmDeletion(original);
  tally();
 }
 $('#cart').oninput=e=>{
  const tr=e.target.closest('tr'),x=cart[tr.dataset.index];
  x[e.target.dataset.key]=e.target.type==='checkbox'?e.target.checked:Number(e.target.value);tr.cells[4].textContent=money(discount(x));tr.cells[5].textContent=money(amount(x));tally()
 };
 $('#cart').onclick=e=>{if(e.target.matches('tr button')){cart.splice(e.target.closest('tr').dataset.index,1);draw()}};
 $('#order').onsubmit=async e=>{
  e.preventDefault();if(!cart.length)return;
  const button=$('#issue'),box=$('#billError');
  const details=Object.fromEntries(new FormData(e.target));
  details.patient=details.patient.trim();
  details.opd=details.opd.trim();
  details.phone=details.phone.replace(/[\p{Zs}\p{Pd}().]/gu,'');
  box.textContent='';
  function invalid(field,message){
   box.textContent=message;
   e.target.elements.namedItem(field).focus();
  }
  if(!details.patient)return invalid('patient','Enter a patient name.');
  if(details.phone && (!/^[+]?[0-9]+$/.test(details.phone)||details.phone.length>20))
   return invalid('phone','Use up to 20 characters with digits and an optional leading +, or leave Phone blank.');
  if(cart.some(x=>x.expiry<details.billDate))return invalid('billDate','A selected batch expires before this date.');
  if(original&&!confirm('Save changes to invoice #'+number(original)+' and update stock? Any refund must be handled separately.'))return;
  button.disabled=true;
  try{
   await api(original?'/api/bills/'+id:'/api/bills',{id,...details,version:original?.version,items:cart.map(({id,qty,revision,extraPercent,standardDiscount})=>({id,qty,revision,extraPercent,standardDiscount}))},original?'PUT':'POST');
   await render();
   receipt((await api('/api/bills?id='+id))[0]);
  }catch(err){
   if(!box.isConnected)throw err;
   box.textContent=err.message;
   box.scrollIntoView({block:'nearest'});
  }finally{button.disabled=false}
 };
 draw();
}
const number=b=>b.id.slice(0,8).toUpperCase();
const timestamp=b=>date(b.issued)+' '+b.issued.slice(11,16);
async function openBillEditor(b){
 stock=await api('/api/stock');
 modal.close();
 billing(b);
 window.scrollTo(0,0);
}
function receipt(b){
 popup('<div class="receipt"><div class="row actions">'+closeBtn+'<button id="editBill">Edit / return</button><button class="danger" id="deleteBill">Delete bill</button><button id="print">Print / Save PDF</button></div><hr><div class="row"><div class="logo"><i></i>Aushadhi</div><h2>Patient invoice</h2></div><div class="row"><div>Bill to<h2>'+esc(b.patient)+'</h2>'+'OPD '+esc(b.opd||'-')+'<br>'+esc(b.phone)+'</div><div class="end"><b>#'+number(b)+'</b><br>'+timestamp(b)+' IST<br>'+esc(b.payment)+'</div></div>'+
 table(['Medicine','Batch','Expiry','Qty','Rate','Discount','Amount'],b.lines.map(x=>row([esc(x.name)+'<br>'+kind(x),esc(x.batch),date(x.expiry),quantity(x),money(x.price),money(discount(x))+' ('+(baseRate(x)+(x.extraPercent||0))+'%)',money(amount(x))])))+
 '<div class="row total"><span>Grand total</span><b>'+money(total(b))+'</b></div><p>Invoice ID '+esc(b.id)+'</p><div class="end">Authorised signature</div></div>');
 $('#editBill').onclick=()=>openBillEditor(b);
 $('#print').onclick=()=>window.print();
 $('#deleteBill').onclick=()=>confirmDeletion(b);
}
function confirmDeletion(b){
 const code=number(b);
 popup(heading('Delete invoice #'+code+'?',esc(b.patient)+' &middot; '+timestamp(b)+' &middot; '+money(total(b)),closeBtn)+
  '<p>This removes the bill from sales and restores '+b.lines.map(quantity).join(', ')+' to the original batches. Archived batches stay archived. No payment is refunded.</p>'+
  '<form id="confirmDelete"><label>Type '+code+' to confirm<input name="number" maxlength="8" autocomplete="off" required></label>'+
  '<p role="alert"></p><div class="row"><button type="button" class="light" id="cancelDelete">Keep bill</button>'+
  '<button class="danger" id="commitDelete" disabled>Delete bill and restore stock</button></div></form>');
 const form=$('#confirmDelete'),input=form.elements.namedItem('number'),button=$('#commitDelete');
 $('#cancelDelete').onclick=()=>receipt(b);
 input.oninput=()=>{button.disabled=input.value.toUpperCase()!==code};
 input.focus();
 form.onsubmit=async e=>{
  e.preventDefault();
  if(button.disabled||input.value.toUpperCase()!==code)return;
  button.disabled=input.disabled=true;
  try{
   await api('/api/bills/'+b.id,{number:input.value},'DELETE');
  }catch(err){
   form.querySelector('[role=alert]').textContent=err.message;
   input.disabled=false;
   input.value='';
   input.focus();
   return;
  }
  modal.close();
  await render();
  main.insertAdjacentHTML('afterbegin','<p role="status">Invoice #'+esc(code)+' deleted. Stock restored.</p>');
 };
}
function historyList(selector,bills){
 const root=$(selector);
 root.innerHTML=bills.length?table(['Invoice','Patient','OPD number','Date & time','Payment','Amount','Actions'],bills.map((b,i)=>row(['<button>#'+number(b)+'</button>',esc(b.patient),esc(b.opd||"-"),timestamp(b),esc(b.payment),money(total(b)),'<div class="billActions"><button class="light" data-action="edit">Edit</button><button class="danger" data-action="delete">Delete</button></div>'],i))):'<p>No bills for this period.</p>';
 root.onclick=e=>{
  const tr=e.target.closest('[data-index]');
  if(!tr)return;
  const b=bills[tr.dataset.index];
  if(e.target.dataset.action==='edit')return openBillEditor(b);
  if(e.target.dataset.action==='delete')return confirmDeletion(b);
  receipt(b);
 };
}
let range={start:day(0).slice(0,7)+'-01',end:day(0)},periodPage=0,recentPage=0;
const perPage=10;
const periodQuery=()=>new URLSearchParams({startDate:range.start,endDate:range.end}).toString();
const cost=x=>Math.round(x.cost*100)*x.qty/100;
const ratio=(n,d)=>d?(n/d*100).toFixed(1)+'%':'--';
function stats(lines){
 const before=sum(lines,gross),off=sum(lines,discount),net=before-off,cogs=sum(lines,cost);
 return {before,off,net,cogs,profit:net-cogs};
}
function pager(root,count,index,go,label='bills'){
 const pages=Math.max(1,Math.ceil(count/perPage));
 root.innerHTML='<span>'+count+' '+(count===1?(label==='batches'?'batch':'bill'):label)+' &middot; Page '+(index+1)+' of '+pages+'</span><button class="light" '+(!index?'disabled':'')+'>Previous</button><button class="light" '+(index+1>=pages?'disabled':'')+'>Next</button>';
 const [prev,next]=root.querySelectorAll('button');
 prev.onclick=()=>go(index-1);
 next.onclick=()=>go(index+1);
}
function bars(entries){
 const peak=Math.max(1,...entries.map(x=>x[1]));
 return entries.map(([label,value])=>'<div class="bar"><span>'+esc(label)+'</span><div><i style="width:'+value/peak*100+'%"></i></div><b>'+money(value)+'</b></div>').join('')||'<p>No sales for this period.</p>';
}
function setupBillSearch(){
 const form=$('#billSearch'),input=$('#findBill'),results=$('#matches'),nav=$('#matchNav');
 let timer,sequence=0;
 function search(page=0,delay=0){
  clearTimeout(timer);
  const ticket=++sequence,term=input.value.trim();
  nav.replaceChildren();
  nav.className='';
  results.onclick=null;
  results.textContent=term?'Searching...':'';
  if(!term)return;
  timer=setTimeout(async()=>{
   if(!form.isConnected)return;
   try{
    const data=await api('/api/bills/search',{term,page});
    if(ticket!==sequence||!form.isConnected)return;
    if(!data.bills.length){
     results.textContent='No matching bills. Try a shorter name or OPD number.';
     return;
    }
    historyList('#matches',data.bills);
    nav.className='pager';
    pager(nav,data.count,page,search);
   }catch(err){if(ticket===sequence)results.textContent=err.message}
  },delay);
 }
 input.oninput=()=>search(0,300);
 form.onsubmit=e=>{e.preventDefault();search()};
 form.onreset=()=>{input.value='';search();input.focus()};
}
function summary(bills,recent,count){
 const lines=bills.flatMap(b=>b.lines),groups=new Map(),daily=new Map();
 const {before,off,net,cogs,profit}=stats(lines);
 for(const x of lines){
  const key=JSON.stringify([x.name.trim().toLowerCase(),kind(x)]);
  if(!groups.has(key))groups.set(key,[]);
  groups.get(key).push(x);
 }
 for(const bill of bills){
  const d=bill.issued.slice(0,10);
  daily.set(d,(daily.get(d)||0)+total(bill));
 }
 const products=[...groups.values()].map(rows=>({...rows[0],...stats(rows),qty:sum(rows,x=>x.qty)})).sort((a,b)=>b.net-a.net);
 const issues=lines.filter(x=>cost(x)>amount(x)+0.001);
 const {start,end}=range;
 main.innerHTML=heading('Sales overview',date(start)+' &ndash; '+date(end)+' &middot; India time')+
 '<section class="card"><form id="billSearch" role="search"><label for="findBill">Find a bill across all dates</label><input type="search" id="findBill" maxlength="120" autocomplete="off" placeholder="Patient name or OPD number"><button>Search</button><button type="reset" class="light">Clear</button></form><div id="matches" aria-live="polite"></div><div id="matchNav"></div></section>'+
 '<form id="dates" class="card row"><label>Start date<input type="date" required id="start" value="'+start+'"></label><label>End date<input type="date" required id="end" value="'+end+'"></label><button type="submit">Apply dates</button><button id="exportExcel" class="download" type="submit">&darr; Export Excel</button></form>'+
 '<section class="score"><div><span>Net sales</span><strong>'+money(net)+'</strong>'+bills.length+' bills &middot; '+money(net/(bills.length||1))+' average</div><div><span>Before discount</span><strong>'+money(before)+'</strong>'+money(off)+' discounted ('+ratio(off,before)+')</div><div><span>Cost of goods sold</span><strong>'+money(cogs)+'</strong>Recorded unit cost &times; quantity</div><div class="'+(profit<0?'loss':'')+'"><span>Gross profit</span><strong>'+money(profit)+'</strong>'+ratio(profit,net)+' margin &middot; Net sales less cost</div></section>'+
 (issues.length?'<details class="review" open><summary>'+issues.length+' invoice lines sold below cost &middot; Review unit costs</summary>'+table(['Medicine','Batch','Quantity','Unit cost','Unit MRP','Net sales','Loss'],issues.map(x=>row([esc(x.name),esc(x.batch),quantity(x),money(x.cost),money(x.price),money(amount(x)),money(cost(x)-amount(x))])))+'<p>These totals use the costs saved on each invoice. Editing current stock leaves past invoices unchanged.</p></details>':'')+
 '<div class="panels"><section class="card"><h2>Daily net sales</h2><div class="trend">'+bars([...daily].reverse().map(([d,n])=>[date(d),n]))+'</div></section><section class="card"><h2>Payment breakdown</h2>'+bars(['Cash','Card','UPI'].map(p=>[p,sum(bills.filter(b=>b.payment===p),total)]))+'</section></div>'+
 '<section class="card"><div class="row"><h2>Sales by medicine</h2><input id="productSearch" type="search" placeholder="Find medicine or type" aria-label="Search medicine sales"></div><div id="products"></div></section>'+
 '<section class="card"><h2>Bills in date range</h2><div id="monthly"></div><div class="pager" id="periodNav"></div></section>'+
 '<section class="card"><h2>Recent bills</h2><p>All dates, newest first</p><div id="recent"></div><div class="pager" id="recentNav"></div></section>'+
 '<h2>Stock today</h2>'+cards({'Value at cost':money(sum(stock,cost)),'Out of stock':stock.filter(x=>!x.qty).length,'Low (1 to 10)':stock.filter(x=>low(x)&&x.qty).length,'Expiring in 30 days':stock.filter(soon).length,'Expired':stock.filter(expired).length});
 setupBillSearch();
 function filterProducts(){
  const term=$('#productSearch').value.trim().toLowerCase();
  const matches=products.filter(x=>(x.name+' '+kind(x)).toLowerCase().includes(term));
  $('#products').innerHTML=matches.length?table(['Medicine','Sold','Before discount','Discount','Net sales','Cost','Gross profit','Margin'],matches.map(x=>row([
    esc(x.name)+'<br><span class="muted">'+kind(x)+'</span>',quantity(x)+(x.bottleMl?'<br>'+x.qty*x.bottleMl+' mL':''),money(x.before),money(x.off),money(x.net),money(x.cogs),
    '<b class="'+(x.profit<0?'negative':'positive')+'">'+money(x.profit)+'</b>',ratio(x.profit,x.net)
  ]))):'<p>No matching sales.</p>';
 }
 $('#productSearch').oninput=filterProducts;
 filterProducts();
 function showPeriod(index){
  periodPage=Math.min(index,Math.max(0,Math.ceil(bills.length/perPage)-1));
  historyList('#monthly',bills.slice(periodPage*perPage,(periodPage+1)*perPage));
  pager($('#periodNav'),bills.length,periodPage,showPeriod);
 }
 showPeriod(periodPage);
 const recentNav=$('#recentNav');
 function showRecent(rows){
  historyList('#recent',rows);
  pager(recentNav,count,recentPage,async index=>{
   recentNav.querySelectorAll('button').forEach(b=>b.disabled=true);
   try{
    const result=await api('/api/bills?page='+index);
    if(recentNav.isConnected){recentPage=index;showRecent(result)}
   }finally{if(recentNav.isConnected&&recentPage!==index)showRecent(rows)}
  });
 }
 showRecent(recent);
 $('#dates').onsubmit=e=>{
  e.preventDefault();
  const start=$('#start').value,end=$('#end').value;
  if(start>end){alert('End date must be on or after start date.');return}
  range={start,end};
  if(e.submitter?.id==='exportExcel'){
   const download=document.createElement('a');
   download.href='/api/export?'+periodQuery();
   download.download='';
   download.click();
  }
  periodPage=0;render();
 };
}
async function render(){
 const version=++generation;
 const tab=['#bill','#summary'].includes(location.hash)?location.hash:'#stock';
 document.querySelectorAll('nav a').forEach(a=>{a.classList.toggle('active',a.hash===tab);a.setAttribute('aria-current',a.hash===tab?'page':'false')});
 modal.close();
 main.innerHTML='<div class="loading" role="status">Loading...</div>';
 const [data,bills,recent,count]=await Promise.all([api('/api/stock'),...(tab==='#summary'?[api('/api/bills?'+periodQuery()),api('/api/bills?page='+recentPage),api('/api/bills/count')]:[])]);
 if(version!==generation)return;
 if(tab==='#summary'&&recentPage&&recentPage*perPage>=count){recentPage--;return render()}
 stock=data;
 if(tab==='#summary')summary(bills,recent,count);
 else if(tab==='#bill')billing();
 else inventory();
}
api('/token').then(data=>{
 token=$('[name=_csrf]').value=data.token;
 window.onhashchange=render;
 return render();
});
