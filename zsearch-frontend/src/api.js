import axios from 'axios'

const TOKEN_KEY = 'zsearch_token'
const REFRESH_AHEAD_MS = 5 * 60 * 1000
const SESSION_REFRESHED_EVENT = 'zsearch:session-refreshed'
const UNAUTHORIZED_EVENT = 'zsearch:unauthorized'

let refreshPromise = null
let refreshTimer = null

const http = axios.create({
  baseURL: '/api',
  timeout: 30000
})

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  localStorage.setItem(TOKEN_KEY, token)
  scheduleTokenRefresh()
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY)
  cancelTokenRefresh()
}

function tokenExpiry(token) {
  const part = String(token || '').split('.')[1]
  if (!part) return 0
  try {
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')
    const bytes = Uint8Array.from(atob(padded), (char) => char.charCodeAt(0))
    const payload = JSON.parse(new TextDecoder().decode(bytes))
    return typeof payload.exp === 'number' ? payload.exp * 1000 : 0
  } catch {
    return 0
  }
}

function cancelTokenRefresh() {
  if (refreshTimer) {
    clearTimeout(refreshTimer)
    refreshTimer = null
  }
}

function scheduleTokenRefresh() {
  cancelTokenRefresh()
  const expiry = tokenExpiry(getToken())
  if (!expiry) return
  // 提前 5 分钟续签，避免请求带着临界 token 发出；已临近过期时尽快执行
  const delay = Math.max(expiry - Date.now() - REFRESH_AHEAD_MS, 5 * 1000)
  refreshTimer = setTimeout(() => {
    refreshTimer = null
    refreshToken().catch(() => {})
  }, Math.min(delay, 2147483647))
}

http.interceptors.request.use(async (config) => {
  if (refreshPromise && !config.skipAuthRefresh
      && !String(config.url || '').includes('/auth/login')) {
    try {
      // 续签进行中：等待新 token，避免并发请求携带旧 token 撞 401
      await refreshPromise
    } catch {
      // 续签失败时照常发送，由响应拦截器决定是否登出
    }
  }
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  } else if (config.headers) {
    delete config.headers.Authorization
  }
  return config
})

async function normalizeError(error) {
  const status = error.response?.status
  if (error.response?.data instanceof Blob) {
    const text = await error.response.data.text().catch(() => '')
    let message = ''
    try {
      const parsed = JSON.parse(text)
      message = parsed.message || parsed.error || ''
    } catch {
      message = text
    }
    const wrapped = new Error(message || '请求失败')
    wrapped.status = status
    wrapped.response = error.response
    return wrapped
  }
  const message = error.response?.data?.message
    || error.response?.data?.error
    || error.message
    || '网络异常'
  const wrapped = new Error(message)
  wrapped.status = status
  wrapped.response = error.response
  return wrapped
}

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body.code === 'number') {
      if (body.code !== 200) {
        const error = new Error(body.message || '请求失败')
        error.code = body.code
        return Promise.reject(error)
      }
      return body.data
    }
    return body
  },
  async (error) => {
    const status = error.response?.status
    const config = error.config || {}
    const isLoginRequest = String(config.url || '').includes('/auth/login')

    if (status === 401 && !isLoginRequest) {
      if (config.skipAuthRefresh || config.authRetried) {
        // 续签请求本身被拒，或换新 token 重试后仍 401：会话不可恢复
        clearToken()
        window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT))
      } else {
        config.authRetried = true
        try {
          await refreshToken()
          return http(config)
        } catch {
          // 续签失败时会话清理由 refresh 请求自身的 401 分支负责
        }
      }
    }
    return Promise.reject(await normalizeError(error))
  }
)

function get(url, params) {
  return http.get(url, { params })
}

function post(url, data) {
  return http.post(url, data)
}


function remove(url) {
  return http.delete(url)
}

export function login(payload) {
  return post('/auth/login', payload)
}

