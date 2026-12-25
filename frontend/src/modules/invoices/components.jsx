import { NavLink } from 'react-router-dom'

export function InvoiceTabs() {
  const cls = ({ isActive }) => (isActive ? 'inv-tab active' : 'inv-tab')
  return (
    <nav className="inv-tabs" aria-label="Invoices and documents">
      <NavLink to="/invoices" end className={cls}>Invoices</NavLink>
      <NavLink to="/invoices/documents" className={cls}>Document search</NavLink>
    </nav>
  )
}

export function StatusBadge({ status }) {
  return <span className={`inv-badge ${status === 'VOID' ? 'void' : 'issued'}`}>{status}</span>
}

export function Alert({ kind = 'error', children, onClose }) {
  if (!children) return null
  return (
    <div className={`inv-alert ${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      <span>{children}</span>
      {onClose && (
        <button type="button" className="inv-alert-close" onClick={onClose} aria-label="Dismiss">×</button>
      )}
    </div>
  )
}

export function Pagination({ page, totalPages, totalElements, noun, onPage }) {
  if (!totalElements) return null
  return (
    <div className="inv-pagination">
      <span className="muted">
        {totalElements} {noun}{totalElements === 1 ? '' : 's'} · page {page + 1} of {Math.max(totalPages, 1)}
      </span>
      <div className="inv-row">
        <button type="button" className="inv-btn" disabled={page === 0} onClick={() => onPage(page - 1)}>
          Previous
        </button>
        <button type="button" className="inv-btn" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>
          Next
        </button>
      </div>
    </div>
  )
}

/** Shows the result of a SHA-256 check. */
export function IntegrityBadge({ result }) {
  if (!result) return null
  if (result.valid) {
    return <span className="inv-integrity ok" title={result.actualChecksum}>✓ SHA-256 verified</span>
  }
  return (
    <span className="inv-integrity bad" title={result.actualChecksum || 'file missing'}>
      ✗ {result.fileExists ? 'File changed (checksum mismatch)' : 'File missing'}
    </span>
  )
}
