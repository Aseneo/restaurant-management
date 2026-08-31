<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

const router = useRouter()
const username = ref('admin')
const password = ref('demo123456')

function handleLogin() {
  // 第 1 天仅模拟登录，不做真实校验和鉴权
  ElMessage.success('登录成功，欢迎进入演示系统')
  router.push('/dashboard')
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <h2 class="login-title">餐厅菜品销售与账目信息管理系统</h2>
      <p class="login-tip">演示账号已自动填入，直接点击登录即可</p>
      <el-form label-width="60px" @submit.prevent>
        <el-form-item label="账号">
          <el-input v-model="username" placeholder="请输入账号" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="password"
            type="password"
            placeholder="请输入密码"
            show-password
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" class="login-button" @click="handleLogin">
            登 录
          </el-button>
        </el-form-item>
      </el-form>
      <p class="login-note">第 1 天使用模拟数据，后端接口尚未接入</p>
    </el-card>
  </div>
</template>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100vh;
  background: linear-gradient(135deg, #f5f7fa 0%, #dfe9f3 100%);
}

.login-card {
  width: 400px;
  padding: 12px 8px;
}

.login-title {
  text-align: center;
  margin: 0 0 8px;
  font-size: 20px;
  color: #303133;
}

.login-tip {
  text-align: center;
  color: #909399;
  font-size: 13px;
  margin-bottom: 20px;
}

.login-button {
  width: 100%;
}

.login-note {
  text-align: center;
  color: #c0c4cc;
  font-size: 12px;
  margin: 0;
}
</style>
