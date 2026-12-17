import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import './style.css'

function App() {
  const [status, setStatus] = useState<'Checking' | 'Online' | 'Unavailable'>('Checking')
  const [checked, setChecked] = useState('')

  async function check() {
    setStatus('Checking')
    try {
      const res = await fetch('/actuator/health', {
        cache: 'no-store', signal: AbortSignal.timeout(5000)
      })
      setStatus(res.ok && (await res.json()).status === 'UP' ? 'Online' : 'Unavailable')
    } catch {
      setStatus('Unavailable')
    } finally {
      setChecked(new Date().toLocaleTimeString())
    }
  }

  useEffect(() => { void check() }, [])

  return <main>
    <header><strong><span aria-hidden="true">↗</span> AdmitFlow</strong> Ascent Academy</header>
    <section>
      <small>DEVELOPMENT / 01</small>
      <h1>System status</h1>
      <p>Check the connection to the admissions service and its database.</p>
      <article>
        <div className="row"><b>Admissions API</b>
          <output className={status}>● {status}</output>
        </div>
        <code>GET /actuator/health</code>
        {status === 'Unavailable' && <p>Check Docker Compose and start Spring Boot on port 8080.</p>}
        <footer>
          <span>{checked && 'Last checked ' + checked}</span>
          <button onClick={check} disabled={status === 'Checking'}>Check again ↻</button>
        </footer>
      </article>
    </section>
  </main>
}

createRoot(document.getElementById('root')!).render(<App />)
