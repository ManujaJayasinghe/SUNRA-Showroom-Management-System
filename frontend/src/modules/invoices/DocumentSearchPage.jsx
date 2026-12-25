import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { cleanParams, downloadDocument, openDocument, searchDocuments, verifyDocument } from './invoiceApi'
import { Alert, IntegrityBadge, InvoiceTabs, Pagination } from './components'
import { dateTime, fileSize, shortHash } from './format'
import './invoices.css'

const EMPTY_FILTERS = { invoiceNo: '', customer: '', from: '', to: '', type: '' }
const PAGE_SIZE = 20

export default function DocumentSearchPage() {
  const { role } = useAuth()
  const isAdmin = role === 'ADMIN'

  const [form, setForm] = useState(EMPTY_FILTERS)
  const [filters, setFilters] = useState(EMPTY_FILTERS)
  const [page, setPage] = useState(0)

  const [result, setResult] = useState(null)
  const [loadedKey, setLoadedKey] = useState(null) // query the shown result belongs to
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const [checks, setChecks] = useState({})

  const queryKey = JSON.stringify({ ...filters, page })
  const loading = loadedKey !== queryKey

  useEffect(() => {
    let ignore = false
    searchDocuments(cleanParams({ ...filters, page, size: PAGE_SIZE }))
      .then((data) => {
        if (!ignore) {
          setResult(data)
          setError('')
        }
      })
      .catch((err) => !ignore && setError(err.userMessage || 'Failed to search documents'))
      .finally(() => !ignore && setLoadedKey(queryKey))
    return () => {
      ignore = true
    }
  }, [filters, page, queryKey])

  const submit = (e) => {
    e.preventDefault()
    setPage(0)
    setFilters({ ...form, invoiceNo: form.invoiceNo.trim(), customer: form.customer.trim() })
  }

  const clear = () => {
    setForm(EMPTY_FILTERS)
    setFilters(EMPTY_FILTERS)
    setPage(0)
  }

  const run = async (name, fn) => {
    setError('')
    setBusy(name)
    try {
      await fn()
    } catch (err) {
      setError(err.userMessage || 'Something went wrong')
    } finally {
      setBusy('')
    }
  }

  const verify = (d) =>
    run(`verify-${d.documentId}`, async () => {
      const res = await verifyDocument(d.documentId)
      setChecks((c) => ({ ...c, [d.documentId]: res }))
    })

  const docs = result?.content ?? []
  const hasFilters = Object.values(filters).some(Boolean)

  return (
    <div className="inv-page">
      <header className="inv-header">
        <div>
          <h1>Invoices &amp; Documents</h1>
          <p className="muted">
            Find stored documents by invoice number, customer or date. Every download is checked against the file&apos;s SHA-256 checksum.
          </p>
        </div>
      </header>

      <InvoiceTabs />

      <Alert onClose={() => setError('')}>{error}</Alert>

      <form className="inv-card inv-filters" onSubmit={submit}>
        <label className="inv-field">
          <span>Invoice no.</span>
          <input
            value={form.invoiceNo}
            onChange={(e) => setForm({ ...form, invoiceNo: e.target.value })}
            placeholder="INV-2026-000123 or start of it"
          />
        </label>
        <label className="inv-field grow">
          <span>Customer</span>
          <input
            value={form.customer}
            onChange={(e) => setForm({ ...form, customer: e.target.value })}
            placeholder="Name, NIC or phone"
          />
        </label>
        <label className="inv-field">
          <span>Created from</span>
          <input type="date" value={form.from} max={form.to || undefined} onChange={(e) => setForm({ ...form, from: e.target.value })} />
        </label>
        <label className="inv-field">
          <span>to</span>
          <input type="date" value={form.to} min={form.from || undefined} onChange={(e) => setForm({ ...form, to: e.target.value })} />
        </label>
        {isAdmin && (
          <label className="inv-field">
            <span>Type</span>
            <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
              <option value="">All types</option>
              <option value="INVOICE">Invoice</option>
              <option value="PURCHASE">Purchase</option>
              <option value="OTHER">Other</option>
            </select>
          </label>
        )}
        <div className="inv-row inv-filter-actions">
          <button type="submit" className="inv-btn primary">Search</button>
          {(hasFilters || Object.values(form).some(Boolean)) && (
            <button type="button" className="inv-btn ghost" onClick={clear}>Clear</button>
          )}
        </div>
      </form>

      <section className="inv-card flush">
        <table className="inv-table">
          <thead>
            <tr>
              <th>File</th>
              {isAdmin && <th>Type</th>}
              <th>Invoice no.</th>
              <th>Customer</th>
              <th>Created</th>
              <th>Size</th>
              <th>SHA-256</th>
              <th className="actions" aria-label="Actions" />
            </tr>
          </thead>
          <tbody>
            {loading && !result ? (
              <tr><td colSpan={isAdmin ? 8 : 7} className="inv-empty">Searching…</td></tr>
            ) : docs.length === 0 ? (
              <tr>
                <td colSpan={isAdmin ? 8 : 7} className="inv-empty">
                  {hasFilters ? 'No documents match these filters.' : 'No documents stored yet.'}
                </td>
              </tr>
            ) : (
              docs.map((d) => (
                <tr key={d.documentId}>
                  <td>
                    <span className="inv-strong">{d.fileName}</span>
                    <div className="muted inv-small">by {d.uploadedByName || '—'}</div>
                  </td>
                  {isAdmin && <td className="muted">{d.documentType}</td>}
                  <td>
                    {d.invoiceId ? (
                      <Link to={`/invoices/${d.invoiceId}`} className="inv-link">{d.invoiceNo}</Link>
                    ) : (
                      d.purchaseNo || '—'
                    )}
                  </td>
                  <td>{d.customerName || '—'}</td>
                  <td>{dateTime(d.createdAt)}</td>
                  <td>{fileSize(d.fileSizeBytes)}</td>
                  <td>
                    <code className="inv-mono" title={d.checksumSha256}>{shortHash(d.checksumSha256)}</code>
                    <div><IntegrityBadge result={checks[d.documentId]} /></div>
                  </td>
                  <td className="actions">
                    <div className="inv-row end">
                      <button type="button" className="inv-btn ghost" disabled={!!busy} onClick={() => verify(d)}>
                        {busy === `verify-${d.documentId}` ? 'Checking…' : 'Verify'}
                      </button>
                      <button type="button" className="inv-btn" disabled={!!busy}
                        onClick={() => run(`open-${d.documentId}`, () => openDocument(d.documentId))}>
                        Open
                      </button>
                      <button type="button" className="inv-btn" disabled={!!busy}
                        onClick={() => run(`dl-${d.documentId}`, () => downloadDocument(d.documentId, d.fileName))}>
                        {busy === `dl-${d.documentId}` ? 'Downloading…' : 'Download'}
                      </button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
        {result && (
          <Pagination
            page={result.page}
            totalPages={result.totalPages}
            totalElements={result.totalElements}
            noun="document"
            onPage={setPage}
          />
        )}
      </section>
    </div>
  )
}
