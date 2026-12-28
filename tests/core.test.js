const {test}=require('node:test'),assert=require('node:assert/strict'),c=require('../app/src/main/assets/core.js');
const me={id:'a',gender:'man',seeking:'woman'};
test('mutual likes only',()=>assert.deepEqual(c.matches([{sender:'a',recipient:'b'},{sender:'b',recipient:'a'},{sender:'a',recipient:'c'}],'a'),['b']));
test('filter respects blocks, age, preferences',()=>assert.deepEqual(c.filter([{id:'b',gender:'woman',seeking:'man',age:25,city:'Nukus'},{id:'c',gender:'woman',seeking:'man',age:24,city:'Nukus'}],me,[],['c'],'',18,40,'nuk'),[{id:'b',gender:'woman',seeking:'man',age:25,city:'Nukus'}]));
test('escape HTML and reject malicious image',()=>{assert.equal(c.escape('<img>'),'&lt;img&gt;');assert.equal(c.photo('javascript:alert(1)'),'')});
test('min adult age',()=>{let p={name:'Test',age:17,city:'Nukus',gender:'man',seeking:'woman',bio:'',interests:''};assert.equal(c.validate(p),false);p.age=18;assert.equal(c.validate(p),true)});
