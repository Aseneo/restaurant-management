<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatAmount } from '../mock/restaurantData'
import { getCategories, getDishes, getTables } from '../api/basicData'
import {
  addOrderItem,
  checkoutOrder,
  deleteOrderItem,
  getOpenOrder,
  getOrder,
  openOrder,
  updateOrderItem,
  voidOrder,
} from '../api/order'

// 收银点单页职责（第 3 天）：真实开台 → 恢复订单 → 点菜改单 → 优惠结账 → 作废。
// 核心规则：
// 1. 订单数据永远以后端返回的完整订单为准，每次操作成功后用响应整体替换 currentOrder，
//    前端不自己计算业务金额（合计只做展示，结账依据由后端重算）。
// 2. 本地只保存 activeTableId / lastPaidOrderId 两个“查询线索”，
//    不保存菜名、数量、金额等业务数据——刷新页面靠 ID 向后端重新查询恢复。
// 3. 任何请求失败都保留上一次成功的订单并显示后端 message，不回退 Mock、不做假成功。

// ---- 首屏基础数据（分类 / 菜品 / 餐桌，仍来自第 2 天接口）----
const categoryList = ref([])
const dishList = ref([])
const tableList = ref([])
const pageLoading = ref(false)
const pageError = ref('')

async function loadPageData() {
  pageLoading.value = true
  pageError.value = ''
  try {
    // 三组基础数据互不依赖，并行请求缩短首屏等待
    const [categories, dishes, tables] = await Promise.all([
      getCategories(),
      getDishes(),
      getTables(),
    ])
    categoryList.value = categories
    dishList.value = dishes
    tableList.value = tables
  } catch (error) {
    categoryList.value = []
    dishList.value = []
    tableList.value = []
    pageError.value = error.message
  } finally {
    pageLoading.value = false
  }
}

/** 只刷新餐桌列表：开台、结账、作废都会改变餐桌状态，其余操作不必刷新 */
async function reloadTables() {
  try {
    tableList.value = await getTables()
  } catch (error) {
    ElMessage.error(`餐桌刷新失败：${error.message}`)
  }
}

// ---- 本地保存的查询线索（只允许存 ID，不存业务数据）----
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

// ---- 当前订单 ----
const currentOrder = ref(null) // 后端返回的完整订单对象；null 表示当前没有正在编辑的订单

// 页面初始化的第二步：用本地保存的 ID 向后端恢复数据
// activeTableId 对应餐桌在就餐 → 恢复 OPEN 订单；
// lastPaidOrderId → 重新查询最近一次结账结果（小票）。
// ID 失效（后端 404）时清除本地 ID 并给出提示，不阻塞页面使用。
async function restoreFromLocal() {
  const activeTableId = readLocalId(ACTIVE_TABLE_KEY)
  if (activeTableId) {
    const table = tableList.value.find((item) => item.id === activeTableId)
    if (table && table.status === 'DINING') {
      try {
        currentOrder.value = await getOpenOrder(activeTableId)
      } catch (error) {
        if (error.status === 404) {
          // 订单已结账/作废，本地线索过期：清除并提示
          saveLocalId(ACTIVE_TABLE_KEY, null)
          ElMessage.info('之前保存的订单已不存在，请重新选择餐桌')
        } else {
          ElMessage.warning(`订单恢复失败：${error.message}`)
        }
      }
    } else {
      // 餐桌已不是就餐状态，线索过期
      saveLocalId(ACTIVE_TABLE_KEY, null)
    }
  }

  const lastPaidOrderId = readLocalId(LAST_PAID_KEY)
  if (lastPaidOrderId) {
    try {
      lastReceipt.value = await getOrder(lastPaidOrderId)
    } catch (error) {
      if (error.status === 404) {
        saveLocalId(LAST_PAID_KEY, null)
      }
      // 其他失败不打扰用户，小票本来只是辅助信息
    }
  }
}

onMounted(async () => {
  await loadPageData()
  if (!pageError.value) {
    await restoreFromLocal()
  }
})

// ---- 菜品分类筛选（纯前端过滤，逻辑与第 2 天一致）----
const activeCategoryId = ref(0)

const filteredDishes = computed(() => {
  if (activeCategoryId.value === 0) return dishList.value
  return dishList.value.filter((dish) => dish.categoryId === activeCategoryId.value)
})

// ---- 餐桌：开台 / 恢复 ----
// 开台请求进行中：禁用所有餐桌按钮，防止在一张桌上连点开出两张订单
const opening = ref(false)

/**
 * 点击餐桌的统一入口。
 * - IDLE：确认后调用开台接口创建新订单。
 * - DINING：查询该桌 OPEN 订单恢复（不创建第二张订单）。
 * - 已有正在编辑的订单时，先确认再切换，避免用户误触丢掉当前操作语境。
 */
