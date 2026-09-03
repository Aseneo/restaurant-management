<script setup>
// 订单记录页（第 4 天新增）。
// 职责：按条件查询历史订单列表 + 查看单个订单的只读详情（菜品、优惠、支付、账目、作废原因）。
// 不负责：加菜、改单、结账、作废等写操作——详情是纯只读的，页面上不出现任何修改按钮。
// 数据规则：
//   1. 列表项只是订单摘要，点“详情”时必须重新调用 GET /api/v1/orders/{id} 拿完整订单，
//      不能把列表摘要当成完整订单展示。
//   2. 金额（原价/优惠/实收）全部直接展示后端字段，前端不做计算。
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { formatAmount } from '../mock/restaurantData'
import { getTables } from '../api/basicData'
import { getOrder, listOrders } from '../api/order'

// ---- 状态中文显示（枚举值是接口合同，展示层才翻译成中文）----
const STATUS_LABELS = {
  OPEN: '未结账',
  PAID: '已结账',
  VOIDED: '已作废',
}
const STATUS_TAG_TYPES = {
  OPEN: 'warning',
  PAID: 'success',
  VOIDED: 'danger',
}
// 支付方式中文显示，与收银页结账弹窗保持一致
const PAYMENT_LABELS = {
  CASH: '现金',
  WECHAT_SIMULATED: '微信（模拟）',
  ALIPAY_SIMULATED: '支付宝（模拟）',
}

function statusLabel(status) {
  return STATUS_LABELS[status] || status
}

function paymentLabel(method) {
  return PAYMENT_LABELS[method] || method || '—'
}

// ---- 筛选条件 ----
// tableOptions：餐桌下拉框选项，页面打开时从后端加载一次（餐桌数量少且基本不变）
const tableOptions = ref([])

// 筛选表单：dateRange 是数组 [开始, 结束]，请求时拆成 startDate / endDate 两个参数；
// value-format="YYYY-MM-DD" 让选择器直接产出 yyyy-MM-dd 字符串，避免 Date 对象转 UTC 导致日期偏移
const filterForm = reactive({
  orderNo: '',
  status: '',
  tableId: null,
  dateRange: [],
})

/** 点击查询：把当前筛选条件发给后端 */
function handleSearch() {
  loadOrders()
}

/** 重置：清空全部条件并重新查询全部订单 */
function handleReset() {
  filterForm.orderNo = ''
  filterForm.status = ''
  filterForm.tableId = null
  filterForm.dateRange = []
  loadOrders()
}

// ---- 订单列表 ----
const orderList = ref([])
const listLoading = ref(false)
const listError = ref('')

/** 按当前筛选条件加载订单列表；失败时展示错误并清空列表，不回退 Mock */
async function loadOrders() {
  listLoading.value = true
  listError.value = ''
  try {
    orderList.value = await listOrders({
      orderNo: filterForm.orderNo.trim(),
      status: filterForm.status,
      tableId: filterForm.tableId,
      startDate: filterForm.dateRange?.[0],
      endDate: filterForm.dateRange?.[1],
    })
  } catch (error) {
    orderList.value = []
    listError.value = error.message
    ElMessage.error(error.message)
  } finally {
    listLoading.value = false
  }
}

// ---- 只读详情抽屉 ----
const detailVisible = ref(false)
const detailLoading = ref(false) // 详情请求进行中显示加载状态
const detailOrderId = ref(null) // 记录当前查看的订单 id，失败重试时复用
const detailOrder = ref(null) // 后端返回的完整订单（含 items / payment / accountEntry）
const detailError = ref('')

/**
 * 点击“详情”：重新从后端查询单个订单的完整数据。
 * 每次都重新请求而不是缓存旧数据，保证看到的是数据库里的最新状态。
 */
async function openDetail(order) {
  detailVisible.value = true
  await loadDetail(order.id)
}

