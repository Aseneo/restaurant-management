<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  dishCategories,
  diningTables,
  dishes,
  formatAmount,
} from '../mock/restaurantData'

// ---- 餐桌选择 ----
const selectedTable = ref(null)

function selectTable(table) {
  if (table.status === 'DINING') {
    ElMessage.info(`餐桌 ${table.tableNo} 正在就餐中，请选择空闲餐桌`)
    return
  }
  selectedTable.value = table
}

// ---- 菜品筛选 ----
const activeCategoryId = ref(0)

const filteredDishes = computed(() => {
  if (activeCategoryId.value === 0) return dishes
  return dishes.filter((dish) => dish.categoryId === activeCategoryId.value)
})

// ---- 购物车 ----
const cartItems = ref([])

function addToCart(dish) {
  if (dish.status !== 'ON_SALE') {
    ElMessage.warning(`「${dish.name}」已停售，不能加入订单`)
    return
  }
  const existing = cartItems.value.find((item) => item.id === dish.id)
  if (existing) {
    existing.quantity += 1
  } else {
    cartItems.value.push({ ...dish, quantity: 1 })
  }
}

function increase(item) {
  item.quantity += 1
}

function decrease(item) {
  item.quantity -= 1
  if (item.quantity <= 0) {
    removeItem(item)
  }
}

function removeItem(item) {
  cartItems.value = cartItems.value.filter((cartItem) => cartItem.id !== item.id)
}

const totalCount = computed(() =>
  cartItems.value.reduce((sum, item) => sum + item.quantity, 0),
)

const totalPrice = computed(() =>
  cartItems.value.reduce((sum, item) => sum + item.price * item.quantity, 0),
)

// ---- 模拟结账 ----
const checkoutButtonDisabled = computed(
  () => !selectedTable.value || cartItems.value.length === 0,
)

async function handleCheckout() {
  if (checkoutButtonDisabled.value) {
    ElMessage.warning('请先选择空闲餐桌并至少加入一道菜品')
    return
  }
  const confirmed = await ElMessageBox.confirm(
    `餐桌 ${selectedTable.value.tableNo}，共 ${totalCount.value} 件菜品，应收 ￥${formatAmount(totalPrice.value)}。确认使用模拟支付结账？`,
    '模拟结账确认',
    { confirmButtonText: '模拟支付', cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)

  if (confirmed) {
    // 第 1 天仅弹窗确认，不创建任何支付数据，不跳转真实支付
    ElMessage.success('模拟结账成功（未生成真实支付数据）')
  }
}
</script>

<template>
  <div class="cashier">
    <!-- 左侧：餐桌 + 菜品 -->
    <div class="cashier-left">
      <el-card shadow="never" class="section-card">
        <template #header><span class="card-title">选择餐桌</span></template>
        <div class="table-list">
          <div
            v-for="table in diningTables"
            :key="table.id"
            class="table-card"
            :class="{
              idle: table.status === 'IDLE',
              dining: table.status === 'DINING',
              selected: selectedTable && selectedTable.id === table.id,
            }"
            @click="selectTable(table)"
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
            v-for="category in dishCategories"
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
            <div class="dish-price">￥{{ formatAmount(dish.price) }}</div>
            <el-button
              type="primary"
              size="small"
              :disabled="dish.status !== 'ON_SALE'"
              @click="addToCart(dish)"
            >
              {{ dish.status === 'ON_SALE' ? '加入' : '已停售' }}
            </el-button>
          </div>
        </div>
      </el-card>
    </div>

    <!-- 右侧：购物车 -->
    <el-card shadow="never" class="cart-card">
      <template #header>
        <span class="card-title">
          订单明细
          <el-tag v-if="selectedTable" type="primary" size="small" class="cart-table-tag">
            {{ selectedTable.tableNo }}
          </el-tag>
        </span>
      </template>

      <el-empty v-if="cartItems.length === 0" description="尚未添加菜品" :image-size="80" />

      <div v-else class="cart-list">
        <div v-for="item in cartItems" :key="item.id" class="cart-item">
          <div class="cart-item-info">
            <div class="cart-item-name">{{ item.name }}</div>
            <div class="cart-item-price">￥{{ formatAmount(item.price) }} / 份</div>
          </div>
          <div class="cart-item-ops">
            <el-button size="small" circle @click="decrease(item)">-</el-button>
            <span class="cart-item-quantity">{{ item.quantity }}</span>
            <el-button size="small" circle @click="increase(item)">+</el-button>
          </div>
          <div class="cart-item-subtotal">
            ￥{{ formatAmount(item.price * item.quantity) }}
          </div>
          <el-button size="small" type="danger" text @click="removeItem(item)">删除</el-button>
        </div>
      </div>

      <div class="cart-footer">
        <div class="cart-summary">
          <span>共 <b>{{ totalCount }}</b> 件</span>
          <span>合计：<b class="cart-total">￥{{ formatAmount(totalPrice) }}</b></span>
        </div>
        <el-button type="success" class="checkout-button" :disabled="checkoutButtonDisabled" @click="handleCheckout">
          模拟结账
        </el-button>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.cashier {
  display: flex;
  gap: 16px;
  align-items: flex-start;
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

.table-list {
  display: flex;
  gap: 12px;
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
  opacity: 0.75;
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
  width: 380px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
}

.cart-table-tag {
  margin-left: 8px;
}

.cart-list {
  max-height: 420px;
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
</style>
