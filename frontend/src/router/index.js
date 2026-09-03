import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '../layouts/MainLayout.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
    },
    {
      path: '/',
      component: MainLayout,
      redirect: '/login',
      children: [
        {
          path: 'dashboard',
          name: 'dashboard',
          component: () => import('../views/DashboardView.vue'),
        },
        {
          path: 'cashier',
          name: 'cashier',
          component: () => import('../views/CashierView.vue'),
        },
        {
          path: 'dishes',
          name: 'dishes',
          component: () => import('../views/DishManagementView.vue'),
        },
        {
          // 第 4 天新增：历史订单查询与只读详情
          path: 'orders',
          name: 'orders',
          component: () => import('../views/OrderHistoryView.vue'),
        },
        {
          // 第 4 天新增：收入账目、日结、经营报表
          path: 'business',
          name: 'business',
          component: () => import('../views/BusinessView.vue'),
        },
      ],
    },
  ],
})

export default router
