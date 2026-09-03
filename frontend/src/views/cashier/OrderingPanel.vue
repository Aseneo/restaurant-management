<script setup>
// 顾客点餐面板（追加开发新增）：收银员把该界面展示给顾客选菜。
// 核心业务规则（docs/前端追加开发文档第 6 节）：
//   1. 顾客确认前购物车只存在于当前页面内存，不创建订单、不占用餐桌；
//   2. 点击空闲桌只是前端选中状态；点“提交下单（待支付）”才调用
//      POST /api/v1/orders/submit 一次性创建 OPEN 订单并把餐桌设为就餐中；
//   3. 推荐和销量必须来自后端（recommended / recentSalesQuantity），绝不伪造；
//      后端没返回销量的菜品就不显示销量文字；
//   4. 停售菜品不出现在顾客列表；图片加载失败显示“暂无图片”占位区，不出现破图；
//   5. 提交成功后清空购物车并通知父容器刷新餐桌、切换到收银结账页签。
//
// 布局结构（视觉收尾调整）：
//   ┌ ordering-header 顶部工具栏（品牌 / 选桌 / 搜索） ┐
//   ├ ordering-layout（横向两列）
//   │   ordering-main 主内容（推荐区 → 菜单区纵向排列）
//   │   menu-area：左侧竖向分类 + 右侧菜品网格（桌面 3—5 列）
//   │   cart-panel 右侧购物车（约 340px，sticky 吸顶）
//   窄窗口（≤1024px）：整体变单列，购物车移到主内容下方。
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
// 以“图片地址”为键记录加载失败情况（推荐位和菜品卡可能用同一张图）；
// 加载失败显示统一的“暂无图片”占位区，不出现破图标志。
const brokenImages = ref(new Set())

function markImageBroken(src) {
  brokenImages.value = new Set([...brokenImages.value, src])
}

