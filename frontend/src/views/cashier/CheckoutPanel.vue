<script setup>
// 收银结账面板（追加开发新增）：承接原收银台的订单改单、结账、作原能力，
// 入口从“选桌开台”改为“待支付订单看板”——订单创建统一由顾客点餐页的
// POST /orders/submit 完成，本面板不再提供开台入口，职责彻底分开。
// 业务规则（docs/前端追加开发文档第 7 节）：
//   1. 看板只列 OPEN 订单；显示桌号/区域、订单号、提交时间、原价金额和等待时长；
//      等待时长由前端按时间计算展示，不提交给后端；
//   2. “继续加菜”必须调用真实订单明细接口，成功后用服务端完整响应刷新，
//      不能只改本地数组；
//   3. 结账沿用现有优惠（NONE/FULL_REDUCTION）和三种模拟支付，
//      页面明确标注“微信（模拟）”“支付宝（模拟）”，不暗示接入真实支付平台；
//   4. 结账成功后订单从看板消失，餐桌恢复空闲；
//   5. 刷新后用本地保存的 activeTableId 向后端恢复正在处理的订单（ID 失效自动清除）。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatAmount } from '../../utils/format'
import { resolveDishImage } from '../../utils/dishImage'
import { getDishes } from '../../api/basicData'
import {
  addOrderItem,
  checkoutOrder,
  deleteOrderItem,
  getOpenOrder,
  getOrder,
  listOrders,
  updateOrderItem,
  voidOrder,
} from '../../api/order'

// ---- 待支付订单看板 ----
const boardOrders = ref([])
const boardLoading = ref(false)
const boardError = ref('')

/** 拉取待支付订单看板；提交下单、结账、作废后都会重新调用 */
async function loadBoard() {
  boardLoading.value = true
  boardError.value = ''
  try {
    boardOrders.value = await listOrders({ status: 'OPEN' })
  } catch (error) {
    boardOrders.value = []
    boardError.value = error.message
  } finally {
    boardLoading.value = false
  }
}

/** 等待时长：前端根据开台时间计算展示（不提交后端） */
function waitingLabel(openedAt) {
  const opened = new Date(openedAt).getTime()
  if (Number.isNaN(opened)) return '-'
  const minutes = Math.max(0, Math.floor((Date.now() - opened) / 60000))
  if (minutes < 60) return `${minutes} 分钟`
  return `${Math.floor(minutes / 60)} 小时 ${minutes % 60} 分钟`
}

// ---- 当前正在处理的订单（完整对象，永远以后端响应为准）----
const currentOrder = ref(null)
const orderLoading = ref(false)

/** 从看板选择一张订单：拉取完整订单进入改单视图 */
async function handlePickOrder(summary) {
  orderLoading.value = true
  try {
    currentOrder.value = await getOrder(summary.id)
    saveLocalId(ACTIVE_TABLE_KEY, currentOrder.value.tableId)
    // 进入改单视图后再懒加载可加菜品（看板阶段不发这个请求）
    ensureDishes()
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    orderLoading.value = false
  }
}

/** 关闭当前订单（回到看板），不删除任何数据 */
function handleCloseOrder() {
  currentOrder.value = null
  saveLocalId(ACTIVE_TABLE_KEY, null)
}

// ---- 本地保存的查询线索（只存餐桌 ID，不存业务数据）----
const ACTIVE_TABLE_KEY = 'rms_active_table_id'
const LAST_PAID_KEY = 'rms_last_paid_order_id'

function readLocalId(key) {
  const raw = localStorage.getItem(key)
  const id = raw ? Number(raw) : null
  return Number.isInteger(id) && id > 0 ? id : null
}

function saveLocalId(key, id) {
  if (id === null) {
    localStorage.removeItem(key)
  } else {
    localStorage.setItem(key, String(id))
  }
}

