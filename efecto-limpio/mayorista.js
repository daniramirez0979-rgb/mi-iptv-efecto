/* Efecto Limpio · módulo mayorista exclusivo de Administración */
  // Registro mayorista independiente: precios del catálogo y comisión cero.
(function () {
  'use strict';
  const BUCKET = 'wholesale-catalog';
  const CATALOG_URL = './catalogo-mayorista.html';
  const fmt = value => new Intl.NumberFormat('es-AR', {style:'currency',currency:'ARS',maximumFractionDigits:0}).format(Number(value||0));
  const safe = value => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const palette = color => /^#[0-9a-f]{6}$/i.test(String(color||'')) ? color : '#087db5';
  function setActive() {
    document.querySelectorAll('#nav [data-tab]').forEach(b => b.classList.toggle('on', b.dataset.tab === 'wholesale'));
  }
  async function loadItems() {
    const {data,error}=await db.from('wholesale_catalog_items').select('*').order('sort_order',{ascending:true}).order('name',{ascending:true});
    if(error) throw error;
    return data || [];
  }
  function itemCard(p) {
    const photoFrame = 'height:190px;background:linear-gradient(145deg,#f7fbff,#e8f3f9);border:1px solid #e1ebf1;border-radius:12px;display:grid;place-items:center;overflow:hidden';
    const isFive=String(p.presentation||'').toLowerCase().includes('5 litros');
    const isDocena=String(p.presentation||'').toLowerCase()==='docena';
    const canMock='<div style="position:relative;width:'+(isFive?'88px':'132px')+';height:'+(isFive?'116px':'158px')+';border:5px solid #d7e3ea;border-radius:20px 20px 15px 15px;background:linear-gradient(90deg,#ffffff 0%,#f8fbfd 38%,#dce8ee 100%);box-shadow:inset -9px 0 12px #55708020,0 8px 16px #315a7330"><div style="position:absolute;top:-15px;left:34%;width:32%;height:15px;border:5px solid #d7e3ea;border-bottom:0;border-radius:9px 9px 0 0"></div><div style="position:absolute;left:3px;right:3px;bottom:3px;top:'+(isFive?'25px':'34px')+'px;background:'+safe(palette(p.color))+';opacity:.78;border-radius:9px 9px 8px 8px"></div><div style="position:absolute;left:7px;right:7px;top:'+(isFive?'44px':'63px')+';min-height:'+(isFive?'34px':'43px')+';padding:4px 2px;background:#fff;border:2px solid #d7eaf4;border-radius:6px;display:grid;place-items:center;text-align:center;color:#075985;font-size:'+(isFive?'8px':'10px')+';font-weight:950;line-height:1.1"><span style="font-size:'+(isFive?'7px':'9px')+';letter-spacing:.4px">EFECTO LIMPIO</span>'+safe(p.name)+'</div><div style="position:absolute;top:-12px;right:9px;width:18px;height:12px;border-radius:3px;background:#075985"></div></div>';
    const image=p.image_url ? '<div style="'+photoFrame+'"><img src="'+safe(p.image_url)+'" alt="" style="width:100%;height:100%;object-fit:contain"></div>' :
      '<div style="'+photoFrame+'">'+(isDocena?'<div style="text-align:center;color:#59788c;padding:12px"><div style="font-size:30px">＋</div><b style="font-size:12px">Foto pendiente</b><small style="display:block">Subila desde Administración</small></div>':canMock)+'</div>';
    return '<article style="display:flex;flex-direction:column;gap:10px;padding:14px;border:1px solid #d9e6ee;border-radius:16px;background:#fff;box-shadow:0 5px 18px #173a5210;min-width:0">'+
      image+'<div style="flex:1;min-width:0"><b style="font-size:16px;color:#123e5a">'+safe(p.name)+'</b><div class="muted" style="font-weight:800;text-transform:uppercase;margin-top:3px">'+safe(p.presentation)+'</div><div style="font-size:23px;font-weight:950;color:#075985;background:#eaf6fc;border:1px solid #cce6f3;border-radius:10px;text-align:center;padding:8px;margin-top:8px">'+fmt(p.price)+'</div><div style="display:flex;align-items:center;gap:6px;margin-top:7px"><span style="width:13px;height:13px;border-radius:50%;background:'+safe(palette(p.color))+';border:1px solid #789"></span><small class="muted">'+(p.active?'Visible en catálogo':'Oculto del catálogo')+'</small></div></div>'+
      '<div style="display:flex;gap:6px;flex-wrap:wrap"><button type="button" data-edit="'+safe(p.id)+'">Editar foto / datos</button><button type="button" class="secondary" data-toggle="'+safe(p.id)+'">'+(p.active?'Ocultar':'Mostrar')+'</button><button type="button" class="danger" data-delete="'+safe(p.id)+'">Eliminar</button></div></article>';
  }
  function editor(item) {
    const editing=!!item;
    const p=item||{name:'',presentation:'20 litros',price:'',color:'#087db5',description:'Venta a granel · No incluye envase',image_url:'',active:true,sort_order:0};
    const wrap=document.createElement('div');
    wrap.id='wholesaleEditor';
    wrap.style.cssText='position:fixed;inset:0;z-index:100000;background:#062e4dcc;display:grid;place-items:center;padding:14px;overflow:auto';
    wrap.innerHTML='<section style="width:min(620px,100%);max-height:95vh;overflow:auto;background:#fff;border-radius:18px;padding:18px;box-shadow:0 15px 50px #001b3c80">'+
      '<div class="row"><h2 class="h">'+(editing?'Editar producto mayorista':'Agregar producto mayorista')+'</h2><button type="button" class="secondary" id="whClose">Cerrar</button></div>'+
      '<div class="formgrid"><div class="full"><label>Nombre del producto</label><input id="whName" maxlength="120" value="'+safe(p.name)+'"></div>'+
      '<div><label>Presentación</label><input id="whPresentation" maxlength="40" value="'+safe(p.presentation)+'" placeholder="20 litros, 5 litros o Docena"></div>'+
      '<div><label>Precio mayorista ($)</label><input id="whPrice" type="number" min="0" step="1" inputmode="numeric" value="'+safe(p.price)+'"></div>'+
      '<div><label>Color identificatorio</label><input id="whColor" type="color" value="'+safe(palette(p.color))+'" style="height:48px;padding:5px"></div>'+
      '<div><label>Orden en catálogo</label><input id="whOrder" type="number" step="1" value="'+safe(p.sort_order||0)+'"></div>'+
      '<div class="full"><label>Descripción</label><input id="whDescription" maxlength="220" value="'+safe(p.description||'')+'"></div>'+
      '<div class="full"><label>Foto del producto mayorista</label><div id="whPhotoPreview" style="height:190px;background:#f4f9fc;border:1px solid #d9e6ee;border-radius:13px;display:grid;place-items:center;overflow:hidden;margin-bottom:9px">'+(p.image_url?'<img src="'+safe(p.image_url)+'" alt="Foto actual" style="width:100%;height:100%;object-fit:contain">':'<div style="text-align:center;color:#59788c;padding:12px"><div style="font-size:38px">＋</div><b>Sin foto cargada</b><div style="font-size:12px">Subí una foto real del bidón o de los trapos</div></div>')+'</div><input id="whPhoto" type="file" accept="image/jpeg,image/png,image/webp" style="width:100%;padding:10px;background:#f7fbfd;border:1px solid #d9e6ee;border-radius:10px"><div class="muted" id="whPhotoHint">'+(p.image_url?'Foto actual cargada. Elegí otra para reemplazarla.':'Todavía no tiene foto. Podés cargarla ahora o más adelante.')+'</div></div>'+
      '<div class="full"><label style="display:flex;align-items:center;gap:8px"><input id="whActive" type="checkbox" '+(p.active?'checked':'')+' style="width:auto"> Mostrar en catálogo público</label></div></div>'+
      '<p id="whEditorMsg" class="notice"></p><button type="button" class="wide" id="whSave">Guardar producto</button></section>';
    document.body.appendChild(wrap);
    const close=()=>wrap.remove();
    wrap.querySelector('#whClose').onclick=close;
    wrap.addEventListener('click',e=>{if(e.target===wrap)close()});
    wrap.querySelector('#whPhoto').addEventListener('change',e=>{
      const file=e.target.files?.[0],preview=wrap.querySelector('#whPhotoPreview'),hint=wrap.querySelector('#whPhotoHint');
      if(!file)return;
      if(!['image/jpeg','image/png','image/webp'].includes(file.type)){hint.textContent='Formato no válido. Usá JPG, PNG o WEBP.';e.target.value='';return}
      if(file.size>5*1024*1024){hint.textContent='La foto supera los 5 MB.';e.target.value='';return}
      const url=URL.createObjectURL(file);preview.innerHTML='<img src="'+url+'" alt="Vista previa de la nueva foto" style="width:100%;height:100%;object-fit:contain">';hint.textContent='Vista previa lista. Tocá Guardar producto para publicar la nueva foto.';
    });
    wrap.querySelector('#whSave').onclick=async()=>{
      const btn=wrap.querySelector('#whSave'),msg=wrap.querySelector('#whEditorMsg');btn.disabled=true;msg.textContent='Guardando…';
      try{
        const name=wrap.querySelector('#whName').value.trim(),presentation=wrap.querySelector('#whPresentation').value.trim(),price=Number(wrap.querySelector('#whPrice').value);
        if(!name||!presentation||!Number.isFinite(price)||price<0)throw new Error('Completá nombre, presentación y un precio válido.');
        let image_url=p.image_url||null;
        const file=wrap.querySelector('#whPhoto').files?.[0];
        if(file){
          if(file.size>5*1024*1024)throw new Error('La foto supera los 5 MB.');
          if(!['image/jpeg','image/png','image/webp'].includes(file.type))throw new Error('Usá una foto JPG, PNG o WEBP.');
          const ext=file.type==='image/png'?'png':file.type==='image/webp'?'webp':'jpg';
          const path='products/'+(crypto.randomUUID?crypto.randomUUID():Date.now()+'-'+Math.random().toString(16).slice(2))+'.'+ext;
          const {error:upError}=await db.storage.from(BUCKET).upload(path,file,{contentType:file.type,cacheControl:'3600',upsert:false});
          if(upError)throw upError;
          image_url=db.storage.from(BUCKET).getPublicUrl(path).data.publicUrl;
        }
        const payload={name,presentation,price,color:palette(wrap.querySelector('#whColor').value),description:wrap.querySelector('#whDescription').value.trim(),image_url,active:wrap.querySelector('#whActive').checked,sort_order:Number(wrap.querySelector('#whOrder').value)||0,updated_at:new Date().toISOString()};
        const result=editing?await db.from('wholesale_catalog_items').update(payload).eq('id',p.id):await db.from('wholesale_catalog_items').insert(payload);
        if(result.error)throw result.error;
        if(file&&editing&&p.image_url){try{const marker='/storage/v1/object/public/'+BUCKET+'/';const at=p.image_url.indexOf(marker);if(at>=0){const oldPath=p.image_url.slice(at+marker.length).split('?')[0];await db.storage.from(BUCKET).remove([oldPath])}}catch(_){}}
        close();await window.wholesalePanel();
      }catch(err){msg.textContent='No se pudo guardar: '+(err.message||err);btn.disabled=false;}
    };
  }
  async function ensurePdf() {
    if(window.jspdf?.jsPDF)return;
    await new Promise((resolve,reject)=>{const s=document.createElement('script');s.src='./vendor/jspdf.umd.min.js?v=3';s.onload=resolve;s.onerror=()=>reject(new Error('No se pudo cargar el generador PDF.'));document.head.appendChild(s)});
  }
  async function imageData(url) {
    if(!url)return null;
    try{const r=await fetch(url,{mode:'cors',cache:'no-store'});if(!r.ok)return null;const b=await r.blob();const data=await new Promise(ok=>{const fr=new FileReader();fr.onload=()=>ok(fr.result);fr.onerror=()=>ok(null);fr.readAsDataURL(b)});if(!data||b.type!=='image/webp')return data;return await new Promise(ok=>{const im=new Image();im.onload=()=>{const canvas=document.createElement('canvas');canvas.width=im.naturalWidth;canvas.height=im.naturalHeight;canvas.getContext('2d').drawImage(im,0,0);ok(canvas.toDataURL('image/jpeg',.92))};im.onerror=()=>ok(null);im.src=data})}catch(_){return null}
  }
  async function makePdf(items) {
    await ensurePdf();
    const {jsPDF}=window.jspdf,doc=new jsPDF({orientation:'portrait',unit:'mm',format:'a4'});
    const logo=await imageData('./efecto-limpio-logo.jpg'),images=await Promise.all(items.map(x=>imageData(x.image_url)));
    const date=new Date().toLocaleDateString('es-AR',{timeZone:'America/Argentina/Buenos_Aires'}),W=210;
    const margin=10,gap=7,cardW=(W-margin*2-gap)/2,cardH=68,startY=61;
    function header(page){if(page>1)doc.addPage();doc.setFillColor(5,55,105);doc.rect(0,0,W,35,'F');if(logo)try{doc.addImage(logo,'JPEG',12,6,43,20)}catch(_){}doc.setTextColor(255,255,255);doc.setFont('helvetica','bold');doc.setFontSize(16);doc.text('EFECTO LIMPIO',61,14);doc.setFontSize(12);doc.text('CATÁLOGO MAYORISTA · VENTA A GRANEL',61,22);doc.setFont('helvetica','normal');doc.setFontSize(8);doc.text('Precios vigentes · '+date+' · WhatsApp 3765-149583',12,44);doc.setTextColor(8,73,120);doc.setFont('helvetica','bold');doc.setFontSize(8);doc.text('NO INCLUYE ENVASE',12,50);doc.setDrawColor(7,137,190);doc.line(12,54,198,54)}
    let page=1;header(page);
    for(let i=0;i<items.length;i++){
      const col=i%2,row=Math.floor((i%6)/2),x=margin+col*(cardW+gap),y=startY+row*(cardH+5);
      if(i>0&&i%6===0){page++;header(page)}
      const p=items[i],img=images[i];
      doc.setFillColor(255,255,255);doc.setDrawColor(210,225,235);doc.roundedRect(x,y,cardW,cardH,3,3,'FD');
      if(img){try{doc.addImage(img,String(img).includes('image/png')?'PNG':'JPEG',x+cardW/2-22,y+3,44,40,undefined,'FAST')}catch(_){}}
      else if(String(p.presentation).toLowerCase()==='docena'){
        doc.setTextColor(105,130,145);doc.setFont('helvetica','bold');doc.setFontSize(9);doc.text('FOTO A CARGAR',x+cardW/2,y+25,{align:'center'})
      }else{
        const five=String(p.presentation).toLowerCase().includes('5 litros'),cw=five?22:31,ch=five?29:36,cx=x+cardW/2-cw/2,cy=y+5,hex=palette(p.color).slice(1),cr=parseInt(hex.slice(0,2),16),cg=parseInt(hex.slice(2,4),16),cb=parseInt(hex.slice(4,6),16);
        doc.setDrawColor(160,185,200);doc.setFillColor(cr,cg,cb);doc.roundedRect(cx,cy,cw,ch,3,3,'FD');doc.setDrawColor(160,185,200);doc.roundedRect(cx+7,cy-3,17,4,1,1,'S');doc.setFillColor(6,65,130);doc.roundedRect(cx+cw-8,cy-2,7,3,1,1,'F');doc.setFillColor(255,255,255);doc.roundedRect(cx+3,cy+ch*.48,cw-6,Math.max(8,ch*.34),1,1,'F');if(logo)try{doc.addImage(logo,'JPEG',cx+4,cy+ch*.52,cw-8,5)}catch(_){}
      }
      const name=String(p.name),nameLines=doc.splitTextToSize(name,cardW-10).slice(0,1);
      doc.setTextColor(20,55,75);doc.setFont('helvetica','bold');doc.setFontSize(9);doc.text(nameLines,x+cardW/2,y+47,{align:'center'});
      doc.setFont('helvetica','normal');doc.setFontSize(7);doc.text(String(p.presentation),x+cardW/2,y+52,{align:'center'});
      doc.setTextColor(6,83,138);doc.setFont('helvetica','bold');doc.setFontSize(12);doc.text(fmt(p.price),x+cardW/2,y+62,{align:'center'});
    }
    const pages=doc.getNumberOfPages();for(let n=1;n<=pages;n++){doc.setPage(n);doc.setTextColor(80,105,120);doc.setFont('helvetica','normal');doc.setFontSize(7);doc.text('A-J Distribuciones · Pedidos por WhatsApp 3765-149583',12,289);doc.text('Página '+n+' de '+pages,198,289,{align:'right'})}
    return doc.output('blob');
  }
  async function sharePdf(items,msg) {
    const blob=await makePdf(items),name='catalogo-mayorista-efecto-limpio.pdf',bridge=window.EfectoNative||window.EfectoDevice;
    const b64=await new Promise((ok,no)=>{const fr=new FileReader();fr.onload=()=>ok(String(fr.result).split(',')[1]);fr.onerror=no;fr.readAsDataURL(blob)});
    if(bridge?.sharePdf){const result=bridge.sharePdf(b64,name);if(result!==false&&result!=='false'){msg.textContent='Catálogo actualizado. Elegí WhatsApp para compartir el PDF.';return}}
    if(bridge?.downloadPdf){const result=bridge.downloadPdf(b64,name);if(result!==false&&result!=='false'){msg.textContent='PDF guardado en Descargas.';return}}
    const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=name;document.body.appendChild(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);msg.textContent='PDF descargado; ya podés compartirlo por WhatsApp.';
  }
  function wholesaleSaleForm(items) {
    const active=items.filter(x=>x.active);
    const wrap=document.createElement('div');wrap.id='wholesaleSaleForm';
    wrap.style.cssText='position:fixed;inset:0;z-index:100001;background:#062e4dcc;display:grid;place-items:center;padding:14px;overflow:auto';
    const rows=active.map(p=>'<div style="display:grid;grid-template-columns:minmax(0,1fr) 92px;gap:10px;align-items:center;padding:10px 0;border-bottom:1px solid #e2edf4"><div><b>'+safe(p.name)+'</b><div class="muted">'+safe(p.presentation)+' · '+fmt(p.price)+'</div></div><input type="number" min="0" step="1" inputmode="numeric" value="0" data-wh-sale-qty="'+safe(p.id)+'" style="text-align:center"></div>').join('');
    wrap.innerHTML='<section style="width:min(680px,100%);max-height:95vh;overflow:auto;background:#fff;border-radius:18px;padding:18px;box-shadow:0 15px 50px #001b3c80"><div class="row"><h2 class="h">Registrar venta mayorista</h2><button type="button" class="secondary" id="whSaleClose">Cerrar</button></div><p class="muted">Se toman los precios mayoristas publicados al confirmar. Esta operación no genera comisión ni se carga a un vendedor.</p><label>Cliente / comercio *</label><input id="whSaleCustomer" maxlength="120" placeholder="Nombre del cliente o comercio"><label>Teléfono / WhatsApp</label><input id="whSalePhone" type="tel" maxlength="40" placeholder="376…"><h3 style="margin:18px 0 6px">Productos y cantidades</h3>'+rows+'<div class="row" style="margin-top:14px"><b>Total de la venta</b><b id="whSaleTotal" style="font-size:22px;color:#075985">'+fmt(0)+'</b></div><label>Observaciones (opcional)</label><textarea id="whSaleNotes" rows="2" style="width:100%;padding:12px;border:1px solid #cbdde7;border-radius:10px;font:inherit"></textarea><p id="whSaleMsg" class="notice"></p><button type="button" class="wide" id="whSaleSubmit">✓ Registrar venta mayorista cobrada</button></section>';
    document.body.appendChild(wrap);const close=()=>wrap.remove();wrap.querySelector('#whSaleClose').onclick=close;wrap.addEventListener('click',e=>{if(e.target===wrap)close()});
    const qtys=[...wrap.querySelectorAll('[data-wh-sale-qty]')];
    const recalc=()=>{const total=qtys.reduce((sum,input)=>sum+Math.max(0,Number(input.value)||0)*Number(active.find(x=>x.id===input.dataset.whSaleQty)?.price||0),0);wrap.querySelector('#whSaleTotal').textContent=fmt(total)};
    qtys.forEach(x=>x.addEventListener('input',recalc));
    wrap.querySelector('#whSaleSubmit').onclick=async()=>{const btn=wrap.querySelector('#whSaleSubmit'),msg=wrap.querySelector('#whSaleMsg'),selected=qtys.filter(x=>Number(x.value)>0).map(x=>({item_id:x.dataset.whSaleQty,quantity:Number(x.value)})),customer=wrap.querySelector('#whSaleCustomer').value.trim();
      if(!customer){msg.textContent='Ingresá el nombre del cliente.';return}if(!selected.length){msg.textContent='Agregá al menos un producto y una cantidad.';return}
      if(selected.some(x=>!Number.isFinite(x.quantity)||x.quantity<=0)){msg.textContent='Revisá las cantidades.';return}
      btn.disabled=true;btn.textContent='Registrando…';msg.textContent='Confirmando precios publicados y guardando la venta…';
      try{const {data,error}=await db.rpc('admin_create_wholesale_sale',{p_items:selected,p_customer_name:customer,p_customer_phone:wrap.querySelector('#whSalePhone').value.trim()||null,p_notes:wrap.querySelector('#whSaleNotes').value.trim()||null});
        if(error)throw error;const sale=Array.isArray(data)?data[0]:data;if(!sale||sale.ok===false)throw new Error(sale?.message||'El servidor no confirmó la venta.');
        close();view.innerHTML='<h2 class="h">¡Venta mayorista registrada!</h2><p>Venta N.º <b>'+safe(sale.order_number)+'</b></p><p>Cliente: <b>'+safe(customer)+'</b></p><p>Importe confirmado: <b style="font-size:23px;color:#075985">'+fmt(sale.total)+'</b></p><p class="muted">Se guardó con los precios mayoristas publicados. Comisión: 0%. No se asignó a ningún vendedor.</p><button type="button" class="secondary" id="whSaleBack">Volver al catálogo mayorista</button><button type="button" class="wide" id="whSaleAgain">＋ Registrar otra venta mayorista</button>';
        document.getElementById('whSaleBack').onclick=()=>window.wholesalePanel();document.getElementById('whSaleAgain').onclick=()=>wholesaleSaleForm(active);
      }catch(err){msg.textContent='No se pudo registrar la venta: '+(err.message||err);btn.disabled=false;btn.textContent='✓ Registrar venta mayorista cobrada'}
    };
  }
  window.wholesalePanel=async function(){
    setActive();view.onclick=null;
    view.innerHTML='<div class="row"><div><h2 class="h">Catálogo mayorista · A granel</h2><p class="muted">Lista independiente de los precios minoristas. Las ventas de esta lista no crean comisiones de vendedores.</p></div><button type="button" class="secondary" id="whPublic">Ver catálogo público</button></div><div class="row" style="justify-content:flex-start;margin:12px 0"><button type="button" id="whAdd">＋ Agregar producto</button><button type="button" id="whSale">＋ Registrar venta mayorista</button><button type="button" class="secondary" id="whPdf">Generar PDF actualizado</button><span class="muted">Comisión del dueño: 0%</span></div><p class="muted">Editá nombre, presentación, precio, foto y color; el catálogo público toma los cambios guardados.</p><div id="whItems" style="display:grid;gap:9px"><p class="muted">Cargando lista mayorista…</p></div><p id="whMsg" class="notice"></p><div class="card" style="margin-top:14px"><b>Enlace del catálogo vivo</b><p class="muted">Este enlace siempre muestra los precios y fotos actuales al abrirlo.</p><div class="row"><input id="whUrl" readonly value="'+safe(new URL(CATALOG_URL,location.href).href)+'" style="flex:1;min-width:180px"><button type="button" class="secondary" id="whCopy">Copiar enlace</button></div></div>';
    try{
      const items=await loadItems(),box=document.getElementById('whItems');
      box.innerHTML=items.length?items.map(itemCard).join(''):'<p class="muted">Todavía no hay productos. Tocá “Agregar producto” para comenzar.</p>';
      document.getElementById('whAdd').onclick=()=>editor(null);
      document.getElementById('whSale').onclick=()=>wholesaleSaleForm(items);
      document.getElementById('whPublic').onclick=()=>{location.href=CATALOG_URL};
      document.getElementById('whPdf').onclick=async()=>{const b=document.getElementById('whPdf'),m=document.getElementById('whMsg');b.disabled=true;m.textContent='Preparando PDF…';try{await sharePdf(items.filter(x=>x.active),m)}catch(e){m.textContent='No se pudo generar el PDF: '+(e.message||e)}finally{b.disabled=false}};
      document.getElementById('whCopy').onclick=async()=>{try{await navigator.clipboard.writeText(new URL(CATALOG_URL,location.href).href);document.getElementById('whMsg').textContent='Enlace copiado.'}catch(_){document.getElementById('whUrl').select();document.execCommand('copy');document.getElementById('whMsg').textContent='Enlace copiado.'}};
      box.onclick=async e=>{
        const edit=e.target.closest('[data-edit]'),toggle=e.target.closest('[data-toggle]'),del=e.target.closest('[data-delete]');
        if(edit){editor(items.find(x=>x.id===edit.dataset.edit));return}
        if(toggle){const p=items.find(x=>x.id===toggle.dataset.toggle);if(!p)return;toggle.disabled=true;const {error}=await db.from('wholesale_catalog_items').update({active:!p.active,updated_at:new Date().toISOString()}).eq('id',p.id);if(error){alert('No se pudo actualizar: '+error.message);toggle.disabled=false;return}await window.wholesalePanel();return}
        if(del){const p=items.find(x=>x.id===del.dataset.delete);if(!p||!confirm('¿Eliminar definitivamente "'+p.name+'"? Esta acción no se puede deshacer.'))return;del.disabled=true;try{if(p.image_url){const marker='/storage/v1/object/public/'+BUCKET+'/';const at=p.image_url.indexOf(marker);if(at>=0){const path=p.image_url.slice(at+marker.length).split('?')[0];const {error:photoError}=await db.storage.from(BUCKET).remove([path]);if(photoError)throw photoError}}const {error}=await db.from('wholesale_catalog_items').delete().eq('id',p.id);if(error)throw error;await window.wholesalePanel()}catch(err){alert('No se pudo eliminar: '+(err.message||err));del.disabled=false}}
      };
    }catch(err){document.getElementById('whItems').innerHTML='<p class="notice">No se pudo cargar el catálogo mayorista: '+safe(err.message||err)+'</p>'}
  };
  function attachWholesaleTab(){
    const nav=document.getElementById('nav');
    if(!nav||nav.querySelector('[data-tab="wholesale"]'))return;
    const btn=document.createElement('button');btn.type='button';btn.dataset.tab='wholesale';btn.textContent='Mayorista · A granel';
    btn.addEventListener('click',e=>{e.preventDefault();e.stopPropagation();window.wholesalePanel()});
    nav.appendChild(btn);
  }
  attachWholesaleTab();
  const navObserver=new MutationObserver(attachWholesaleTab);
  navObserver.observe(document.documentElement,{childList:true,subtree:true});
})();