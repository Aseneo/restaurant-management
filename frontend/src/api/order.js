// 订单接口模块：开台、订单查询、明细增删改、结账、作废全部集中在这里。
// 地址和方法属于前后端接口合同（docs/前端第3天文档第 4 节），禁止自行修改。
// 所有接口成功时返回后端计算的完整订单对象（含 items / payment / accountEntry），
// 页面必须用返回值整体替换当前订单，金额一律以服务端为准，前端不自己算账。

import { request } from './http'

/**
 * 空闲餐桌开台，创建一张 OPEN 订单。
 * @param {number} tableId 餐桌 id（来自餐桌列表接口）
 * @returns {Promise<object>} 新建的完整订单
 */
export function openOrder(tableId) {
  return request('/api/v1/orders/open', { method: 'POST', body: { tableId } })
}

/**
 * 整单提交下单（追加开发新增，接口合同见 docs/前端追加开发文档第 4、6.5 节）。
 * 顾客在点餐页确认前购物车只存在前端；点击“提交下单（待支付）”时一次性提交，
 * 后端创建 OPEN 订单并把餐桌设为就餐中。
 * 请求体只允许合同字段：tableId 和 items（dishId / quantity / remark），
 * 绝不发送价格、菜名、小计或总金额——金额由后端按菜品现价重新计算。
 * @param {object} payload { tableId, items: [{ dishId, quantity, remark }] }
 * @returns {Promise<object>} 后端创建的完整订单（含 items 和金额，状态 OPEN 待支付）
 */
export function submitOrder(payload) {
  return request('/api/v1/orders/submit', { method: 'POST', body: payload })
}

/**
 * 查询完整订单（含结账后的支付和入账信息）。
 * @param {number} id 订单 id
 */
export function getOrder(id) {
  return request(`/api/v1/orders/${id}`)
}

/**
 * 查询餐桌当前的 OPEN 订单：用于点进就餐中餐桌时恢复数据，
 * 避免在同一张餐桌上重复开台。
 * @param {number} tableId 餐桌 id
 */
export function getOpenOrder(tableId) {
  return request(`/api/v1/orders/open?tableId=${tableId}`)
}

/**
 * 向订单添加菜品。
 * @param {number} orderId 订单 id
 * @param {number} dishId 菜品 id
 * @param {number} quantity 数量（新加固定为 1）
 * @param {string} [remark] 备注，可空
 */
export function addOrderItem(orderId, dishId, quantity, remark = '') {
  return request(`/api/v1/orders/${orderId}/items`, {
    method: 'POST',
    body: { dishId, quantity, remark },
  })
}

/**
 * 修改订单明细的数量（备注暂不在页面提供编辑，保留合同字段）。
 * 注意：只发送数量和备注，绝不发送单价、小计等前端算出的金额。
 * @param {number} orderId 订单 id
 * @param {number} itemId 订单明细 id（来自订单响应的 items，不是菜品 id）
 * @param {object} data { quantity, remark }
 */
export function updateOrderItem(orderId, itemId, data) {
  return request(`/api/v1/orders/${orderId}/items/${itemId}`, {
    method: 'PUT',
    body: data,
  })
}

/** 删除订单中的一条明细。 */
export function deleteOrderItem(orderId, itemId) {
  return request(`/api/v1/orders/${orderId}/items/${itemId}`, {
    method: 'DELETE',
  })
}

/**
 * 优惠与模拟结账。discountType 仅支持 NONE / FULL_REDUCTION；
 * paymentMethod 仅支持 CASH / WECHAT_SIMULATED / ALIPAY_SIMULATED。
 * @param {number} orderId 订单 id
 * @param {object} data { discountType, discountAmount, paymentMethod }
 * @returns {Promise<object>} 结账后的完整订单（含 payment 和 accountEntry）
 */
export function checkoutOrder(orderId, data) {
  return request(`/api/v1/orders/${orderId}/checkout`, {
    method: 'POST',
    body: data,
  })
}

/**
 * 作废 OPEN 订单（取消误开的台），不提供已支付订单退款。
 * @param {number} orderId 订单 id
 * @param {string} reason 作废原因，必须非空
 */
export function voidOrder(orderId, reason) {
  return request(`/api/v1/orders/${orderId}/void`, {
    method: 'POST',
    body: { reason },
  })
}

/**
 * 历史订单分页查询前的列表查询（第 4 天新增，接口合同见 docs/前端第4天文档第 5.2 节）。
 * GET /api/v1/orders?orderNo=&status=&tableId=&startDate=&endDate=
 * 列表项是订单摘要（不含 items/payment/accountEntry），查看完整订单需再用 getOrder(id)。
 * @param {object} [filters] 全部可选：orderNo 订单号 / status 状态 / tableId 餐桌 id /
 *   startDate、endDate 开台日期范围（yyyy-MM-dd 字符串）
 */
export function listOrders(filters = {}) {
  const params = new URLSearchParams()
  if (filters.orderNo) params.append('orderNo', filters.orderNo)
  if (filters.status) params.append('status', filters.status)
  if (filters.tableId) params.append('tableId', filters.tableId)
  if (filters.startDate) params.append('startDate', filters.startDate)
  if (filters.endDate) params.append('endDate', filters.endDate)

  const query = params.toString()
  return request(query ? `/api/v1/orders?${query}` : '/api/v1/orders')
}
