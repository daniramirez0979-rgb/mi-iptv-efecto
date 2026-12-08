import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
Deno.serve(async req=>{
 const json=(body,status=200)=>new Response(JSON.stringify(body),{status,headers:{...cors,"Content-Type":"application/json; charset=utf-8","Cache-Control":"no-store"}});
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return json({error:"Método no permitido"},405);
 try{
  const url=Deno.env.get("SUPABASE_URL"),key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if(!url||!key)return json({error:"Servidor sin configurar"},503);
  const body=await req.json(),username=String(body.username??"").trim(),password=String(body.password??"");
  const deviceId=String(body.device_id??"").trim(),deviceLabel=String(body.device_label??"").trim().slice(0,80);
  if(!/^[a-zA-Z0-9_.-]{3,32}$/.test(username)||password.length<1||password.length>128)return json({error:"Usuario o contraseña incorrectos"},401);
  if(!deviceId||deviceId.length>128)return json({error:"No se pudo identificar este dispositivo."},400);
  const db=createClient(url,key);
  const {data,error}=await db.rpc("verify_customer_login",{p_username:username,p_password:password});
  if(error){console.error("verify_customer_login failed",error.message);return json({error:"No se pudo validar el acceso"},503)}
  const customer=Array.isArray(data)?data[0]:data;
  if(!customer?.valid)return json({error:customer?.reason??"Usuario o contraseña incorrectos"},401);

  const playlists=[customer.playlist_url].filter(v=>typeof v==="string"&&/^https?:\/\//i.test(v));
  if(!playlists.length)return json({error:"El servicio todavía no tiene listas configuradas. Contactá al administrador."},503);
  const {data:account,error:accountError}=await db.from("tv_customers")
   .select("id,device_id,device_label,device_blocked_id").eq("username",username).maybeSingle();
  if(accountError)throw accountError;
  if(!account)return json({error:"No se encontró la cuenta."},401);
  if(account.device_blocked_id===deviceId)return json({error:"Este dispositivo fue liberado por el administrador. Contactá para volver a habilitarlo."},403);
  if(account.device_id&&account.device_id!==deviceId)return json({error:"Esta cuenta ya está vinculada a otro dispositivo. Pedí al administrador que lo libere."},403);

  if(!account.device_id){
   const {data:bound,error:bindError}=await db.from("tv_customers")
    .update({device_id:deviceId,device_label:deviceLabel,device_registered_at:new Date().toISOString(),device_blocked_id:null})
    .eq("id",account.id).is("device_id",null).select("id").maybeSingle();
   if(bindError)throw bindError;
   if(!bound){
    const {data:latest,error:latestError}=await db.from("tv_customers").select("device_id,device_blocked_id").eq("id",account.id).maybeSingle();
    if(latestError)throw latestError;
    if(latest?.device_blocked_id===deviceId||latest?.device_id!==deviceId)
     return json({error:"Esta cuenta ya está vinculada a otro dispositivo. Pedí al administrador que lo libere."},403);
   }
  }else if(account.device_label!==deviceLabel){
   const {error:labelError}=await db.from("tv_customers").update({device_label:deviceLabel}).eq("id",account.id);
   if(labelError)throw labelError;
  }

  return json({ok:true,username,expires_at:customer.expires_at,playlists,checked_at:new Date().toISOString()});
 }catch(error){console.error("customer-auth error",error);return json({error:"No se pudo completar la validación del dispositivo"},503)}
});
