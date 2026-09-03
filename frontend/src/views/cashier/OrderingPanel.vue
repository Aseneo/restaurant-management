<script setup>
// 顾客点餐面板（追加开发新增）：收银员把该界面展示给顾客选菜。
// 核心业务规则（docs/前端追加开发文档第 6 节）：
//   1. 顾客确认前购物车只存在于当前页面内存，不创建订单、不占用餐桌；
//   2. 点击空闲桌只是前端选中状态；点“提交下单（待支付）”才调用
//      POST /api/v1/orders/submit 一次性创建 OPEN 订单并把餐桌设为就餐中；
//   3. 推荐和销量必须来自后端（recommended / recentSalesQuantity），绝不伪造；
//      后端没返回销量的菜品就不显示销量文字；
//   4. 停售菜品不出现在顾客列表；图片加载失败显示占位区，不出现破图；
//   5. 提交成功后清空购物车并通知父容器刷新餐桌、切换到收银结账页签。
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { formatAmount } from '../../utils/format'
import { resolveDishImage } from '../../utils/dishImage'
import { getCategories, getDishes, getTables } from '../../api/basicData'
import { getMenuHighlights } from '../../api/menu'
import { submitOrder } from '../../api/order'

// 父容器事件：
//   order-submitted —— 提交成功（父容器刷新餐桌并切到收银结账）；
//   go-checkout     —— 顾客点了“已有待支付订单”的就餐中餐桌，父容器切页签。
const emit = defineEmits(['order-submitted', 'go-checkout'])

// ---- 首屏数据（分类 / 在售菜品 / 启用餐桌 / 推荐位，四组互相独立）----
const categoryList = ref([])
const dishList = ref([]) // 只保留 ON_SALE 菜品，停售的不进入顾客列表
const tableList = ref([]) // 后端默认只返回启用的餐桌（不传 includeDisabled）
const highlightList = ref([]) // 推荐位数据：店长推荐 + 近期热销
const pageLoading = ref(false)
const pageError = ref('')

async function loadPageData() {
  pageLoading.value = true
  pageError.value = ''
  try {
    const [categories, dishes, tables, highlights] = await Promise.all([
      getCategories(),
      getDishes({ status: 'ON_SALE' }),
      getTables(),
      getMenuHighlights(6),
    ])
    categoryList.value = categories
    dishList.value = dishes
    tableList.value = tables
    highlightList.value = highlights || []
  } catch (error) {
    categoryList.value = []
    dishList.value = []
    tableList.value = []
    highlightList.value = []
    pageError.value = error.message
  } finally {
    pageLoading.value = false
  }
}

onMounted(() => {
  loadPageData()
})

/** 只刷新餐桌列表：提交成功或同桌冲突后，餐桌状态可能已变化 */
async function reloadTables() {
  try {
    tableList.value = await getTables()
  } catch (error) {
    ElMessage.error(`餐桌刷新失败：${error.message}`)
  }
}

// ---- 推荐与销量的展示映射 ----
// 后端可能在菜品列表和推荐接口都带推荐/销量字段；优先用菜品自身字段，
// 否则用推荐接口的数据补充（按 dishId 映射），两处都没有就不显示，绝不编造。
const highlightMap = computed(() => {
  const map = new Map()
  for (const item of highlightList.value) {
    map.set(item.dishId ?? item.id, item)
  }
  return map
})

function isRecommended(dish) {
  if (typeof dish.recommended === 'boolean') return dish.recommended
  return highlightMap.value.get(dish.id)?.recommended === true
}

/** 近期销量：后端没有返回时不显示任何销量文字 */
function recentSales(dish) {
  const quantity = dish.recentSalesQuantity ?? highlightMap.value.get(dish.id)?.recentSalesQuantity
  return Number.isInteger(quantity) && quantity > 0 ? quantity : null
}

// ---- 分类筛选与搜索（纯前端过滤，避免每敲一个字请求一次后端）----
const activeCategoryId = ref(0)
const keyword = ref('')