/** 页面初始化：用本地保存的餐桌 ID 恢复正在处理的 OPEN 订单 */
async function restoreFromLocal() {
  const activeTableId = readLocalId(ACTIVE_TABLE_KEY)
  if (!activeTableId) return
  try {
    currentOrder.value = await getOpenOrder(activeTableId)
  } catch (error) {
    if (error.status === 404) {
      // 订单已结账/作废，线索过期：清除并提示，不阻塞看板使用
      saveLocalId(ACTIVE_TABLE_KEY, null)
      ElMessage.info('之前处理的订单已不存在')
    } else {
      ElMessage.warning(`订单恢复失败：${error.message}`)
    }
  }
}

onMounted(async () => {
  await loadBoard()
  await restoreFromLocal()
})

// 父容器切到本页签时调用：刷新看板（顾客点餐页可能刚提交了新订单）
async function refresh() {
  await loadBoard()
}

defineExpose({ refresh })

// ---- 继续加菜的菜品数据（简化网格：菜名 + 价格 + 加入按钮）----
const dishList = ref([])
const dishLoading = ref(false)
const dishError = ref('')
const dishKeyword = ref('')

const filteredDishes = computed(() => {
  const text = dishKeyword.value.trim()
  if (!text) return dishList.value
  return dishList.value.filter((dish) => dish.name.includes(text))
})

async function loadDishes() {
  dishLoading.value = true
  dishError.value = ''
  try {
    dishList.value = await getDishes({ status: 'ON_SALE' })
  } catch (error) {
    dishList.value = []
    dishError.value = error.message
  } finally {
    dishLoading.value = false
  }
}

// 进入改单视图时再加载菜品（懒加载，避免看板阶段就发请求）
function ensureDishes() {
  if (dishList.value.length === 0 && !dishLoading.value) {
    loadDishes()
  }
}

// ---- 明细操作（与原收银台一致：每次成功用后端完整订单替换 currentOrder）----
// 正在提交的明细操作集合：key 形如 add-{dishId} 或 item-{itemId}，
// 用 Set 精确禁用被点击的按钮，而不是一刀切禁用整页
const submittingOps = ref(new Set())

function beginOp(key) {
  submittingOps.value.add(key)
  // 重新赋值触发响应式更新（Set 内部变化不会自动通知模板）
  submittingOps.value = new Set(submittingOps.value)
}

function endOp(key) {
  submittingOps.value.delete(key)
  submittingOps.value = new Set(submittingOps.value)
}

function isSubmitting(key) {
  return submittingOps.value.has(key)
}

/** 继续加菜：调用真实明细接口；成功用返回订单整体替换 */
async function handleAddDish(dish) {
  if (!currentOrder.value || currentOrder.value.status !== 'OPEN') return
  const key = `add-${dish.id}`
  beginOp(key)
  try {
    // 只发送合同字段：dishId / quantity / remark，不发送任何金额
    currentOrder.value = await addOrderItem(currentOrder.value.id, dish.id, 1)
  } catch (error) {
    // 失败保留上一次成功的订单（currentOrder 未被替换），只提示错误
    ElMessage.error(error.message)
  } finally {
    endOp(key)
  }
}

async function handleIncrease(item) {
  if (!currentOrder.value) return
  const key = `item-${item.id}`
  beginOp(key)
  try {
    currentOrder.value = await updateOrderItem(currentOrder.value.id, item.id, {
      quantity: item.quantity + 1,
      remark: item.remark || '',
    })
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    endOp(key)
  }
}

/**
 * 减号：数量 -1；减到 0 意味着删除菜品，需要用户确认后再调删除接口，
 * 避免误触把刚点的菜删掉。
 */
async function handleDecrease(item) {
  if (!currentOrder.value) return
  if (item.quantity <= 1) {
    const confirmed = await ElMessageBox.confirm(
      `「${item.dishName}」数量将减为 0，等于从订单中删除，确认吗？`,
      '删除确认',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
    ).catch(() => null)
    if (!confirmed) return
    await handleRemoveItem(item)
    return
  }

  const key = `item-${item.id}`
  beginOp(key)
  try {
    currentOrder.value = await updateOrderItem(currentOrder.value.id, item.id, {
      quantity: item.quantity - 1,
      remark: item.remark || '',
    })
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    endOp(key)
  }
}

