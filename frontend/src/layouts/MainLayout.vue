<script setup>
import { useRoute } from 'vue-router'
import AppSidebar from '../components/AppSidebar.vue'

const route = useRoute()
</script>

<template>
  <el-container class="main-layout">
    <el-aside width="200px" class="layout-aside">
      <AppSidebar :active-path="route.path" />
    </el-aside>
    <el-container>
      <el-header class="layout-header">
        <span class="system-title">餐厅菜品销售与账目信息管理系统</span>
        <span class="current-user">演示管理员</span>
      </el-header>
      <el-main class="layout-main">
        <RouterView />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.main-layout {
  height: 100vh;
}

.layout-aside {
  background-color: #1f2d3d;
}

.layout-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #e4e7ed;
  background-color: #fff;
}

.system-title {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.current-user {
  font-size: 14px;
  color: #606266;
}

.layout-main {
  background-color: #f5f7fa;
}
</style>
