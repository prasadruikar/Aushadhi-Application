const alertBox=document.querySelector('[role=alert]');
if(location.search) alertBox.textContent='Check your username and password.';
fetch('/token').then(r=>r.json()).then(data=>{
 document.querySelector('[name=_csrf]').value=data.token;
 document.querySelector('[type=submit]').disabled=false;
}).catch(()=>alertBox.textContent='Connection failed. Reload to retry.');


const reveal=document.querySelector('#reveal'),password=document.querySelector('[name=password]');
reveal.onclick=()=>{
 const hidden=password.type==='password';
 password.type=hidden?'text':'password';
 reveal.textContent=hidden?'Hide':'Show';
};