/** 删除按钮：调用删除接口，成功后用返回订单替换 */
async function handleRemoveItem(item) {
  if (!currentOrder.value) return
  const key = `item-${item.id}`
  beginOp(key)
  try {
    currentOrder.value = await deleteOrderItem(currentOrder.value.id, item.id)
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    endOp(key)
  }
}

// ---- 作废订单 ----
const voiding = ref(false)

/**
 * 取消误开/误点的 OPEN 订单：必须二次确认并填写非空原因。
 * 成功后清空当前订单和本地餐桌线索，并刷新看板（订单消失）。
 */
async function handleVoidOrder() {
  if (!currentOrder.value || currentOrder.value.status !== 'OPEN') return

  const result = await ElMessageBox.prompt(
    `将作废订单 ${currentOrder.value.orderNo}，作废后不可恢复，请填写原因：`,
    '取消订单',
    {
      confirmButtonText: '确认作废',
      cancelButtonText: '不取消了',
      type: 'warning',
      inputPlaceholder: '例如：顾客临时离店',
      inputValidator: (value) => (value && value.trim() ? true : '原因不能为空'),
    },
  ).catch(() => null)
  if (!result) return

  voiding.value = true
  try {
    await voidOrder(currentOrder.value.id, result.value.trim())
    ElMessage.success('订单已作废')
    currentOrder.value = null
    saveLocalId(ACTIVE_TABLE_KEY, null)
    await loadBoard()
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    voiding.value = false
  }
}

// ---- 优惠与结账 ----
const checkoutVisible = ref(false)
const checkoutSubmitting = ref(false) // 结账请求期间禁用按钮，防止双击发出两次支付

const PAYMENT_OPTIONS = [
  { value: 'CASH', label: '现金' },
  { value: 'WECHAT_SIMULATED', label: '微信（模拟）' },
  { value: 'ALIPAY_SIMULATED', label: '支付宝（模拟）' },
]

const checkoutForm = reactive({
  discountType: 'NONE',
  discountAmount: null,
  paymentMethod: 'CASH',
})

// 应收预览：仅用于对话框展示，最终金额由后端重新计算
const receivablePreview = computed(() => {
  if (!currentOrder.value) return 0
  const discount =
    checkoutForm.discountType === 'FULL_REDUCTION' ? checkoutForm.discountAmount || 0 : 0
  return Math.max(currentOrder.value.originalAmount - discount, 0)
})

/** 打开结账对话框：无明细的订单不能结账（后端同样会校验） */
function openCheckoutDialog() {
  if (!currentOrder.value || currentOrder.value.status !== 'OPEN') return
  if (!currentOrder.value.items || currentOrder.value.items.length === 0) {
    ElMessage.warning('订单中还没有菜品，不能结账')
    return
  }
  checkoutForm.discountType = 'NONE'
  checkoutForm.discountAmount = null
  checkoutForm.paymentMethod = 'CASH'
  checkoutVisible.value = true
}

/** 确认结账：成功后展示后端返回的小票信息并刷新看板 */
async function handleCheckout() {
  if (!currentOrder.value) return
  if (checkoutForm.discountType === 'FULL_REDUCTION') {
    // 前端基础校验：固定金额优惠必须 ≥ 0；能否超过原价由后端最终校验
    if (checkoutForm.discountAmount === null || checkoutForm.discountAmount < 0) {
      ElMessage.warning('请输入不小于 0 的优惠金额')
      return
    }
  }

  checkoutSubmitting.value = true
  try {
    const paidOrder = await checkoutOrder(currentOrder.value.id, {
      discountType: checkoutForm.discountType,
      // NONE 时优惠金额固定为 0
      discountAmount:
        checkoutForm.discountType === 'FULL_REDUCTION' ? checkoutForm.discountAmount : 0,
      paymentMethod: checkoutForm.paymentMethod,
    })
    checkoutVisible.value = false
    lastReceipt.value = paidOrder
    saveLocalId(LAST_PAID_KEY, paidOrder.id)
    currentOrder.value = null
    saveLocalId(ACTIVE_TABLE_KEY, null)
    ElMessage.success('结账成功')
    receiptVisible.value = true
    await loadBoard()
  } catch (error) {
    // 失败保留弹窗和输入，由后端 message 说明原因（如优惠超过原价）
    ElMessage.error(error.message)
  } finally {
    checkoutSubmitting.value = false
  }
}

