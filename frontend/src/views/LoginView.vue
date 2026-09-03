<script setup>
// 登录页（最终收尾改造）：调用后端真实登录接口，不再允许任意账号进入。
// 规则（docs/前端最终收尾文档第 6.1 节）：
//   - 用户名可默认 admin，密码必须为空初始值（绝不自动填充密码）；
//   - 请求期间禁用登录按钮，防止重复提交；
//   - 失败时展示后端可读消息（账号密码错误、账号被停用等）。
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '../auth/session'

const router = useRouter()
const route = useRoute()

const username = ref('admin')
const password = ref('') // 密码初始为空，不得自动填充
const submitting = ref(false) // 登录请求进行中，禁用按钮
const errorMessage = ref('') // 登录失败时在页面显示的原因

/**
 * 点击登录：
 * 1. 会话模块先保证拿到了 CSRF Token（没有会自动先请求 /auth/csrf）；
 * 2. 调真实登录接口，成功后保存用户并重新获取 CSRF Token；
 * 3. 按路由守卫带来的 redirect 跳回原目标页，没有则进首页。
 */
async function handleLogin() {
  if (!username.value.trim() || !password.value) {
    errorMessage.value = '请输入账号和密码'
    return
  }
  submitting.value = true
  errorMessage.value = ''
  try {
    await login(username.value.trim(), password.value)
    ElMessage.success('登录成功')
    // 回到登录前想访问的页面（路由守卫会带上 redirect 参数）
    const redirect = route.query.redirect
    router.push(typeof redirect === 'string' && redirect.startsWith('/') ? redirect : '/dashboard')
  } catch (error) {
    // 账号密码错误、账号停用、后端不可用等，都直接展示后端/工具给出的 message
    errorMessage.value = error.message
    // 登录失败后清空密码，避免下一人直接沿用上一人的输入
    password.value = ''
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <el-card class="login-card">
      <h2 class="login-title">餐厅菜品销售与账目信息管理系统</h2>
      <p class="login-tip">请使用管理员分配的账号登录</p>
      <el-alert
        v-if="errorMessage"
        :title="errorMessage"
        type="error"
        :closable="false"
        show-icon
        class="login-error"
      />
      <el-form label-width="60px" @submit.prevent="handleLogin">
        <el-form-item label="账号">
          <el-input v-model="username" placeholder="请输入账号" :disabled="submitting" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="password"
            type="password"
            placeholder="请输入密码"
            show-password
            :disabled="submitting"
          />
        </el-form-item>
        <el-form-item>
          <el-button
            type="primary"
            class="login-button"
            :loading="submitting"
            :disabled="submitting"
            native-type="submit"
          >
            登 录
          </el-button>
        </el-form-item>
      </el-form>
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

.login-error {
  margin-bottom: 16px;
}

.login-button {
  width: 100%;
}
</style>
