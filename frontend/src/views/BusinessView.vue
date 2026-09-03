<script setup>
// 经营管理页（第 4 天新增）：收入账目、日结、经营报表三个区域用页签区分。
// 核心原则：
//   1. 所有订单数、金额、排行都是后端计算结果，前端只负责展示，绝不自行汇总；
//   2. 日结只允许提交营业日期一个字段，禁止把前端统计的数字提交给后端；
//   3. 每个区域有独立的 loading / error / 空数据状态，一个区域失败不影响其他区域。
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatAmount, formatDate, daysAgo, paymentMethodLabel } from '../utils/format'
import DailyRevenueChart from '../components/DailyRevenueChart.vue'
import TopDishChart from '../components/TopDishChart.vue'
import CategorySalesChart from '../components/CategorySalesChart.vue'
import PaymentBreakdownChart from '../components/PaymentBreakdownChart.vue'
import {
  createSettlement,
  getAccountEntries,
  getCategorySales,
  getDailyRevenue,
  getDishSales,
  getMonthlySummary,
  getPaymentBreakdown,
  getSettlements,
  getTopDishes,
} from '../api/business'
import { getCategories } from '../api/basicData'

// =====================================================================
// 区域一：收入账目（每笔已结账订单结账时由后端自动入账一条销售收入）
// =====================================================================
const entryFilter = reactive({
  businessDate: null, // 营业日期，yyyy-MM-dd 字符串或 null
  orderNo: '',
})
const entryList = ref([])
const entryLoading = ref(false)
const entryError = ref('')

async function loadEntries() {
  entryLoading.value = true
  entryError.value = ''
  try {
    entryList.value = await getAccountEntries({
      businessDate: entryFilter.businessDate,
      orderNo: entryFilter.orderNo.trim(),
    })
  } catch (error) {
    entryList.value = []
    entryError.value = error.message
    ElMessage.error(error.message)
  } finally {
    entryLoading.value = false
  }
}

function resetEntryFilter() {
  entryFilter.businessDate = null
  entryFilter.orderNo = ''
  loadEntries()
}

// =====================================================================
// 区域二：日结（由后端统计某营业日的订单数和金额，前端只提交日期）
// =====================================================================
// 日结表单：只允许选择日期，没有任何金额输入框（金额只能由后端计算）
const settlementForm = reactive({
  businessDate: formatDate(new Date()),
})
const settlementSubmitting = ref(false) // 日结请求期间禁用按钮，防止重复提交
// 最近一次日结结果：来自后端响应，用于展示确认信息
const lastSettlement = ref(null)
// 历史日结列表
const settlementList = ref([])
const settlementListLoading = ref(false)
const settlementListError = ref('')

/**
 * 执行日结：二次确认 → 只提交营业日期 → 展示后端返回的统计结果 → 刷新历史列表。
 * 后端拒绝的情况（重复日结、无已支付订单、未来日期等）会通过 message 展示给用户。
 */
