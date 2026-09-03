// 统一请求工具：项目里所有对后端的 HTTP 请求都经过这里，
// 页面不直接调用 fetch，避免每个页面重复粘贴错误处理代码。
//
// 后端统一响应格式（接口合同，见 docs/前端最终收尾文档第 5 节）：
//   { "code": 200, "message": "success", "data": ... }
// 本工具成功时只返回其中的 data 部分。
//
// 会话与安全（最终收尾新增）：
//   1. 每个请求都带 credentials: 'include'，浏览器自动携带会话 Cookie；
//   2. CSRF Token 保存在内存里（绝不写入 localStorage），
//      POST / PUT / PATCH / DELETE 自动附加后端要求的请求头；
//   3. 收到 401（未登录 / 会话失效）时清空当前用户并回到登录页，
//      但登录、恢复会话等认证请求自身的失败不触发跳转，避免死循环；
//   4. 收到 403（已登录但无权限）时给出明确提示，不伪装成网络故障。

// ---- CSRF Token 内存状态 ----
let csrfToken = ''
let csrfHeaderName = 'X-XSRF-TOKEN'

/**
 * 更新内存中的 CSRF Token（由认证模块在登录 / 退出 / 改密后调用刷新）。
 * Token 只存内存，刷新页面后重新从 /api/v1/auth/csrf 获取。
 */
export function setCsrfToken(token, headerName) {
  csrfToken = token || ''
  csrfHeaderName = headerName || 'X-XSRF-TOKEN'
}

// ---- 401 统一处理 ----
// 401 发生时除了提示，还要清空内存认证状态并跳转登录页。
// 请求工具不直接依赖认证模块（避免循环引用），由认证模块启动时注册回调。
let unauthorizedHandler = null

/** 注册“会话失效”回调（登录状态清理由认证模块负责，跳转由本工具负责） */
export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = handler
}

// 这些认证接口自身返回 401 只代表“当前未登录”，是正常业务结果，
// 不能再触发“跳登录页”逻辑，否则会出现跳转循环
const AUTH_URLS = ['/api/v1/auth/login', '/api/v1/auth/me', '/api/v1/auth/csrf']

/**
 * 发送一个请求并返回后端统一响应中的 data。
 * @param {string} url 相对地址，例如 /api/v1/dishes（走 Vite 代理到 8080）
 * @param {object} options 透传给 fetch 的配置，常用 method / body
 * @returns {Promise<any>} 后端 data 字段的内容
 */
export async function request(url, options = {}) {
  const method = (options.method || 'GET').toUpperCase()

  // 写操作自动携带 CSRF 请求头；头名以后端 /auth/csrf 返回的为准，
  // 页面组件不需要（也不允许）自己拼 Token
  const csrfHeaders = {}
  if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(method) && csrfToken) {
    csrfHeaders[csrfHeaderName] = csrfToken
  }

  try {
    const response = await fetch(url, {
      ...options,
      // 关键：让浏览器在跨代理请求中也携带会话 Cookie
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        ...csrfHeaders,
        ...options.headers,
      },
      // 有请求体时统一序列化为 JSON 字符串
      body: options.body ? JSON.stringify(options.body) : undefined,
    })

    // 后端返回的仍是 JSON（包括错误情况），先解析再判断；
    // 代理层在后端不可达时会返回非 JSON 的 5xx 响应，解析结果为 null
    const result = await response.json().catch(() => null)

    if (!response.ok || !result || result.code !== 200) {
      // 401：会话失效或未登录。清理本地登录状态并回登录页（认证接口除外）
      if (response.status === 401 && !AUTH_URLS.includes(url)) {
        unauthorizedHandler?.()
      }

      const error = new Error(
        !result && response.status >= 500
          ? '无法连接后端，请确认后端已启动'
          : result?.message ||
            // 403 给出明确的权限提示，而不是笼统的“请求失败”
            (response.status === 403
              ? '没有权限执行此操作'
              : `请求失败（HTTP ${response.status}）`),
      )
      // 附带 HTTP 状态码和业务码，方便调用方区分场景
      // （例如恢复订单时 404 代表 ID 已失效，应清除本地保存的 ID）
      error.status = response.status
      error.businessCode = result?.code
      throw error
    }
    return result.data
  } catch (error) {
    // fetch 在网络层失败（后端没启动、断网等）会抛 TypeError，
    // 转成用户能看懂的提示；其他错误（上面主动抛出的）原样透传
    if (error instanceof TypeError) {
      // 附带 cause 保留原始错误，方便开发者在控制台排查真实原因
      throw new Error('无法连接后端，请确认后端已启动', { cause: error })
    }
    throw error
  }
}

/** GET 请求的简写：大多数页面只读数据 */
export function get(url) {
  return request(url)
}

/** POST 请求的简写：data 会先经 JSON 序列化 */
export function post(url, data) {
  return request(url, { method: 'POST', body: data })
}

/** PUT 请求的简写 */
export function put(url, data) {
  return request(url, { method: 'PUT', body: data })
}

/** DELETE 请求的简写 */
export function del(url) {
  return request(url, { method: 'DELETE' })
}
