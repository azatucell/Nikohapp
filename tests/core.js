(function(g){
 const escape=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const photo=s=>typeof s==='string'&&/^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(s)&&s.length<250000?s:'';
 const matches=(likes,id)=>likes.filter(l=>l.sender===id&&likes.some(x=>x.sender===l.recipient&&x.recipient===id)).map(l=>l.recipient);
 const filter=(profiles,me,likes,blocks,query,min,max,city)=>profiles.filter(p=>p.id!==me.id&&p.gender===me.seeking&&p.seeking===me.gender&&!likes.some(l=>l.sender===me.id&&l.recipient===p.id)&&!blocks.includes(p.id)&&p.age>=min&&p.age<=max&&(!city||p.city.toLowerCase().includes(city.toLowerCase()))&&(!query||[p.name,p.bio,p.interests,p.city].join(' ').toLowerCase().includes(query.toLowerCase())));
 const validate=p=>p.name.trim().length>=2&&p.name.length<=45&&Number.isInteger(p.age)&&p.age>=18&&p.age<=100&&p.city.trim().length>=2&&p.city.length<=60&&['man','woman'].includes(p.gender)&&['man','woman'].includes(p.seeking)&&p.bio.length<=600&&p.interests.length<=150;
 const api={escape,photo,matches,filter,validate};if(typeof module!=='undefined')module.exports=api;else g.Core=api;
})(typeof window==='undefined'?globalThis:window);
