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

/**
 * 查询餐桌列表（追加开发扩展：支持 includeDisabled 参数）。
 * 顾客点餐/收银页不传参数，后端默认只返回启用的餐桌；
 * 管理员桌台管理页传 includeDisabled=true 才能看到停用餐桌。
 * 餐桌新增字段：area（区域）、enabled（是否启用）。
 * @param {object} [options] { includeDisabled } 是否包含停用餐桌
 */
export function getTables(options = {}) {
  const params = new URLSearchParams()
  if (options.includeDisabled) params.append('includeDisabled', 'true')

  const query = params.toString()
  return request(query ? `/api/v1/tables?${query}` : '/api/v1/tables')
}

/**
 * 新增餐桌（追加开发新增，仅管理员）。
 * @param {object} data { tableNo, capacity, area }
 */
export function createTable(data) {
  return request('/api/v1/tables', { method: 'POST', body: data })
}

/**
 * 编辑餐桌（桌号、容量、区域；启用/停用也走本接口）。
 * 合同要求：PUT 必须携带该桌台当前的 enabled 值——编辑已停用桌台时若漏传，
 * 后端会按启用处理，导致停用桌台被意外启用；独立启停操作显式发送目标 enabled。
 * @param {number} id 餐桌 id
 * @param {object} data { tableNo, capacity, area, enabled }
 */
export function updateTable(id, data) {
  return request(`/api/v1/tables/${id}`, { method: 'PUT', body: data })
}

/**
 * 删除菜品（第 4 天新增，接口合同见 docs/前端第4天文档第 5.1 节）。
 * 只从菜单里删除菜品；历史订单里保存的是下单时的快照，不受影响。
 * 成功后 data 可能为 null，调用方必须重新请求菜品列表，不能只删本地数组。
 * @param {number} id 菜品 id（来自列表接口）
 */
export function deleteDish(id) {
  return request(`/api/v1/dishes/${id}`, { method: 'DELETE' })
}
