import api from '../../api/client'

// Part 8 API calls. Every request goes through the shared client (JWT header, error message).

export const listInvoices = (params) => api.get('/invoices', { params }).then((r) => r.data)
export const getInvoice = (id) => api.get(`/invoices/${id}`).then((r) => r.data)
export const listPendingSales = () => api.get('/invoices/pending-sales').then((r) => r.data)
export const generateInvoice = (saleId) => api.post('/invoices', { saleId }).then((r) => r.data)
export const ensureInvoicePdf = (id) => api.post(`/invoices/${id}/pdf`).then((r) => r.data)

export const searchDocuments = (params) => api.get('/documents', { params }).then((r) => r.data)
export const verifyDocument = (id) => api.get(`/documents/${id}/verify`).then((r) => r.data)

// Drops empty filters so the URL only carries what the user typed
export function cleanParams(obj) {
  return Object.fromEntries(
    Object.entries(obj).filter(([, v]) => v !== '' && v !== null && v !== undefined),
  )
}

// Files need the JWT header, so a plain <a href> cannot be used: fetch as a blob.
async function fetchBlob(url) {
  try {
    const res = await api.get(url, { responseType: 'blob' })
    return res.data
  } catch (err) {
    // With responseType blob the ApiError JSON arrives as a Blob: read its message
    const data = err.response?.data
    if (data instanceof Blob) {
      try {
        const body = JSON.parse(await data.text())
        if (body?.message) err.userMessage = body.message
      } catch {
        // not JSON: keep the generic message
      }
    }
    throw err
  }
}

function saveBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10000)
}

/** Downloads a stored document. The backend refuses (409) files whose SHA-256 changed. */
export async function downloadDocument(documentId, fileName) {
  const blob = await fetchBlob(`/documents/${documentId}/download`)
  saveBlob(blob, fileName)
}

/**
 * Opens a stored PDF in a new tab. The tab is opened before the request so the
 * browser treats it as a direct result of the click (no popup blocking).
 */
export async function openDocument(documentId) {
  const tab = window.open('about:blank', '_blank')
  try {
    const blob = await fetchBlob(`/documents/${documentId}/download?inline=true`)
    const url = URL.createObjectURL(blob)
    if (tab) tab.location.href = url
    else window.location.href = url
    setTimeout(() => URL.revokeObjectURL(url), 60000)
  } catch (err) {
    if (tab) tab.close()
    throw err
  }
}
