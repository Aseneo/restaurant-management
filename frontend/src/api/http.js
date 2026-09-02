// 统一请求工具：项目里所有对后端的 HTTP 请求都经过这里，
// 页面不直接调用 fetch，避免每个页面重复粘贴错误处理代码。
//
// 后端统一响应格式（接口合同，见 docs/前端第2天文档）：
//   { "code": 200, "message": "success", "data": ... }
// 本工具成功时只返回其中的 data 部分；
// HTTP 非 2xx、业务 code 非 200、网络连不上时都抛出带中文说明的 Error，
// 由页面负责展示——绝不静默回退到 Mock 数据。

/**
 * 发送一个请求并返回后端统一响应中的 data。
 * @param {string} url 相对地址，例如 /api/v1/dishes（走 Vite 代理到 8080）
 * @param {object} options 透传给 fetch 的配置，常用 method / body
 * @returns {Promise<any>} 后端 data 字段的内容
 */
export async function request(url, options = {}) {
  try {
    const response = await fetch(url, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...options.headers,
      },
      // 有请求体时统一序列化为 JSON 字符串
      body: options.body ? JSON.stringify(options.body) : undefined,
    })

    // 后端返回的仍是 JSON（包括错误情况），先解析再判断；
    // 代理层在后端不可达时会返回非 JSON 的 5xx 响应，解析结果为 null
    const result = await response.json().catch(() => null)

    if (!response.ok || !result || result.code !== 200) {
      // Vite 代理转发失败（后端没启动）时响应体不是 JSON 且状态码为 5xx，
      // 按“连不上后端”提示；其余情况展示后端 message 或 HTTP 状态码
      const error = new Error(
        !result && response.status >= 500
          ? '无法连接后端，请确认后端已启动'
          : result?.message || `请求失败（HTTP ${response.status}）`,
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