async function handleTableClick(table) {
  if (opening.value) return

  if (currentOrder.value && currentOrder.value.tableId !== table.id) {
    const confirmed = await ElMessageBox.confirm(
      `当前正在编辑餐桌 ${currentOrder.value.tableNo} 的订单，切换到 ${table.tableNo} 吗？（订单已保存在后端，不会丢失）`,
      '切换餐桌确认',
      { confirmButtonText: '切换', cancelButtonText: '留在当前', type: 'warning' },
    ).catch(() => null)
    if (!confirmed) return
  }

  if (table.status === 'IDLE') {
    const confirmed = await ElMessageBox.confirm(
      `确认在餐桌 ${table.tableNo}（${table.capacity} 座）开台吗？`,
      '开台确认',
      { confirmButtonText: '开台', cancelButtonText: '取消', type: 'info' },
    ).catch(() => null)
    if (!confirmed) return

    opening.value = true
    try {
      // 开台成功：用后端返回的新订单替换当前订单，并保存餐桌 ID 作为刷新恢复线索
      currentOrder.value = await openOrder(table.id)
      saveLocalId(ACTIVE_TABLE_KEY, table.id)
      ElMessage.success(`餐桌 ${table.tableNo} 已开台，订单号 ${currentOrder.value.orderNo}`)
      await reloadTables()
    } catch (error) {
      ElMessage.error(error.message)
    } finally {
      opening.value = false
    }
  } else if (table.status === 'DINING') {
    opening.value = true
    try {
      // 就餐中餐桌：只恢复订单，绝不开新单
      currentOrder.value = await getOpenOrder(table.id)
      saveLocalId(ACTIVE_TABLE_KEY, table.id)
      ElMessage.success(`已恢复餐桌 ${table.tableNo} 的订单`)
    } catch (error) {
      if (error.status === 404) {
        ElMessage.warning(`餐桌 ${table.tableNo} 没有进行中的订单，请稍后刷新餐桌列表`)
        await reloadTables()
      } else {
        ElMessage.error(error.message)
      }
    } finally {
      opening.value = false
    }
  } else {
    // 后端将来可能扩展新状态，这里保底提示
    ElMessage.info(`餐桌 ${table.tableNo} 当前状态不可选`)
  }
}

// ---- 点菜与改单 ----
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

/** 点击菜品的“加入”按钮：没有 OPEN 订单时必须先开台；成功后用返回订单整体替换 */
async function handleAddDish(dish) {
  if (dish.status !== 'ON_SALE') {
    ElMessage.warning(`「${dish.name}」已停售，不能加入订单`)
    return
  }
  if (!currentOrder.value || currentOrder.value.status !== 'OPEN') {
    ElMessage.info('请先选择空闲餐桌并开台')
    return
  }

  const key = `add-${dish.id}`
  beginOp(key)
  try {
    // 只发送合同允许的字段：dishId / quantity / remark，不发送任何金额
    currentOrder.value = await addOrderItem(currentOrder.value.id, dish.id, 1)
  } catch (error) {
    // 失败保留上一次成功的订单（currentOrder 未被替换），只提示错误
    ElMessage.error(error.message)
  } finally {
    endOp(key)
  }
}

/** 加号：数量 +1 并提交到后端 */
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
 * 取消误开的 OPEN 订单：必须二次确认并填写非空原因。
 * 成功后清空当前订单和本地餐桌线索，并刷新餐桌（恢复空闲）。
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
    await reloadTables()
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