export function refreshToken() {
  if (!refreshPromise) {
    refreshPromise = http.post('/auth/refresh', null, { skipAuthRefresh: true })
      .then((data) => {
        if (data?.token) {
          setToken(data.token)
        }
        window.dispatchEvent(new CustomEvent(SESSION_REFRESHED_EVENT, { detail: data || {} }))
        return data
      })
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

export function fetchCurrentUser() {
  return get('/auth/me')
}

export function logout() {
  return post('/auth/logout')
}

export function searchArticles(payload) {
  return post('/search', payload)
}

export function getArticle(id) {
  return get(`/search/${encodeURIComponent(id)}`)
}

export function overviewStats(payload) {
  return post('/search/overview', payload)
}

export function groupByStats(payload) {
  return post('/search/group-by', payload)
}

export function siteCountStats(payload) {
  return post('/search/site-count', payload)
}

export function authorCountStats(payload) {
  return post('/search/author-count', payload)
}

export function emotionCountStats(payload) {
  return post('/search/emotion-count', payload)
}

export function siteTrendStats(payload) {
  return post('/search/site-trend', payload)
}

export function interactionSumStats(payload) {
  return post('/search/interaction-sum', payload)
}

export function sumStats(payload) {
  return post('/search/sum', payload)
}

export function trendStats(payload) {
  return post('/search/trend', payload)
}

export function fetchMonitorTree() {
  return get('/monitor/tree')
}

export function saveMonitorGroup(payload) {
  return post('/monitor/groups/saveOrUpdate', payload)
}

export function deleteMonitorGroup(id) {
  return post(`/monitor/groups/delete/${id}`)
}

export function saveMonitorSetting(payload) {
  return post('/monitor/settings/saveOrUpdate', payload)
}

export function deleteMonitorSetting(id) {
  return post(`/monitor/settings/delete/${id}`)
}

export function fetchSourceMonitorTree() {
  return get('/source-monitor/tree')
}

export function saveSourceMonitorGroup(payload) {
  return post('/source-monitor/groups/saveOrUpdate', payload)
}

export function deleteSourceMonitorGroup(id) {
  return post(`/source-monitor/groups/delete/${id}`)
}

export function saveSourceMonitorSetting(payload) {
  return post('/source-monitor/settings/saveOrUpdate', payload)
}

export function deleteSourceMonitorSetting(id) {
  return post(`/source-monitor/settings/delete/${id}`)
}

export function fetchExportFields() {
  return get('/export/fields')
}

export function exportRealtime(payload) {
  return http.post('/export/realtime', payload, { responseType: 'blob', timeout: 120000 })
}

export function createExportTask(payload) {
  return post('/export/task', payload)
}

export function fetchExportTask(id) {
  return get(`/export/task/${id}`)
}

export function fetchExportTasks(payload) {
  return post('/export/tasks', payload)
}

export function downloadExportTask(id) {
  return http.get(`/export/download/${id}`, { responseType: 'blob', timeout: 120000 })
}

export function createSimpleReport(articleId) {
  return http.post('/aiReport/simpleReport', null, { params: { id: articleId } })
}

export function fetchAIReports(payload) {
  return post('/aiReport/list', payload)
}

export function fetchAIReportDetail(id) {
  return get('/aiReport/detail', { id })
}

export function deleteAIReport(id) {
  return http.post('/aiReport/delete', null, { params: { id } })
}

export function downloadAIReport(id) {
  return http.get('/aiReport/download', { params: { id }, responseType: 'blob', timeout: 120000 })
}

document.addEventListener('visibilitychange', () => {
  if (document.visibilityState !== 'visible' || !getToken()) return
  if (tokenExpiry(getToken()) - Date.now() < REFRESH_AHEAD_MS) {
    refreshToken().catch(() => {})
  } else {
    scheduleTokenRefresh()
  }
})

scheduleTokenRefresh()

export default http