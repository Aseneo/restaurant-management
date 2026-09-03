<script setup>
// 经营管理页（第 4 天新增）：收入账目、日结、经营报表三个区域用页签区分。
// 核心原则：
//   1. 所有订单数、金额、排行都是后端计算结果，前端只负责展示，绝不自行汇总；
//   2. 日结只允许提交营业日期一个字段，禁止把前端统计的数字提交给后端；
//   3. 每个区域有独立的 loading / error / 空数据状态，一个区域失败不影响其他区域。
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatAmount } from '../mock/restaurantData'
import DailyRevenueChart from '../components/DailyRevenueChart.vue'
import TopDishChart from '../components/TopDishChart.vue'
import {
  createSettlement,
  getAccountEntries,
  getDailyRevenue,
  getSettlements,
  getTopDishes,
} from '../api/business'

/** 生成 yyyy-MM-dd 格式的日期字符串（基于本地时区，避免 toISOString 转 UTC 导致日期偏移） */
function formatDate(date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** 今天往前第 n 天的 yyyy-MM-dd 字符串（n=0 表示今天） */
function daysAgo(n) {
  const date = new Date()
  date.setDate(date.getDate() - n)
  return formatDate(date)
}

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

// 概览和两张图分别独立跟踪状态：任一接口失败只影响自己的展示，不用旧数据伪装成功
const overviewLoading = ref(false)
const overviewError = ref('')
const chartLoading = ref(false)
const chartError = ref('')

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

  // ---- 概览 + 每日趋势（同一个接口）----
  overviewLoading.value = true
  overviewError.value = ''
  getDailyRevenue({ startDate, endDate })
    .then((data) => {
      reportOverview.value = data
      dailyRecords.value = data.records || []
    })
    .catch((error) => {
      // 失败时清空旧数据，避免图表停留在旧筛选结果上冒充新数据
      reportOverview.value = null
      dailyRecords.value = []
      overviewError.value = error.message
    })
    .finally(() => {
      overviewLoading.value = false
    })

  // ---- 热销菜品 ----
  chartLoading.value = true
  chartError.value = ''
  getTopDishes({ startDate, endDate, limit: 10 })
    .then((data) => {
      topDishes.value = data || []
    })
    .catch((error) => {
      topDishes.value = []
      chartError.value = error.message
    })
    .finally(() => {
      chartLoading.value = false
    })
}

// 页面打开：三个区域各自独立加载，互不阻塞
onMounted(() => {
  loadEntries()
  loadSettlements()
  loadReports()
})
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
        <div v-if="overviewLoading" v-loading="true" class="overview-loading" />
        <el-alert v-else-if="overviewError" :title="overviewError" type="error" :closable="false" show-icon>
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
          <div class="report-chart-box">
            <h4 class="section-subtitle">每日营业额趋势</h4>
            <div v-if="chartLoading && dailyRecords.length === 0" v-loading="true" class="loading-block" />
            <!-- 折线图数据（records）和热销数据分开判断错误，一个失败不影响另一个 -->
            <template v-else>
              <DailyRevenueChart :records="dailyRecords" />
            </template>
          </div>
          <div class="report-chart-box">
            <h4 class="section-subtitle">热销菜品 Top 10（按原价销售额排名）</h4>
            <div v-if="chartLoading && topDishes.length === 0" v-loading="true" class="loading-block" />
            <el-alert v-else-if="chartError" :title="chartError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadReports">重新加载</el-button>
            </el-alert>
            <template v-else>
              <TopDishChart :dishes="topDishes" />
            </template>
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
