// 点餐菜单接口模块（追加开发新增）：顾客点餐页的推荐与热销数据。
// 地址和方法属于前后端接口合同（docs/前端追加开发文档第 4 节），禁止自行修改。
// 重要原则：“店长推荐”来自后端 recommended 字段，“近期热销”数量来自
// recentSalesQuantity 字段——前端绝不写死推荐、绝不伪造销量数字。

import { request } from './http'

/**
 * 查询点餐页推荐位数据（GET /api/v1/menu/highlights）。
 * 返回菜品列表，每项含推荐/销量信息；推荐区卡片直接使用后端返回值。
 * @param {number} [limit] 数量上限，合同示例为 6
 */
export function getMenuHighlights(limit = 6) {
  const params = new URLSearchParams()
  params.append('limit', String(limit))
  return request(`/api/v1/menu/highlights?${params.toString()}`)
}
