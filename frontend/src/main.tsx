import { useEffect, useState, FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import './style.css'

type Doc = {id:string, filename:string, status:string, reason?:string}
type Summary = {id:string, studentName:string, course:string}
type Details = Summary & {centre:string, documents:Doc[]}
type Receipt = {id:string, key:string}
const base = '/api/v1'
const apps = '/applications'

async function request(path:string, body?:object, key?:string) {
  const headers: Record<string,string> = {}
  if (key) headers['X-Application-Key'] = key
  if (body) {
    const csrf = await fetch(base + '/auth/csrf')
    if (!csrf.ok) throw Error('Cannot reach the server. Please try again.')
    headers['X-CSRF-TOKEN'] = (await csrf.json()).token
    if (!(body instanceof FormData)) headers['Content-Type'] = 'application/json'
  }
  const result = await fetch(base + path, {
    method: body ? 'POST' : 'GET', headers,
    body: body instanceof FormData ? body : JSON.stringify(body)
  })
  const errors: Record<number,string> = {
    400:'Check the fields, date of birth and document names.',
    401:'Check your staff username and password.',
    403:'Please sign in again.',
    404:'Application unavailable. Check your tracking code.',
    413:'Each file must be 5 MB or smaller.',
    415:'Upload a PDF, PNG or JPEG with the correct file extension.'
  }
  if (!result.ok) throw Error(errors[result.status] || 'Could not complete this request. Please try again.')
  return result.headers.get('content-type')?.includes('application/json') ? result.json() : null
}

function Review({doc, id, refresh}:{doc:Doc, id:string, refresh:()=>Promise<void>}) {
  const [reason,setReason] = useState('')
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const path = apps+'/'+id+'/documents/'+doc.id
  async function decide(status:string) {
    if (status==='REJECTED' && !reason.trim()) return setError('Type a reason before rejecting this file.')
    setBusy(true)
    setError('')
    try {
      await request(path+'/verify',{status, reason:status==='REJECTED' ? reason.trim() : ''})
      await refresh()
      setReason('')
    } catch(e) {setError((e as Error).message)}
    finally {setBusy(false)}
  }
  return <div className="review">
    <a href={base+path} download>Download file ↓</a>
    <label>Reason for rejection<input maxLength={500} placeholder="Explain what needs to change"
      value={reason} onChange={e=>setReason(e.target.value)}/></label>
    <div className="row"><button disabled={busy} onClick={()=>decide('VERIFIED')}>Verify</button>
      <button disabled={busy} className="reject" onClick={()=>decide('REJECTED')}>Reject</button></div>
    {error && <p role="alert">{error}</p>}
  </div>
}

const tabs = ['Apply','Track application','Staff review']
const courses = ['JEE','NEET'].flatMap(track=>['2-Yr (XI)','1-Yr (XII)','Repeater'].map(year=>track+' '+year))

function App() {
  const [tab,setTab] = useState(0)
  const [receipt,setReceipt] = useState<Receipt|null>(null)
  const [details,setDetails] = useState<Details|null>(null)
  const [queue,setQueue] = useState<Summary[]|null>(null)
  const [files,setFiles] = useState<File[]>([])
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState('')
  const [online,setOnline] = useState(false)
  useEffect(()=>{fetch(base+'/health').then(r=>r.json()).then(d=>setOnline(d.status==='UP')).catch(()=>setOnline(false))},[])
  function change(i:number) {
    setTab(i)
    setError('')
    setDetails(null)
    setFiles([])
  }
  async function run(fn:()=>Promise<void>) {
    setBusy(true)
    setError('')
    try {await fn()} catch(e) {setError((e as Error).message)}
    finally {setBusy(false)}
  }
  async function load(id:string,key?:string) {
    const data = await request(apps+'/'+encodeURIComponent(id),undefined,key)
    setDetails(data)
  }
  function submit(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const values = new FormData(e.currentTarget)
    run(async()=>{
      if (tab===0) {
        if (!files.length || files.length>5 || files.some(f=>!f.size || f.size>5242880))
          throw Error('Choose 1–5 non-empty files, up to 5 MB each.')
        const payload = new FormData()
        payload.append('form',new Blob([JSON.stringify(Object.fromEntries(values))],{type:'application/json'}))
        files.forEach(file=>payload.append('documents',file))
        const saved:Receipt = await request(apps,payload)
        setReceipt(saved)
        change(1)
        await load(saved.id,saved.key)
      } else if(tab===1) {
        const [id,key] = String(values.get('code')).trim().split('.')
        if (!/^[a-f0-9-]{36}$/.test(id) || !/^[a-f0-9]{64}$/.test(key)) throw Error('Enter the full tracking code.')
        setDetails(null)
        await load(id,key)
        setReceipt({id,key})
      } else {
        await request('/auth/login',Object.fromEntries(values))
        setQueue(await request(apps))
      }
    })
  }
  return <>
    <header><div className="bar"><strong><span>↗</span> AdmitFlow</strong>
      <nav>{tabs.map((label,i)=><button key={i} aria-pressed={tab===i} disabled={busy}
        onClick={()=>{if(i!==tab) change(i)}}>{label}</button>)}</nav></div></header>
    <main>
      <aside>
        <small>ASCENT ACADEMY · KOTA</small>
        <h1>{['Apply for admission','Track your application','Document review'][tab]}</h1>
        <p>{['Enter your details and attach your documents. You’ll get a private code to check their status.',
          'Keep your tracking code private. Save it before leaving this page.',
          'Sign in to check each file. Applicants can see your decision and any reason you provide.'][tab]}</p>
        <div className="seal">{online?'● Service online':'○ Checking connection'}</div>
      </aside>
      <section>
        {tab===0 && <form onSubmit={submit}>
          <h2>Student details</h2>
          <label>Full name<input required name="studentName" maxLength={120} autoComplete="name" placeholder="As on your school records"/></label>
          <div className="grid">
            <label>Date of birth<input required name="dob" type="date" max={new Date().toISOString().slice(0,10)}/></label>
            <label>Parent’s mobile<input required name="parentMobile" inputMode="numeric" pattern="[0-9]{10}" placeholder="10 digits" maxLength={10}/></label>
          </div>
          <h2>Course preferences</h2>
          <div className="grid">
            <label>Course<select required name="course" defaultValue=""><option disabled value="">Select course</option>{courses.map(c=><option key={c}>{c}</option>)}</select></label>
            <label>Preferred centre<input required name="centre" maxLength={80} placeholder="Centre name"/></label>
            <label>Fee plan<select name="feePlan"><option>One shot</option><option>2 instalments</option><option>3 instalments</option></select></label>
            <label>How did you hear about us?<input required name="source" maxLength={80} placeholder="School, friend, web…"/></label>
          </div>
          <h2>Supporting documents</h2>
          <label className="upload">Choose 1–5 files · PDF, JPG or PNG · 5 MB each
            <input type="file" multiple required accept=".pdf,.jpg,.jpeg,.png" onChange={e=>setFiles(Array.from(e.target.files||[]))}/>
          </label>
          {files.map((f,i)=><p key={i}>{f.name} · {Math.ceil(f.size/1024)} KB</p>)}
          <button disabled={busy}>{busy?'Submitting…':'Submit application →'}</button>
        </form>}
        {tab===1 && <form key={receipt?.id} onSubmit={submit}>
          <h2>{receipt?'Application received':'Find your application'}</h2>
          <label>Tracking code<textarea required name="code" defaultValue={receipt?receipt.id+'.'+receipt.key:''} onFocus={e=>e.target.select()}/></label>
          <button disabled={busy}>{receipt?'Refresh status':'Check status'}</button>
          {receipt && <button type="button" className="plain" onClick={()=>{setReceipt(null);setDetails(null)}}>Clear</button>}
        </form>}
        {tab===2 && (!queue ? <form onSubmit={submit}>
          <h2>Staff sign in</h2>
          <label>Username<input name="username" required autoComplete="username"/></label>
          <label>Password<input type="password" name="password" required autoComplete="current-password"/></label>
          <button disabled={busy}>Sign in →</button>
        </form> : <>
          <div className="row"><h2>Applications</h2>
            <button className="plain" disabled={busy} onClick={()=>run(async()=>{try{await request('/auth/logout',{})}finally{setQueue(null);setDetails(null)}})}>Sign out</button>
          </div>
          <button className="plain" disabled={busy} onClick={()=>run(async()=>setQueue(await request(apps)))}>Refresh list</button>
          {!queue.length && <p>No applications yet.</p>}
          {queue.map(a=><button className="item" key={a.id} disabled={busy} aria-pressed={details?.id===a.id}
            onClick={()=>run(()=>load(a.id))}>{a.studentName} · {a.course} →</button>)}
        </>)}
        {error && <p role="alert">{error}</p>}
        {details && <article>
          <h2>{details.studentName}</h2><p>{details.course} · {details.centre}</p>
          {details.documents.map(doc=><div className="file" key={doc.id}>
            <div className="row"><b>{doc.filename}</b><small className={doc.status}>{doc.status}</small></div>
            {doc.reason && <p>Reason for rejection — {doc.reason}</p>}
            {tab===2 && <Review doc={doc} id={details.id} refresh={()=>load(details.id)}/>}
          </div>)}
        </article>}
      </section>
    </main>
  </>
}
createRoot(document.getElementById('root')!).render(<App />)
