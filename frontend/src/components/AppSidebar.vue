<script setup>
// 侧边栏菜单（最终收尾改造）：按当前登录用户的角色显示菜单。
// 权限合同（docs/前端最终收尾文档第 7 节）：
//   ADMIN   → 首页、收银台、菜品管理、订单记录、经营管理、账号管理
//   CASHIER → 首页、收银台、订单记录
// 菜单项通过 roles 字段过滤；真正的权限校验在后端，这里只是不显示无权入口。
import { computed } from 'vue'
import { getCurrentUser } from '../auth/session'

defineProps({
  activePath: {
    type: String,
    required: true,
  },
})

// 全量菜单定义：每个菜单项标注允许的角色
const allMenuItems = [
  { path: '/dashboard', label: '首页', icon: 'Odometer', roles: ['ADMIN', 'CASHIER'] },
  { path: '/cashier', label: '收银台', icon: 'Dish', roles: ['ADMIN', 'CASHIER'] },
  { path: '/dishes', label: '菜品管理', icon: 'Food', roles: ['ADMIN'] },
  // 桌台管理（追加开发新增）：仅管理员可见，收银员菜单不出现且路由守卫拦截
  { path: '/tables', label: '桌台管理', icon: 'Grid', roles: ['ADMIN'] },
  { path: '/orders', label: '订单记录', icon: 'Tickets', roles: ['ADMIN', 'CASHIER'] },
  { path: '/business', label: '经营管理', icon: 'TrendCharts', roles: ['ADMIN'] },
  { path: '/users', label: '账号管理', icon: 'User', roles: ['ADMIN'] },
]

// 按当前用户角色过滤出可见菜单；用户信息由登录守卫保证已加载
const user = getCurrentUser()
const visibleMenuItems = computed(() =>
  allMenuItems.filter((item) => user.value && item.roles.includes(user.value.role)),
)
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
      <el-menu-item v-for="item in visibleMenuItems" :key="item.path" :index="item.path">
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
