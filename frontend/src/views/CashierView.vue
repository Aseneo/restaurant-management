<script setup>
// 收银台容器（追加开发重构）：按业务阶段拆分为两个页签。
//   顾客点餐 —— 收银员展示给顾客选菜；确认前只有临时购物车，
//               点“提交下单（待支付）”才通过 POST /orders/submit 创建 OPEN 订单；
//   收银结账 —— 待支付订单看板 + 继续加菜 + 优惠结账，订单操作全部走真实接口。
// 两个阶段职责分开：选菜阶段不再“先开台”，付款阶段不再混入选菜流程。
import { ref, watch } from 'vue'
import OrderingPanel from './cashier/OrderingPanel.vue'
import CheckoutPanel from './cashier/CheckoutPanel.vue'

const activeTab = ref('ordering')
const checkoutPanelRef = ref(null)

// 顾客点餐页提交成功：切到收银结账页签（面板会在切换时刷新看板）
function handleOrderSubmitted() {
  activeTab.value = 'checkout'
}

// 顾客点了“已有待支付订单”的就餐中餐桌：直接切到收银结账页签
function handleGoCheckout() {
  activeTab.value = 'checkout'
}

// 每次切到收银结账页签都刷新看板，保证看到最新订单
watch(activeTab, (tab) => {
  if (tab === 'checkout') {
    checkoutPanelRef.value?.refresh()
  }
})
</script>

<template>
  <div class="cashier-shell">
    <el-tabs v-model="activeTab" class="cashier-tabs">
      <el-tab-pane label="顾客点餐" name="ordering">
        <OrderingPanel @order-submitted="handleOrderSubmitted" @go-checkout="handleGoCheckout" />
      </el-tab-pane>
      <el-tab-pane label="收银结账" name="checkout" lazy>
        <CheckoutPanel ref="checkoutPanelRef" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.cashier-shell {
  width: min(100%, 1560px);
  margin: 0 auto;
}

.cashier-tabs :deep(.el-tabs__header) {
  margin-bottom: 18px;
}

.cashier-tabs :deep(.el-tabs__item) {
  height: 46px;
  padding: 0 22px;
  font-size: 16px;
  font-weight: 600;
}

.cashier-tabs :deep(.el-tabs__item.is-active) {
  color: #c84c0c;
}

.cashier-tabs :deep(.el-tabs__active-bar) {
  height: 3px;
  background: #d85a13;
}
</style>
