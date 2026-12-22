import axios from 'axios'

export const api = axios.create({ baseURL: '/api', timeout: 10000 })
const tokenKey = 'dfg.session'

export function storedToken() { return sessionStorage.getItem(tokenKey) }
export function storeToken(token) {
  if (token) sessionStorage.setItem(tokenKey, token)
  else sessionStorage.removeItem(tokenKey)
}

api.interceptors.request.use(config => {
  const token = storedToken()
  if (token && !config.omitToken) config.headers.Authorization = `Bearer ${token}`
  return config
})

api.interceptors.response.use(response => {
  return ['blob', 'stream'].includes(response.config.responseType) ? response.data : response.data.data
}, async failure => {
  if (failure.response?.status === 401 && storedToken() && !failure.config?.omitToken) {
    storeToken(null)
    window.dispatchEvent(new Event('dfg:session-ended'))
  }
  let body = failure.response?.data
  if (body instanceof Blob && body.type.includes('json')) {
    try { body = JSON.parse(await body.text()) } catch { body = null }
  }
  if (body instanceof ReadableStream) {
    try { body = await new Response(body).json() } catch { body = null }
  }
  throw apiError(body, failure.response?.status)
})

function apiError(body, status) {
  const error = new Error(body?.message || '连接失败，请稍后重试')
  error.status = status
  error.code = body?.code
  error.data = body?.data
  return error
}

export function sendCommand(method, url, payload, key = crypto.randomUUID()) {
  return api.request({ method, url, data: payload, headers: { 'Idempotency-Key': key } })
}

export async function sendAssistantStream(method, url, payload, key, { onDelta, signal }) {
  const stream = await api.request({
    method, url, data: payload, headers: { 'Idempotency-Key': key },
    adapter: 'fetch', responseType: 'stream', timeout: 35000, signal,
  })
  const reader = stream.pipeThrough(new TextDecoderStream()).getReader()
  let buffer = ''
  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) throw new Error('回复连接中断，请重试')
      buffer += value
      const lines = buffer.split('\n')
      buffer = lines.pop()
      for (const line of lines) {
        if (!line.trim()) continue
        const event = JSON.parse(line)
        if (event.type === 'delta') onDelta(event.text)
        if (event.type === 'error') throw apiError(event.error, event.status)
        if (event.type === 'done') return event.answer
      }
    }
  } finally {
    await reader.cancel().catch(() => {})
    reader.releaseLock()
  }
}
