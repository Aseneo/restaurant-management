import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'
import { initSession } from '../auth/session'

// 路由表（最终收尾改造）：
//   meta.requiresAuth —— 业务页面都需要登录后才能访问；
//   meta.roles —— 允许访问的角色列表（ADMIN / CASHIER）。
// 权限的真正校验在后端（403 强制拦截），前端的菜单隐藏和路由守卫只是改善体验。
const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
  },
  {
    path: '/',
    component: MainLayout,
    // 根路径改为进入首页（未登录时由守卫转去登录页）
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/DashboardView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN', 'CASHIER'] },
      },
      {
        path: 'cashier',
        name: 'cashier',
        component: () => import('../views/CashierView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN', 'CASHIER'] },
      },
      {
        path: 'dishes',
        name: 'dishes',
        component: () => import('../views/DishManagementView.vue'),
        // 菜品维护仅管理员可用
        meta: { requiresAuth: true, roles: ['ADMIN'] },
      },
      {
        // 历史订单查询与只读详情
        path: 'orders',
        name: 'orders',
        component: () => import('../views/OrderHistoryView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN', 'CASHIER'] },
      },
      {
        // 收入账目、日结、经营报表，仅管理员可用
        path: 'business',
        name: 'business',
        component: () => import('../views/BusinessView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN'] },
      },
      {
        // 管理员桌台管理（追加开发新增）：区域分组、新增/编辑/启停，仅管理员可用
        path: 'tables',
        name: 'tables',
        component: () => import('../views/TableManagementView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN'] },
      },
      {
        // 管理员账号管理（最终收尾新增）
        path: 'users',
        name: 'users',
        component: () => import('../views/UserManagementView.vue'),
        meta: { requiresAuth: true, roles: ['ADMIN'] },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

// 全局路由守卫：登录恢复 + 角色拦截（docs/前端最终收尾文档第 6.2 节）
router.beforeEach(async (to) => {
  // 登录页：已经登录的用户直接进入首页，避免重复登录
  if (to.name === 'login') {
    try {
      await initSession()
      return { name: 'dashboard' }
    } catch {
      // 未登录或后端不可用：正常展示登录页
      return true
    }
  }

  if (!to.meta.requiresAuth) {
    return true
  }

  // 先恢复会话（/auth/me 只会有一个进行中的请求，见 session.js）
  let user
  try {
    user = await initSession()
  } catch {
    // 恢复失败（未登录或后端不可用）：回登录页并记住来路，登录成功后跳回
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  if (!user) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  // 角色拦截：CASHIER 手工输入管理员地址时跳回自己可访问的首页
  const roles = to.meta.roles
  if (roles && roles.length > 0 && !roles.includes(user.role)) {
    return { name: 'dashboard' }
  }

  return true
})

export default router
