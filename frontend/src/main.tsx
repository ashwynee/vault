import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import './styles.css';
type Document = { id: string; title: string; category: string; expiresOn: string | null };
type Catalog = { mode: string; documents: Document[]; requiredTitles: string[] };
function App() {
 const [data,setData]=useState<Catalog|null>(null);
 const [error,setError]=useState(false);
 const [query,setQuery]=useState('');
 const [category,setCategory]=useState('All');
 const [selected,setSelected]=useState<Document|null>(null);
 useEffect(()=>{const controller=new AbortController();fetch('/api/demo',{signal:controller.signal}).then(r=>{if(!r.ok)throw Error('API unavailable');return r.json()}).then((d:Catalog)=>{if(d.mode!=='synthetic-only')throw Error('Unexpected mode');setData(d)}).catch(e=>{if(e.name!=='AbortError')setError(true)});return()=>controller.abort()},[]);
 const docs=data?.documents??[];
 const categories=['All',...new Set(docs.map(d=>d.category))];
 const visible=docs.filter(d=>(category==='All'||category===d.category)&&[d.title,d.category].some(t=>t.toLowerCase().includes(query.toLowerCase())));
 const ready=data?.requiredTitles.filter(t=>docs.some(d=>d.title===t)).length??0;
 return <div className="shell"><aside><h1>vault<span>.</span></h1><p>Personal document workspace</p><nav aria-label="Categories">{categories.map(c=><button key={c} aria-pressed={category===c} onClick={()=>{setCategory(c);setSelected(null)}}>{c}</button>)}</nav><div className="warning">Prototype · fictional data only. Encryption and import are not implemented.</div></aside><main><header><div><small>LOCAL DEMO</small><h2>Your documents</h2></div><span className="pill">Synthetic only</span></header><label htmlFor="search">Search documents</label><input id="search" value={query} onChange={e=>setQuery(e.target.value)} placeholder="Search titles or categories"/>
 {error?<p role="alert">Demo API unavailable. Start the Spring Boot backend and reload.</p>:!data?<p role="status">Loading sample catalog…</p>:<><section className="documents" aria-label="Documents">{visible.map(d=><button key={d.id} className="doc" onClick={()=>setSelected(d)}><span>{d.category}</span><strong>{d.title}</strong><small>{d.expiresOn?'Expires '+d.expiresOn:'No expiry listed'}</small></button>)}{visible.length===0&&<p>No matching documents.</p>}</section>
 {selected&&<section className="panel"><button className="close" onClick={()=>setSelected(null)}>Close</button><h3>{selected.title}</h3><p>Category: {selected.category}</p><p>Expiry: {selected.expiresOn??'Not listed'}</p></section>}
 <section className="panel"><h3>Graduate application example</h3><p>{ready} of {data.requiredTitles.length} example requirements available</p><progress value={ready} max={data.requiredTitles.length}/><ul>{data.requiredTitles.map(t=><li key={t}>{docs.some(d=>d.title===t)?'Available — ':'Missing — '}{t}</li>)}</ul><small>Fictional checklist; not official requirements.</small></section></>}</main></div>;
}
createRoot(document.getElementById('root')!).render(<App/>);
