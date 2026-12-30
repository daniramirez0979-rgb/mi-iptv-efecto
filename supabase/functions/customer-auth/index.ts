import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{...cors,"Content-Type":"application/json","Cache-Control":"no-store"}});
function withRevision(raw:string,revision:string):string|null{
 if(typeof raw!=="string"||!/^https?:\/\//i.test(raw))return null;
 const clean=raw.split("#",1)[0];
 return clean+"#efecto_tv_revision="+encodeURIComponent(revision);
}
Deno.serve(async req=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return json({error:"Método no permitido"},405);
 try{
  const url=Deno.env.get("SUPABASE_URL"),key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if(!url||!key)return json({error:"Servidor sin configurar"},503);
  const body=await req.json(),username=String(body.username??"").replace(/\s+/g,"").toLowerCase(),password=String(body.password??"");
  const deviceId=String(body.device_id??"").trim().toLowerCase(),deviceLabel=String(body.device_label??"Android").trim().slice(0,80);
  if(!/^[a-zA-Z0-9_.-]{3,32}$/.test(username)||!password||password.length>128)return json({error:"Usuario o contraseña incorrectos"},401);
  if(deviceId&&!/^[0-9a-f-]{36}$/.test(deviceId))return json({error:"Identificación de dispositivo inválida"},400);
  const db=createClient(url,key);
  const {data,error}=await db.rpc("verify_customer_login",{p_username:username,p_password:password});
  if(error){console.error("verify_customer_login failed",error.message);return json({error:"No se pudo validar el acceso"},503);}
  const customer=Array.isArray(data)?data[0]:data;
  if(!customer?.valid)return json({error:customer?.reason??"Usuario o contraseña incorrectos"},401);
  const {data:record,error:readError}=await db.from("tv_customers").select("id,device_id").ilike("username",username).maybeSingle();
  if(readError||!record)return json({error:"No se pudo consultar el dispositivo"},503);
  if(!deviceId){if(record.device_id)return json({error:"Esta cuenta ya está vinculada a otro dispositivo. Actualizá Efecto TV."},403);}
  else if(record.device_id&&record.device_id!==deviceId)return json({error:"Esta cuenta ya está vinculada a otro dispositivo. Contactá al administrador para liberarla."},403);
  else if(!record.device_id){
   const {data:claimed,error:claimError}=await db.from("tv_customers").update({device_id:deviceId,device_label:deviceLabel,device_registered_at:new Date().toISOString()}).eq("id",record.id).is("device_id",null).select("id").maybeSingle();
   if(claimError)return json({error:"No se pudo registrar el dispositivo"},503);
   if(!claimed){const {data:latest}=await db.from("tv_customers").select("device_id").eq("id",record.id).maybeSingle();if(latest?.device_id!==deviceId)return json({error:"Esta cuenta ya está vinculada a otro dispositivo. Contactá al administrador para liberarla."},403);}
  }
  const {data:settings,error:settingsError}=await db.from("tv_playlist_settings").select("updated_at").eq("id",1).maybeSingle();
  if(settingsError)return json({error:"No se pudo consultar la versión de las listas"},503);
  const revision=settings?.updated_at?new Date(settings.updated_at).toISOString():"0";
  const playlists=[customer.playlist_url,customer.backup_url]
    .map(v=>withRevision(v,revision)).filter((v):v is string=>v!==null);
  if(!playlists.length)return json({error:"El servicio todavía no tiene listas configuradas. Contactá al administrador."},503);
  return json({ok:true,username,expires_at:customer.expires_at,playlists,playlist_revision:revision,checked_at:new Date().toISOString()});
 }catch(e){console.error("customer-auth error",e);return json({error:"Solicitud inválida"},400);}
});