/** 抽屉内加载订单详情；失败时保留抽屉并展示错误，用户可以重试 */
async function loadDetail(orderId) {
  detailLoading.value = true
  detailError.value = ''
  detailOrder.value = null
  detailOrderId.value = orderId
  try {
    detailOrder.value = await getOrder(orderId)
  } catch (error) {
    // 抽屉内展示错误，用户可以关闭或重试
    detailError.value = error.message
  } finally {
    detailLoading.value = false
  }
}

// 页面打开：餐桌下拉选项和订单列表并行加载
onMounted(() => {
  loadOrders()
  getTables()
    .then((tables) => {
      tableOptions.value = tables
    })
    .catch(() => {
      // 餐筛选项加载失败不阻塞订单列表，只提示
      ElMessage.warning('餐桌筛选选项加载失败，可先使用其他筛选条件')
    })
})
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <span class="card-title">订单记录</span>
    </template>

    <!-- 筛选区：条件为空时不拼进 URL（由 api 层的 listOrders 处理） -->
    <el-form inline class="filter-form">
      <el-form-item label="订单号">
        <el-input
          v-model="filterForm.orderNo"
          placeholder="例如：SO202609020012"
          clearable
          style="width: 180px"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filterForm.status" clearable placeholder="全部" style="width: 120px">
          <el-option label="未结账" value="OPEN" />
          <el-option label="已结账" value="PAID" />
          <el-option label="已作废" value="VOIDED" />
        </el-select>
      </el-form-item>
      <el-form-item label="餐桌">
        <el-select v-model="filterForm.tableId" clearable placeholder="全部" style="width: 120px">
          <el-option
            v-for="table in tableOptions"
            :key="table.id"
            :label="table.tableNo"
            :value="table.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="开台日期">
        <el-date-picker
          v-model="filterForm.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 240px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 列表加载中 -->
    <div v-if="listLoading" v-loading="true" class="loading-block" />

    <!-- 请求失败：明确展示错误，不回退 Mock -->
    <el-alert
      v-else-if="listError"
      :title="listError"
      type="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" type="primary" @click="loadOrders">重新加载</el-button>
    </el-alert>

    <!-- 空数据 -->
    <el-empty v-else-if="orderList.length === 0" description="没有符合条件的订单" :image-size="80" />

    <el-table v-else :data="orderList" border stripe>
      <el-table-column prop="orderNo" label="订单号" min-width="160" />
      <el-table-column prop="tableNo" label="餐桌" width="80" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="STATUS_TAG_TYPES[row.status] || 'info'">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="原价" width="90" align="right">
        <template #default="{ row }">￥{{ formatAmount(row.originalAmount) }}</template>
      </el-table-column>
      <el-table-column label="优惠" width="90" align="right">
        <template #default="{ row }">￥{{ formatAmount(row.discountAmount) }}</template>
      </el-table-column>
      <el-table-column label="实收" width="90" align="right">
        <template #default="{ row }">￥{{ formatAmount(row.paidAmount) }}</template>
      </el-table-column>
      <el-table-column label="支付方式" width="110">
        <template #default="{ row }">{{ paymentLabel(row.paymentMethod) }}</template>
      </el-table-column>
      <el-table-column prop="openedAt" label="开台时间" min-width="160" />
      <el-table-column prop="paidAt" label="支付时间" min-width="160" />
      <el-table-column label="操作" width="80" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" text @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <!-- 只读详情抽屉：点开时重新请求完整订单；没有任何编辑按钮 -->
  <el-drawer v-model="detailVisible" title="订单详情（只读）" size="480px">
    <div v-if="detailLoading" v-loading="true" class="loading-block" />
    <el-alert v-else-if="detailError" :title="detailError" type="error" :closable="false" show-icon>
      <el-button size="small" type="primary" @click="loadDetail(detailOrderId)">重试</el-button>
      <el-button size="small" @click="detailVisible = false">关闭</el-button>
    </el-alert>

    <template v-else-if="detailOrder">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="订单号">{{ detailOrder.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="餐桌">{{ detailOrder.tableNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusLabel(detailOrder.status) }}</el-descriptions-item>
        <el-descriptions-item label="原价">￥{{ formatAmount(detailOrder.originalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="优惠">￥{{ formatAmount(detailOrder.discountAmount) }}</el-descriptions-item>
        <el-descriptions-item label="应收">￥{{ formatAmount(detailOrder.receivableAmount) }}</el-descriptions-item>
        <el-descriptions-item label="实收">￥{{ formatAmount(detailOrder.paidAmount) }}</el-descriptions-item>
        <el-descriptions-item label="开台时间">{{ detailOrder.openedAt }}</el-descriptions-item>
        <el-descriptions-item label="支付时间">{{ detailOrder.paidAt || '—' }}</el-descriptions-item>
        <el-descriptions-item v-if="detailOrder.status === 'VOIDED'" label="作废时间">
          {{ detailOrder.voidedAt }}
        </el-descriptions-item>
        <el-descriptions-item v-if="detailOrder.voidReason" label="作废原因">
          {{ detailOrder.voidReason }}
        </el-descriptions-item>
      </el-descriptions>

      <!-- 菜品明细：名称 / 单价来自下单时的快照，菜谱后来改动不影响历史展示 -->
      <h4 class="detail-section-title">菜品明细</h4>
      <el-table :data="detailOrder.items" border size="small">
        <el-table-column prop="dishName" label="菜名" min-width="110" />
        <el-table-column label="快照单价" width="90" align="right">
          <template #default="{ row }">￥{{ formatAmount(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="60" align="center" />
        <el-table-column label="小计" width="90" align="right">
          <template #default="{ row }">￥{{ formatAmount(row.subtotalAmount) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="80">
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
      </el-table>

      <!-- 支付信息：OPEN 订单没有 payment，显示占位说明 -->
      <h4 class="detail-section-title">支付信息</h4>
      <el-descriptions v-if="detailOrder.payment" :column="1" border size="small">
        <el-descriptions-item label="支付方式">
          {{ paymentLabel(detailOrder.payment.paymentMethod) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付金额">
          ￥{{ formatAmount(detailOrder.payment.paymentAmount) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付状态">
          {{ detailOrder.payment.paymentStatus === 'SUCCESS' ? '支付成功' : detailOrder.payment.paymentStatus }}
        </el-descriptions-item>
        <el-descriptions-item label="支付时间">{{ detailOrder.payment.paidAt }}</el-descriptions-item>
      </el-descriptions>
      <el-empty v-else description="该订单尚未结账，暂无支付记录" :image-size="60" />

      <!-- 入账信息：结账成功时后端自动生成一条销售收入账目 -->
      <h4 class="detail-section-title">收入账目</h4>
      <el-descriptions v-if="detailOrder.accountEntry" :column="1" border size="small">
        <el-descriptions-item label="营业日期">{{ detailOrder.accountEntry.businessDate }}</el-descriptions-item>
        <el-descriptions-item label="账目类型">
          {{ detailOrder.accountEntry.entryType === 'SALES_INCOME' ? '销售收入' : detailOrder.accountEntry.entryType }}
        </el-descriptions-item>
        <el-descriptions-item label="入账金额">
          ￥{{ formatAmount(detailOrder.accountEntry.amount) }}
        </el-descriptions-item>
        <el-descriptions-item label="入账时间">{{ detailOrder.accountEntry.createdAt }}</el-descriptions-item>
      </el-descriptions>
      <el-empty v-else description="该订单尚未结账，暂无入账记录" :image-size="60" />
    </template>
  </el-drawer>
</template>

<style scoped>
.card-title {
  font-weight: 600;
}

.filter-form {
  margin-bottom: 8px;
}

.loading-block {
  height: 240px;
}

.detail-section-title {
  margin: 16px 0 8px;
}
</style>
