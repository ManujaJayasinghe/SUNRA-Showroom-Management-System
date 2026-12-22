import { useEffect, useState } from 'react'
import api from '../../api/client'
import './customers.css'

// Empty Registration Form

const empty = {
  nic: '',
  firstName: '',
  lastName: '',
  phone: '',
  email: '',
  address: '',
  city: ''
}

// Customer Form Fields

const fields = [
  ['firstName', 'First name', 50, true],
  ['lastName', 'Last name', 50, true],
  ['nic', 'NIC number', 12, true],
  ['phone', 'Phone number', 10, true],
  ['email', 'Email', 100, false],
  ['city', 'City', 50, false],
  ['address', 'Address', 255, false],
]

// Currency Formatter

const amount = value =>
  new Intl.NumberFormat('en-LK', {
    style: 'currency',
    currency: 'LKR'
  }).format(value)

// Error Message Handler

const errorText = err =>
  Object.values(
    err.response?.data?.fieldErrors || {}
  ).join(' · ')
  || err.userMessage
  || 'Request failed'


export default function CustomersPage() {

  // Customer States

  const [rows, setRows] = useState([])
  const [keyword, setKeyword] = useState('')
  const [query, setQuery] = useState('')
  const [all, setAll] = useState(false)
  const [revision, setRevision] = useState(0)

  // Loading and Error States

  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  // Customer Profile States

  const [selected, setSelected] = useState(null)
  const [history, setHistory] = useState([])
  const [profileBusy, setProfileBusy] = useState(false)
  const [profileError, setProfileError] = useState('')

  // Form States

  const [editor, setEditor] = useState(null)
  const [form, setForm] = useState(empty)
  const [saving, setSaving] = useState(false)


  // 01. Load and Search Customers

  useEffect(() => {

    let current = true

    setLoading(true)
    setError('')

    const req = query
      ? api.get('/customers/search', {
          params: { keyword: query }
        })
      : api.get('/customers', {
          params: { includeInactive: all }
        })

    req.then(r => {
      if (current) setRows(r.data)
    })
    .catch(e => {
      if (current) {
        setRows([])
        setError(errorText(e))
      }
    })
    .finally(() => {
      if (current) setLoading(false)
    })

    return () => {
      current = false
    }

  }, [query, all, revision])


  // 02. Load Purchase History

  useEffect(() => {

    if (selected === null) return

    let current = true

    setProfileBusy(true)
    setHistory([])
    setProfileError('')

    api.get('/customers/' + selected + '/history')

      .then(r => {
        if (current) setHistory(r.data)
      })

      .catch(e => {
        if (current) setProfileError(errorText(e))
      })

      .finally(() => {
        if (current) setProfileBusy(false)
      })

    return () => {
      current = false
    }

  }, [selected, revision])


  const profile = rows.find(
    r => r.customerId === selected
  )

  // Count Each Sale Only Once

  const sales = [
    ...new Map(
      history.map(h => [h.saleId, h.totalAmount])
    ).values()
  ]

  const refresh = () => setRevision(v => v + 1)


  // 03. Open Registration or Edit Form

  function openForm(row) {

    setEditor(row || {})

    setForm(
      row
        ? Object.fromEntries(
            Object.keys(empty).map(
              k => [k, row[k] ?? '']
            )
          )
        : { ...empty }
    )

    setError('')
    setNotice('')
  }


  // 04. Register or Update Customer

  async function save(e) {

    e.preventDefault()

    setSaving(true)
    setError('')

    try {

      const payload = Object.fromEntries(
        Object.entries(form).map(
          ([k, v]) => [k, v.trim()]
        )
      )

      if (editor.customerId) {

        await api.put(
          '/customers/' + editor.customerId,
          payload
        )

      } else {

        await api.post('/customers', payload)

      }

      setNotice(
        editor.customerId
          ? 'Customer updated.'
          : 'Customer registered.'
      )

      setEditor(null)
      refresh()

    } catch (e) {

      setError(errorText(e))

    } finally {

      setSaving(false)

    }
  }


  // 05. Soft Delete Customer

  async function deactivate(row) {

    if (!window.confirm(
      'Deactivate ' +
      row.firstName + ' ' +
      row.lastName +
      '? Purchase records will be retained.'
    )) return

    setSaving(true)
    setError('')

    try {

      await api.patch(
        '/customers/' + row.customerId + '/deactivate'
      )

      setNotice('Customer deactivated.')

      if (selected === row.customerId) {
        setSelected(null)
      }

      refresh()

    } catch (e) {

      setError(errorText(e))

    } finally {

      setSaving(false)

    }
  }


  // 06. Customer Management UI

  return (

    <section className="c6">

      {/* Page Header */}

      <header className="c6-head">

        <div>
          <h1>Customers</h1>

          <p>
            Manage customer profiles and completed
            purchase history.
          </p>
        </div>

        <button
          className="c6-primary"
          onClick={() => openForm(null)}
          disabled={saving}
        >
          + Register customer
        </button>

      </header>


      {/* Error and Success Messages */}

      {error && (
        <div role="alert" className="c6-alert">
          {error}
        </div>
      )}

      {notice && (
        <div role="status" className="c6-notice">
          {notice}
        </div>
      )}


      {/* Registration and Edit Form */}

      {editor && (

        <form
          onSubmit={save}
          className="c6-panel c6-form"
        >

          <h2>
            {editor.customerId
              ? 'Edit customer'
              : 'Register customer'}
          </h2>

          <div className="c6-grid">

            {fields.map(
              ([key, label, max, required]) => (

                <label
                  key={key}
                  className={
                    key === 'address' ? 'c6-wide' : ''
                  }
                >

                  {label}{required ? ' *' : ''}

                  <input

                    value={form[key]}

                    maxLength={max}

                    required={required}

                    type={
                      key === 'email' ? 'email' : 'text'
                    }

                    inputMode={
                      key === 'phone' ? 'tel' : undefined
                    }

                    pattern={
                      key === 'nic'
                        ? '([0-9]{9}[VvXx]|[0-9]{12})'
                        : key === 'phone'
                          ? '0[0-9]{9}'
                          : undefined
                    }

                    placeholder={
                      key === 'nic'
                        ? '9 digits + V/X or 12 digits'
                        : key === 'phone'
                          ? '07XXXXXXXX'
                          : undefined
                    }

                    onChange={e =>
                      setForm({
                        ...form,
                        [key]: e.target.value
                      })
                    }

                  />

                </label>

              )
            )}

          </div>

          <div className="c6-actions">

            <button
              type="button"
              disabled={saving}
              onClick={() => setEditor(null)}
            >
              Cancel
            </button>

            <button
              className="c6-primary"
              disabled={saving}
            >
              {saving ? 'Saving…' : 'Save customer'}
            </button>

          </div>

        </form>

      )}


      {/* Customer Search and List */}

      <div className="c6-panel">

        <form

          className="c6-search"

          onSubmit={e => {

            e.preventDefault()
            setSelected(null)
            setAll(false)
            setQuery(keyword.trim())
            refresh()

          }}

        >

          <label className="c6-search-field">

            Find active customers

            <input
              value={keyword}
              maxLength={100}
              onChange={e => setKeyword(e.target.value)}
              placeholder="Name prefix, NIC or phone"
            />

          </label>

          <button className="c6-primary">
            Search
          </button>

          <button
            type="button"
            onClick={() => {
              setKeyword('')
              setQuery('')
              setSelected(null)
              refresh()
            }}
          >
            Clear
          </button>

          <label className="c6-check">

            <input
              type="checkbox"
              checked={all}
              onChange={e => {
                setAll(e.target.checked)
                setQuery('')
                setKeyword('')
                setSelected(null)
              }}
            />

            Include inactive

          </label>

        </form>


        <p className="c6-count" aria-live="polite">

          {loading
            ? 'Loading customers…'
            : rows.length + ' customer(s)'}

        </p>


        {/* Customer Table */}

        <div className="c6-table-wrap">

          <table>

            <thead>

              <tr>
                <th>Name / city</th>
                <th>NIC</th>
                <th>Phone</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>

            </thead>

            <tbody>

              {!loading && rows.map(r => (

                <tr key={r.customerId}>

                  <td>

                    <strong>
                      {r.firstName} {r.lastName}
                    </strong>

                    <small>{r.city || '—'}</small>

                  </td>

                  <td>{r.nic}</td>

                  <td>{r.phone}</td>

                  <td>

                    <span
                      className={
                        'c6-status ' +
                        (r.isActive ? 'active' : '')
                      }
                    >
                      {r.isActive ? 'Active' : 'Inactive'}
                    </span>

                  </td>

                  <td>

                    <div className="c6-actions">

                      <button
                        onClick={() =>
                          setSelected(r.customerId)
                        }
                      >
                        Profile
                      </button>

                      <button
                        disabled={saving}
                        onClick={() => openForm(r)}
                      >
                        Edit
                      </button>

                      {r.isActive && (

                        <button
                          className="c6-danger"
                          disabled={saving}
                          onClick={() => deactivate(r)}
                        >
                          Deactivate
                        </button>

                      )}

                    </div>

                  </td>

                </tr>

              ))}

              {!loading && rows.length === 0 && (

                <tr>
                  <td colSpan="5">
                    No matching customers.
                  </td>
                </tr>

              )}

            </tbody>

          </table>

        </div>

      </div>


      {/* Customer Profile */}

      {profile && (

        <article className="c6-panel">

          <header className="c6-head">

            <div>

              <h2>
                {profile.firstName} {profile.lastName}
              </h2>

              <p>
                Customer #{profile.customerId}
                {' · '}
                {profile.isActive ? 'Active' : 'Inactive'}
              </p>

            </div>

            <button onClick={() => setSelected(null)}>
              Close profile
            </button>

          </header>


          <dl className="c6-details">

            {[
              ['NIC', profile.nic],
              ['Phone', profile.phone],
              ['Email', profile.email],
              ['Address', profile.address],
              ['City', profile.city]

            ].map(([k, v]) => (

              <div key={k}>
                <dt>{k}</dt>
                <dd>{v || '—'}</dd>
              </div>

            ))}

          </dl>


          {/* Purchase History */}

          <h3>Purchase history</h3>

          {profileBusy ? (

            <p>Loading purchase history…</p>

          ) : profileError ? (

            <p role="alert" className="c6-alert">
              {profileError}
            </p>

          ) : (

            <>

              <div className="c6-metrics">

                <div>

                  <small>Completed sales</small>

                  <strong>{sales.length}</strong>

                </div>

                <div>

                  <small>
                    Total spent (net invoice totals)
                  </small>

                  <strong>

                    {amount(
                      sales.reduce(
                        (a, b) => a + Number(b), 0
                      )
                    )}

                  </strong>

                </div>

              </div>


              {history.length === 0 ? (

                <p>No completed purchases yet.</p>

              ) : (

                <div className="c6-table-wrap">

                  <table>

                    <thead>

                      <tr>
                        <th>Sale no.</th>
                        <th>Date</th>
                        <th>Product</th>
                        <th>Qty</th>
                        <th>Unit price</th>
                        <th>Line total</th>
                      </tr>

                    </thead>

                    <tbody>

                      {history.map(h => (

                        <tr key={h.saleItemId}>

                          <td>{h.saleNo}</td>

                          <td>
                            {h.saleDate.replace('T', ' ')}
                          </td>

                          <td>
                            {h.productName}
                            <small>{h.modelCode}</small>
                          </td>

                          <td>{h.quantity}</td>

                          <td>{amount(h.unitPrice)}</td>

                          <td>{amount(h.lineTotal)}</td>

                        </tr>

                      ))}

                    </tbody>

                  </table>

                </div>

              )}

            </>

          )}

        </article>

      )}

    </section>

  )
}