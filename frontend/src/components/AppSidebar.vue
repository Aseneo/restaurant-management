<script setup>
defineProps({
  activePath: {
    type: String,
    required: true,
  },
})

const menuItems = [
  { path: '/dashboard', label: '首页', icon: 'Odometer' },
  { path: '/cashier', label: '收银点单', icon: 'Dish' },
  { path: '/dishes', label: '菜品管理', icon: 'Food' },
  // 第 4 天新增的两个查询类菜单
  { path: '/orders', label: '订单记录', icon: 'Tickets' },
  { path: '/business', label: '经营管理', icon: 'TrendCharts' },
]
</script>

<template>
  <div class="sidebar">
    <div class="sidebar-logo">餐厅管理系统</div>
    <el-menu
      :default-active="activePath"
      router
      background-color="#1f2d3d"
      text-color="#bfcbd9"
      active-text-color="#409eff"
      class="sidebar-menu"
    >
      <el-menu-item v-for="item in menuItems" :key="item.path" :index="item.path">
        <el-icon><component :is="item.icon" /></el-icon>
        <span>{{ item.label }}</span>
      </el-menu-item>
    </el-menu>
  </div>
</template>

<style scoped>
.sidebar {
  display: flex;
  flex-direction: column;
  height: 100%;
}

.sidebar-logo {
  height: 60px;
  line-height: 60px;
  text-align: center;
  color: #fff;
  font-weight: 600;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.sidebar-menu {
  border-right: none;
}
</style>
