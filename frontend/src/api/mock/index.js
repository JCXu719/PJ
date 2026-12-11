import axios from 'axios'

const API_PREFIX = '/api/v1'
const routes = []

const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

function toRegex(pattern) {
  const source = pattern
    .split('/')
    .map((segment) => {
      const match = segment.match(/^\{(.+)\}$/)
      if (match) return `(?<${match[1]}>[^/]+)`
      return segment.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    })
    .join('/')
  return new RegExp(`^${source}$`)
}

/**
 * 注册一条 mock 路由。仅在 VITE_USE_MOCK=true 时生效。
 * handler 接收 { params, query, body, headers, path }，返回业务数据；
 * 需要模拟错误时抛出 mockError(status, code, message)。
 */
export function mockRoute(method, pattern, handler) {
  routes.push({ method: method.toUpperCase(), regex: toRegex(pattern), handler })
}

export function mockError(status, code, message, fieldErrors) {
  const error = new Error(message)
  error.__mock = true
  error.status = status
  error.data = {
    code,
    message,
    timestamp: new Date().toISOString(),
    path: '',
    ...(fieldErrors ? { fieldErrors } : {}),
  }
  return error
}

function buildResponse(config, status, data) {
  return {
    data,
    status,
    statusText: status < 400 ? 'OK' : 'ERROR',
    headers: {},
    config,
    request: {},
  }
}

function readHeader(headers, name) {
  if (!headers) return undefined
  if (typeof headers.get === 'function') return headers.get(name)
  return headers[name] ?? headers[name.toLowerCase()]
}

async function mockAdapter(config) {
  await delay(120 + Math.random() * 180)
  const method = (config.method || 'get').toUpperCase()
  const rawUrl = `${config.baseURL || ''}${config.url || ''}`
  let path = rawUrl
  try {
    path = new URL(rawUrl, 'http://mock.local').pathname
  } catch {
    // keep raw
  }
  const rel = path.startsWith(API_PREFIX) ? path.slice(API_PREFIX.length) : path
  let body = config.data
  if (typeof body === 'string' && body) {
    try {
      body = JSON.parse(body)
    } catch {
      // not json
    }
  }

  for (const route of routes) {
    if (route.method !== method) continue
    const matched = rel.match(route.regex)
    if (!matched) continue
    const ctx = {
      params: matched.groups || {},
      query: config.params || {},
      body: body || {},
      headers: {
        authorization: readHeader(config.headers, 'Authorization'),
        idempotencyKey: readHeader(config.headers, 'Idempotency-Key'),
      },
      path: rel,
    }
    try {
      const result = await route.handler(ctx)
      const payload = result && typeof result === 'object' && 'data' in result && 'status' in result ? result : { status: 200, data: result }
      return buildResponse(config, payload.status, payload.data)
    } catch (error) {
      if (error && error.__mock) {
        const response = buildResponse(config, error.status, { ...error.data, path: rel })
        return Promise.reject(new axios.AxiosError(error.message, 'ERR_BAD_REQUEST', config, null, response))
      }
      throw error
    }
  }

  const response = buildResponse(config, 404, {
    code: 'MOCK_NOT_FOUND',
    message: `Mock 未实现该接口：${method} ${rel}`,
    timestamp: new Date().toISOString(),
    path: rel,
  })
  return Promise.reject(new axios.AxiosError(response.data.message, 'ERR_BAD_REQUEST', config, null, response))
}

export function installMock(http) {
  http.defaults.adapter = mockAdapter
  // 确保 mock 模块完成路由注册
  import('./d-rbac.mock')
  import('./d-space.mock')
  import('./d-notify-audit.mock')
}
