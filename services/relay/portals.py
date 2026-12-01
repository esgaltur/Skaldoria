"""Small phone UIs. Untrusted text is assigned through textContent only."""

PORTAL = r'''<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Skaldoria companion</title>
<style>body{font:17px system-ui;background:#111827;color:#f1f5f9;margin:20px;max-width:700px}button,input,textarea{font:inherit;padding:12px;margin:4px;border-radius:8px;border:1px solid #475569}button{background:#1e40af;color:white;cursor:pointer}input,textarea{width:90%}#transport{display:flex;flex-wrap:wrap}#title{font-size:24px}iframe{border:0;width:100%;height:260px;background:white}article{padding:12px;border-bottom:1px solid #334155}#error{color:#fca5a5}</style>
<h1>Skaldoria</h1><p id="status">Connecting…</p><h2 id="title"></h2><pre id="notes"></pre>
<div id="transport" hidden><button data-action="previous">Previous</button><button data-action="next">Next</button><button data-action="blackout">Blackout</button><button data-action="whiteout">Whiteout</button><button data-action="timer">Timer</button><button data-action="resetTimer">Reset timer</button></div>
<iframe id="slide" title="Current slide" sandbox=""></iframe><div id="poll"></div>
<div><button data-reaction="fast">Too fast</button><button data-reaction="lost">Lost me</button><button data-reaction="good">Good</button></div>
<form id="question"><label>Your name <input id="author" maxlength="60"></label><label>Question <textarea id="text" maxlength="500" required></textarea></label><button>Ask a question</button></form><div id="questions"></div><p id="error" role="alert"></p>
<script>
'use strict';
const base=location.pathname.replace(/\/(remote|audience)\/?$/,'');
const token=new URLSearchParams(location.search).get('t') || '';
history.replaceState(null,'',location.pathname);
const headers={'Content-Type':'application/json'}; if(token) headers.Authorization='Bearer '+token;
const byId=id=>document.getElementById(id); let current={}; let previousHtml='';
byId('transport').hidden=!token;
async function request(path,body){const r=await fetch(base+path,{method:body?'POST':'GET',headers,body:body?JSON.stringify(body):undefined});if(!r.ok)throw Error(await r.text());return r.json();}
async function send(body){try{await request('/event',body);byId('error').textContent='';}catch(e){byId('error').textContent=e.message;}}
document.querySelectorAll('[data-action]').forEach(button=>button.onclick=()=>send({action:button.dataset.action}));
document.querySelectorAll('[data-reaction]').forEach(button=>button.onclick=()=>send({action:'reaction',reaction:button.dataset.reaction}));
byId('question').onsubmit=async e=>{e.preventDefault();await send({action:'question',author:byId('author').value,text:byId('text').value});byId('text').value='';};
async function refresh(){try{
 current=await request('/state');byId('status').textContent=`Slide ${current.slideIndex+1} / ${current.slideCount} · ${current.elapsed}s`;
 byId('title').textContent=current.title || '';byId('notes').textContent=current.notes || '';
 if(current.html!==previousHtml){byId('slide').srcdoc=current.html || '';previousHtml=current.html;}
 byId('poll').replaceChildren();if(current.poll){const title=document.createElement('h3');title.textContent=current.poll.question;byId('poll').appendChild(title);
 current.poll.options.forEach((option,index)=>{const b=document.createElement('button');b.textContent=option;b.onclick=()=>send({action:'vote',slide:current.slideIndex,option:index});byId('poll').appendChild(b);});}
 byId('questions').replaceChildren();for(const question of current.questions || []){const item=document.createElement('article');const p=document.createElement('p');p.textContent=question.author+': '+question.text;item.appendChild(p);const b=document.createElement('button');b.textContent='Upvote ('+question.upvotes+')';b.onclick=()=>send({action:'upvote',questionId:question.id});item.appendChild(b);byId('questions').appendChild(item);}
 byId('error').textContent='';
 }catch(e){byId('error').textContent=e.message;}finally{setTimeout(refresh,800);}}
refresh();
</script></html>'''
