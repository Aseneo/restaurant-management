// 第 1 天本地模拟数据：所有页面共用，不发起任何 HTTP 请求。
// 后续接入后端后，将逐步用真实接口替换这些数据。

// 菜品分类
export const dishCategories = [
  { id: 1, name: '热菜', sortNo: 1 },
  { id: 2, name: '主食', sortNo: 2 },
  { id: 3, name: '饮品', sortNo: 3 },
]

// 菜品（status: ON_SALE 在售 / OFF_SALE 停售）
export const dishes = [
  { id: 1, name: '宫保鸡丁', categoryId: 1, price: 28.0, status: 'ON_SALE' },
  { id: 2, name: '鱼香肉丝', categoryId: 1, price: 26.0, status: 'ON_SALE' },
  { id: 3, name: '番茄炒蛋', categoryId: 1, price: 18.0, status: 'ON_SALE' },
  { id: 4, name: '扬州炒饭', categoryId: 2, price: 16.0, status: 'ON_SALE' },
  { id: 5, name: '米饭', categoryId: 2, price: 2.0, status: 'ON_SALE' },
  { id: 6, name: '可乐', categoryId: 3, price: 6.0, status: 'ON_SALE' },
  { id: 7, name: '酸梅汤', categoryId: 3, price: 8.0, status: 'OFF_SALE' },
]

// 餐桌（status: IDLE 空闲 / DINING 就餐中）
export const diningTables = [
  { id: 1, tableNo: 'T01', capacity: 4, status: 'IDLE' },
  { id: 2, tableNo: 'T02', capacity: 2, status: 'DINING' },
  { id: 3, tableNo: 'T03', capacity: 6, status: 'IDLE' },
]

// 首页统计（模拟）
export const dashboardStats = {
  todayOrderCount: 23,
  todayRevenue: 1856.5,
  diningTableCount: diningTables.filter((table) => table.status === 'DINING').length,
}

export function categoryName(categoryId) {
  const category = dishCategories.find((item) => item.id === categoryId)
  return category ? category.name : '未分类'
}

export function formatAmount(value) {
  return Number(value).toFixed(2)
}