function isImageBroken(src) {
  return brokenImages.value.has(src)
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

/** 菜品卡上显示的已加数量：未加过返回 0，模板据此切换“加入”按钮和数量控件 */
function cartQuantity(dishId) {
  return findCartItem(dishId)?.quantity ?? 0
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

/** 菜品卡上的“−”按钮：找到对应购物车条目后复用统一的减少逻辑 */
function handleDishDecrease(dish) {
  const cartItem = findCartItem(dish.id)
  if (cartItem) {
    handleDecrease(cartItem)
  }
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
      <!-- 顶部：餐厅名、选桌、搜索（占满一行，不与购物车抢横向空间） -->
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

      <!-- 主体两列：左主内容 + 右购物车 -->
      <div class="ordering-layout">
        <div class="ordering-main">
          <!-- 推荐区：带缩略图的横向卡片，点击整卡加购 -->
          <div v-if="highlightList.length > 0" class="highlight-section">
            <h4 class="section-title">店长推荐 · 近期热销</h4>
            <div class="highlight-strip">
              <div
                v-for="item in highlightList"
                :key="item.dishId ?? item.id"
                class="highlight-card"
                @click="handleHighlightAdd(item)"
              >
                <div class="highlight-thumb">
                  <img
                    v-if="!isImageBroken(resolveDishImage(item.imageUrl, item.dishName ?? item.name))"
                    :src="resolveDishImage(item.imageUrl, item.dishName ?? item.name)"
                    :alt="item.dishName ?? item.name"
                    loading="lazy"
                    @error="markImageBroken(resolveDishImage(item.imageUrl, item.dishName ?? item.name))"
                  />
                  <span v-else class="thumb-fallback">暂无图片</span>
                  <el-tag
                    v-if="item.recommended"
                    class="highlight-tag"
                    type="warning"
                    size="small"
                    effect="dark"
                  >
                    推荐
                  </el-tag>
                  <el-tag v-else class="highlight-tag" type="success" size="small" effect="dark">
                    热销
                  </el-tag>
                </div>
                <div class="highlight-info">
                  <div class="highlight-name">{{ item.dishName ?? item.name }}</div>
                  <div
                    v-if="Number.isInteger(item.recentSalesQuantity) && item.recentSalesQuantity > 0"
                    class="highlight-sales"
                  >
                    近30天售 {{ item.recentSalesQuantity }}
                  </div>
                </div>
              </div>
            </div>
          </div>

          <!-- 菜单区：左侧竖向分类 + 右侧菜品网格 -->
          <div class="menu-area">
            <div class="category-side">
              <button
                class="category-item"
                :class="{ active: activeCategoryId === 0 }"
                type="button"
                @click="activeCategoryId = 0"
              >
                全部
              </button>
              <button
                v-for="category in categoryList"
                :key="category.id"
                class="category-item"
                :class="{ active: activeCategoryId === category.id }"
                type="button"
                @click="activeCategoryId = category.id"
              >
                {{ category.name }}
              </button>
            </div>

            <div class="dish-area">
              <el-empty v-if="filteredDishes.length === 0" description="没有找到对应菜品" :image-size="80" />

              <!-- 大图菜品卡片网格：桌面端 3—5 列自适应 -->
              <div v-else class="dish-grid">
                <div v-for="dish in filteredDishes" :key="dish.id" class="dish-card">
                  <div class="dish-photo">
                    <!-- 图片加载失败或素材缺失时显示统一占位区，绝不出现破图标志 -->
                    <img
                      v-if="!isImageBroken(resolveDishImage(dish.imageUrl, dish.name))"
                      :src="resolveDishImage(dish.imageUrl, dish.name)"
                      :alt="dish.name"
                      loading="lazy"
                      @error="markImageBroken(resolveDishImage(dish.imageUrl, dish.name))"
                    />
                    <div v-else class="photo-fallback">
                      <span>暂无图片</span>
                    </div>
                    <el-tag v-if="isRecommended(dish)" class="recommend-tag" type="warning" size="small" effect="dark">
                      店长推荐
                    </el-tag>
                  </div>
                  <div class="dish-body">
                    <div class="dish-name-row">
                      <span class="dish-name">{{ dish.name }}</span>
                    </div>
                    <!-- 分类和销量是弱化信息：小字号浅色，一行并排 -->
                    <div class="dish-meta">
                      <span>{{ dish.categoryName }}</span>
                      <span v-if="recentSales(dish)">已售 {{ recentSales(dish) }}</span>
                    </div>
                    <div class="dish-bottom-row">
                      <span class="dish-price">￥{{ formatAmount(dish.salePrice) }}</span>
                      <!-- 未加过显示“加入”；已加入显示数量增减控件 -->
                      <div v-if="cartQuantity(dish.id) > 0" class="dish-stepper">
                        <button class="step-button" type="button" @click="handleDishDecrease(dish)">−</button>
                        <span class="step-quantity">{{ cartQuantity(dish.id) }}</span>
                        <button class="step-button primary" type="button" @click="handleAddDish(dish)">＋</button>
                      </div>
                      <button v-else class="add-button" type="button" @click="handleAddDish(dish)">加入</button>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 右侧临时购物车：sticky 吸顶；窄窗口时自然落到主内容下方 -->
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
      </div>
    </template>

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
  flex-direction: column;
  gap: 20px;
}

.loading-block {
  width: 100%;
  height: 320px;
}

/* ---- 顶部工具栏 ---- */
.ordering-header {
  display: flex;
  align-items: center;
  gap: 24px;
  flex-wrap: wrap;
  background: #fffaf3;
  border: 1px solid #f0e3d0;
  border-radius: 16px;
  padding: 18px 22px;
  box-shadow: 0 6px 20px rgba(123, 70, 31, 0.06);
}

.brand {
  display: flex;
  flex-direction: column;
  min-width: 150px;
}

.brand-name {
  font-size: 20px;
  font-weight: 700;
  color: #8c4a1f;
}

.brand-sub {
  margin-top: 3px;
  font-size: 13px;
  color: #b08968;
}

.table-select-bar {
  flex: 1;
  min-width: 360px;
}

.bar-label {
  font-size: 13px;
  color: #b08968;
}

.table-strip {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.mini-table {
  min-width: 66px;
  padding: 8px 12px;
  border-radius: 10px;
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
  width: 240px;
}

/* ---- 主体两列布局：宽屏限制为四列菜单，避免卡片随屏幕无限缩小 ---- */
.ordering-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 360px;
  align-items: flex-start;
  gap: 20px;
}

.ordering-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* ---- 推荐区：带缩略图的横向卡片 ---- */
.section-title {
  margin: 0 0 10px;
  color: #8c4a1f;
  font-size: 16px;
  font-weight: 700;
}

.highlight-strip {
  display: flex;
  gap: 12px;
  overflow-x: auto;
  padding: 2px 2px 8px;
}

.highlight-card {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 220px;
  flex-shrink: 0;
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 14px;
  padding: 10px;
  cursor: pointer;
  transition: transform 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease;
}

.highlight-card:hover {
  border-color: #d35400;
  box-shadow: 0 6px 16px rgba(211, 84, 0, 0.12);
  transform: translateY(-1px);
}

/* 缩略图固定比例裁切，保证一排卡片整齐 */
.highlight-thumb {
  position: relative;
  width: 76px;
  height: 68px;
  border-radius: 10px;
  overflow: hidden;
  flex-shrink: 0;
  background: #f5ede2;
}

.highlight-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.thumb-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: #b08968;
}

.highlight-tag {
  position: absolute;
  top: 2px;
  left: 2px;
  transform: scale(0.85);
  transform-origin: top left;
}

.highlight-info {
  min-width: 0;
}

.highlight-name {
  font-size: 15px;
  font-weight: 600;
  color: #5f3a1c;
  /* 菜名过长截断，保持卡片一行整齐 */
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.highlight-sales {
  margin-top: 5px;
  font-size: 12px;
  color: #b08968;
}

/* ---- 菜单区：左竖向分类 + 右菜品网格 ---- */
.menu-area {
  display: grid;
  grid-template-columns: 104px minmax(0, 1fr);
  gap: 16px;
  align-items: flex-start;
}

.category-side {
  display: flex;
  flex-direction: column;
  gap: 6px;
  background: #fffaf3;
  border: 1px solid #f0e3d0;
  border-radius: 14px;
  padding: 8px;
  position: sticky;
  top: 12px;
}

.category-item {
  border: none;
  background: transparent;
  min-height: 42px;
  padding: 10px 8px;
  border-radius: 9px;
  font-size: 14px;
  color: #6b4a2b;
  cursor: pointer;
  text-align: center;
}

.category-item:hover {
  background: #f5ede2;
}

.category-item.active {
  background: #d35400;
  color: #fff;
  font-weight: 600;
}

.dish-area {
  flex: 1;
  min-width: 0;
}

/* 宽屏固定四列，卡片不会因超宽屏继续变小。 */
.dish-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 18px;
}

.dish-card {
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 15px;
  overflow: hidden;
  min-width: 0;
  box-shadow: 0 4px 14px rgba(91, 57, 31, 0.05);
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.dish-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 10px 24px rgba(140, 74, 31, 0.14);
}

/* 图片统一 4:3 比例 + cover 裁切 */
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

/* 统一“暂无图片”占位：小字浅色，不再放大菜名 */
.photo-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #c9ab87;
  font-size: 13px;
  letter-spacing: 2px;
}

