import { useCallback, useEffect, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router-dom'
import { downloadDocument, ensureInvoicePdf, getInvoice, openDocument, verifyDocument } from './invoiceApi'
import { Alert, IntegrityBadge, StatusBadge } from './components'
import { dateTime, fileSize, money, shortHash } from './format'
import './invoices.css'

export default function InvoiceDetailPage() {
  const { id } = useParams()
  const location = useLocation()

  const [detail, setDetail] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState(location.state?.notice || null)
  const [busy, setBusy] = useState('') // which action is running
  const [checks, setChecks] = useState({}) // documentId -> verification result

  const verify = useCallback(async (documentId) => {
    try {
      const res = await verifyDocument(documentId)
      setChecks((c) => ({ ...c, [documentId]: res }))
      return res
    } catch (err) {
      setError(err.userMessage || 'Could not verify the document')
      return null
    }
  }, [])

  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let ignore = false
    getInvoice(id)
      .then((data) => {
        if (ignore) return
        setDetail(data)
        setError('')
        // Check the latest PDF straight away so a changed or missing file is visible
        if (data.documents.length > 0) verify(data.documents[0].documentId)
      })
      .catch((err) => !ignore && setError(err.userMessage || 'Failed to load the invoice'))
      .finally(() => !ignore && setLoading(false))
    return () => {
      ignore = true
    }
  }, [id, reloadCount, verify])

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

  const createPdf = () =>
    run('create', async () => {
      const doc = await ensureInvoicePdf(id)
      setNotice({ kind: 'success', text: `PDF ready: ${doc.fileName}` })
      setChecks({})
      setReloadCount((n) => n + 1)
    })

  if (loading) return <div className="inv-page"><p className="muted">Loading invoice…</p></div>

  if (!detail) {
    return (
      <div className="inv-page">
        <Link to="/invoices" className="inv-back">← All invoices</Link>
        <Alert>{error || 'Invoice not found'}</Alert>
      </div>
    )
  }

  const { invoice, customer, sale, items, payments, documents } = detail
  const latest = documents[0]
  const latestCheck = latest ? checks[latest.documentId] : null
  const latestBroken = latestCheck && !latestCheck.valid

  return (
    <div className="inv-page">
      <Link to="/invoices" className="inv-back">← All invoices</Link>

      <header className="inv-header">
        <div>
          <h1 className="inv-row">
            {invoice.invoiceNo} <StatusBadge status={invoice.status} />
          </h1>
          <p className="muted">
            Issued {dateTime(invoice.issuedAt)} · sale {sale.saleNo} · {customer.name}
          </p>
        </div>
        <div className="inv-row">
          {latest && !latestBroken && (
            <>
              <button type="button" className="inv-btn" disabled={!!busy}
                onClick={() => run('open', () => openDocument(latest.documentId))}>
                {busy === 'open' ? 'Opening…' : 'Open PDF'}
              </button>
              <button type="button" className="inv-btn primary" disabled={!!busy}
                onClick={() => run('download', () => downloadDocument(latest.documentId, latest.fileName))}>
                {busy === 'download' ? 'Downloading…' : 'Download PDF'}
              </button>
            </>
          )}
          {(!latest || latestBroken) && (
            <button type="button" className="inv-btn primary" disabled={!!busy} onClick={createPdf}>
              {busy === 'create' ? 'Creating PDF…' : latest ? 'Create new PDF' : 'Create PDF'}
            </button>
          )}
        </div>
      </header>

      {notice && <Alert kind={notice.kind} onClose={() => setNotice(null)}>{notice.text}</Alert>}
      <Alert onClose={() => setError('')}>{error}</Alert>
      {latestBroken && (
        <Alert kind="warn">
          The stored PDF {latest.fileName} {latestCheck.fileExists ? 'no longer matches its SHA-256 checksum' : 'is missing'}, so it
          will not be served. Create a new PDF from the saved invoice data; the old record is kept.
        </Alert>
      )}

      <article className="inv-paper" aria-label={`Invoice ${invoice.invoiceNo}`}>
        {invoice.status === 'VOID' && <div className="inv-void-mark" aria-hidden="true">VOID</div>}

        <div className="inv-paper-head">
          <div className="inv-brand">SUNRA <span>Showroom</span></div>
          <dl className="inv-meta">
            <dt>Invoice no.</dt><dd>{invoice.invoiceNo}</dd>
            <dt>Issued</dt><dd>{dateTime(invoice.issuedAt)}</dd>
            <dt>Sale no.</dt><dd>{sale.saleNo}</dd>
          </dl>
        </div>

        <div className="inv-parties">
          <div>
            <h3>Bill to</h3>
            <p className="inv-strong">{customer.name}</p>
            <p>NIC: {customer.nic}</p>
            <p>Phone: {customer.phone}</p>
            {(customer.address || customer.city) && (
              <p>{[customer.address, customer.city].filter(Boolean).join(', ')}</p>
            )}
            {customer.email && <p>{customer.email}</p>}
          </div>
          <div>
            <h3>Sale</h3>
            <p>Sale date: {dateTime(sale.saleDate)}</p>
            <p>Sold by: {sale.soldByName}</p>
          </div>
        </div>

        <table className="inv-table inv-lines">
          <thead>
            <tr>
              <th>#</th>
              <th>Model</th>
              <th>Description</th>
              <th>Warranty</th>
              <th className="num">Qty</th>
              <th className="num">Unit price</th>
              <th className="num">Amount</th>
            </tr>
          </thead>
          <tbody>
            {items.map((line, i) => (
              <tr key={`${line.productId}-${i}`}>
                <td className="muted">{i + 1}</td>
                <td>{line.modelCode}</td>
                <td>{line.productName}{line.colour ? ` (${line.colour})` : ''}</td>
                <td>{line.warrantyMonths} months</td>
                <td className="num">{line.quantity}</td>
                <td className="num">{money(line.unitPrice)}</td>
                <td className="num">{money(line.lineTotal)}</td>
              </tr>
            ))}
          </tbody>
        </table>

        <dl className="inv-totals">
          <dt>Subtotal</dt><dd>{money(sale.subtotal)}</dd>
          {Number(sale.discountAmount) > 0 && (<><dt>Discount</dt><dd>− {money(sale.discountAmount)}</dd></>)}
          <dt className="grand">Total (LKR)</dt><dd className="grand">{money(sale.totalAmount)}</dd>
          <dt>Paid</dt><dd>{money(sale.paidAmount)}</dd>
          <dt className="inv-strong">Balance due</dt>
          <dd className={`inv-strong ${Number(sale.balanceDue) > 0 ? 'inv-due' : ''}`}>{money(sale.balanceDue)}</dd>
        </dl>

        {payments.length > 0 && (
          <>
            <h3 className="inv-section-title">Payments</h3>
            <table className="inv-table">
              <thead>
                <tr><th>Method</th><th>Reference</th><th>Paid at</th><th className="num">Amount</th></tr>
              </thead>
              <tbody>
                {payments.map((p) => (
                  <tr key={p.paymentId}>
                    <td>{p.paymentMethod.replace('_', ' ')}</td>
                    <td>{p.referenceNo || '—'}</td>
                    <td>{dateTime(p.paidAt)}</td>
                    <td className="num">{money(p.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </article>

      <section className="inv-card flush">
        <div className="inv-card-head padded">
          <h2>Stored documents</h2>
          <span className="muted inv-small">Each PDF is kept with its SHA-256 checksum; files are never overwritten.</span>
        </div>
        <table className="inv-table">
          <thead>
            <tr>
              <th>File</th>
              <th>Created</th>
              <th>Size</th>
              <th>SHA-256</th>
              <th>Integrity</th>
              <th className="actions" aria-label="Actions" />
            </tr>
          </thead>
          <tbody>
            {documents.length === 0 ? (
              <tr><td colSpan="6" className="inv-empty">No PDF has been created for this invoice yet.</td></tr>
            ) : (
              documents.map((d, i) => (
                <tr key={d.documentId}>
                  <td>
                    <span className="inv-strong">{d.fileName}</span>
                    {i === 0 && <span className="inv-tag">latest</span>}
                    <div className="muted inv-small">by {d.uploadedByName || '—'}</div>
                  </td>
                  <td>{dateTime(d.createdAt)}</td>
                  <td>{fileSize(d.fileSizeBytes)}</td>
                  <td><code className="inv-mono" title={d.checksumSha256}>{shortHash(d.checksumSha256)}</code></td>
                  <td><IntegrityBadge result={checks[d.documentId]} /></td>
                  <td className="actions">
                    <div className="inv-row end">
                      <button type="button" className="inv-btn ghost" disabled={!!busy}
                        onClick={() => run(`verify-${d.documentId}`, () => verify(d.documentId))}>
                        {busy === `verify-${d.documentId}` ? 'Checking…' : 'Verify'}
                      </button>
                      <button type="button" className="inv-btn" disabled={!!busy}
                        onClick={() => run(`dl-${d.documentId}`, () => downloadDocument(d.documentId, d.fileName))}>
                        Download
                      </button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </section>
    </div>
  )
}