const filteredDishes = computed(() => {
  let list = dishList.value
  if (activeCategoryId.value !== 0) {
    list = list.filter((dish) => dish.categoryId === activeCategoryId.value)
  }
  const text = keyword.value.trim()
  if (text) {
    list = list.filter((dish) => dish.name.includes(text))
  }
  return list
})

// ---- 图片加载失败的占位处理 ----
// 记录加载失败的菜品 id；模板里据此显示占位区而不是破图。
// 素材文件尚未放入 public/dishes/ 时也走这条兜底路径。
const brokenImageIds = ref(new Set())

function markImageBroken(dishId) {
  brokenImageIds.value = new Set([...brokenImageIds.value, dishId])
}

function isImageBroken(dishId) {
  return brokenImageIds.value.has(dishId)
}

// ---- 选桌（纯前端状态）----
// 只有 IDLE 桌可选；DINING 桌点击后通知父容器切到收银结账页签，绝不重复下单。
const selectedTableId = ref(null)
const selectedTable = computed(() =>
  tableList.value.find((table) => table.id === selectedTableId.value),
)

async function handleTableClick(table) {
  if (table.status === 'DINING') {
    // 就餐中：已有待支付订单，进入收银/改单区域，不创建第二张订单
    ElMessage.info(`餐桌 ${table.tableNo} 已有待支付订单，已为你打开收银结账`)
    emit('go-checkout')
    return
  }
  if (table.status !== 'IDLE') {
    ElMessage.info(`餐桌 ${table.tableNo} 当前状态不可选`)
    return
  }
  if (cart.value.length === 0) {
    selectedTableId.value = table.id
    return
  }
  // 换桌且购物车非空：二次确认，避免顾客辛苦选的菜被误清空
  const confirmed = await ElMessageBox.confirm(
    `当前临时购物车里有 ${cart.value.length} 种菜品，更换到餐桌 ${table.tableNo} 不会清空购物车，确认更换吗？`,
    '更换餐桌确认',
    { confirmButtonText: '更换餐桌', cancelButtonText: '留在原桌', type: 'warning' },
  ).catch(() => null)
  if (confirmed) {
    selectedTableId.value = table.id
  }
}

// ---- 临时购物车（纯前端内存，不持久化、不发请求）----
const cart = ref([]) // [{ dishId, name, salePrice, quantity, remark }]
const cartBumping = ref(false) // 加入菜品时给购物车一个轻微放大动画

function findCartItem(dishId) {
  return cart.value.find((item) => item.dishId === dishId)
}

/**
 * 加入菜品：同一菜品合并数量，范围 1—99。
 * 只写前端数组，不调用任何订单接口。
 */
function handleAddDish(dish) {
  const existing = findCartItem(dish.id)
  if (existing) {
    if (existing.quantity >= 99) {
      ElMessage.warning('单种菜品最多 99 份')
      return
    }
    existing.quantity += 1
  } else {
    cart.value.push({
      dishId: dish.id,
      name: dish.name,
      salePrice: dish.salePrice,
      quantity: 1,
      remark: '',
    })
  }
  // 轻量反馈：购物车轻微放大一下，提示“已加入”，不打断连续点菜
  cartBumping.value = true
  setTimeout(() => {
    cartBumping.value = false
  }, 180)
}

/** 减一份；减到 0 前先确认（等于从购物车移除） */
async function handleDecrease(cartItem) {
  if (cartItem.quantity <= 1) {
    const confirmed = await ElMessageBox.confirm(
      `「${cartItem.name}」将移出购物车，确认吗？`,
      '移除确认',
      { confirmButtonText: '移除', cancelButtonText: '取消', type: 'warning' },
    ).catch(() => null)
    if (!confirmed) return
    cart.value = cart.value.filter((item) => item.dishId !== cartItem.dishId)
    return
  }
  cartItem.quantity -= 1
}

/** 加一份（上限 99） */
function handleIncrease(cartItem) {
  if (cartItem.quantity >= 99) {
    ElMessage.warning('单种菜品最多 99 份')
    return
  }
  cartItem.quantity += 1
}

