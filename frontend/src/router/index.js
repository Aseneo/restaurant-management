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
      ],
    },
  ],
})

export default router
