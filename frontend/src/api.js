// 统一 HTTP 封装：所有接口同源；返回后端 Result.data，错误抛 message
export async function req(method, path, opts = {}) {
  const { token, body, form } = opts
  const headers = {}
  let payload
  if (form) {
    payload = form
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  if (token) headers['Authorization'] = 'Bearer ' + token
  const r = await fetch(path, { method, headers, body: payload })
  const ct = r.headers.get('content-type') || ''
  const data = ct.includes('json') ? await r.json() : await r.text()
  if (!r.ok) {
    const msg = (data && data.message) || ('HTTP ' + r.status)
    const err = new Error(msg)
    err.status = r.status
    throw err
  }
  return data && data.data !== undefined ? data.data : data
}

export function wsUrl() {
  const proto = location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${proto}//${location.host}/ws`
}

export function fmtTime(s) {
  if (!s) return ''
  const d = new Date(s)
  if (isNaN(d.getTime())) return String(s).slice(11, 19)
  const p = (n) => String(n).padStart(2, '0')
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

export function fmtSize(n) {
  if (n == null) return ''
  if (n < 1024) return n + ' B'
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB'
  return (n / 1024 / 1024).toFixed(2) + ' MB'
}

export const SKILL_GROUPS = [
  { value: 'PRE_SALE', label: '售前咨询' },
  { value: 'AFTER_SALE', label: '售后服务' },
  { value: 'TECH', label: '技术支持' }
]
