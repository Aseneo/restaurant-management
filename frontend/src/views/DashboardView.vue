<script setup>
// 系统首页（最终收尾改造）：显示真实业务数据，不再使用 Mock 数字和开发日程。
// 数据来源（docs/前端最终收尾文档第 8 节）：
//   - 今日订单数：GET /api/v1/orders?startDate=今天&endDate=今天 的列表长度；
//   - 收银员“未结账订单数”：从同一份今日订单里统计 status === 'OPEN' 的条数
//     （这是条数统计，不是金额计算，允许在前端做）；
//   - 管理员“今日实收”：GET /api/v1/reports/daily-revenue?startDate=今天&endDate=今天
//     的 totalPaidAmount —— 金额必须来自后端统计口径，前端绝不自己相加；
//   - 就餐中餐桌数：GET /api/v1/tables 里 status === 'DINING' 的条数（条数统计）。
//   - 收银员不请求、不展示任何营业收入。
// 三项数据互相独立：任何一项失败只影响自己，其余正常显示。
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { getTables } from '../api/basicData'
import { listOrders } from '../api/order'
import { getDailyRevenue } from '../api/business'
import { getCurrentUser } from '../auth/session'
import { formatAmount, daysAgo } from '../utils/format'

const route = useRoute()
const user = getCurrentUser()
const isAdmin = computed(() => user.value?.role === 'ADMIN')

// ---- 三个独立的数据区块，各自带 loading / error 状态 ----
// 今日订单（两个角色都要用，且收银员要从同一份数据统计未结账数）
const todayOrders = ref(null) // null 表示尚未加载成功
const ordersLoading = ref(false)
const ordersError = ref('')
const openOrderCount = computed(
  () => (todayOrders.value || []).filter((order) => order.status === 'OPEN').length,
)

// 今日实收（仅管理员请求；金额来自后端日报表统计口径）
const todayRevenue = ref(null)
const revenueLoading = ref(false)
const revenueError = ref('')

// 就餐中餐桌
const diningTableCount = ref(null)
const tablesLoading = ref(false)
const tablesError = ref('')

/** 加载今日订单列表（startDate = endDate = 今天） */
async function loadTodayOrders() {
  ordersLoading.value = true
  ordersError.value = ''
  try {
    todayOrders.value = await listOrders({
      startDate: daysAgo(0),
      endDate: daysAgo(0),
    })
  } catch (error) {
    todayOrders.value = null
    ordersError.value = error.message
  } finally {
    ordersLoading.value = false
  }
}

/** 加载今日实收（仅管理员）：直接使用后端 totalPaidAmount */
async function loadTodayRevenue() {
  revenueLoading.value = true
  revenueError.value = ''
  try {
    const data = await getDailyRevenue({ startDate: daysAgo(0), endDate: daysAgo(0) })
    todayRevenue.value = data?.totalPaidAmount ?? 0
  } catch (error) {
    todayRevenue.value = null
    revenueError.value = error.message
  } finally {
    revenueLoading.value = false
  }
}

/** 加载餐桌并统计就餐中数量（条数统计，允许在前端做） */
async function loadTables() {
  tablesLoading.value = true
  tablesError.value = ''
  try {
    const tables = await getTables()
    diningTableCount.value = tables.filter((table) => table.status === 'DINING').length
  } catch (error) {
    diningTableCount.value = null
    tablesError.value = error.message
  } finally {
    tablesLoading.value = false
  }
}

// 页面打开按角色并行加载
onMounted(() => {
  loadTodayOrders()
  if (isAdmin.value) {
    loadTodayRevenue()
  }
  loadTables()
})

// ---- 统计卡片展示（按角色生成，收银员没有营业额卡片）----
const statCards = computed(() => {
  const cards = [
    {
      label: '今日订单数',
      value: todayOrders.value === null ? '—' : `${todayOrders.value.length} 单`,
      loading: ordersLoading.value,
      error: ordersError.value,
      retry: loadTodayOrders,
      icon: 'Tickets',
      color: '#409eff',
    },
  ]
  if (isAdmin.value) {
    cards.push({
      label: '今日实收',
      value: todayRevenue.value === null ? '—' : `￥${formatAmount(todayRevenue.value)}`,
      loading: revenueLoading.value,
      error: revenueError.value,
      retry: loadTodayRevenue,
      icon: 'Money',
      color: '#67c23a',
    })
  } else {
    // 收银员显示未结账订单数，代替营业收入（权限合同：收银员不接触收入）
    cards.push({
      label: '未结账订单数',
      value: todayOrders.value === null ? '—' : `${openOrderCount.value} 单`,
      loading: ordersLoading.value,
      error: ordersError.value,
      retry: loadTodayOrders,
      icon: 'AlarmClock',
      color: '#e6a23c',
    })
  }
  cards.push({
    label: '就餐中餐桌',
    value: diningTableCount.value === null ? '—' : `${diningTableCount.value} 桌`,
    loading: tablesLoading.value,
    error: tablesError.value,
    retry: loadTables,
    icon: 'Dish',
    color: '#67c23a',
  })
  return cards
})

// 快捷入口：只指向当前角色有权访问的页面
const shortcuts = computed(() => {
  const items = [
    { label: '收银点单', path: '/cashier', icon: 'Dish' },
    { label: '订单记录', path: '/orders', icon: 'Tickets' },
  ]
  if (isAdmin.value) {
    items.push(
      { label: '菜品管理', path: '/dishes', icon: 'Food' },
      { label: '经营管理', path: '/business', icon: 'TrendCharts' },
      { label: '账号管理', path: '/users', icon: 'User' },
    )
  }
  return items
})
</script>

<template>
  <div class="dashboard">
    <el-row :gutter="16">
      <el-col v-for="card in statCards" :key="card.label" :span="8">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-content">
            <el-icon :size="42" :color="card.color">
              <component :is="card.icon" />
            </el-icon>
            <div>
              <!-- 加载中显示骨架；失败显示错误和重试；正常显示真实数值 -->
              <div v-if="card.loading" v-loading="true" class="stat-loading" />
              <template v-else-if="card.error">
                <div class="stat-error">{{ card.error }}</div>
                <el-button size="small" text type="primary" @click="card.retry">重试</el-button>
              </template>
              <div v-else class="stat-value">{{ card.value }}</div>
              <div class="stat-label">{{ card.label }}</div>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never">
      <template #header>
        <span class="card-title">快捷入口</span>
      </template>
      <div class="shortcut-list">
        <el-button
          v-for="item in shortcuts"
          :key="item.path"
          size="large"
          :type="route.path === item.path ? 'primary' : 'default'"
          @click="$router.push(item.path)"
        >
          <el-icon style="margin-right: 6px"><component :is="item.icon" /></el-icon>
          {{ item.label }}
        </el-button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.stat-card {
  margin-bottom: 16px;
}

.stat-content {
  display: flex;
  align-items: center;
  gap: 16px;
  min-height: 56px;
}

.stat-loading {
  width: 90px;
  height: 32px;
}

.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
}

.stat-error {
  font-size: 12px;
  color: #f56c6c;
  margin-bottom: 2px;
}

.stat-label {
  font-size: 13px;
  color: #909399;
  margin-top: 4px;
}

.card-title {
  font-weight: 600;
}

.shortcut-list {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}
</style>