// ---- 结账小票 / 最近结账结果 ----
const receiptVisible = ref(false)
const lastReceipt = ref(null) // 最近一次结账的完整订单（含 payment / accountEntry）

const PAYMENT_LABELS = Object.fromEntries(PAYMENT_OPTIONS.map((item) => [item.value, item.label]))

function paymentLabel(method) {
  return PAYMENT_LABELS[method] || method
}

/** 从最近结账记录重新打开小票（数据来自后端实时查询） */
function showLastReceipt() {
  if (lastReceipt.value) {
    receiptVisible.value = true
  } else {
    ElMessage.info('还没有结账记录')
  }
}

// 订单明细的小计直接使用后端返回的 subtotalAmount，不做前端乘法
</script>

<template>
  <div class="checkout">
    <!-- 视图一：当前没有选中订单 → 待支付订单看板 -->
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">待支付订单看板</span>
          <el-button v-if="lastReceipt" size="small" text type="primary" @click="showLastReceipt">
            查看上次结账小票
          </el-button>
        </div>
      </template>

      <div v-if="boardLoading" v-loading="true" class="loading-block" />
      <el-alert v-else-if="boardError" :title="boardError" type="error" :closable="false" show-icon>
        <el-button size="small" type="primary" @click="loadBoard">重新加载</el-button>
      </el-alert>
      <el-empty
        v-else-if="boardOrders.length === 0"
        description="当前没有待支付订单。顾客点菜后订单会出现在这里。"
        :image-size="80"
      />

      <el-table v-else :data="boardOrders" border stripe class="board-table">
        <el-table-column label="餐桌 / 区域" min-width="110">
          <template #default="{ row }">
            {{ row.tableNo }}<span v-if="row.area" class="area-text">（{{ row.area }}）</span>
          </template>
        </el-table-column>
        <el-table-column prop="orderNo" label="订单号" min-width="140" />
        <el-table-column prop="openedAt" label="开台 / 提交时间" min-width="160" />
        <el-table-column label="已点菜品件数" width="120">
          <!-- 摘要字段以后端实际返回为准；缺失时显示 - ，绝不由前端编造 -->
          <template #default="{ row }">{{ row.itemCount ?? row.totalQuantity ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="当前原价金额" width="120">
          <template #default="{ row }">
            {{ row.originalAmount != null ? `￥${formatAmount(row.originalAmount)}` : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="等待时长" width="120">
          <template #default="{ row }">{{ waitingLabel(row.openedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="handlePickOrder(row)">继续加菜</el-button>
            <el-button size="small" type="success" @click="handlePickOrder(row)">去结账</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 视图二：选中订单后的改单 + 结账区域 -->
    <template v-if="currentOrder">
      <div v-loading="orderLoading" class="order-editor">
        <div class="editor-left">
          <el-card shadow="never">
            <template #header>
              <div class="card-header">
                <span class="card-title">
                  继续加菜
                  <el-tag type="primary" size="small" class="table-tag">{{ currentOrder.tableNo }}</el-tag>
                </span>
                <el-button size="small" text @click="handleCloseOrder">返回看板</el-button>
              </div>
            </template>

            <div v-if="dishLoading" v-loading="true" class="dish-loading" />
            <el-alert v-else-if="dishError" :title="dishError" type="error" :closable="false" show-icon>
              <el-button size="small" type="primary" @click="loadDishes">重新加载</el-button>
            </el-alert>
            <template v-else>
              <el-input
                v-model="dishKeyword"
                placeholder="搜索菜名"
                clearable
                size="small"
                class="add-search"
              />
              <div class="add-dish-grid">
                <div v-for="dish in filteredDishes" :key="dish.id" class="add-dish">
                  <img
                    class="add-dish-image"
                    :src="resolveDishImage(dish.imageUrl, dish.name)"
                    :alt="dish.name"
                    loading="lazy"
                    @error="$event.currentTarget.src = '/dishes/default-dish.webp'"
                  />
                  <span class="add-dish-info">
                    <span class="add-dish-name">{{ dish.name }}</span>
                    <span class="add-dish-price">￥{{ formatAmount(dish.salePrice) }}</span>
                  </span>
                  <el-button
                    size="small"
                    type="primary"
                    :disabled="isSubmitting(`add-${dish.id}`)"
                    :loading="isSubmitting(`add-${dish.id}`)"
                    @click="handleAddDish(dish)"
                  >
                    加入
                  </el-button>
                </div>
              </div>
            </template>
          </el-card>
        </div>

        <div class="editor-right">
          <el-card shadow="never">
            <template #header>
              <div class="card-header">
                <span class="card-title">订单明细</span>
                <el-button
                  size="small"
                  type="danger"
                  text
                  :loading="voiding"
                  @click="handleVoidOrder"
                >
                  取消订单
                </el-button>
              </div>
            </template>

            <div class="order-meta">
              <span>订单号：{{ currentOrder.orderNo }}</span>
              <span>开台时间：{{ currentOrder.openedAt }}</span>
            </div>

            <el-empty
              v-if="currentOrder.items.length === 0"
              description="还没有菜品，从左侧加入"
              :image-size="60"
            />

            <div v-else class="cart-list">
              <div v-for="item in currentOrder.items" :key="item.id" class="cart-item">
                <div class="cart-item-info">
                  <div class="cart-item-name">{{ item.dishName }}</div>
                  <div class="cart-item-price">￥{{ formatAmount(item.unitPrice) }} / 份</div>
                  <div v-if="item.remark" class="cart-item-remark">备注：{{ item.remark }}</div>
                </div>
                <div class="cart-item-ops">
                  <el-button
                    size="small"
                    circle
                    :disabled="isSubmitting(`item-${item.id}`)"
                    @click="handleDecrease(item)"
                  >
                    -
                  </el-button>
                  <span class="cart-item-quantity">{{ item.quantity }}</span>
                  <el-button
                    size="small"
                    circle
                    :disabled="isSubmitting(`item-${item.id}`)"
                    @click="handleIncrease(item)"
                  >
                    +
                  </el-button>
                </div>
                <!-- 小计来自后端字段 subtotalAmount，前端不自行计算 -->
                <div class="cart-item-subtotal">￥{{ formatAmount(item.subtotalAmount) }}</div>
                <el-button
                  size="small"
                  type="danger"
                  text
                  :disabled="isSubmitting(`item-${item.id}`)"
                  @click="handleRemoveItem(item)"
                >
                  删除
                </el-button>
              </div>
            </div>

            <div class="cart-footer">
              <div class="cart-summary">
                <span>
                  共
                  <b>{{ currentOrder.items.reduce((sum, item) => sum + item.quantity, 0) }}</b>
                  件
                </span>
                <!-- 原价 / 应收均为后端计算结果，这里仅展示 -->
                <span>
                  原价：<b class="cart-total">￥{{ formatAmount(currentOrder.originalAmount) }}</b>
                </span>
              </div>
              <el-button
                type="success"
                class="checkout-button"
                :disabled="currentOrder.items.length === 0"
                @click="openCheckoutDialog"
              >
                去结账
              </el-button>
            </div>
          </el-card>
        </div>
      </div>
    </template>
  </div>

  <!-- 结账对话框：优惠 + 支付方式（支付方式均为模拟，页面上明确标注） -->
  <el-dialog v-model="checkoutVisible" title="优惠与结账" width="440px">
    <template v-if="currentOrder">
      <div class="checkout-summary">
        <div><span>订单号：</span>{{ currentOrder.orderNo }}</div>
        <div><span>原价：</span>￥{{ formatAmount(currentOrder.originalAmount) }}</div>
        <div>
          <span>应收预览：</span>
          <b class="checkout-preview">￥{{ formatAmount(receivablePreview) }}</b>
          <span class="checkout-hint">（最终以结账接口返回为准）</span>
        </div>
      </div>

      <el-form label-width="90px">
        <el-form-item label="优惠类型">
          <el-radio-group v-model="checkoutForm.discountType">
            <el-radio value="NONE">无优惠</el-radio>
            <el-radio value="FULL_REDUCTION">固定金额优惠</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="优惠金额">
          <!-- 无优惠时禁用输入，金额固定为 0 -->
          <el-input-number
            v-model="checkoutForm.discountAmount"
            :min="0"
            :precision="2"
            :step="1"
            :disabled="checkoutForm.discountType !== 'FULL_REDUCTION'"
            placeholder="仅固定金额优惠时填写"
          />
        </el-form-item>
        <el-form-item label="支付方式">
          <el-radio-group v-model="checkoutForm.paymentMethod">
            <el-radio v-for="option in PAYMENT_OPTIONS" :key="option.value" :value="option.value">
              {{ option.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
    </template>
    <template #footer>
      <el-button @click="checkoutVisible = false">取消</el-button>
      <!-- 结账请求期间禁用：双击也不能发出第二次支付请求 -->
      <el-button type="success" :loading="checkoutSubmitting" @click="handleCheckout">
        确认结账
      </el-button>
    </template>
  </el-dialog>

  <!-- 结账结果小票：全部字段来自后端结账响应 -->
  <el-dialog v-model="receiptVisible" title="结账小票" width="440px">
    <template v-if="lastReceipt">
      <el-descriptions :column="1" border>
        <el-descriptions-item label="订单号">{{ lastReceipt.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="餐桌">{{ lastReceipt.tableNo }}</el-descriptions-item>
        <el-descriptions-item label="原价">￥{{ formatAmount(lastReceipt.originalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="优惠">￥{{ formatAmount(lastReceipt.discountAmount) }}</el-descriptions-item>
        <el-descriptions-item label="实收">￥{{ formatAmount(lastReceipt.paidAmount) }}</el-descriptions-item>
        <el-descriptions-item label="支付方式">
          {{ paymentLabel(lastReceipt.payment?.paymentMethod) }}
        </el-descriptions-item>
        <el-descriptions-item label="支付状态">
          {{ lastReceipt.payment?.paymentStatus === 'SUCCESS' ? '支付成功' : lastReceipt.payment?.paymentStatus }}
        </el-descriptions-item>
        <el-descriptions-item label="支付时间">{{ lastReceipt.payment?.paidAt }}</el-descriptions-item>
        <el-descriptions-item label="营业日期">{{ lastReceipt.accountEntry?.businessDate }}</el-descriptions-item>
        <el-descriptions-item label="入账金额">￥{{ formatAmount(lastReceipt.accountEntry?.amount) }}</el-descriptions-item>
      </el-descriptions>
    </template>
    <template #footer>
      <el-button type="primary" @click="receiptVisible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.checkout {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.checkout :deep(.el-card) {
  border-color: #eee0ce;
  border-radius: 16px;
  box-shadow: 0 7px 22px rgba(91, 57, 31, 0.06);
}

.checkout :deep(.el-card__header) {
  padding: 17px 20px;
  background: linear-gradient(90deg, #fffaf3, #fff);
  border-bottom-color: #f1e4d4;
}

.checkout :deep(.el-card__body) {
  padding: 20px;
}

.checkout :deep(.el-button--primary) {
  --el-button-bg-color: #d35400;
  --el-button-border-color: #d35400;
  --el-button-hover-bg-color: #e56b20;
  --el-button-hover-border-color: #e56b20;
}

.card-title {
  color: #4f321d;
  font-size: 17px;
  font-weight: 700;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.area-text {
  font-size: 12px;
  color: #909399;
}

.loading-block {
  width: 100%;
  height: 280px;
}

.board-table {
  border-radius: 10px;
  overflow: hidden;
}

.board-table :deep(th.el-table__cell) {
  height: 48px;
  background: #fff8ef;
  color: #74553c;
  font-weight: 600;
}

.board-table :deep(td.el-table__cell) {
  height: 58px;
}

.board-table :deep(.cell) {
  line-height: 1.5;
}

.order-editor {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 380px;
  gap: 20px;
  align-items: flex-start;
}

.editor-left {
  flex: 1;
  min-width: 0;
}

.editor-right {
  min-width: 0;
  position: sticky;
  top: 12px;
}

.table-tag {
  margin-left: 8px;
}

.dish-loading {
  height: 200px;
}

.add-search {
  margin-bottom: 14px;
}

.add-dish-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(220px, 1fr));
  gap: 12px;
}

.add-dish {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  border: 1px solid #eee0ce;
  border-radius: 12px;
  padding: 8px;
  background: #fffdf9;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.add-dish:hover {
  border-color: #d98a53;
  box-shadow: 0 5px 14px rgba(140, 74, 31, 0.1);
}

.add-dish-image {
  width: 72px;
  height: 58px;
  flex-shrink: 0;
  border-radius: 9px;
  object-fit: cover;
}

.add-dish-info {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 5px;
}

.add-dish-name {
  color: #4f321d;
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.add-dish-price {
  font-size: 15px;
  font-weight: 700;
  color: #c84312;
}

.order-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  justify-content: space-between;
  font-size: 12px;
  color: #909399;
  margin-bottom: 8px;
}

.cart-list {
  max-height: calc(100vh - 390px);
  min-height: 0;
  overflow-y: auto;
}

.cart-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 11px 0;
  border-bottom: 1px dashed #ead9c5;
}

.cart-item-info {
  flex: 1;
  min-width: 0;
}

.cart-item-name {
  color: #4f321d;
  font-size: 15px;
  font-weight: 600;
}

.cart-item-price {
  font-size: 12px;
  color: #909399;
}

.cart-item-remark {
  font-size: 12px;
  color: #e6a23c;
}

.cart-item-ops {
  display: flex;
  align-items: center;
  gap: 4px;
}

.cart-item-quantity {
  min-width: 20px;
  text-align: center;
}

.cart-item-subtotal {
  width: 70px;
  text-align: right;
  color: #303133;
}

.cart-footer {
  border-top: 1px solid #ead9c5;
  padding-top: 12px;
  margin-top: 12px;
}

.cart-summary {
  display: flex;
  justify-content: space-between;
  margin-bottom: 12px;
  color: #606266;
}

.cart-total {
  color: #c84312;
  font-size: 20px;
}

.checkout-button {
  width: 100%;
  min-height: 42px;
  font-weight: 600;
}

.checkout-summary {
  background: #fff8ef;
  border: 1px solid #f0dfca;
  border-radius: 10px;
  padding: 14px;
  margin-bottom: 16px;
  display: grid;
  gap: 6px;
}

.checkout-preview {
  color: #c84312;
  font-size: 18px;
}

.checkout-hint {
  font-size: 12px;
  color: #909399;
  margin-left: 4px;
}

@media (max-width: 1500px) {
  .add-dish-grid {
    grid-template-columns: repeat(2, minmax(220px, 1fr));
  }
}

/* 窄窗口：改单区域改为纵向排列 */
@media (max-width: 1100px) {
  .order-editor {
    grid-template-columns: minmax(0, 1fr);
  }

  .editor-right {
    width: 100%;
    position: static;
  }

  .cart-list {
    max-height: 420px;
  }
}

@media (max-width: 700px) {
  .checkout :deep(.el-card__body) {
    padding: 14px;
  }

  .add-dish-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
