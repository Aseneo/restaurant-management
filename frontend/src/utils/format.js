// 通用格式工具模块（最终收尾从 mock/restaurantData.js 迁出）。
// mock 目录已删除，真实页面共用的展示工具统一放在这里。

/** 金额展示统一保留两位小数；只用于界面展示，业务金额一律以后端为准 */
export function formatAmount(value) {
  return Number(value).toFixed(2)
}

/** 生成 yyyy-MM-dd 格式的日期字符串（基于本地时区，避免转 UTC 导致日期偏移） */
export function formatDate(date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** 今天往前第 n 天的 yyyy-MM-dd 字符串（n=0 表示今天） */
export function daysAgo(n) {
  const date = new Date()
  date.setDate(date.getDate() - n)
  return formatDate(date)
}
