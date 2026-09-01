// 基础数据接口模块：分类、菜品、餐桌的读写都集中在这里。
// 地址和方法属于前后端接口合同，禁止自行修改（见 docs/前端第2天文档第 4 节）。
// 返回的菜品字段固定为：id、categoryId、categoryName、name、salePrice、status、description。
// 餐桌字段固定为：id、tableNo、capacity、status（IDLE 空闲 / DINING 就餐中）。

import { request } from './http'

/** 查询全部分类：用于分类按钮和菜品表单里的分类下拉框 */
export function getCategories() {
  return request('/api/v1/categories')
}

/**
 * 查询菜品列表，支持按关键字 / 分类 / 状态过滤。
 * @param {object} [filters] { keyword, categoryId, status }，均可选；
 *   只把真正有值的参数拼进地址，避免出现 keyword=undefined 这类错误请求
 */
export function getDishes(filters = {}) {
  const params = new URLSearchParams()
  if (filters.keyword) params.append('keyword', filters.keyword)
  if (filters.categoryId) params.append('categoryId', filters.categoryId)
  if (filters.status) params.append('status', filters.status)

  const query = params.toString()
  return request(query ? `/api/v1/dishes?${query}` : '/api/v1/dishes')
}

/**
 * 新增菜品。
 * @param {object} data { name, categoryId, salePrice, status, description }
 */
export function createDish(data) {
  return request('/api/v1/dishes', { method: 'POST', body: data })
}

/**
 * 编辑菜品。
 * @param {number} id 菜品 id（来自列表接口，不自己编造）
 * @param {object} data 同 createDish
 */
export function updateDish(id, data) {
  return request(`/api/v1/dishes/${id}`, { method: 'PUT', body: data })
}

/** 查询全部餐桌：用于收银页餐桌区域 */
export function getTables() {
  return request('/api/v1/tables')
}
