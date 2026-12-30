import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
Deno.serve(async req=>{
 const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{...cors,"Content-Type":"application/json"}});
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return json({error:"Método no permitido"},405);
 const started=Date.now();
 try{
  const url=Deno.env.get("SUPABASE_URL"),key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if(!url||!key)return json({error:"Servidor sin configurar"},503);
  const body=await req.json(),username=String(body.username??"").replace(/\s+/g,"").toLowerCase(),password=String(body.password??""),action=String(body.action??"");
  const deviceId=String(body.device_id??"").trim().toLowerCase(),deviceLabel=String(body.device_label??"Android").trim().slice(0,80);
  if(!/^[a-zA-Z0-9_.-]{3,64}$/.test(username)||!password||!["get_vod_streams","get_series"].includes(action))return json({error:"Solicitud inválida"},400);
  if(deviceId&&!/^[0-9a-f-]{36}$/.test(deviceId))return json({error:"Identificación de dispositivo inválida"},400);
  const db=createClient(url,key);
  const {data,error}=await db.rpc("verify_customer_login",{p_username:username,p_password:password});
  if(error)return json({error:"No se pudo validar el acceso"},503);
  const customer=Array.isArray(data)?data[0]:data;
  if(!customer?.valid)return json({error:customer?.reason??"Acceso denegado"},401);
  const {data:record,error:readError}=await db.from("tv_customers").select("id,device_id").ilike("username",username).maybeSingle();
  if(readError||!record)return json({error:"No se pudo validar el dispositivo"},503);
  if(!deviceId){if(record.device_id)return json({error:"Esta cuenta está vinculada a otro dispositivo"},403);}
  else if(record.device_id&&record.device_id!==deviceId)return json({error:"Esta cuenta está vinculada a otro dispositivo"},403);
  else if(!record.device_id){
   const {data:claimed,error:claimError}=await db.from("tv_customers").update({device_id:deviceId,device_label:deviceLabel,device_registered_at:new Date().toISOString()}).eq("id",record.id).is("device_id",null).select("id").maybeSingle();
   if(claimError)return json({error:"No se pudo registrar el dispositivo"},503);
   if(!claimed){const {data:latest}=await db.from("tv_customers").select("device_id").eq("id",record.id).maybeSingle();if(latest?.device_id!==deviceId)return json({error:"Esta cuenta está vinculada a otro dispositivo"},403);}
  }
  const playlists=[customer.playlist_url,customer.backup_url].map(v=>String(v??"").trim()).filter((v,i,a)=>v&&a.indexOf(v)===i);
  if(!playlists.length)return json({error:"No hay listas IPTV configuradas para el catálogo"},503);
  const failures=[];
  for(let i=0;i<playlists.length;i++){
   try{
    const parsed=new URL(playlists[i]);if(!["http:","https:"].includes(parsed.protocol)){failures.push("dirección inválida");continue;}
    const providerUser=parsed.searchParams.get("username"),providerPass=parsed.searchParams.get("password");
    if(!providerUser||!providerPass){failures.push("lista sin credenciales compatibles");continue;}
    const api=new URL("/player_api.php",parsed.origin);api.searchParams.set("username",providerUser);api.searchParams.set("password",providerPass);api.searchParams.set("action",action);
    const upstream=await fetch(api,{headers:{"Accept":"application/json","Cache-Control":"no-cache"},signal:AbortSignal.timeout(14000)});
    if(!upstream.ok){failures.push("proveedor HTTP "+upstream.status);continue;}
    const raw=await upstream.text();if(raw.length>20000000){failures.push("catálogo demasiado grande");continue;}
    let items;try{items=JSON.parse(raw)}catch{failures.push("respuesta no JSON");continue;}
    if(!Array.isArray(items)||!items.length){failures.push("catálogo vacío o formato inesperado");continue;}
    console.log("customer-catalog success",action,"source",i+1,"items",items.length,"elapsed_ms",Date.now()-started);
    return new Response(raw,{status:200,headers:{...cors,"Content-Type":"application/json; charset=utf-8","Cache-Control":"private, max-age=60"}});
   }catch(e){failures.push(e instanceof DOMException&&e.name==="TimeoutError"?"tiempo de espera agotado":"fallo de conexión");console.error("customer-catalog source failed",i+1,String(e));}
  }
  console.error("customer-catalog all sources failed",action,failures.join("; "),"elapsed_ms",Date.now()-started);
  return json({error:"No se pudo obtener el catálogo de ninguna de las listas configuradas",details:failures},502);
 }catch(e){console.error("customer-catalog error",String(e),"elapsed_ms",Date.now()-started);return json({error:"No se pudo cargar el catálogo"},502)}
});