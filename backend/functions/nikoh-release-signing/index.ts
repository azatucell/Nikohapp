// No signing material is embedded here. A verified, short-lived GitHub Actions
// OIDC token is required before using the service-role-only Vault RPC.
const issuer = "https://token.actions.githubusercontent.com";
const audience = "nikohapp-release-signing";
const headers = {"Content-Type":"application/json","Cache-Control":"no-store"};
const reply = (code:number, message:string) => new Response(JSON.stringify({error:message}),{status:code,headers});
function decode64(s:string):Uint8Array {
  if(!/^[A-Za-z0-9_-]+$/.test(s))throw Error("Invalid encoding");
  return Uint8Array.from(atob(s.replace(/-/g,"+").replace(/_/g,"/").padEnd(Math.ceil(s.length/4)*4,"=")), c=>c.charCodeAt(0));
}
function decode(s:string){return JSON.parse(new TextDecoder().decode(decode64(s)));}
async function authorize(token:string) {
  if(token.length>16000)throw Error("Invalid token");
  const parts=token.split(".");if(parts.length!==3)throw Error("Invalid token");
  const h=decode(parts[0]);if(h.alg!=="RS256"||typeof h.kid!=="string"||h.kid.length>256)throw Error("Invalid algorithm");
  const jwks=await fetch(issuer+"/.well-known/jwks",{redirect:"error",signal:AbortSignal.timeout(8000)});
  if(!jwks.ok)throw Error("Key fetch");
  const key=(await jwks.json()).keys.find((k:JsonWebKey & {kid:string})=>k.kid===h.kid&&k.kty==="RSA");
  if(!key)throw Error("Unknown key");
  const publicKey=await crypto.subtle.importKey("jwk",key,{name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["verify"]);
  if(!await crypto.subtle.verify("RSASSA-PKCS1-v1_5",publicKey,decode64(parts[2]),new TextEncoder().encode(parts[0]+"."+parts[1])))throw Error("Invalid signature");
  const c=decode(parts[1]),now=Math.floor(Date.now()/1000);
  if(c.iss!==issuer||c.aud!==audience||typeof c.exp!=="number"||c.exp<=now||c.exp>now+600||typeof c.nbf!=="number"||c.nbf>now+30||typeof c.iat!=="number"||c.iat>now+30||c.iat<now-600)throw Error("Invalid timing");
  const expected:Record<string,string>={repository:"azatucell/Nikohapp",repository_id:"1515101567",repository_owner_id:"360798080",ref:"refs/heads/main",workflow_ref:"azatucell/Nikohapp/.github/workflows/android.yml@refs/heads/main",runner_environment:"github-hosted"};
  for(const [claim,value] of Object.entries(expected))if(String(c[claim])!==value)throw Error("Wrong workflow claim: "+claim);
  if(typeof c.sub!=="string"||!c.sub.length)throw Error("Missing subject");
  if(!["push","workflow_dispatch"].includes(c.event_name))throw Error("Wrong workflow event");
  // Subject formats can be customized; the signed immutable repository/owner IDs,
  // main ref, exact workflow path and event above independently enforce trust.
}
Deno.serve(async(req:Request)=>{
  if(req.method!=="POST")return reply(405,"Method not allowed");
  const token=req.headers.get("x-nikoh-github-token")||"";
  if(!token)return reply(401,"Unauthorized");
  try{await authorize(token)}catch(err){
    console.warn("OIDC rejected:",err instanceof Error?err.message.slice(0,100):"verification failed");
    return reply(401,"Unauthorized");
  }
  try{
    const base=Deno.env.get("SUPABASE_URL")!,service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if(!base||!service)return reply(503,"Signing service unavailable");
    const r=await fetch(base+"/rest/v1/rpc/nikoh_release_signing_bundle",{method:"POST",headers:{apikey:service,Authorization:"Bearer "+service,"Content-Type":"application/json"},body:"{}",signal:AbortSignal.timeout(8000)});
    if(!r.ok)return reply(503,"Signing service unavailable");
    const bundle=await r.json();
    if(typeof bundle!=="object"||typeof bundle?.keystore!=="string"||typeof bundle?.password!=="string")return reply(503,"Signing service unavailable");
    return new Response(JSON.stringify(bundle),{status:200,headers});
  }catch{return reply(503,"Signing service unavailable")}
});
