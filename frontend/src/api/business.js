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

// =====================================================================
// 以下为追加开发新增的管理端分析接口（接口合同见 docs/前端追加开发文档第 4、11 节）。
// 共同原则：排名、占比、汇总金额全部由后端计算返回，前端只做展示翻译，
// 绝不在浏览器里重新计算排名或占比冒充统计结果。
// =====================================================================

/**
 * 月度经营汇总（GET /api/v1/reports/monthly-summary）。
 * 返回营业天数、订单数、原价/优惠/实收金额、客单均价、已日结天数和
 * 支付方式构成——全部为后端实时统计结果。
 * 字段名由后端追加开发合同固定：operatingDayCount（营业天数）、
 * paidAmount（实收金额）、averageOrderAmount（客单均价）、
 * paymentBreakdown（支付方式数组，含 paymentMethod/orderCount/amount）。
 * @param {string} month 月份，格式 yyyy-MM
 */
export function getMonthlySummary(month) {
  const params = new URLSearchParams()
  params.append('month', month)
  return request(`/api/v1/reports/monthly-summary?${params.toString()}`)
}

/**
 * 品类销售结构（GET /api/v1/reports/category-sales）。
 * 返回各分类的销量与原价销售额，供环形图和数据表展示；
 * 金额字段由合同固定为 originalSalesAmount（优惠前原价口径）。
 * @param {object} filters startDate / endDate 必填（yyyy-MM-dd）
 */
export function getCategorySales(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)

  return request(`/api/v1/reports/category-sales?${params.toString()}`)
}

/**
 * 全量菜品销售明细（GET /api/v1/reports/dish-sales）。
 * 返回所有菜品（含零销量、停售、历史已删除）的销量与原价销售额排名，
 * 用于表格展示，不再只有 Top 10。
 * 排名与金额字段由合同固定为 salesRank / originalSalesAmount。
 * @param {object} [filters] startDate / endDate / keyword / categoryId，均可选
 */
export function getDishSales(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)
  if (filters.keyword) params.append('keyword', filters.keyword)
  if (filters.categoryId) params.append('categoryId', filters.categoryId)

  const query = params.toString()
  return request(query ? `/api/v1/reports/dish-sales?${query}` : '/api/v1/reports/dish-sales')
}

/**
 * 支付方式构成（GET /api/v1/reports/payment-breakdown）。
 * 返回各支付渠道的订单数与金额；零数据渠道由调用方决定只列表格不画扇区。
 * @param {object} filters startDate / endDate 必填（yyyy-MM-dd）
 */
export function getPaymentBreakdown(filters = {}) {
  const params = new URLSearchParams()
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)

  return request(`/api/v1/reports/payment-breakdown?${params.toString()}`)
}
