// 认证接口模块（最终收尾新增）：登录、会话恢复、退出、修改本人密码。
// 地址和方法属于前后端固定合同（docs/前端最终收尾文档第 4.1 节），禁止自行修改。
// 这些接口只负责“发请求”，登录状态的保存和 CSRF 刷新在 src/auth/session.js 中完成。

import { get, post, put } from './http'

/**
 * 匿名获取 CSRF Token（GET /api/v1/auth/csrf）。
 * 返回 { token, headerName }；调用方应把结果交给 http.js 的 setCsrfToken 保存。
 */
export function getCsrf() {
  return get('/api/v1/auth/csrf')
}

/**
 * 登录（POST /api/v1/auth/login）。
 * 成功时后端通过 Set-Cookie 建立会话，并返回当前用户信息。
 * @param {string} username 用户名
 * @param {string} password 明文密码（只经请求体发送，绝不在浏览器存储）
 */
export function login(username, password) {
  return post('/api/v1/auth/login', { username, password })
}

/**
 * 恢复当前登录用户（GET /api/v1/auth/me）。
 * 浏览器刷新后用会话 Cookie 向后端确认“我是谁”；未登录时后端返回 401。
 */
export function getMe() {
  return get('/api/v1/auth/me')
}

/**
 * 退出登录（POST /api/v1/auth/logout）。
 * 后端销毁会话；前端随后清空本地用户并重新获取 CSRF Token。
 */
export function logout() {
  return post('/api/v1/auth/logout')
}

/**
 * 修改本人密码（PUT /api/v1/auth/password）。
 * 后端验证原密码；成功后旧会话失效，前端必须回到登录页重新登录。
 * @param {string} currentPassword 原密码
 * @param {string} newPassword 新密码
 */
export function updateMyPassword(currentPassword, newPassword) {
  return put('/api/v1/auth/password', { currentPassword, newPassword })
}
