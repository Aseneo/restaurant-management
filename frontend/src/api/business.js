// 经营数据接口模块（第 4 天新增）：收入账目、日结、营业额报表、热销菜品。
// 地址和方法属于前后端接口合同（docs/前端第4天文档第 5.3—5.6 节），禁止自行修改。
// 重要原则：所有订单数和金额都由后端统计计算，前端只负责展示——
// 绝不在浏览器里把明细相加冒充日结或营业总额。

import { request } from './http'

/**
 * 查询收入账目列表（每笔已结账订单结账时由后端自动入账一条）。
 * GET /api/v1/account-entries?businessDate=&orderNo=
 * @param {object} [filters] businessDate 营业日期（yyyy-MM-dd）/ orderNo 订单号，均可选
 */
export function getAccountEntries(filters = {}) {
  const params = new URLSearchParams()
  if (filters.businessDate) params.append('businessDate', filters.businessDate)
  if (filters.orderNo) params.append('orderNo', filters.orderNo)

  const query = params.toString()
  return request(query ? `/api/v1/account-entries?${query}` : '/api/v1/account-entries')
}

/**
 * 执行日结（POST /api/v1/settlements）。
 * 请求体只允许提交营业日期；订单数、金额等统计结果全部由后端计算并返回，
 * 前端禁止提交任何数量或金额字段。
 * @param {string} businessDate 营业日期，格式 yyyy-MM-dd
 * @returns {Promise<object>} 后端计算的日结结果（含订单数与各项金额）
 */
export function createSettlement(businessDate) {
  return request('/api/v1/settlements', {
    method: 'POST',
    // 只发日期一个字段，绝不上报前端统计的金额
    body: { businessDate },
  })
}

/**
 * 查询历史日结列表。
 * GET /api/v1/settlements?startDate=&endDate=（按确认日期过滤，参数可选）
 * @param {object} [filters] startDate / endDate（yyyy-MM-dd），均可选
 */
export function getSettlements(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)

  const query = params.toString()
  return request(query ? `/api/v1/settlements?${query}` : '/api/v1/settlements')
}

/**
 * 营业额概览与每日趋势（GET /api/v1/reports/daily-revenue）。
 * 返回 { startDate, endDate, totalPaidOrderCount, totalPaidAmount, records[] }，
 * 概览卡片必须直接使用 totalPaidOrderCount / totalPaidAmount，
 * 不允许前端把 records 里每天的 paidAmount 重新相加冒充总额。
 * @param {object} filters startDate / endDate 必填（yyyy-MM-dd）
 */
export function getDailyRevenue(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)

  return request(`/api/v1/reports/daily-revenue?${params.toString()}`)
}

/**
 * 热销菜品排行（GET /api/v1/reports/top-dishes）。
 * 返回 [{ dishId, dishName, quantity, salesAmount }]，
 * salesAmount 是按下单时快照原价统计的销售额（不含优惠后的实收），展示时必须注明。
 * @param {object} filters startDate / endDate 必填；limit 可选，合同示例为 10
 */
export function getTopDishes(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)
  if (filters.limit) params.append('limit', filters.limit)

  return request(`/api/v1/reports/top-dishes?${params.toString()}`)
}