/** 确认结账：成功后展示后端返回的小票信息并重置页面状态 */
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
    // 记录小票并保存订单 ID，便于刷新后重新查询；同时清理当前订单状态
    lastReceipt.value = paidOrder
    saveLocalId(LAST_PAID_KEY, paidOrder.id)
    currentOrder.value = null
    saveLocalId(ACTIVE_TABLE_KEY, null)
    ElMessage.success('结账成功')
    receiptVisible.value = true
    await reloadTables()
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
  <div class="cashier">
    <!-- 首屏加载中 -->
    <div v-if="pageLoading" v-loading="true" class="loading-block" />

    <!-- 基础数据请求失败：明确错误 + 手动重新加载 -->
    <el-card v-else-if="pageError" shadow="never" class="section-card">
      <el-alert :title="pageError" type="error" :closable="false" show-icon>
        <el-button size="small" type="primary" @click="loadPageData">重新加载</el-button>
      </el-alert>
    </el-card>

    <!-- 正常点单区域 -->
    <template v-else>
      <div class="cashier-left">
        <el-card shadow="never" class="section-card">
          <template #header>
            <div class="card-header">
              <span class="card-title">选择餐桌</span>
              <!-- 最近一次结账结果可随时重新查看（从后端重新查询的缓存响应） -->
              <el-button v-if="lastReceipt" size="small" text type="primary" @click="showLastReceipt">
                查看上次结账小票
              </el-button>
            </div>
          </template>
          <div v-loading="opening" class="table-list">
            <div
              v-for="table in tableList"
              :key="table.id"
              class="table-card"
              :class="{
                idle: table.status === 'IDLE',
                dining: table.status === 'DINING',
                selected: currentOrder && currentOrder.tableId === table.id,
              }"
              @click="handleTableClick(table)"
            >
              <div class="table-no">{{ table.tableNo }}</div>
              <div class="table-info">{{ table.capacity }} 座</div>
              <el-tag :type="table.status === 'IDLE' ? 'success' : 'warning'" size="small">
                {{ table.status === 'IDLE' ? '空闲' : '就餐中' }}
              </el-tag>
            </div>
          </div>
        </el-card>

        <el-card shadow="never" class="section-card">
          <template #header><span class="card-title">选择菜品</span></template>
          <div class="category-bar">
            <el-button
              :type="activeCategoryId === 0 ? 'primary' : 'default'"
              size="small"
              @click="activeCategoryId = 0"
            >
              全部
            </el-button>
            <el-button
              v-for="category in categoryList"
              :key="category.id"
              :type="activeCategoryId === category.id ? 'primary' : 'default'"
              size="small"
              @click="activeCategoryId = category.id"
            >
              {{ category.name }}
            </el-button>
          </div>
          <div class="dish-grid">
            <div v-for="dish in filteredDishes" :key="dish.id" class="dish-card">
              <div class="dish-name">{{ dish.name }}</div>
              <div class="dish-price">￥{{ formatAmount(dish.salePrice) }}</div>
              <el-button
                type="primary"
                size="small"
                :disabled="dish.status !== 'ON_SALE' || isSubmitting(`add-${dish.id}`)"
                :loading="isSubmitting(`add-${dish.id}`)"
                @click="handleAddDish(dish)"
              >
                {{ dish.status === 'ON_SALE' ? '加入' : '已停售' }}
              </el-button>
            </div>
          </div>
        </el-card>
      </div>

      <!-- 右侧：当前订单 -->
      <el-card shadow="never" class="cart-card">
        <template #header>
          <div class="card-header">
            <span class="card-title">
              当前订单
              <el-tag v-if="currentOrder" type="primary" size="small" class="cart-table-tag">
                {{ currentOrder.tableNo }}
              </el-tag>
            </span>
            <!-- 仅对 OPEN 订单提供作废入口；已支付订单不提供退款 -->
            <el-button
              v-if="currentOrder && currentOrder.status === 'OPEN'"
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

        <el-empty
          v-if="!currentOrder"
          description="请选择空闲餐桌开台，或点击就餐中餐桌恢复订单"
          :image-size="80"
        />

        <template v-else>
          <div class="order-meta">
            <span>订单号：{{ currentOrder.orderNo }}</span>
            <span>开台时间：{{ currentOrder.openedAt }}</span>
          </div>

          <el-empty
            v-if="currentOrder.items.length === 0"
            description="还没有菜品，点击左侧菜品加入"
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
                <!-- 加减按钮按明细独立禁用，防止连点产生重复请求 -->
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
              <span>共 <b>{{ currentOrder.items.reduce((sum, item) => sum + item.quantity, 0) }}</b> 件</span>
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
        </template>
      </el-card>
    </template>
  </div>

  <!-- 结账对话框：优惠 + 支付方式 -->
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
.cashier {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

/* 窄窗口下左右两栏会互相挤压遮挡（餐桌卡片点不到），改为纵向排列 */
@media (max-width: 1000px) {
  .cashier {
    flex-direction: column;
  }

  .cart-card {
    width: 100%;
  }
}

.loading-block {
  width: 100%;
  height: 300px;
}

.cashier-left {
  flex: 1;
  min-width: 0;
}

.section-card {
  margin-bottom: 16px;
}

.card-title {
  font-weight: 600;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.table-list {
  display: flex;
  gap: 12px;
  min-height: 80px;
}

.table-card {
  width: 110px;
  padding: 10px;
  border: 2px solid transparent;
  border-radius: 8px;
  text-align: center;
  cursor: pointer;
}

.table-card.idle {
  background: #f0f9eb;
}

.table-card.dining {
  background: #fdf6ec;
  opacity: 0.85;
}

.table-card.selected {
  border-color: #409eff;
}

.table-no {
  font-size: 18px;
  font-weight: 600;
}

.table-info {
  font-size: 12px;
  color: #909399;
  margin: 4px 0 6px;
}

.category-bar {
  margin-bottom: 12px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
  gap: 12px;
}

.dish-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 12px;
  text-align: center;
}

.dish-name {
  font-weight: 500;
}

.dish-price {
  color: #f56c6c;
  margin: 6px 0 10px;
}

.cart-card {
  width: 420px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
}

.cart-table-tag {
  margin-left: 8px;
}

.order-meta {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: #909399;
  margin-bottom: 8px;
}

.cart-list {
  max-height: 380px;
  overflow-y: auto;
}

.cart-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
  border-bottom: 1px dashed #ebeef5;
}

.cart-item-info {
  flex: 1;
  min-width: 0;
}

.cart-item-name {
  font-size: 14px;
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
  border-top: 1px solid #ebeef5;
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
  color: #f56c6c;
  font-size: 18px;
}

.checkout-button {
  width: 100%;
}

.checkout-summary {
  background: #f5f7fa;
  border-radius: 6px;
  padding: 12px;
  margin-bottom: 16px;
  display: grid;
  gap: 6px;
}

.checkout-preview {
  color: #f56c6c;
  font-size: 16px;
}

.checkout-hint {
  font-size: 12px;
  color: #909399;
  margin-left: 4px;
}
</style>