/** 直接移除某种菜品 */
function handleRemoveItem(cartItem) {
  cart.value = cart.value.filter((item) => item.dishId !== cartItem.dishId)
}

// 预估合计：按当前菜品现价计算，仅用于顾客参考；最终金额以后端结账为准
const estimatedTotal = computed(() =>
  cart.value.reduce((sum, item) => sum + item.quantity * item.salePrice, 0),
)
const totalQuantity = computed(() =>
  cart.value.reduce((sum, item) => sum + item.quantity, 0),
)

// ---- 提交下单（待支付）----
const submitting = ref(false) // 请求期间禁用提交按钮等所有重复提交入口
const submitResult = ref(null) // 提交成功后端返回的完整订单（展示订单号/明细/金额/待支付）

/**
 * 提交下单：唯一会创建订单的动作。
 * - 未选桌或购物车为空时前端先拦截提示；
 * - 只发送 tableId 和 items（dishId / quantity / remark），不发送任何金额；
 * - 成功后清空购物车、展示后端订单信息、刷新餐桌并通知父容器；
 * - 失败保留购物车，展示后端 message；同桌冲突时刷新餐桌状态。
 */
async function handleSubmitOrder() {
  if (!selectedTableId.value) {
    ElMessage.warning('请先选择一个空闲餐桌')
    return
  }
  if (cart.value.length === 0) {
    ElMessage.warning('购物车还是空的，请先为顾客选菜')
    return
  }

  submitting.value = true
  try {
    const order = await submitOrder({
      tableId: selectedTableId.value,
      items: cart.value.map((item) => ({
        dishId: item.dishId,
        quantity: item.quantity,
        remark: item.remark || '',
      })),
    })
    submitResult.value = order
    cart.value = []
    selectedTableId.value = null
    ElMessage.success(`下单成功，订单号 ${order.orderNo}，等待支付`)
    await reloadTables()
    // 通知父容器：刷新桌台数据并切换到收银结账页签
    emit('order-submitted')
  } catch (error) {
    // 同桌冲突（该桌刚被别人占用）：刷新餐桌让状态回到真实情况
    if (error.status === 409 || /占用|冲突|已开台/.test(error.message || '')) {
      ElMessage.error('该餐桌刚刚被占用，已刷新餐桌状态，请重新选桌')
      await reloadTables()
      selectedTableId.value = null
    } else {
      ElMessage.error(error.message)
    }
  } finally {
    submitting.value = false
  }
}

/** 推荐卡点击：加入临时购物车（轻量直接，不打断顾客） */
function handleHighlightAdd(highlight) {
  const dishId = highlight.dishId ?? highlight.id
  const dish = dishList.value.find((item) => item.id === dishId)
  if (!dish) {
    ElMessage.info('该菜品暂时不在菜单中')
    return
  }
  handleAddDish(dish)
}
</script>

