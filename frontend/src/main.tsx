import { useCallback, useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { createRoot } from 'react-dom/client';
import './styles.css';

type Status={initialized:boolean;unlocked:boolean;count:number;limitMiB:number;usedBytes:number;keyFileRequired:boolean};
type Fields={title:string;category:string;type:string;expiresOn:string;notes:string;relatedIds:string[];tags:string[]};
type Doc=Fields&{id:string;format:string;extraction:string;size:number;createdAt:string};
type Detail={document:Doc;text:string};
type Auth={status:Status;session:string};
type Preview={page:number;pages:number;mime:string;text:string|null;image:string|null};
type Checklist={name:string;requirements:{type:string;available:boolean}[]};
const categories=['Education','Identity','Healthcare','Employment','Finance','Purchases','Other'];
const types=['Transcript','Degree certificate','Resume','Internship certificate','Passport','Identity proof','Insurance policy','Medical bill','Claim form','Receipt','Other'];
const initialFields:Fields={title:'',category:'',type:'',expiresOn:'',notes:'',relatedIds:[],tags:[]};
let capability='', session='';
async function api<T>(path:string,method='GET',body?:unknown):Promise<T>{
 const requestSession=session;
 const r=await fetch('/api'+path,{method,cache:'no-store',headers:{'X-Vault-Token':capability,'X-Vault-Session':requestSession,...(body!==undefined?{'Content-Type':'application/json'}:{})},...(body!==undefined?{body:JSON.stringify(body)}:{})});
 if(r.status===401&&requestSession===session)window.dispatchEvent(new Event('vault-session-expired'));
 if(!r.ok){let message='Request failed ('+r.status+').';try{const e=await r.json();if(e.error)message=e.error}catch{}throw new Error(message);}
 if(r.headers.get('Content-Type')?.includes('application/json'))return await r.json();
 return undefined as T;
}
function toBase64(file:File):Promise<string>{return new Promise((resolve,reject)=>{const reader=new FileReader();reader.onerror=()=>reject(Error('Could not read file.'));reader.onload=()=>resolve(String(reader.result).split(',')[1]);reader.readAsDataURL(file);});}
function bytes(n:number){return n<1024?n+' B':n<1024**2?(n/1024).toFixed(1)+' KB':(n/1024**2).toFixed(1)+' MB'}
function expiry(date:string){if(!date)return null;const today=new Date();today.setHours(0,0,0,0);const end=new Date(date+'T00:00:00');return Math.round((end.getTime()-today.getTime())/86400000);}
function Icon({name,size=20}:{name:string;size?:number}) {
 const paths:Record<string,React.ReactNode>={
  vault:<><rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="12" cy="12" r="4"/><path d="M12 8v8m-4-4h8M6 21v1m12-1v1"/></>,
  file:<><path d="M6 2h8l4 4v16H6zM14 2v5h5M9 12h6m-6 4h6"/></>,
  search:<><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></>,
  grid:<><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></>,
  calendar:<><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4m10-4v4M3 10h18m-9 4v3m0 0 2 1"/></>,
  check:<><rect x="4" y="3" width="16" height="18" rx="2"/><path d="m8 10 2 2 4-4m-6 8h8"/></>,
  settings:<><circle cx="12" cy="12" r="3"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3M5 5l2 2m10 10 2 2M5 19l2-2M17 7l2-2"/></>,
  lock:<><rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3m-4 4v3"/></>,
  plus:<path d="M12 5v14M5 12h14"/>,
  download:<><path d="M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4"/></>,
  x:<path d="m6 6 12 12M18 6 6 18"/>,
  arrow:<path d="m9 18 6-6-6-6"/>,
  shield:<><path d="m12 3 8 3v6c0 5-8 9-8 9s-8-4-8-9V6z"/><path d="m9 12 2 2 4-4"/></>,
  trash:<><path d="M4 7h16M9 7V4h6v3m3 0-1 14H7L6 7m4 4v6m4-6v6"/></>,
  upload:<><path d="M12 16V3m-5 5 5-5 5 5M4 17v4h16v-4"/></>
 };
 return <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name]||paths.file}</svg>;
}
function PreviewPane({doc}:{doc:Doc}){
 const [page,setPage]=useState(1),[pages,setPages]=useState(1),[src,setSrc]=useState(''),[text,setText]=useState(''),[error,setError]=useState(''),[busy,setBusy]=useState(true),[expanded,setExpanded]=useState(false);
 useEffect(()=>{const controller=new AbortController();let active=true,url='';setBusy(true);setError('');setSrc('');setText('');
 (async()=>{try{
  const r=await fetch('/api/documents/'+encodeURIComponent(doc.id)+'/preview?page='+page,{headers:{'X-Vault-Token':capability,'X-Vault-Session':session},cache:'no-store',signal:controller.signal});
  if(r.status===401)window.dispatchEvent(new Event('vault-session-expired'));
  if(!r.ok){let msg='Unable to render preview.';try{const j=await r.json();if(j.error)msg=j.error}catch{}throw Error(msg);}
  const p:Preview=await r.json();if(!active)return;setPages(p.pages);
  if(p.mime==='image/png'&&p.image){const raw=atob(p.image);const bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);url=URL.createObjectURL(new Blob([bytes],{type:'image/png'}));bytes.fill(0);setSrc(url);}
  else if(p.mime==='text/plain')setText(p.text??'');else throw Error('Invalid preview response.');
 }catch(e){if(active)setError((e as Error).message)}finally{if(active)setBusy(false)}})();
 return()=>{active=false;controller.abort();if(url)URL.revokeObjectURL(url)};
 },[doc.id,page]);
 useEffect(()=>{if(!expanded)return;const key=(e:KeyboardEvent)=>{if(e.key==='Escape')setExpanded(false)};window.addEventListener('keydown',key);return()=>window.removeEventListener('keydown',key)},[expanded]);
 return <section className={'preview-panel'+(expanded?' preview-expanded':'')} aria-label="Document preview">
  <div className="preview-toolbar"><div><h3>Document preview</h3><small>{doc.format} · stays in Vault</small></div><button className="secondary" onClick={()=>setExpanded(v=>!v)}>{expanded?'Close expanded view':'Expand'}</button></div>
  <div className="preview-surface">{busy?<div role="status" className="preview-status">Rendering document…</div>:error?<div role="alert" className="preview-status">{error}</div>:src?<img src={src} alt={'Preview of '+doc.title+', page '+page}/>:<pre className="preview-text">{text||'(Empty text document)'}</pre>}</div>
  {pages>1&&<div className="preview-pagination"><button className="secondary" disabled={busy||page<=1} onClick={()=>setPage(p=>p-1)}>Previous</button><span>Page {page} of {pages}</span><button className="secondary" disabled={busy||page>=pages} onClick={()=>setPage(p=>p+1)}>Next</button></div>}
  {doc.format==='TXT'&&<small className="preview-hint">Preview shows up to the first 100,000 characters.</small>}
 </section>;
}
function KeyFileField({file,onFile,generate=false}:{file:File|null;onFile:(file:File|null)=>void;generate?:boolean}){
 const [fileInputId,setFileInputId]=useState(0);
 function make(){const bytes=crypto.getRandomValues(new Uint8Array(32));const url=URL.createObjectURL(new Blob([bytes],{type:'application/octet-stream'}));bytes.fill(0);const a=document.createElement('a');a.href=url;a.download='vault-key-'+Date.now()+'.key';a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);onFile(null);setFileInputId(n=>n+1);}
 return <div className="keyfile-box">{generate&&<><h3>Separate key file</h3><p>Create a random key and keep it separately from your vault and backup, ideally on a USB drive. You need both the key file and passphrase to unlock. Losing either means losing access.</p><button type="button" className="secondary full" onClick={make}><Icon name="download"/> Generate and download key file</button></>}<label>{generate?'Select the saved key file to confirm':'Vault key file'}<input type="file" accept=".key,.bin,application/octet-stream" required key={fileInputId} onChange={e=>onFile(e.target.files?.[0]??null)}/></label>{file&&<small>{file.size===32?'Key file selected · 32 bytes':'Invalid key file size; select the original 32-byte file.'}</small>}</div>;
}
type AppItem={name:string;format:string;minKb:number;maxKb:number;width:number;height:number;evidence:string};
type SavedApplication={id:string;name:string;url:string;requirements:{item:AppItem;candidates:Doc[]}[]};
const emptyItem=():AppItem=>({name:'',format:'',minKb:0,maxKb:0,width:0,height:0,evidence:''});
function Converter({doc,requirement,file}:{doc:Pick<Doc,"id"|"title"|"format">;requirement?:AppItem;file?:File}){
 const [format,setFormat]=useState(requirement?.format||doc.format);
 const [width,setWidth]=useState(requirement?.width||0),[height,setHeight]=useState(requirement?.height||0);
 const [minKb,setMinKb]=useState(requirement?.minKb||0),[maxKb,setMaxKb]=useState(requirement?.maxKb||8000);
 const [page,setPage]=useState(1),[busy,setBusy]=useState(false),[message,setMessage]=useState(''),[failed,setFailed]=useState(false);
 const active=useRef(true);
 useEffect(()=>{active.current=true;return()=>{active.current=false}},[]);
 async function convert(e:FormEvent){e.preventDefault();if(busy)return;setBusy(true);setMessage('');setFailed(false);const current=session;
  try{
   const options={format,width:format==='PDF'||format==='TXT'?0:width,height:format==='PDF'||format==='TXT'?0:height,minBytes:minKb*1000,maxBytes:maxKb*1000,page};
   const body=file?{bytes:await toBase64(file),options}:options;
   if(!active.current||session!==current)return;
   const r=await fetch(file?'/api/convert-file':'/api/documents/'+encodeURIComponent(doc.id)+'/convert',{method:'POST',cache:'no-store',headers:{'Content-Type':'application/json','X-Vault-Token':capability,'X-Vault-Session':current},body:JSON.stringify(body)});
   if(r.status===401&&current===session)window.dispatchEvent(new Event('vault-session-expired'));
   if(!r.ok){let message='Conversion failed.';try{message=(await r.json()).error||message}catch{}throw Error(message)}
   const blob=await r.blob();if(!active.current||current!==session)return;
   if(blob.size<minKb*1000||blob.size>maxKb*1000)throw Error('Output is outside the requested size range.');
   const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download=doc.title.replace(/[\\/:*?"<>|]/g,'_').slice(0,100)+'-converted.'+format.toLowerCase();a.click();setTimeout(()=>URL.revokeObjectURL(url),3000);
   setMessage('Converted file downloaded: '+blob.size.toLocaleString()+' bytes. Original unchanged.');
  }catch(e){if(active.current&&current===session){setFailed(true);setMessage((e as Error).message)}}finally{if(active.current)setBusy(false)}
 }
 return <form className="converter-form" onSubmit={convert}>
  <p className="hint">{file?"Convert a temporary file without importing it. Vault does not save the input.":"Create a separate upload-ready copy. The encrypted original is unchanged."} Converted files download as plaintext; no document is uploaded to a website.</p>
  <div className="form-pair"><label>Output format<select value={format} disabled={busy} onChange={e=>setFormat(e.target.value)}>{(doc.format==='TXT'?['TXT']:['JPG','PNG','PDF']).map(f=><option key={f}>{f}</option>)}</select></label>
  {doc.format==='PDF'&&format!=='PDF'&&<label>PDF page<input type="number" min={1} max={500} required value={page} onChange={e=>setPage(Number(e.target.value))}/></label>}</div>
  <div className="form-pair"><label>Minimum size (KB)<input type="number" min={0} max={8192} required value={minKb} onChange={e=>setMinKb(Number(e.target.value))}/></label><label>Maximum size (KB)<input type="number" min={1} max={8192} required value={maxKb} onChange={e=>setMaxKb(Number(e.target.value))}/></label></div>
  {(format==='JPG'||format==='PNG')&&<><div className="form-pair"><label>Width (px, 0 = auto)<input type="number" min={0} max={1600} required value={width} onChange={e=>setWidth(Number(e.target.value))}/></label><label>Height (px, 0 = auto)<input type="number" min={0} max={1600} required value={height} onChange={e=>setHeight(Number(e.target.value))}/></label></div><small>Exact dimensions use white padding to preserve the entire image. Set both to 0 for automatic resizing.</small></>}
  {doc.format==='PDF'&&format==='PDF'&&<p className="hint">If compression is needed, PDF pages are rasterized (up to 20 pages). This can remove selectable text, signatures, form fields and links. Review the result before submission.</p>}
  <small>1 KB = 1,000 bytes. If the requested limits cannot be met, Vault won't download a noncompliant copy.</small>{(doc.format==='TXT')!==(format==='TXT')&&<p className="alert">Text files can only be exported as TXT. Select a compatible source or output format.</p>}
  {message&&<div role={failed?'alert':'status'} className={failed?'alert':'notice'}>{message}</div>}
  <button className="primary" disabled={busy||(doc.format==='TXT')!==(format==='TXT')||minKb>maxKb||((format==='JPG'||format==='PNG')&&((width===0)!==(height===0)))}><Icon name="download"/>{busy?'Converting locally…':'Convert & download'}</button>
 </form>
}
function DocumentConversion({doc}:{doc:Doc}){
 const [open,setOpen]=useState(false);
 return <section className="conversion-section"><button className="secondary full" onClick={()=>setOpen(v=>!v)}>{open?'Close conversion tool':'Convert / resize for upload'}</button>{open&&<Converter doc={doc}/>}</section>
}
function TemporaryConverter({requirement}:{requirement?:AppItem}){
 const [file,setFile]=useState<File|null>(null),[error,setError]=useState(''),[open,setOpen]=useState(false);
 const match=file?.name.match(/\.(pdf|png|jpe?g|txt)$/i);
 const format=match?.[1].toUpperCase().replace('JPEG','JPG')||'';
 return <div className="temporary-converter"><button type="button" className="secondary" onClick={()=>{setOpen(v=>!v);setFile(null);setError('')}}>{open?'Close temporary conversion':'Convert a file from your device'}</button>{open&&<div className="temporary-input"><p className="hint">Useful for photos and signatures with no searchable text. This does not bypass mandatory extraction for saved documents.</p><label>Choose a local file<input type="file" accept=".pdf,.png,.jpg,.jpeg,.txt" onChange={e=>{const f=e.target.files?.[0]??null;setError(f&&f.size>8*1024*1024?'Maximum 8 MiB.':'');setFile(f&&f.size<=8*1024*1024?f:null)}}/></label>{error&&<p role="alert">{error}</p>}{file&&format&&<Converter key={file.name+'-'+file.lastModified+'-'+file.size} doc={{id:'',title:file.name.replace(/\.[^.]+$/,''),format}} requirement={requirement} file={file}/>}</div>}</div>
}
function ApplicationPanel({docs}:{docs:Doc[]}){
 const [apps,setApps]=useState<SavedApplication[]>([]),[editing,setEditing]=useState<string|null>(null),[name,setName]=useState(''),[url,setUrl]=useState(''),[text,setText]=useState(''),[items,setItems]=useState<AppItem[]>([]),[busy,setBusy]=useState(false),[message,setMessage]=useState(''),[failed,setFailed]=useState(false),[selection,setSelection]=useState<{app:string;index:number;doc:string}|null>(null);
 const active=useRef(true);
 async function load(){const current=session;const data=await api<SavedApplication[]>('/applications');if(active.current&&current===session)setApps(data)}
 useEffect(()=>{active.current=true;load().catch(e=>{if(active.current){setFailed(true);setMessage(e.message)}});return()=>{active.current=false}},[docs]);
 function reset(){setEditing(null);setName('');setUrl('');setText('');setItems([]);setSelection(null)}
 async function task(fn:()=>Promise<void>){if(busy)return;setBusy(true);setMessage('');setFailed(false);try{await fn()}catch(e){if(active.current){setFailed(true);setMessage((e as Error).message)}}finally{if(active.current)setBusy(false)}}
 function patch(i:number,values:Partial<AppItem>){setItems(old=>old.map((v,j)=>i===j?{...v,...values}:v))}
 async function analyze(fromText:boolean){await task(async()=>{
  const current=session;
  const result=await api<AppItem[]>('/applications/analyze','POST',fromText?{text}:{url});
  if(!active.current||current!==session)return;
  setItems(old=>[...old,...result.filter(r=>!old.some(i=>i.name.toLowerCase()===r.name.toLowerCase()))].slice(0,30));
  setMessage(result.length?'Review the suggested requirements against the actual application before saving.':'No recognized requirements found. Add them manually or paste the relevant instructions.');
 })}
 async function save(e:FormEvent){e.preventDefault();await task(async()=>{await api('/applications'+(editing?'/'+editing:''),editing?'PUT':'POST',{name,url,items});reset();await load();setMessage('Application checklist saved in your encrypted vault.');})}
 return <div className="application-workspace">
  <section className="panel"><h2>Prepare an upload-ready file</h2><p>Resize, compress or change the format of a file without adding it to Vault.</p><TemporaryConverter/></section>
  <section className="panel application-builder">
   <h2>{editing?'Edit application checklist':'Create an application checklist'}</h2>
   <p>Read a public application page or paste its document instructions. Review the suggested list and add any missing requirements before saving.</p>
   <form onSubmit={save}>
    <label>Application name<input required maxLength={120} value={name} onChange={e=>setName(e.target.value)} placeholder="e.g. Graduate application"/></label>
    <label>Application link (optional)<input type="url" maxLength={2048} value={url} onChange={e=>setUrl(e.target.value)} placeholder="https://…"/></label>
    <div className="inline-actions"><button type="button" className="secondary" disabled={busy||!url.startsWith('https://')} onClick={()=>analyze(false)}>{busy?'Working…':'Read public website'}</button><small>Online request sends only the URL to the website. Never paste private sign-in links or access tokens.</small></div>
    <label>Paste page requirements (works offline)<textarea rows={4} maxLength={100000} value={text} onChange={e=>setText(e.target.value)} placeholder="Paste the document requirements and upload specifications here."/></label>
    <div className="inline-actions"><button className="secondary" type="button" disabled={busy||!text.trim()} onClick={()=>analyze(true)}>Extract requirements from text</button><button type="button" className="secondary" disabled={busy||items.length>=30} onClick={()=>setItems(old=>[...old,emptyItem()])}>+ Add requirement</button></div>
    {items.map((item,i)=><div className="requirement-editor" key={i}><div className="inline-actions"><label>Document required<input required maxLength={100} value={item.name} onChange={e=>patch(i,{name:e.target.value})}/></label><button aria-label={'Remove requirement '+(i+1)} className="icon-btn" type="button" disabled={busy} onClick={()=>setItems(old=>old.filter((_,j)=>j!==i))}><Icon name="x"/></button></div>
     <div className="form-pair"><label>Format<select value={item.format} onChange={e=>patch(i,{format:e.target.value,...(['PDF','TXT'].includes(e.target.value)?{width:0,height:0}:{})})}><option value="">Not specified</option>{['PDF','JPG','PNG','TXT'].map(f=><option key={f}>{f}</option>)}</select></label><label>Minimum KB (0 = none)<input type="number" min={0} max={8192} required value={item.minKb} onChange={e=>patch(i,{minKb:Number(e.target.value)})}/></label><label>Maximum KB (0 = unspecified)<input type="number" min={0} max={8192} required value={item.maxKb} onChange={e=>patch(i,{maxKb:Number(e.target.value)})}/></label></div>
     {!['PDF','TXT'].includes(item.format)&&<div className="form-pair"><label>Width px (0 = unspecified)<input type="number" min={0} max={1600} required value={item.width} onChange={e=>patch(i,{width:Number(e.target.value)})}/></label><label>Height px (0 = unspecified)<input type="number" min={0} max={1600} required value={item.height} onChange={e=>patch(i,{height:Number(e.target.value)})}/></label></div>}
     <label>Source instruction / notes<textarea rows={2} maxLength={500} value={item.evidence} onChange={e=>patch(i,{evidence:e.target.value})}/></label>
    </div>)}
    {message&&<div className={failed?'alert':'notice'} role={failed?'alert':'status'}>{message}</div>}
    <div className="inline-actions"><button className="primary" disabled={busy||!items.length}>Save reviewed checklist</button>{editing&&<button type="button" className="secondary" disabled={busy} onClick={reset}>Cancel edit</button>}</div>
   </form>
  </section>
  {apps.length>0&&<h2>Saved applications</h2>}
  {apps.map(a=><section className="panel saved-application" key={a.id}>
   <div className="inline-actions"><h2>{a.name}</h2><button className="secondary" disabled={busy} onClick={()=>{setEditing(a.id);setName(a.name);setUrl(a.url);setText('');setItems(a.requirements.map(r=>({...r.item})));setSelection(null);window.scrollTo(0,0)}}>Edit</button><button className="danger-text" disabled={busy} onClick={()=>{if(window.confirm('Delete this application checklist? Documents will stay in Vault.'))void task(async()=>{await api('/applications/'+a.id,'DELETE');if(editing===a.id)reset();await load()})}}>Delete</button></div>
   {a.url&&<p className="source-url">{a.url}</p>}
   <p>{a.requirements.filter(r=>r.candidates.length>0).length} of {a.requirements.length} requirements have possible document matches. Check each item before submitting.</p>
   {a.requirements.map((r,i)=>{const item=r.item;const selected=selection?.app===a.id&&selection.index===i?docs.find(d=>d.id===selection.doc):undefined;return <div className="app-requirement" key={i}><div className="inline-actions"><strong>{item.name}</strong><span className={r.candidates.length?'checkmark yes':'checkmark'}>{r.candidates.length?'✓':'–'}</span><small>{r.candidates.length?'Possible match':'Missing / unmatched'}</small></div>
    <div className="tag-list">{item.format&&<span className="category">{item.format}</span>}{(item.minKb>0||item.maxKb>0)&&<span className="category">{item.minKb>0?item.minKb+' KB min':''}{item.minKb>0&&item.maxKb>0?' · ':''}{item.maxKb>0?item.maxKb+' KB max':''}</span>}{item.width>0&&<span className="category">{item.width} × {item.height} px</span>}</div>
    {item.evidence&&<p className="hint">{item.evidence}</p>}
    <label>Select a document to prepare<select value={selected?.id??''} onChange={e=>setSelection(e.target.value?{app:a.id,index:i,doc:e.target.value}:null)}><option value="">Choose a document</option>{r.candidates.length>0&&<optgroup label="Suggested matches">{r.candidates.map(d=><option value={d.id} key={d.id}>{d.title} ({d.format}, {bytes(d.size)})</option>)}</optgroup>}<optgroup label="Other documents">{docs.filter(d=>!r.candidates.some(c=>c.id===d.id)).map(d=><option value={d.id} key={d.id}>{d.title} ({d.format}, {bytes(d.size)})</option>)}</optgroup></select></label>
    {selected&&<Converter key={a.id+'-'+i+'-'+selected.id} doc={selected} requirement={item}/>}<TemporaryConverter requirement={item}/>
   </div>})}
  </section>)}
 </div>
}

function App(){
 const [status,setStatus]=useState<Status|null>(null);
 const [docs,setDocs]=useState<Doc[]>([]);
 const [results,setResults]=useState<Doc[]|null>(null);
 const [checks,setChecks]=useState<Checklist[]>([]);
 const [tab,setTab]=useState('Documents');
 const [search,setSearch]=useState('');
 const [category,setCategory]=useState('All categories');
 const [detail,setDetail]=useState<Detail|null>(null);
 const [modal,setModal]=useState<'import'|'edit'|null>(null);
 const [fields,setFields]=useState<Fields>(initialFields);
 const [tagInput,setTagInput]=useState('');
 const [customType,setCustomType]=useState(false);
 const [file,setFile]=useState<File|null>(null);
 const [password,setPassword]=useState('');
 const [confirmPassword,setConfirmPassword]=useState('');
 const [restoreFile,setRestoreFile]=useState<File|null>(null);
 const [keyFile,setKeyFile]=useState<File|null>(null);
 const [restoreNeedsKey,setRestoreNeedsKey]=useState(true);
 const [keyUpgrade,setKeyUpgrade]=useState(false);
 const [restoring,setRestoring]=useState(false);
 const [pending,setPending]=useState(false);
 const [error,setError]=useState('');
 const [notice,setNotice]=useState('');
 const [confirmDelete,setConfirmDelete]=useState(false);
 const generation=useRef(0);const unlocked=useRef(false);
 const clear=useCallback(()=>{session='';generation.current++;unlocked.current=false;setDocs([]);setResults(null);setChecks([]);setDetail(null);setModal(null);setFile(null);setFields(initialFields);setTagInput('');setCustomType(false);setKeyFile(null);setKeyUpgrade(false);setSearch('');setCategory('All categories');setConfirmDelete(false);setNotice('');setPassword('');setConfirmPassword('');setRestoreFile(null);setRestoring(false);setTab('Documents');},[]);
 useEffect(()=>{const expired=()=>{clear();setStatus(s=>s?{...s,unlocked:false,count:0,usedBytes:0}:null);setError('Vault session expired. Unlock again.')};window.addEventListener('vault-session-expired',expired);return()=>window.removeEventListener('vault-session-expired',expired)},[clear]);
 const refresh=useCallback(async()=>{
  const epoch=generation.current;
  const s=await api<Status>('/status');
  if(epoch!==generation.current)return;
  setStatus(s);
  if(!s.unlocked){if(unlocked.current)clear();return;}
  unlocked.current=true;
  const [documents,checklists]=await Promise.all([api<Doc[]>('/documents'),api<Checklist[]>('/checklists')]);
  if(epoch===generation.current&&unlocked.current){setDocs(documents);setChecks(checklists);}
 },[clear]);
 useEffect(()=>{let active=true;(async()=>{try{const r=await fetch('/api/bootstrap',{cache:'no-store'});if(!r.ok)throw Error('Cannot connect to local Vault.');const b=await r.json();if(b.version!=='0.5.0')throw Error('Older Vault service detected. Stop the old CMD window, rebuild and launch version 0.5.0.');capability=b.token;if(active)await refresh()}catch(e){if(active)setError((e as Error).message)}})();return()=>{active=false}},[refresh]);
 useEffect(()=>{const onHide=()=>{if(session){const old=session;session='';void fetch('/api/lock',{method:'POST',keepalive:true,cache:'no-store',headers:{'X-Vault-Token':capability,'X-Vault-Session':old,'Content-Type':'application/json'},body:'{}'}).catch(()=>{});clear()}};const onShow=(e:PageTransitionEvent)=>{if(e.persisted)location.reload()};window.addEventListener('pagehide',onHide);window.addEventListener('pageshow',onShow);return()=>{window.removeEventListener('pagehide',onHide);window.removeEventListener('pageshow',onShow)}},[clear]);
 useEffect(()=>{if(!status?.unlocked)return;const timer=setInterval(()=>{const active=session;api<Status>('/status').then(s=>{if(active!==session)return;if(!s.unlocked){clear();setStatus(s);setError('Vault locked or unlocked in another tab.')}}).catch(()=>{if(active!==session)return;clear();setStatus(null);setError('Local service disconnected. Reload to reconnect.');})},3000);return()=>clearInterval(timer)},[status?.unlocked,clear]);
 // Debounced queries use server-side search over encrypted-at-rest extracted text.
 useEffect(()=>{if(!status?.unlocked||!search.trim()){setResults(null);return;}const epoch=generation.current;let active=true;const timer=setTimeout(()=>{api<Doc[]>('/documents?q='+encodeURIComponent(search.trim())).then(d=>{if(active&&epoch===generation.current)setResults(d)}).catch(()=>{})},250);return()=>{active=false;clearTimeout(timer)}},[search,status?.unlocked,docs]);
 async function action(task:()=>Promise<void>){if(pending)return;setPending(true);setError('');setNotice('');try{await task()}catch(e){setError((e as Error).message)}finally{setPending(false)}}
 async function authenticate(e:FormEvent){e.preventDefault();await action(async()=>{if(!status)throw Error('Local service unavailable.');if(!status.initialized&&!restoring&&password!==confirmPassword)throw Error('Passphrases do not match.');
  const requires=restoring?restoreNeedsKey:status.keyFileRequired;
  if(requires&&(!keyFile||keyFile.size!==32))throw Error('Select the saved 32-byte Vault key file.');
  const factor=requires&&keyFile?await toBase64(keyFile):null;
  if(restoring){if(!restoreFile)throw Error('Select an encrypted backup.');if(restoreFile.size>52*1024*1024)throw Error('Backup too large.');await api('/restore','POST',{password,keyFile:factor,bytes:await toBase64(restoreFile)});setRestoring(false);setRestoreFile(null);setNotice('Backup restored. Unlock it using its original credentials.');}
  else {const auth=await api<Auth>(status.initialized?'/unlock':'/create','POST',{password,keyFile:factor});session=auth.session;}
  setPassword('');setConfirmPassword('');setKeyFile(null);await refresh();
 });}
 async function lock(){await action(async()=>{const old=session;clear();setStatus(s=>s?{...s,unlocked:false,count:0,usedBytes:0}:null);try{const r=await fetch('/api/lock',{method:'POST',cache:'no-store',headers:{'X-Vault-Token':capability,'X-Vault-Session':old,'Content-Type':'application/json'},body:'{}'});if(!r.ok&&r.status!==401)throw Error('Lock request failed; the inactive session will expire automatically.');}catch(e){throw e}})}
 function openImport(){setFile(null);setFields(initialFields);setTagInput('');setCustomType(false);setModal('import');setDetail(null);setError('');}
 function edit(){if(detail){setFields({...detail.document});setTagInput((detail.document.tags??[]).join(', '));setCustomType(false);setModal('edit');setError('');}}
 function openDetail(id:string){const epoch=generation.current;void action(async()=>{const d=await api<Detail>('/documents/'+id);if(epoch===generation.current){setDetail(d);setConfirmDelete(false)}})}
 async function save(e:FormEvent){e.preventDefault();await action(async()=>{
  const payload={...fields,tags:tagInput.split(',').map(t=>t.trim()).filter(Boolean)};
  if(payload.tags.length>12||payload.tags.some(t=>t.length>32))throw Error('Use up to 12 tags, each up to 32 characters.');
  if(modal==='import'){if(!file)throw Error('Choose a document.');if(file.size>8*1024*1024)throw Error('Maximum file size is 8 MiB.');await api('/documents','POST',{fields:{...payload,title:fields.title.trim()||file.name},bytes:await toBase64(file),extract:true});}
  else if(detail)await api('/documents/'+detail.document.id,'PUT',payload);
  setModal(null);setDetail(null);setFile(null);setFields(initialFields);setTagInput('');setCustomType(false);await refresh();setNotice('Document saved.');
 });}
 async function download(path:string,name:string){await action(async()=>{const active=session;const r=await fetch('/api'+path,{headers:{'X-Vault-Token':capability,'X-Vault-Session':session},cache:'no-store'});if(r.status===401&&active===session)window.dispatchEvent(new Event('vault-session-expired'));if(!r.ok)throw Error('Download failed.');const blob=await r.blob();if(active!==session)return;const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),5000);setNotice(path==='/backup'?'Encrypted backup exported.':'Original exported as plaintext. Keep it safe.')})}
 const typeOptions=[...new Set([...types,...docs.map(d=>d.type)])];
 const source=results??docs;
 const filtered=source.filter(d=>(category==='All categories'||d.category===category)&&(tab!=='Expiring'||(expiry(d.expiresOn)!==null&&expiry(d.expiresOn)!<=30)));
 const expiring=docs.filter(d=>expiry(d.expiresOn)!==null&&expiry(d.expiresOn)!<=30).length;
 const incomplete=checks.reduce((s,c)=>s+c.requirements.filter(r=>!r.available).length,0);
 const safeTitle=(s:string)=>s.replace(/[\\/:*?"<>|\x00-\x1f]/g,'_').slice(0,100);
 if(!status||!status.unlocked)return <div className="auth-page"><div className="auth-hero"><div className="brand"><Icon name="vault" size={33}/>vault<span>.</span></div><div className="auth-heading"><div className="eyebrow">YOUR PERSONAL DOCUMENT SPACE</div><h1>Your life,<br/>in your hands.</h1><p>Organize essential paperwork on your own device. No account. No cloud.</p><div className="privacy-tag"><Icon name="shield"/> Local encrypted storage</div></div><div className="auth-footer">VAULT / 0.5.0 · Experimental open-source MVP</div></div><main className="auth-main"><div className="auth-form"><div className="auth-icon"><Icon name="lock" size={30}/></div><h2>{!status?'Connecting to Vault':restoring?'Restore backup':status.initialized?'Unlock your vault':'Create your vault'}</h2><p>{!status?'Start the local service and open this page again.':restoring?'Choose your encrypted backup and enter its original passphrase.':status.initialized?(status.keyFileRequired?'Enter your passphrase and select your separate key file.':'Enter the master passphrase for your legacy vault.'): 'Choose a long passphrase and a separate key file. There is no password reset.'}</p>{error&&<div className="alert" role="alert">{error}</div>}{notice&&<div className="notice" role="status">{notice}</div>}{status?<form onSubmit={authenticate}>
 {restoring&&<label>Encrypted backup<input type="file" required accept=".bin" onChange={async e=>{const f=e.target.files?.[0]??null;setRestoreFile(f);setKeyFile(null);setRestoreNeedsKey(true);if(f){const h=new Uint8Array(await f.slice(0,6).arrayBuffer());setRestoreNeedsKey(h.length!==6||h[5]!==1);}}}/></label>}
 <label>Master passphrase<input type="password" autoComplete={status.initialized||restoring?'current-password':'new-password'} required maxLength={256} minLength={!status.initialized&&!restoring?12:1} value={password} onChange={e=>setPassword(e.target.value)} placeholder="Enter your passphrase"/></label>
 {!status.initialized&&!restoring&&<label>Confirm passphrase<input type="password" autoComplete="new-password" required value={confirmPassword} onChange={e=>setConfirmPassword(e.target.value)} placeholder="Repeat your passphrase"/></label>}
 {(restoring?restoreNeedsKey:status.keyFileRequired)&&<KeyFileField file={keyFile} onFile={setKeyFile} generate={!status.initialized&&!restoring}/>}
 <button className="primary full" disabled={pending}>{pending?'Please wait…':restoring?'Restore encrypted backup':status.initialized?'Unlock vault':'Create vault'} <Icon name="arrow"/></button>
 {!status.initialized&&<button type="button" className="subtle full" onClick={()=>{setRestoring(!restoring);setPassword('');setConfirmPassword('');setKeyFile(null);setError('')}}>{restoring?'Create a new vault instead':'Restore an existing encrypted backup'}</button>}
 </form>:<button className="primary" onClick={()=>location.reload()}>Reconnect</button>}<div className="caution"><Icon name="shield" size={18}/> Experimental build. Use synthetic documents only until independent security review.</div></div></main></div>;
 return <div className="shell"><aside className="sidebar"><div className="brand"><Icon name="vault" size={29}/>vault<span>.</span></div><div className="workspace-label">PERSONAL WORKSPACE</div><nav aria-label="Workspace">{[{name:'Documents',icon:'grid'},{name:'Expiring',icon:'calendar'},{name:'Checklists',icon:'check'},{name:'Applications',icon:'file'},{name:'Settings',icon:'settings'}].map(n=><button key={n.name} className={tab===n.name?'active':''} onClick={()=>{setTab(n.name);setDetail(null);setSearch('');setCategory('All categories')}}><Icon name={n.icon}/>{n.name}{n.name==='Expiring'&&expiring>0&&<span className="nav-count">{expiring}</span>}</button>)}</nav><div className="sidebar-bottom"><div className="local"><span/> Local vault unlocked</div><button className="lock-button" onClick={lock} disabled={pending}><Icon name="lock"/> Lock vault</button><small>Experimental · 0.5.0</small></div></aside><main className="main"><header className="topbar"><div className="breadcrumb">Workspace <Icon name="arrow" size={14}/> {tab}</div><div className="top-controls"><span className="offline"><span/> Local only</span><button className="primary" onClick={openImport} disabled={pending}><Icon name="plus"/> Import document</button></div></header><div className="content"><div className="heading"><div><h1>{tab==='Documents'?'Your documents':tab==='Expiring'?'Expiry tracker':tab}</h1><p>{tab==='Documents'?'Find and organize everything in your vault.':tab==='Expiring'?'Documents expiring in the next 30 days and overdue.':tab==='Checklists'?'Track paperwork for example life events.':tab==='Applications'?'Prepare documents for specific applications.':'Manage your local vault and encrypted backups.'}</p></div></div>{error&&<div className="alert" role="alert">{error}<button className="icon-btn" onClick={()=>setError('')} aria-label="Dismiss error"><Icon name="x"/></button></div>}{notice&&<div className="notice" role="status">{notice}<button className="icon-btn" onClick={()=>setNotice('')} aria-label="Dismiss message"><Icon name="x"/></button></div>}
 {(tab==='Documents'||tab==='Expiring')&&<><div className="metrics"><div className="metric"><div><span>Documents</span><strong>{docs.length}</strong></div><Icon name="file" size={24}/></div><div className="metric"><div><span>Needs attention</span><strong>{expiring}</strong></div><Icon name="calendar" size={24}/></div><div className="metric"><div><span>Missing requirements</span><strong>{incomplete}</strong></div><Icon name="check" size={24}/></div></div><section className="table-card"><div className="table-toolbar"><h2>{tab==='Expiring'?'Upcoming & overdue':'All documents'}</h2><div className="search"><Icon name="search" size={18}/><input aria-label="Search documents" placeholder="Search documents or text" value={search} onChange={e=>setSearch(e.target.value)}/></div><select aria-label="Filter category" value={category} onChange={e=>setCategory(e.target.value)}><option>All categories</option>{categories.map(c=><option key={c}>{c}</option>)}</select></div>{filtered.length?<div className="table-scroll"><table><thead><tr><th>Document name</th><th>Category</th><th>Expiry</th><th>Size</th><th></th></tr></thead><tbody>{filtered.map(d=>{const days=expiry(d.expiresOn);return <tr key={d.id}><td><button className="doc-name" onClick={()=>openDetail(d.id)}><div className="file-icon"><Icon name="file" size={23}/><span>{d.format}</span></div><span><strong>{d.title}</strong><small>{d.type}{d.tags?.length?" · "+d.tags.join(", "):""}</small></span></button></td><td><span className="category">{d.category}</span></td><td>{days===null?'—':<span className={days<=30?'expiry soon':'expiry'}>{days<0?'Overdue':days===0?'Today':d.expiresOn}</span>}</td><td>{bytes(d.size)}</td><td><button className="icon-btn" aria-label={'Open '+d.title} onClick={()=>openDetail(d.id)}><Icon name="arrow"/></button></td></tr>})}</tbody></table></div>:<div className="empty"><div className="empty-icon"><Icon name="file" size={32}/></div><h3>{docs.length?'No matching documents':'Your vault is empty'}</h3><p>{docs.length?'Try a different search or category.':'Import a fictional PDF, image or text file to get started.'}</p>{!docs.length&&<button className="primary" onClick={openImport}><Icon name="plus"/> Import a document</button>}</div>}<div className="table-footer">{filtered.length} document{filtered.length===1?'':'s'} shown <span>{bytes(status.usedBytes)} / {status.limitMiB} MiB used</span></div></section></>}
 {tab==='Checklists'&&<div className="check-grid">{checks.map(c=>{const done=c.requirements.filter(r=>r.available).length;return <section className="panel" key={c.name}><h2>{c.name}</h2><p>{done} of {c.requirements.length} document types available</p><progress value={done} max={c.requirements.length}/><ul className="requirements">{c.requirements.map(r=><li key={r.type}><span className={r.available?'checkmark yes':'checkmark'}>{r.available?'✓':'–'}</span>{r.type}<small>{r.available?'Available':'Missing'}</small></li>)}</ul></section>})}<p className="hint">Example templates only. Requirements vary by organization, and a matching file does not prove eligibility.</p></div>}
 {tab==='Applications'&&<ApplicationPanel docs={docs}/>}
 {tab==='Settings'&&<div className="settings-grid"><section className="panel"><Icon name="shield" size={28}/><h2>Encrypted storage</h2><p>Documents and metadata are encrypted with AES-256-GCM. Argon2id derives the key {status.keyFileRequired?'from your passphrase and separate key file.':'from your passphrase (legacy mode).'} The session auto-locks after five minutes without a document operation.</p><button className="secondary" onClick={lock}><Icon name="lock"/> Lock now</button></section><section className="panel"><Icon name="shield" size={28}/><h2>Key file protection</h2><p>{status.keyFileRequired?"Enabled. Both your passphrase and original key file are required to unlock and restore new backups. Store them separately.":"This vault uses legacy password-only encryption. Upgrade to require a separate random key file. Export a backup before upgrading."}</p>{!status.keyFileRequired&&<button className="primary" onClick={()=>{setKeyUpgrade(true);setPassword('');setKeyFile(null);setError('')}}>Enable key file protection</button>}</section><section className="panel"><Icon name="download" size={28}/><h2>Backup your vault</h2><p>Export an encrypted copy. Restore into an empty Vault using its passphrase and key file, if applicable. Keep the key file separate from the backup.</p><button className="primary" onClick={()=>download('/backup','vault-backup.bin')} disabled={pending}><Icon name="download"/> Export encrypted backup</button></section><section className="panel"><h2>Storage limit</h2><p>{bytes(status.usedBytes)} of {status.limitMiB} MiB of source files. Each document can be up to 8 MiB.</p><progress value={status.usedBytes} max={status.limitMiB*1024*1024}/></section><section className="panel warning-panel"><h2>Prototype limitations</h2><p>Use synthetic data only. The application is not audited. Text extraction is mandatory. Images and scanned PDFs require local Tesseract. Preview rendering uses bounded child processes, not an OS sandbox. Native installer, parser sandbox and recovery-key support are not included.</p></section></div>}
 <footer className="footer"><Icon name="shield" size={16}/> Your documents stay on this device by default. Experimental build; use fictional data.</footer></div></main>
 {detail&&<div className="overlay" onClick={()=>{setDetail(null);setConfirmDelete(false)}}><section className="drawer" role="dialog" aria-modal="true" aria-label="Document details" onClick={e=>e.stopPropagation()}><div className="drawer-top"><span className="eyebrow">DOCUMENT DETAILS</span><button className="icon-btn" aria-label="Close details" onClick={()=>setDetail(null)}><Icon name="x"/></button></div>{error&&<div className="alert" role="alert">{error}</div>}<div className="detail-title"><div className="file-icon large"><Icon name="file" size={35}/><span>{detail.document.format}</span></div><div><h2>{detail.document.title}</h2><p>{detail.document.category} · {detail.document.type}</p></div></div><dl><dt>Expiry</dt><dd>{detail.document.expiresOn||'Not set'}</dd><dt>Size</dt><dd>{bytes(detail.document.size)}</dd><dt>Text extraction</dt><dd>{detail.document.extraction}</dd><dt>Tags</dt><dd><div className="tag-list">{(detail.document.tags??[]).map(t=><span className="category" key={t}>{t}</span>)}{!detail.document.tags?.length&&"None"}</div></dd><dt>Notes</dt><dd>{detail.document.notes||'None'}</dd></dl><h3>Related documents</h3><div className="related">{detail.document.relatedIds.length?detail.document.relatedIds.map(id=><button className="secondary" key={id} onClick={()=>openDetail(id)}>{docs.find(d=>d.id===id)?.title??'Document'}</button>):<p>No links yet.</p>}</div><PreviewPane key={detail.document.id} doc={detail.document}/><div className="extraction-heading"><h3>Extracted text</h3><button className="secondary" disabled={pending} onClick={()=>action(async()=>{const epoch=generation.current;const d=await api<Detail>('/documents/'+detail.document.id+'/extract','POST',{});if(epoch===generation.current){setDetail(d);await refresh();setNotice('Searchable text updated.')}})}>Extract again</button></div><pre className="excerpt">{detail.text||'No extracted text available for this older record. Select Extract again to update it.'}</pre><div className="drawer-actions"><button className="secondary" onClick={edit}>Edit details</button><button className="primary" onClick={()=>download('/documents/'+detail.document.id+'/download',safeTitle(detail.document.title)+'.'+detail.document.format.toLowerCase())}><Icon name="download"/> Export original</button></div><p className="hint">Export creates an unencrypted copy outside Vault.</p><DocumentConversion key={detail.document.id} doc={detail.document}/>{confirmDelete?<div className="delete-box"><p>Remove this item from the active vault? Existing backups may still contain it.</p><button className="danger" onClick={()=>action(async()=>{await api('/documents/'+detail.document.id,'DELETE');setDetail(null);setConfirmDelete(false);await refresh();setNotice('Document deleted.')})}>Delete document</button><button className="subtle" onClick={()=>setConfirmDelete(false)}>Cancel</button></div>:<button className="danger-text" onClick={()=>setConfirmDelete(true)}><Icon name="trash" size={18}/> Delete document</button>}</section></div>}
 {modal&&<div className="overlay modal-bg" onClick={()=>{if(!pending)setModal(null)}}><section className="modal" role="dialog" aria-modal="true" aria-label={modal==='import'?'Import document':'Edit document'} onClick={e=>e.stopPropagation()}><div className="drawer-top"><h2>{modal==='import'?'Import document':'Edit document'}</h2><button className="icon-btn" disabled={pending} aria-label="Close form" onClick={()=>setModal(null)}><Icon name="x"/></button></div>{error&&<div className="alert" role="alert">{error}</div>}<form onSubmit={save}>{modal==='import'&&<label className="drop"><Icon name="upload" size={26}/><strong>{file?.name??'Choose a fictional document'}</strong><small>PDF, PNG, JPG or TXT · up to 8 MiB</small><input type="file" accept=".pdf,.png,.jpg,.jpeg,.txt" required onChange={e=>{const f=e.target.files?.[0]??null;setFile(f);if(f)setFields(old=>({...old,title:f.name.replace(/\.[^.]+$/,'')}))}}/></label>}<label>Title<input required value={fields.title} maxLength={180} onChange={e=>setFields({...fields,title:e.target.value})}/></label><div className="form-grid"><label>Category<select value={fields.category} onChange={e=>setFields({...fields,category:e.target.value})}><option value="">Auto classify</option>{categories.map(c=><option key={c}>{c}</option>)}</select></label><label>Document type<select value={customType?"__custom__":fields.type} onChange={e=>{setCustomType(e.target.value==="__custom__");setFields({...fields,type:e.target.value==="__custom__"?"":e.target.value})}}><option value="">Auto classify</option>{typeOptions.map(t=><option key={t}>{t}</option>)}<option value="__custom__">+ Custom document type</option></select></label></div>{customType&&<label>Custom document type<input required maxLength={50} value={fields.type} onChange={e=>setFields({...fields,type:e.target.value})} placeholder="e.g. Rank card or Offer letter"/></label>}<label>Tags (comma separated)<input value={tagInput} onChange={e=>setTagInput(e.target.value)} placeholder="e.g. College, Admissions, 2027"/><small>Up to 12 searchable tags, each 32 characters.</small></label><label>Expiry date (optional)<input type="date" value={fields.expiresOn} onChange={e=>setFields({...fields,expiresOn:e.target.value})}/></label><label>Notes<textarea value={fields.notes} maxLength={2000} onChange={e=>setFields({...fields,notes:e.target.value})} rows={3}/></label>{docs.filter(d=>d.id!==detail?.document.id).length>0&&<fieldset><legend>Related documents</legend><div className="links">{docs.filter(d=>d.id!==detail?.document.id).map(d=><label className="checkbox" key={d.id}><input type="checkbox" checked={fields.relatedIds.includes(d.id)} onChange={e=>setFields({...fields,relatedIds:e.target.checked?[...fields.relatedIds,d.id]:fields.relatedIds.filter(id=>id!==d.id)})}/>{d.title}</label>)}</div></fieldset>}{modal==='import'&&<div className="extraction-note"><Icon name="shield" size={18}/> Text is extracted locally before saving. Imports without readable text are rejected; images and scanned PDFs require Tesseract.</div>}<div className="form-actions"><button type="button" className="secondary" onClick={()=>setModal(null)} disabled={pending}>Cancel</button><button className="primary" disabled={pending}>{pending?'Saving…':'Save document'}</button></div></form></section></div>}
 {keyUpgrade&&<div className="overlay modal-bg" onClick={()=>{if(!pending){setKeyUpgrade(false);setKeyFile(null);setPassword('')}}}><section className="modal" role="dialog" aria-modal="true" aria-label="Enable key file" onClick={e=>e.stopPropagation()}><div className="drawer-top"><h2>Enable key file protection</h2><button className="icon-btn" disabled={pending} aria-label="Cancel" onClick={()=>{setKeyUpgrade(false);setPassword('');setKeyFile(null)}}><Icon name="x"/></button></div><p className="hint">Your active vault will be re-encrypted. Existing backups remain password-only; save the new key file separately and export a fresh backup after upgrading.</p>{error&&<div className="alert">{error}</div>}<form onSubmit={e=>{e.preventDefault();void action(async()=>{if(!keyFile||keyFile.size!==32)throw Error('Select the saved 32-byte key file.');const a=await api<Auth>('/enable-key-file','POST',{password,keyFile:await toBase64(keyFile)});session=a.session;setStatus(a.status);setPassword('');setKeyFile(null);setKeyUpgrade(false);await refresh();setNotice('Key file protection enabled. Export a new encrypted backup.');})}}><label>Current master passphrase<input type="password" required autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)}/></label><KeyFileField file={keyFile} onFile={setKeyFile} generate/><div className="form-actions"><button type="button" className="secondary" disabled={pending} onClick={()=>{setKeyUpgrade(false);setPassword('');setKeyFile(null)}}>Cancel</button><button className="primary" disabled={pending}>{pending?'Re-encrypting…':'Enable protection'}</button></div></form></section></div>}
 </div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
