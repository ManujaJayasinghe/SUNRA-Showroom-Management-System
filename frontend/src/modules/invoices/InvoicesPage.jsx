import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { cleanParams, downloadDocument, generateInvoice, listInvoices, listPendingSales } from './invoiceApi'
import { Alert, InvoiceTabs, Pagination, StatusBadge } from './components'
import { dateTime, money } from './format'
import './invoices.css'

const EMPTY_FILTERS = { q: '', status: '', from: '', to: '' }
const PAGE_SIZE = 15

export default function InvoicesPage() {
  const navigate = useNavigate()

  const [form, setForm] = useState(EMPTY_FILTERS) // what is typed
  const [filters, setFilters] = useState(EMPTY_FILTERS) // what is searched
  const [page, setPage] = useState(0)

  const [result, setResult] = useState(null)
  const [loadedKey, setLoadedKey] = useState(null) // query the shown result belongs to
  const [error, setError] = useState('')

  const [pending, setPending] = useState([])
  const [generatingId, setGeneratingId] = useState(null)
  const [downloadingId, setDownloadingId] = useState(null)

  const queryKey = JSON.stringify({ ...filters, page })
  const loading = loadedKey !== queryKey

  useEffect(() => {
    let ignore = false
    listInvoices(cleanParams({ ...filters, page, size: PAGE_SIZE }))
      .then((data) => {
        if (!ignore) {
          setResult(data)
          setError('')
        }
      })
      .catch((err) => !ignore && setError(err.userMessage || 'Failed to load invoices'))
      .finally(() => !ignore && setLoadedKey(queryKey))
    return () => {
      ignore = true
    }
  }, [filters, page, queryKey])

  const loadPending = useCallback(() => {
    listPendingSales()
      .then(setPending)
      .catch(() => setPending([]))
  }, [])

  useEffect(() => {
    loadPending()
  }, [loadPending])

  const submit = (e) => {
    e.preventDefault()
    setPage(0)
    setFilters({ ...form, q: form.q.trim() })
  }

  const clear = () => {
    setForm(EMPTY_FILTERS)
    setFilters(EMPTY_FILTERS)
    setPage(0)
  }

  const handleGenerate = async (sale) => {
    setError('')
    setGeneratingId(sale.saleId)
    try {
      const res = await generateInvoice(sale.saleId)
      navigate(`/invoices/${res.invoice.invoice.invoiceId}`, {
        state: {
          notice: res.pdfError
            ? { kind: 'warn', text: res.pdfError }
            : {
                kind: 'success',
                text: res.created
                  ? `Invoice ${res.invoice.invoice.invoiceNo} created for sale ${sale.saleNo}.`
                  : `Sale ${sale.saleNo} already had invoice ${res.invoice.invoice.invoiceNo}.`,
              },
        },
      })
    } catch (err) {
      setError(err.userMessage || 'Could not generate the invoice')
      loadPending()
    } finally {
      setGeneratingId(null)
    }
  }

  const handleDownload = async (inv) => {
    setError('')
    setDownloadingId(inv.invoiceId)
    try {
      await downloadDocument(inv.latestDocumentId, `${inv.invoiceNo}.pdf`)
    } catch (err) {
      setError(err.userMessage || 'Download failed')
    } finally {
      setDownloadingId(null)
    }
  }

  const hasFilters = Object.values(filters).some(Boolean)
  const invoices = result?.content ?? []

  return (
    <div className="inv-page">
      <header className="inv-header">
        <div>
          <h1>Invoices &amp; Documents</h1>
          <p className="muted">Invoices are numbered automatically when a sale is completed. Download, verify and search them here.</p>
        </div>
      </header>

      <InvoiceTabs />

      <Alert onClose={() => setError('')}>{error}</Alert>

      {pending.length > 0 && (
        <section className="inv-card inv-pending" aria-labelledby="pending-title">
          <div className="inv-card-head">
            <h2 id="pending-title">Sales awaiting an invoice</h2>
            <span className="inv-count">{pending.length}</span>
          </div>
          <p className="muted inv-small">
            These completed sales have no invoice yet (for example if generation failed after the sale). Generating issues the next invoice number.
          </p>
          <table className="inv-table">
            <thead>
              <tr>
                <th>Sale no.</th>
                <th>Date</th>
                <th>Customer</th>
                <th className="num">Total</th>
                <th className="actions" aria-label="Actions" />
              </tr>
            </thead>
            <tbody>
              {pending.map((s) => (
                <tr key={s.saleId}>
                  <td className="inv-strong">{s.saleNo}</td>
                  <td>{dateTime(s.saleDate)}</td>
                  <td>
                    {s.customerName}
                    <div className="muted inv-small">{s.customerPhone}</div>
                  </td>
                  <td className="num">{money(s.totalAmount)}</td>
                  <td className="actions">
                    <button
                      type="button"
                      className="inv-btn primary"
                      disabled={generatingId !== null}
                      onClick={() => handleGenerate(s)}
                    >
                      {generatingId === s.saleId ? 'Generating…' : 'Generate invoice'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}

      <form className="inv-card inv-filters" onSubmit={submit}>
        <label className="inv-field grow">
          <span>Search</span>
          <input
            type="search"
            value={form.q}
            onChange={(e) => setForm({ ...form, q: e.target.value })}
            placeholder="Invoice no., sale no., customer name, NIC or phone"
          />
        </label>
        <label className="inv-field">
          <span>Status</span>
          <select value={form.status} onChange={(e) => setForm({ ...form, status: e.target.value })}>
            <option value="">All</option>
            <option value="ISSUED">Issued</option>
            <option value="VOID">Void</option>
          </select>
        </label>
        <label className="inv-field">
          <span>Issued from</span>
          <input type="date" value={form.from} max={form.to || undefined} onChange={(e) => setForm({ ...form, from: e.target.value })} />
        </label>
        <label className="inv-field">
          <span>to</span>
          <input type="date" value={form.to} min={form.from || undefined} onChange={(e) => setForm({ ...form, to: e.target.value })} />
        </label>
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
              <th>Invoice no.</th>
              <th>Issued</th>
              <th>Customer</th>
              <th>Sale no.</th>
              <th className="num">Total</th>
              <th className="num">Balance</th>
              <th>Status</th>
              <th className="actions" aria-label="Actions" />
            </tr>
          </thead>
          <tbody>
            {loading && !result ? (
              <tr><td colSpan="8" className="inv-empty">Loading invoices…</td></tr>
            ) : invoices.length === 0 ? (
              <tr>
                <td colSpan="8" className="inv-empty">
                  {hasFilters ? 'No invoices match these filters.' : 'No invoices yet. They appear here once sales are completed.'}
                </td>
              </tr>
            ) : (
              invoices.map((inv) => {
                const balance = Math.max(Number(inv.totalAmount) - Number(inv.paidAmount), 0)
                return (
                  <tr key={inv.invoiceId}>
                    <td>
                      <Link to={`/invoices/${inv.invoiceId}`} className="inv-link">{inv.invoiceNo}</Link>
                    </td>
                    <td>{dateTime(inv.issuedAt)}</td>
                    <td>
                      {inv.customerName}
                      <div className="muted inv-small">{inv.customerPhone}</div>
                    </td>
                    <td className="muted inv-nowrap">{inv.saleNo}</td>
                    <td className="num">{money(inv.totalAmount)}</td>
                    <td className={`num ${balance > 0 ? 'inv-due' : 'muted'}`}>{balance > 0 ? money(balance) : 'Paid'}</td>
                    <td><StatusBadge status={inv.status} /></td>
                    <td className="actions">
                      <div className="inv-row end">
                        <Link to={`/invoices/${inv.invoiceId}`} className="inv-btn">View</Link>
                        {inv.latestDocumentId ? (
                          <button
                            type="button"
                            className="inv-btn"
                            disabled={downloadingId === inv.invoiceId}
                            onClick={() => handleDownload(inv)}
                          >
                            {downloadingId === inv.invoiceId ? 'Downloading…' : 'PDF'}
                          </button>
                        ) : (
                          <Link to={`/invoices/${inv.invoiceId}`} className="inv-btn ghost" title="No PDF yet: open to create it">
                            No PDF
                          </Link>
                        )}
                      </div>
                    </td>
                  </tr>
                )
              })
            )}
          </tbody>
        </table>
        {result && (
          <Pagination
            page={result.page}
            totalPages={result.totalPages}
            totalElements={result.totalElements}
            noun="invoice"
            onPage={setPage}
          />
        )}
      </section>
    </div>
  )
}
