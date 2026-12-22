import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { api, sendCommand } from './client'

export function usePage(path, params, change) {
  const page = reactive({ items: [], page: 1, pageSize: 20, total: 0 })
  const loading = ref(false)
  const error = ref('')
  let request = 0
  async function load(number = page.page) {
    const marker = ++request
    loading.value = true
    error.value = ''
    try {
      const result = await api.get(typeof path === 'function' ? path() : path, {
        params: { ...params(), page: number, pageSize: page.pageSize },
      })
      if (marker === request) Object.assign(page, result)
    } catch (failure) {
      if (marker === request) error.value = failure.message
    } finally { if (marker === request) loading.value = false }
  }
  if (change) {
    const refresh = event => { if (event.detail === change) load(1) }
    onMounted(() => window.addEventListener('dfg:assistant-change', refresh))
    onUnmounted(() => window.removeEventListener('dfg:assistant-change', refresh))
  }
  return { page, loading, error, load }
}

export function useCommand(sender = sendCommand) {
  let pending = null
  return async function execute(method, url, payload, options) {
    const fingerprint = JSON.stringify([method, url, payload])
    if (pending?.fingerprint !== fingerprint) pending = { fingerprint, key: crypto.randomUUID() }
    const attempt = pending
    try {
      const result = await sender(method, url, payload, attempt.key, options)
      if (pending === attempt) pending = null
      return result
    } catch (error) {
      if (error.status && error.status < 500 && pending === attempt) pending = null
      throw error
    }
  }
}