<template>
  <div class="ordering">
    <!-- 首屏加载 / 错误态 -->
    <div v-if="pageLoading" v-loading="true" class="loading-block" />
    <el-alert v-else-if="pageError" :title="pageError" type="error" :closable="false" show-icon>
      <el-button size="small" type="primary" @click="loadPageData">重新加载</el-button>
    </el-alert>

    <template v-else>
      <!-- 顶部：餐厅名、选桌、搜索 -->
      <div class="ordering-header">
        <div class="brand">
          <span class="brand-name">餐厅管理系统</span>
          <span class="brand-sub">顾客点餐</span>
        </div>
        <div class="table-select-bar">
          <span class="bar-label">当前桌台：</span>
          <div class="table-strip">
            <div
              v-for="table in tableList"
              :key="table.id"
              class="mini-table"
              :class="{
                selected: table.id === selectedTableId,
                idle: table.status === 'IDLE',
                dining: table.status === 'DINING',
              }"
              :title="table.status === 'DINING' ? '已有待支付订单，点击去收银结账' : `空闲 · ${table.capacity} 座`"
              @click="handleTableClick(table)"
            >
              {{ table.tableNo }}
              <span v-if="table.area" class="mini-table-area">{{ table.area }}</span>
            </div>
          </div>
        </div>
        <el-input
          v-model="keyword"
          placeholder="搜索菜名"
          clearable
          class="search-input"
          :prefix-icon="Search"
        />
      </div>

      <!-- 推荐区：店长推荐 / 近期热销，全部来自后端数据 -->
      <div v-if="highlightList.length > 0" class="highlight-section">
        <h4 class="section-title">店长推荐 · 近期热销</h4>
        <div class="highlight-strip">
          <div
            v-for="item in highlightList"
            :key="item.dishId ?? item.id"
            class="highlight-card"
            @click="handleHighlightAdd(item)"
          >
            <el-tag v-if="item.recommended" type="warning" size="small" effect="dark">店长推荐</el-tag>
            <el-tag v-else type="success" size="small" effect="dark">近期热销</el-tag>
            <div class="highlight-name">{{ item.dishName ?? item.name }}</div>
            <div v-if="Number.isInteger(item.recentSalesQuantity) && item.recentSalesQuantity > 0" class="highlight-sales">
              近30天已售 {{ item.recentSalesQuantity }} 份
            </div>
          </div>
        </div>
      </div>

      <div class="ordering-body">
        <!-- 分类筛选 -->
        <div class="category-bar">
          <el-button
            :type="activeCategoryId === 0 ? 'primary' : 'default'"
            round
            @click="activeCategoryId = 0"
          >
            全部
          </el-button>
          <el-button
            v-for="category in categoryList"
            :key="category.id"
            :type="activeCategoryId === category.id ? 'primary' : 'default'"
            round
            @click="activeCategoryId = category.id"
          >
            {{ category.name }}
          </el-button>
        </div>

        <el-empty v-if="filteredDishes.length === 0" description="没有找到对应菜品" :image-size="80" />

        <!-- 大图菜品卡片网格：图片面积明显大于文字区域 -->
        <div v-else class="dish-grid">
          <div v-for="dish in filteredDishes" :key="dish.id" class="dish-card">
            <div class="dish-photo">
              <!-- 图片加载失败或素材未放入时显示占位区，绝不出现破图标志 -->
              <img
                v-if="!isImageBroken(dish.id)"
                :src="resolveDishImage(dish.imageUrl)"
                :alt="dish.name"
                loading="lazy"
                @error="markImageBroken(dish.id)"
              />
              <div v-else class="photo-fallback">
                <span>{{ dish.name }}</span>
              </div>
              <el-tag v-if="isRecommended(dish)" class="recommend-tag" type="warning" size="small" effect="dark">
                店长推荐
              </el-tag>
            </div>
            <div class="dish-body">
              <div class="dish-name-row">
                <span class="dish-name">{{ dish.name }}</span>
                <span class="dish-category">{{ dish.categoryName }}</span>
              </div>
              <div class="dish-desc">{{ dish.description || ' ' }}</div>
              <div class="dish-bottom-row">
                <span class="dish-price">￥{{ formatAmount(dish.salePrice) }}</span>
                <span v-if="recentSales(dish)" class="dish-sales">近30天已售 {{ recentSales(dish) }} 份</span>
              </div>
              <el-button type="primary" class="add-button" round @click="handleAddDish(dish)">
                加入
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </template>

    <!-- 右侧临时购物车：窄窗口时移到底部 -->
    <div class="cart-panel" :class="{ bump: cartBumping }">
      <div class="cart-title">
        <span>临时购物车</span>
        <el-tag v-if="selectedTable" type="primary" size="small">{{ selectedTable.tableNo }}</el-tag>
        <el-tag v-else type="info" size="small">未选桌</el-tag>
      </div>

      <el-empty
        v-if="cart.length === 0"
        description="点击菜品加入购物车"
        :image-size="60"
        class="cart-empty"
      />

      <div v-else class="cart-list">
        <div v-for="item in cart" :key="item.dishId" class="cart-item">
          <div class="cart-item-main">
            <div class="cart-item-name">{{ item.name }}</div>
            <div class="cart-item-price">￥{{ formatAmount(item.salePrice) }} / 份</div>
            <el-input
              v-model="item.remark"
              size="small"
              placeholder="备注（如：少辣）"
              maxlength="50"
              class="cart-item-remark-input"
            />
          </div>
          <div class="cart-item-ops">
            <el-button size="small" circle @click="handleDecrease(item)">-</el-button>
            <span class="cart-item-quantity">{{ item.quantity }}</span>
            <el-button size="small" circle @click="handleIncrease(item)">+</el-button>
          </div>
          <el-button size="small" type="danger" text @click="handleRemoveItem(item)">移除</el-button>
        </div>
      </div>

      <div v-if="cart.length > 0" class="cart-footer">
        <div class="cart-summary-line">
          <span>共 {{ totalQuantity }} 件</span>
          <span>
            预估合计：<b class="estimate-amount">￥{{ formatAmount(estimatedTotal) }}</b>
          </span>
        </div>
        <div class="estimate-hint">预估价仅供顾客参考，最终金额以后端结算为准</div>
      </div>

      <el-button
        type="primary"
        size="large"
        class="submit-button"
        :loading="submitting"
        :disabled="submitting || cart.length === 0 || !selectedTableId"
        @click="handleSubmitOrder"
      >
        {{ submitting ? '正在下单…' : '提交下单（待支付）' }}
      </el-button>
    </div>

    <!-- 下单成功结果：全部字段来自后端返回的订单 -->
    <el-dialog
      :model-value="submitResult !== null"
      title="下单成功（待支付）"
      width="440px"
      @update:model-value="submitResult = null"
    >
      <template v-if="submitResult">
        <el-descriptions :column="1" border>
          <el-descriptions-item label="订单号">{{ submitResult.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="餐桌">{{ submitResult.tableNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag type="warning">{{ submitResult.status === 'OPEN' ? '待支付' : submitResult.status }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="已点菜品">
            {{ (submitResult.items || []).length }} 种
          </el-descriptions-item>
          <el-descriptions-item label="原价金额">
            ￥{{ formatAmount(submitResult.originalAmount) }}
          </el-descriptions-item>
        </el-descriptions>
        <div class="result-hint">顾客可以继续用餐加菜，用餐结束后请在“收银结账”页办理结账。</div>
      </template>
      <template #footer>
        <el-button
          type="primary"
          @click="
            submitResult = null;
            $emit('go-checkout')
          "
        >
          去收银结账
        </el-button>
        <el-button @click="submitResult = null">继续点餐</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 商业化 UI：暖米色背景 + 餐饮暖色主操作，避免满屏大红色 */
.ordering {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.loading-block {
  width: 100%;
  height: 320px;
}

.ordering-header {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  background: #fffaf3;
  border: 1px solid #f0e3d0;
  border-radius: 12px;
  padding: 12px 16px;
}

.brand {
  display: flex;
  flex-direction: column;
  min-width: 120px;
}

.brand-name {
  font-size: 18px;
  font-weight: 700;
  color: #8c4a1f;
}

.brand-sub {
  font-size: 12px;
  color: #b08968;
}

.table-select-bar {
  flex: 1;
  min-width: 260px;
}

.bar-label {
  font-size: 12px;
  color: #b08968;
}

.table-strip {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.mini-table {
  min-width: 56px;
  padding: 6px 10px;
  border-radius: 8px;
  text-align: center;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  border: 2px solid transparent;
}

.mini-table.idle {
  background: #f0f9eb;
  color: #529b2e;
}

.mini-table.dining {
  background: #fdf6ec;
  color: #b88230;
  font-weight: 400;
}

.mini-table.selected {
  border-color: #d35400;
}

.mini-table-area {
  font-size: 11px;
  font-weight: 400;
  margin-left: 2px;
  opacity: 0.75;
}

.search-input {
  width: 180px;
}

/* 推荐区横向卡片 */
.highlight-section {
  flex: 1;
  min-width: 0;
  margin-top: 12px;
}

.section-title {
  margin: 0 0 8px;
  color: #8c4a1f;
  font-size: 14px;
}

.highlight-strip {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
}

.highlight-card {
  min-width: 130px;
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 10px;
  padding: 10px 12px;
  cursor: pointer;
}

.highlight-card:hover {
  border-color: #d35400;
}

.highlight-name {
  margin-top: 6px;
  font-weight: 600;
  color: #5f3a1c;
}

.highlight-sales {
  margin-top: 2px;
  font-size: 12px;
  color: #b08968;
}

.ordering-body {
  flex: 1;
  min-width: 0;
  margin-top: 12px;
}

.category-bar {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.dish-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 14px;
}

.dish-card {
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 12px;
  overflow: hidden;
}

.dish-photo {
  position: relative;
  aspect-ratio: 4 / 3;
  background: #f5ede2;
}

.dish-photo img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.photo-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #b08968;
  font-size: 15px;
  letter-spacing: 2px;
}

.recommend-tag {
  position: absolute;
  top: 8px;
  left: 8px;
}

.dish-body {
  padding: 10px 12px 12px;
}

.dish-name-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
}

.dish-name {
  font-weight: 600;
  color: #303133;
}

.dish-category {
  font-size: 12px;
  color: #b08968;
  flex-shrink: 0;
}

.dish-desc {
  font-size: 12px;
  color: #909399;
  margin: 4px 0 8px;
  min-height: 18px;
  /* 超长描述截断，保持卡片整齐 */
  display: -webkit-box;
  -webkit-line-clamp: 1;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.dish-bottom-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.dish-price {
  color: #c0392b;
  font-size: 17px;
  font-weight: 700;
}

.dish-sales {
  font-size: 12px;
  color: #b08968;
}

.add-button {
  width: 100%;
  margin-top: 8px;
  background: #d35400;
  border-color: #d35400;
}

.add-button:hover {
  background: #e06a1b;
  border-color: #e06a1b;
}

/* 临时购物车：固定右栏，加入时轻微放大反馈 */
.cart-panel {
  width: 320px;
  flex-shrink: 0;
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 12px;
  padding: 12px;
  position: sticky;
  top: 12px;
  transition: transform 0.18s ease;
}

.cart-panel.bump {
  transform: scale(1.02);
}

.cart-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: #5f3a1c;
  margin-bottom: 8px;
}

.cart-empty {
  padding: 20px 0;
}

.cart-list {
  max-height: 400px;
  overflow-y: auto;
}

.cart-item {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 8px 0;
  border-bottom: 1px dashed #f0e3d0;
}

.cart-item-main {
  flex: 1;
  min-width: 0;
}

.cart-item-name {
  font-size: 14px;
}

.cart-item-price {
  font-size: 12px;
  color: #909399;
  margin: 2px 0 4px;
}

.cart-item-remark-input {
  font-size: 12px;
}

.cart-item-ops {
  display: flex;
  align-items: center;
  gap: 4px;
  padding-top: 4px;
}

.cart-item-quantity {
  min-width: 20px;
  text-align: center;
}

.cart-footer {
  border-top: 1px solid #f0e3d0;
  margin-top: 10px;
  padding-top: 10px;
}

.cart-summary-line {
  display: flex;
  justify-content: space-between;
  color: #606266;
}

.estimate-amount {
  color: #c0392b;
  font-size: 18px;
}

.estimate-hint {
  font-size: 11px;
  color: #b08968;
  margin-top: 4px;
}

.submit-button {
  width: 100%;
  margin-top: 10px;
  background: #d35400;
  border-color: #d35400;
}

.submit-button:hover {
  background: #e06a1b;
  border-color: #e06a1b;
}

.result-hint {
  margin-top: 10px;
  font-size: 12px;
  color: #909399;
}

/* 窄窗口：购物车移到底部，菜品网格保持可辨认 */
@media (max-width: 1000px) {
  .ordering {
    flex-direction: column;
  }

  .ordering-header,
  .highlight-section,
  .ordering-body {
    width: 100%;
  }

  .cart-panel {
    width: 100%;
    position: static;
    order: 10;
  }
}
</style>
