// 管理员账号管理接口模块（最终收尾新增）。
// 地址和方法属于前后端固定合同（docs/前端最终收尾文档第 4.2 节），禁止自行修改。
// 注意：账号列表字段里没有也不会有密码——前端不得读取或展示密码哈希。

import { get, post, put } from './http'

/** 查询全部账号（GET /api/v1/users），仅 ADMIN 可用 */
export function listUsers() {
  return get('/api/v1/users')
}

/**
 * 创建账号（POST /api/v1/users）。
 * @param {object} data { username, displayName, role, password }，
 *   role 只能是 ADMIN 或 CASHIER
 */
export function createUser(data) {
  return post('/api/v1/users', data)
}

/**
 * 编辑账号（PUT /api/v1/users/{id}）。
 * 只允许改 displayName / role / enabled；用户名不可改。
 */
export function updateUser(id, data) {
  return put(`/api/v1/users/${id}`, data)
}

/**
 * 重置账号密码（PUT /api/v1/users/{id}/password），仅 ADMIN 可用。
 * @param {number} id 账号 id
 * @param {string} newPassword 新密码
 */
export function resetUserPassword(id, newPassword) {
  return put(`/api/v1/users/${id}/password`, { newPassword })
}