.recommend-tag {
  position: absolute;
  top: 8px;
  left: 8px;
}

.dish-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 118px;
  padding: 13px 15px 15px;
}

.dish-name-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
}

.dish-name {
  overflow: hidden;
  font-size: 16px;
  font-weight: 700;
  color: #303133;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 分类 / 销量：弱化展示 */
.dish-meta {
  display: flex;
  gap: 8px;
  justify-content: space-between;
  font-size: 12px;
  color: #c0a583;
  margin-top: 5px;
}

.dish-bottom-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: auto;
  padding-top: 12px;
}

/* 价格是卡片上最突出的文字 */
.dish-price {
  color: #c0392b;
  font-size: 21px;
  font-weight: 700;
}

.add-button {
  border: none;
  background: #d35400;
  color: #fff;
  border-radius: 999px;
  min-width: 72px;
  padding: 8px 20px;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.add-button:hover {
  background: #e06a1b;
}

/* 已加入菜品：数量增减控件 */
.dish-stepper {
  display: flex;
  align-items: center;
  gap: 2px;
  border: 1px solid #f0e3d0;
  border-radius: 999px;
  padding: 2px;
  background: #fffaf3;
}

.step-button {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: none;
  background: transparent;
  color: #8c4a1f;
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
}

.step-button:hover {
  background: #f5ede2;
}

.step-button.primary {
  background: #d35400;
  color: #fff;
}

.step-button.primary:hover {
  background: #e06a1b;
}

.step-quantity {
  min-width: 22px;
  text-align: center;
  font-size: 13px;
  font-weight: 600;
  color: #5f3a1c;
}

/* ---- 右侧临时购物车：固定宽 360px，内容区独立滚动 ---- */
.cart-panel {
  display: flex;
  flex-direction: column;
  max-height: calc(100vh - 150px);
  background: #fff;
  border: 1px solid #f0e3d0;
  border-radius: 16px;
  padding: 18px;
  position: sticky;
  top: 12px;
  box-shadow: 0 8px 24px rgba(91, 57, 31, 0.08);
  transition: transform 0.18s ease;
}

.cart-panel.bump {
  transform: scale(1.02);
}

.cart-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 17px;
  font-weight: 700;
  color: #5f3a1c;
  margin-bottom: 12px;
}

.cart-empty {
  padding: 20px 0;
}

.cart-list {
  min-height: 0;
  max-height: none;
  overflow-y: auto;
  padding-right: 4px;
}

.cart-item {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 11px 0;
  border-bottom: 1px dashed #f0e3d0;
}

.cart-item-main {
  flex: 1;
  min-width: 0;
}

.cart-item-name {
  font-size: 15px;
  font-weight: 600;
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
  min-height: 42px;
  font-weight: 600;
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

/* 中等桌面保留两列主体，但菜单改为三列。 */
@media (max-width: 1500px) {
  .dish-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

/* ---- 窄窗口适配 ---- */
@media (max-width: 1100px) {
  /* 整体变单列：主内容在上，购物车落到下方（DOM 顺序即显示顺序） */
  .ordering-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .cart-panel {
    width: 100%;
    max-height: none;
    position: static;
  }

  /* 竖向分类变横向滚动条，节省纵向空间 */
  .menu-area {
    display: flex;
    flex-direction: column;
  }

  .category-side {
    width: 100%;
    flex-direction: row;
    overflow-x: auto;
    position: static;
  }

  .category-item {
    flex-shrink: 0;
    padding: 8px 14px;
  }
}

@media (max-width: 900px) {
  .dish-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .ordering-header {
    align-items: stretch;
    padding: 16px;
  }

  .table-select-bar,
  .search-input {
    width: 100%;
    min-width: 0;
  }

  .dish-grid {
    gap: 12px;
  }

  .dish-body {
    padding: 10px 11px 12px;
  }

  .dish-price {
    font-size: 18px;
  }

  .add-button {
    min-width: 60px;
    padding: 7px 14px;
  }
}

@media (max-width: 520px) {
  .dish-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
