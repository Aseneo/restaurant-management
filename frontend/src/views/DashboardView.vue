<script setup>
import { dashboardStats } from '../mock/restaurantData'

const statCards = [
  { label: '今日订单数', value: `${dashboardStats.todayOrderCount} 单`, icon: 'Tickets', color: '#409eff' },
  { label: '今日营业额', value: `￥${dashboardStats.todayRevenue.toFixed(2)}`, icon: 'Money', color: '#67c23a' },
  { label: '就餐中餐桌', value: `${dashboardStats.diningTableCount} 桌`, icon: 'Dish', color: '#e6a23c' },
]

const todoItems = [
  '本系统第 1 天使用本地模拟数据，后端接口尚未接入。',
  '今日待办：熟悉收银点单流程，检查菜品与餐桌数据展示。',
  '今日待办：核对菜品管理页的新增与编辑表单字段。',
]
</script>

<template>
  <div class="dashboard">
    <el-row :gutter="16">
      <el-col v-for="card in statCards" :key="card.label" :span="8">
        <el-card class="stat-card" shadow="hover">
          <div class="stat-content">
            <el-icon :size="42" :color="card.color">
              <component :is="card.icon" />
            </el-icon>
            <div>
              <div class="stat-value">{{ card.value }}</div>
              <div class="stat-label">{{ card.label }}</div>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card class="todo-card" shadow="never">
      <template #header>
        <span class="card-title">今日待办</span>
      </template>
      <ul class="todo-list">
        <li v-for="(item, index) in todoItems" :key="index">{{ item }}</li>
      </ul>
    </el-card>
  </div>
</template>

<style scoped>
.stat-card {
  margin-bottom: 16px;
}

.stat-content {
  display: flex;
  align-items: center;
  gap: 16px;
}

.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
}

.stat-label {
  font-size: 13px;
  color: #909399;
  margin-top: 4px;
}

.card-title {
  font-weight: 600;
}

.todo-list {
  margin: 0;
  padding-left: 18px;
  color: #606266;
  line-height: 2;
}
</style>