async function handleCreateSettlement() {
  if (!settlementForm.businessDate) {
    ElMessage.warning('请先选择营业日期')
    return
  }

  const confirmed = await ElMessageBox.confirm(
    `确认对营业日 ${settlementForm.businessDate} 执行日结吗？日结后该日期一般不能再结新账，请确认当天所有订单已处理完毕。`,
    '执行日结确认',
    { confirmButtonText: '执行日结', cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)
  if (!confirmed) return

  settlementSubmitting.value = true
  try {
    // 只提交日期一个字段；订单数与金额全部由后端统计并返回
    lastSettlement.value = await createSettlement(settlementForm.businessDate)
    ElMessage.success(`营业日 ${lastSettlement.value.businessDate} 日结完成`)
    // 刷新历史日结列表，让新日结出现在表格里
    await loadSettlements()
  } catch (error) {
    // 重复日结等业务错误直接展示后端 message，不做假成功
    ElMessage.error(error.message)
  } finally {
    settlementSubmitting.value = false
  }
}

async function loadSettlements() {
  settlementListLoading.value = true
  settlementListError.value = ''
  try {
    settlementList.value = await getSettlements()
  } catch (error) {
    settlementList.value = []
    settlementListError.value = error.message
  } finally {
    settlementListLoading.value = false
  }
}

// =====================================================================
// 区域三：经营报表（营业额概览 + 每日折线图 + 热销菜品柱状图）
// =====================================================================
// 日期范围默认今天往前 6 天至今天（第 4 天文档 8.2 节要求）
const reportFilter = reactive({
  dateRange: [daysAgo(6), daysAgo(0)],
})

// 概览卡片数据：直接使用后端的 totalPaidOrderCount / totalPaidAmount，
// 不把 records 里每天的金额重新相加（前端求和等于篡改统计口径）
const reportOverview = ref(null)
const dailyRecords = ref([]) // 折线图数据：后端 records
const topDishes = ref([]) // 柱状图数据：后端 Top 10

// 两组请求各自独立跟踪 loading / error（合同第 9.4 节）：
// 第一组 = 概览卡片 + 每日营业额折线图（同一个接口 /reports/daily-revenue）；
// 第二组 = 热销菜品柱状图（/reports/top-dishes）。
// 一组失败或加载中，绝不能让另一组跟着转圈或显示错误。
const revenueLoading = ref(false)
const revenueError = ref('')
const topLoading = ref(false)
const topError = ref('')

/** 点击查询：并行请求营业额概览+每日趋势和热销菜品，两组请求互不依赖 */
async function loadReports() {
  if (!reportFilter.dateRange?.[0] || !reportFilter.dateRange?.[1]) {
    ElMessage.warning('请选择完整的日期范围')
    return
  }
  // 前端先做日期倒置提示；最终以后端校验为准
  if (reportFilter.dateRange[0] > reportFilter.dateRange[1]) {
    ElMessage.warning('开始日期不能晚于结束日期')
    return
  }

  const [startDate, endDate] = reportFilter.dateRange

  // ---- 第一组：概览 + 每日趋势（同一个接口，独立 loading/error）----
  revenueLoading.value = true
  revenueError.value = ''
  getDailyRevenue({ startDate, endDate })
    .then((data) => {
      reportOverview.value = data
      dailyRecords.value = data.records || []
    })
    .catch((error) => {
      // 失败时清空旧数据，避免图表停留在旧筛选结果上冒充新数据
      reportOverview.value = null
      dailyRecords.value = []
      revenueError.value = error.message
    })
    .finally(() => {
      revenueLoading.value = false
    })

  // ---- 第二组：热销菜品（独立 loading/error）----
  topLoading.value = true
  topError.value = ''
  getTopDishes({ startDate, endDate, limit: 10 })
    .then((data) => {
      topDishes.value = data || []
    })
    .catch((error) => {
      topDishes.value = []
      topError.value = error.message
    })
    .finally(() => {
      topLoading.value = false
    })
}

// 页面打开：各区域各自独立加载，互不阻塞
onMounted(() => {
  loadEntries()
  loadSettlements()
  loadReports()
  loadMonthly()
  loadCategorySales()
  loadDishSales()
  loadPaymentBreakdown()
  loadDishCategoryOptions()
})

// =====================================================================
// 以下为追加开发新增的四个分析页（docs/前端追加开发文档第 11 节）。
// 与前三个区域一致：每个页签独立的 loading / error / 空数据状态，
// 排名、占比、汇总金额全部直接使用后端返回值，前端不重新计算。
// =====================================================================

// ---------- 月度经营汇总（/reports/monthly-summary，实时汇总而非月结归档） ----------
// 响应字段以后端追加开发合同为准：operatingDayCount / originalAmount / discountAmount /
// paidAmount / averageOrderAmount / paymentBreakdown（支付方式数组）等。
// 月份选择器默认当前月；从 formatDate 的 yyyy-MM-dd 截取 yyyy-MM
const monthlyMonth = ref(formatDate(new Date()).slice(0, 7))
const monthlyData = ref(null)
const monthlyLoading = ref(false)
const monthlyError = ref('')

async function loadMonthly() {
  if (!monthlyMonth.value) {
    ElMessage.warning('请先选择月份')
    return
  }
  monthlyLoading.value = true
  monthlyError.value = ''
  try {
    monthlyData.value = await getMonthlySummary(monthlyMonth.value)
  } catch (error) {
    monthlyData.value = null
    monthlyError.value = error.message
  } finally {
    monthlyLoading.value = false
  }
}

// ---------- 品类销售结构（/reports/category-sales，环形图 + 数据表） ----------
const categoryDateRange = ref([daysAgo(6), daysAgo(0)])
const categoryList = ref([]) // 后端品类销售数组
const categoryLoading = ref(false)
const categoryError = ref('')
// 展示口径：quantity 销量占比 / amount 原价销售额占比；切换只改绘图字段，不发新请求
const categoryMode = ref('quantity')

async function loadCategorySales() {
  if (!categoryDateRange.value?.[0] || !categoryDateRange.value?.[1]) {
    ElMessage.warning('请选择完整的日期范围')
    return
  }
  if (categoryDateRange.value[0] > categoryDateRange.value[1]) {
    ElMessage.warning('开始日期不能晚于结束日期')
    return
  }
  categoryLoading.value = true
  categoryError.value = ''
  try {
    categoryList.value = await getCategorySales({
      startDate: categoryDateRange.value[0],
      endDate: categoryDateRange.value[1],
    })
  } catch (error) {
    categoryList.value = []
    categoryError.value = error.message
  } finally {
    categoryLoading.value = false
  }
}

// ---------- 全量菜品销售（/reports/dish-sales，表格展示全部菜品而非只画 Top 10） ----------
// 分类下拉的选项：菜品分类一般不变，页面打开时读取一次
const dishCategoryOptions = ref([])
const dishSalesFilter = reactive({
  dateRange: [daysAgo(6), daysAgo(0)],
  keyword: '',
  categoryId: null,
})
const dishSalesList = ref([])
const dishSalesLoading = ref(false)
const dishSalesError = ref('')

async function loadDishCategoryOptions() {
  try {
    dishCategoryOptions.value = await getCategories()
  } catch (error) {
    // 分类下拉加载失败只影响筛选条件，不阻塞表格本身的加载
    ElMessage.error(`分类加载失败：${error.message}`)
  }
}

async function loadDishSales() {
  if (!dishSalesFilter.dateRange?.[0] || !dishSalesFilter.dateRange?.[1]) {
    ElMessage.warning('请选择完整的日期范围')
    return
  }
  if (dishSalesFilter.dateRange[0] > dishSalesFilter.dateRange[1]) {
    ElMessage.warning('开始日期不能晚于结束日期')
    return
  }
  dishSalesLoading.value = true
  dishSalesError.value = ''
  try {
    dishSalesList.value = await getDishSales({
      startDate: dishSalesFilter.dateRange[0],
      endDate: dishSalesFilter.dateRange[1],
      keyword: dishSalesFilter.keyword.trim(),
      categoryId: dishSalesFilter.categoryId,
    })
  } catch (error) {
    dishSalesList.value = []
    dishSalesError.value = error.message
  } finally {
    dishSalesLoading.value = false
  }
}

// 菜品行标签（文档 11.3 节）：排名 salesRank 直接用后端值，不在前端重排；
// 热销 = 后端排名前 10 且销量大于 0；零销量 = 销量为 0（滞销识别），
// 不自造“低销量”的具体阈值，避免编造口径。
function isHotDish(row) {
  return row.salesRank <= 10 && Number(row.quantity) > 0
}

// ---------- 支付方式构成（/reports/payment-breakdown，环形图 + 明细表） ----------
const paymentDateRange = ref([daysAgo(6), daysAgo(0)])
const paymentList = ref([])
const paymentLoading = ref(false)
const paymentError = ref('')

async function loadPaymentBreakdown() {
  if (!paymentDateRange.value?.[0] || !paymentDateRange.value?.[1]) {
    ElMessage.warning('请选择完整的日期范围')
    return
  }
  if (paymentDateRange.value[0] > paymentDateRange.value[1]) {
    ElMessage.warning('开始日期不能晚于结束日期')
    return
  }
  paymentLoading.value = true
  paymentError.value = ''
  try {
    paymentList.value = await getPaymentBreakdown({
      startDate: paymentDateRange.value[0],
      endDate: paymentDateRange.value[1],
    })
  } catch (error) {
    paymentList.value = []
    paymentError.value = error.message
  } finally {
    paymentLoading.value = false
  }
}
</script>

<template>
  <el-card shadow="never">
    <template #header><span class="card-title">经营管理</span></template>

    <el-tabs type="border-card">
      <!-- ==================== 区域一：收入账目 ==================== -->
      <el-tab-pane label="收入账目">
        <el-form inline class="filter-form">
          <el-form-item label="营业日期">
            <el-date-picker
              v-model="entryFilter.businessDate"
              type="date"
              placeholder="选择营业日期"
              value-format="YYYY-MM-DD"
              style="width: 150px"
            />
          </el-form-item>
          <el-form-item label="订单号">
            <el-input
              v-model="entryFilter.orderNo"
              placeholder="例如：SO202609020012"
              clearable
              style="width: 180px"
              @keyup.enter="loadEntries"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadEntries">查询</el-button>
            <el-button @click="resetEntryFilter">重置</el-button>
          </el-form-item>
        </el-form>

        <div v-if="entryLoading" v-loading="true" class="loading-block" />
        <el-alert v-else-if="entryError" :title="entryError" type="error" :closable="false" show-icon>
          <el-button size="small" type="primary" @click="loadEntries">重新加载</el-button>
        </el-alert>
        <el-empty v-else-if="entryList.length === 0" description="没有符合条件的账目记录" :image-size="80" />
        <el-table v-else :data="entryList" border stripe>
          <el-table-column prop="businessDate" label="营业日期" width="120" />
          <el-table-column prop="orderNo" label="订单号" min-width="160" />
          <el-table-column label="账目类型" width="110">
            <template #default="{ row }">
              <!-- SALES_INCOME 是当前合同里唯一的账目类型，展示为“销售收入” -->
              {{ row.entryType === 'SALES_INCOME' ? '销售收入' : row.entryType }}
            </template>
          </el-table-column>
          <el-table-column label="金额" width="110" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.amount) }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="入账时间" min-width="160" />
        </el-table>
      </el-tab-pane>

      <!-- ==================== 区域二：日结 ==================== -->
      <el-tab-pane label="日结">
        <div class="settlement-top">
          <el-form inline>
            <!-- 只能选日期：日结的金额和订单数必须由后端统计，前端没有输入框 -->
            <el-form-item label="营业日期">
              <el-date-picker
                v-model="settlementForm.businessDate"
                type="date"
                value-format="YYYY-MM-DD"
                :clearable="false"
                style="width: 150px"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="warning" :loading="settlementSubmitting" @click="handleCreateSettlement">
                执行日结
              </el-button>
            </el-form-item>
          </el-form>
        </div>

        <!-- 最近一次日结结果：全部字段来自后端响应 -->
        <el-descriptions
          v-if="lastSettlement"
          :column="4"
          border
          size="small"
          class="settlement-result"
          :title="`营业日 ${lastSettlement.businessDate} 日结结果`"
        >
          <el-descriptions-item label="已支付订单数">{{ lastSettlement.paidOrderCount }}</el-descriptions-item>
          <el-descriptions-item label="作废订单数">{{ lastSettlement.voidedOrderCount }}</el-descriptions-item>
          <el-descriptions-item label="原价">￥{{ formatAmount(lastSettlement.originalAmount) }}</el-descriptions-item>
          <el-descriptions-item label="优惠">￥{{ formatAmount(lastSettlement.discountAmount) }}</el-descriptions-item>
          <el-descriptions-item label="实收">￥{{ formatAmount(lastSettlement.receivableAmount) }}</el-descriptions-item>
          <el-descriptions-item label="实付合计">￥{{ formatAmount(lastSettlement.paidAmount) }}</el-descriptions-item>
          <el-descriptions-item label="作废金额">￥{{ formatAmount(lastSettlement.voidedAmount) }}</el-descriptions-item>
          <el-descriptions-item label="确认时间">{{ lastSettlement.confirmedAt }}</el-descriptions-item>
        </el-descriptions>

        <h4 class="section-subtitle">历史日结</h4>
        <div v-if="settlementListLoading" v-loading="true" class="loading-block" />
        <el-alert
          v-else-if="settlementListError"
          :title="settlementListError"
          type="error"
          :closable="false"
          show-icon
        >
          <el-button size="small" type="primary" @click="loadSettlements">重新加载</el-button>
        </el-alert>
        <el-empty v-else-if="settlementList.length === 0" description="还没有日结记录" :image-size="80" />
        <el-table v-else :data="settlementList" border stripe size="small">
          <el-table-column prop="businessDate" label="营业日期" width="110" />
          <el-table-column prop="paidOrderCount" label="已支付订单数" width="110" align="center" />
          <el-table-column prop="voidedOrderCount" label="作废订单数" width="100" align="center" />
          <el-table-column label="原价" width="90" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.originalAmount) }}</template>
          </el-table-column>
          <el-table-column label="优惠" width="90" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.discountAmount) }}</template>
          </el-table-column>
          <el-table-column label="实收" width="90" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.receivableAmount) }}</template>
          </el-table-column>
          <el-table-column label="作废金额" width="100" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.voidedAmount) }}</template>
          </el-table-column>
          <el-table-column prop="confirmedAt" label="确认时间" min-width="160" />
        </el-table>
      </el-tab-pane>

      <!-- ==================== 区域三：经营报表 ==================== -->
      <el-tab-pane label="经营报表">
        <el-form inline class="filter-form">
          <el-form-item label="日期范围">
            <el-date-picker
              v-model="reportFilter.dateRange"
              type="daterange"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              value-format="YYYY-MM-DD"
              style="width: 240px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadReports">查询</el-button>
          </el-form-item>
        </el-form>

        <!-- 概览卡片：直接展示后端的 totalPaidOrderCount / totalPaidAmount -->
        <div v-if="revenueLoading" v-loading="true" class="overview-loading" />
        <el-alert v-else-if="revenueError" :title="revenueError" type="error" :closable="false" show-icon>
          <el-button size="small" type="primary" @click="loadReports">重新加载</el-button>
        </el-alert>
        <div v-else-if="reportOverview" class="overview-cards">
          <div class="overview-card">
            <div class="overview-label">已支付订单数</div>
            <div class="overview-value">{{ reportOverview.totalPaidOrderCount }} 单</div>
          </div>
          <div class="overview-card">
            <div class="overview-label">营业额（实收）</div>
            <div class="overview-value overview-amount">
              ￥{{ formatAmount(reportOverview.totalPaidAmount) }}
            </div>
          </div>
        </div>

        <div class="report-charts">
          <!-- 第一组：折线图（与概览卡片共用 /reports/daily-revenue，独立 loading/error） -->
          <div class="report-chart-box">
            <h4 class="section-subtitle">每日营业额趋势</h4>
            <div v-if="revenueLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="revenueError" :title="revenueError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadReports">重新加载</el-button>
            </el-alert>
            <template v-else>
              <DailyRevenueChart :records="dailyRecords" />
            </template>
          </div>
          <!-- 第二组：柱状图（/reports/top-dishes，独立 loading/error，一组失败不影响另一组） -->
          <div class="report-chart-box">
            <h4 class="section-subtitle">热销菜品 Top 10（按销量排名）</h4>
            <div v-if="topLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="topError" :title="topError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadReports">重新加载</el-button>
            </el-alert>
            <template v-else>
              <TopDishChart :dishes="topDishes" />
            </template>
          </div>
        </div>
      </el-tab-pane>

      <!-- ==================== 区域四：月度经营汇总（追加开发） ==================== -->
      <el-tab-pane label="月度汇总">
        <el-form inline class="filter-form">
          <el-form-item label="月份">
            <el-date-picker
              v-model="monthlyMonth"
              type="month"
              placeholder="选择月份"
              value-format="YYYY-MM"
              :clearable="false"
              style="width: 140px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadMonthly">查询</el-button>
          </el-form-item>
        </el-form>

        <div v-if="monthlyLoading" v-loading="true" class="loading-block" />
        <el-alert v-else-if="monthlyError" :title="monthlyError" type="error" :closable="false" show-icon>
          <el-button size="small" type="primary" @click="loadMonthly">重新加载</el-button>
        </el-alert>
        <el-empty v-else-if="!monthlyData" description="暂无数据" :image-size="80" />
        <template v-else>
          <!-- 页面名称是“月度经营汇总”（实时汇总），不是“正式月结归档”（文档 11.1 节） -->
          <!--
            月度经营汇总字段以后端追加开发合同为准：
            operatingDayCount 营业天数 / paidAmount 实收金额 /
            averageOrderAmount 客单均价 / paymentBreakdown 支付方式数组。
          -->
          <el-descriptions :column="4" border size="small" :title="`${monthlyData.month || monthlyMonth} 月度经营汇总`">
            <el-descriptions-item label="营业天数">{{ monthlyData.operatingDayCount }}</el-descriptions-item>
            <el-descriptions-item label="已支付订单数">{{ monthlyData.paidOrderCount }}</el-descriptions-item>
            <el-descriptions-item label="原价金额">￥{{ formatAmount(monthlyData.originalAmount) }}</el-descriptions-item>
            <el-descriptions-item label="优惠金额">￥{{ formatAmount(monthlyData.discountAmount) }}</el-descriptions-item>
            <el-descriptions-item label="实收金额">￥{{ formatAmount(monthlyData.paidAmount) }}</el-descriptions-item>
            <el-descriptions-item label="客单均价">￥{{ formatAmount(monthlyData.averageOrderAmount) }}</el-descriptions-item>
            <el-descriptions-item label="已日结天数">{{ monthlyData.settledDayCount }}</el-descriptions-item>
          </el-descriptions>

          <h4 class="section-subtitle">支付方式明细（含零数据渠道）</h4>
          <el-table :data="monthlyData.paymentBreakdown || []" border stripe size="small">
            <el-table-column label="支付方式" min-width="140">
              <template #default="{ row }">{{ paymentMethodLabel(row.paymentMethod) }}</template>
            </el-table-column>
            <el-table-column prop="orderCount" label="订单数" width="110" align="center" />
            <el-table-column label="金额" width="130" align="right">
              <template #default="{ row }">￥{{ formatAmount(row.amount) }}</template>
            </el-table-column>
          </el-table>
        </template>
      </el-tab-pane>

      <!-- ==================== 区域五：品类销售结构（追加开发） ==================== -->
      <el-tab-pane label="品类结构">
        <el-form inline class="filter-form">
          <el-form-item label="日期范围">
            <el-date-picker
              v-model="categoryDateRange"
              type="daterange"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              value-format="YYYY-MM-DD"
              style="width: 240px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadCategorySales">查询</el-button>
          </el-form-item>
          <!-- 展示口径切换：只改环形图字段，不重新请求 -->
          <el-form-item label="占比口径">
            <el-radio-group v-model="categoryMode">
              <el-radio-button value="quantity">销量占比</el-radio-button>
              <el-radio-button value="amount">原价销售额占比</el-radio-button>
            </el-radio-group>
          </el-form-item>
        </el-form>

        <div class="report-charts">
          <div class="report-chart-box">
            <h4 class="section-subtitle">品类占比（金额口径为优惠前原价销售额）</h4>
            <div v-if="categoryLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="categoryError" :title="categoryError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadCategorySales">重新加载</el-button>
            </el-alert>
            <template v-else>
              <CategorySalesChart :items="categoryList" :mode="categoryMode" />
            </template>
          </div>
          <div class="report-chart-box">
            <h4 class="section-subtitle">品类销售数据</h4>
            <div v-if="categoryLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="categoryError" :title="categoryError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadCategorySales">重新加载</el-button>
            </el-alert>
            <el-empty v-else-if="categoryList.length === 0" description="所选日期范围内没有品类销售数据" :image-size="80" />
            <el-table v-else :data="categoryList" border stripe size="small">
              <el-table-column prop="categoryName" label="分类" min-width="110" />
              <el-table-column prop="quantity" label="销量" width="90" align="center" />
              <el-table-column label="原价销售额" width="130" align="right">
                <!-- 金额字段为后端合同固定的 originalSalesAmount（优惠前原价口径） -->
                <template #default="{ row }">￥{{ formatAmount(row.originalSalesAmount) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </el-tab-pane>

      <!-- ==================== 区域六：全量菜品销售（追加开发） ==================== -->
      <el-tab-pane label="全量菜品">
        <el-form inline class="filter-form">
          <el-form-item label="日期范围">
            <el-date-picker
              v-model="dishSalesFilter.dateRange"
              type="daterange"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              value-format="YYYY-MM-DD"
              style="width: 240px"
            />
          </el-form-item>
          <el-form-item label="菜名">
            <el-input
              v-model="dishSalesFilter.keyword"
              placeholder="按菜名过滤"
              clearable
              style="width: 150px"
              @keyup.enter="loadDishSales"
            />
          </el-form-item>
          <el-form-item label="分类">
            <el-select v-model="dishSalesFilter.categoryId" placeholder="全部分类" clearable style="width: 130px">
              <el-option
                v-for="category in dishCategoryOptions"
                :key="category.id"
                :label="category.name"
                :value="category.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadDishSales">查询</el-button>
          </el-form-item>
        </el-form>

        <div v-if="dishSalesLoading" v-loading="true" class="loading-block" />
        <el-alert v-else-if="dishSalesError" :title="dishSalesError" type="error" :closable="false" show-icon>
          <el-button size="small" type="primary" @click="loadDishSales">重新加载</el-button>
        </el-alert>
        <el-empty v-else-if="dishSalesList.length === 0" description="所选条件下没有菜品销售数据" :image-size="80" />
        <el-table v-else :data="dishSalesList" border stripe size="small">
          <!-- 排名 salesRank 与金额 originalSalesAmount 均为后端合同固定字段，前端不重算 -->
          <el-table-column prop="salesRank" label="排名" width="70" align="center" />
          <el-table-column prop="dishName" label="名称" min-width="130" />
          <el-table-column prop="categoryName" label="分类" width="100" />
          <el-table-column prop="quantity" label="销量" width="90" align="center" />
          <el-table-column label="原价销售额" width="130" align="right">
            <template #default="{ row }">￥{{ formatAmount(row.originalSalesAmount) }}</template>
          </el-table-column>
          <el-table-column label="当前状态" width="100">
            <template #default="{ row }">
              <!-- 历史已删除 / 停售 / 在售，以对接入的后端返回为准 -->
              <el-tag v-if="row.deleted" type="info" size="small">已删除</el-tag>
              <el-tag v-else-if="row.status === 'OFF_SALE'" type="info" size="small">已停售</el-tag>
              <el-tag v-else type="success" size="small">在售</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="销量标签" width="100">
            <template #default="{ row }">
              <!-- 热销/零销量标签规则见脚本注释；排名与销量均为后端返回值 -->
              <el-tag v-if="isHotDish(row)" type="warning" size="small">热销</el-tag>
              <el-tag v-else-if="Number(row.quantity) === 0" type="danger" size="small">零销量</el-tag>
              <span v-else>-</span>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- ==================== 区域七：支付方式构成（追加开发） ==================== -->
      <el-tab-pane label="支付构成">
        <el-form inline class="filter-form">
          <el-form-item label="日期范围">
            <el-date-picker
              v-model="paymentDateRange"
              type="daterange"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              value-format="YYYY-MM-DD"
              style="width: 240px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="loadPaymentBreakdown">查询</el-button>
          </el-form-item>
        </el-form>

        <div class="report-charts">
          <div class="report-chart-box">
            <h4 class="section-subtitle">支付方式构成（零数据渠道不绘制扇区）</h4>
            <div v-if="paymentLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="paymentError" :title="paymentError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadPaymentBreakdown">重新加载</el-button>
            </el-alert>
            <template v-else>
              <PaymentBreakdownChart :items="paymentList" />
            </template>
          </div>
          <div class="report-chart-box">
            <h4 class="section-subtitle">支付方式明细（含零数据渠道）</h4>
            <div v-if="paymentLoading" v-loading="true" class="loading-block" />
            <el-alert v-else-if="paymentError" :title="paymentError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadPaymentBreakdown">重新加载</el-button>
            </el-alert>
            <el-empty v-else-if="paymentList.length === 0" description="所选日期范围内没有支付记录" :image-size="80" />
            <el-table v-else :data="paymentList" border stripe size="small">
              <el-table-column label="支付方式" min-width="140">
                <template #default="{ row }">{{ paymentMethodLabel(row.paymentMethod) }}</template>
              </el-table-column>
              <el-table-column prop="orderCount" label="订单数" width="110" align="center" />
              <el-table-column label="金额" width="130" align="right">
                <template #default="{ row }">￥{{ formatAmount(row.amount) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>
  </el-card>
</template>

<style scoped>
.card-title {
  font-weight: 600;
}

.filter-form {
  margin-bottom: 8px;
}

.loading-block {
  height: 220px;
}

.settlement-result {
  margin-bottom: 8px;
}

.section-subtitle {
  margin: 8px 0;
}

.overview-loading {
  height: 90px;
}

.overview-cards {
  display: flex;
  gap: 16px;
  margin-bottom: 16px;
}

.overview-card {
  flex: 1;
  background: #f5f7fa;
  border-radius: 8px;
  padding: 16px;
  text-align: center;
}

.overview-label {
  color: #909399;
  font-size: 13px;
  margin-bottom: 6px;
}

.overview-value {
  font-size: 22px;
  font-weight: 600;
}

.overview-amount {
  color: #f56c6c;
}

.report-charts {
  display: flex;
  gap: 16px;
}

.report-chart-box {
  flex: 1;
  min-width: 0;
}

/* 窄窗口下两张图表改为纵向排列，避免挤压变形 */
@media (max-width: 1100px) {
  .report-charts {
    flex-direction: column;
  }
}
</style>
