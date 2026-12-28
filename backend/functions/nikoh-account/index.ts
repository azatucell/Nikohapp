const base=Deno.env.get("SUPABASE_URL")!, svc=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const json=(v:unknown,status=200)=>new Response(JSON.stringify(v),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
const fail=(status:number)=>json({error:status===429?"rate_limit":status===401?"invalid_credentials":"request_failed"},status);
async function call(path:string,method:string="GET",body?:unknown,token=svc){
 const r=await fetch(base+path,{method,headers:{apikey:svc,Authorization:"Bearer "+token,"Content-Type":"application/json"},body:body===undefined?undefined:JSON.stringify(body)});
 const t=await r.text();if(!r.ok)throw new Error("upstream_"+r.status);
 return t?JSON.parse(t):null;
}
const rpc=(name:string,data:unknown)=>call("/rest/v1/rpc/"+name,"POST",data);
const hash=async(v:string)=>Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(v)))).map(n=>n.toString(16).padStart(2,"0")).join("");
const makeCode=()=>Array.from(crypto.getRandomValues(new Uint8Array(24))).map(n=>n.toString(16).padStart(2,"0")).join("");
const loginMail=(s:string)=>s.includes("@")?s:s+"@accounts.nikohapp.invalid";
async function issue(uid:string){const code=makeCode();await rpc("nikoh_code_set",{uid,h:await hash(code)});return code;}
Deno.serve(async req=>{
 if(req.method!=="POST")return fail(405);
 try{
  const raw=await req.text();if(raw.length>4096)return fail(400);
  const b=JSON.parse(raw);
  const action=String(b.action||"");
  const ip=(req.headers.get("x-forwarded-for")||"unknown").split(",")[0].trim();
  if(!await rpc("nikoh_auth_rate",{k_in:await hash("ip:"+ip),max_n:30}))return fail(429);
  if(action==="register"){
   const login=String(b.login||"").trim().toLowerCase(), password=String(b.password||"");
   if(!/^[a-z0-9_.]{3,32}$/.test(login)||password.length<8||password.length>128)return fail(400);
   if(!await rpc("nikoh_auth_rate",{k_in:await hash("create:"+login),max_n:4}))return fail(429);
   const user=await call("/auth/v1/admin/users","POST",{email:loginMail(login),password,email_confirm:true,app_metadata:{nikoh_login_type:"username"}});
   return json({recovery_code:await issue(user.id)});
  }
  if(action==="reset"){
   const login=String(b.login||"").trim().toLowerCase(),code=String(b.code||"").replace(/[\s-]/g,"").toLowerCase(),password=String(b.password||"");
   if(!login||login.length>254||!(/^[0-9a-f]{48}$/.test(code))||password.length<8||password.length>128)return fail(400);
   if(!await rpc("nikoh_auth_rate",{k_in:await hash("reset:"+login),max_n:8}))return fail(429);
   const h=await hash(code),uid=await rpc("nikoh_code_consume",{login_email:loginMail(login),h});
   if(!uid)return fail(401);
   let next:string;try{next=await issue(uid);await call("/auth/v1/admin/users/"+uid,"PUT",{password});}catch(e){await rpc("nikoh_code_set",{uid,h}).catch(()=>{});throw e;}
   return json({recovery_code:next});
  }
  return fail(400);
 }catch{return fail(400);}
});
