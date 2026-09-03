<script setup>
// 主布局（最终收尾改造）：顶栏显示真实登录用户，提供修改密码和退出登录。
// 用户信息来自 src/auth/session.js 的内存状态（登录或刷新时由 /auth/me 恢复）。
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppSidebar from '../components/AppSidebar.vue'
import { changeMyPassword, getCurrentUser, logout } from '../auth/session'

const router = useRouter()
const route = useRoute()

// 当前用户（响应式）；守卫保证进入本布局时一定已登录
const user = getCurrentUser()
// 角色中文显示：合同里只有 ADMIN / CASHIER 两种
const roleLabel = computed(() =>
  user.value?.role === 'ADMIN' ? '管理员' : user.value?.role === 'CASHIER' ? '收银员' : user.value?.role,
)

// ---- 退出登录 ----
const loggingOut = ref(false)

/** 点击退出：二次确认后销毁会话并回登录页 */
async function handleLogout() {
  const confirmed = await ElMessageBox.confirm('确认退出登录吗？', '退出确认', {
    confirmButtonText: '退出',
    cancelButtonText: '取消',
    type: 'warning',
  }).catch(() => null)
  if (!confirmed) return

  loggingOut.value = true
  try {
    await logout()
    ElMessage.success('已退出登录')
    router.push('/login')
  } catch (error) {
    // 退出接口失败也提示（本地状态已由 session.logout 清空）
    ElMessage.error(error.message)
  } finally {
    loggingOut.value = false
  }
}

// ---- 修改本人密码 ----
const passwordDialogVisible = ref(false)
const passwordSubmitting = ref(false)
const passwordFormRef = ref(null)
const passwordForm = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})

// 校验规则：三项必填，新密码至少 6 位，确认密码必须与新密码一致
const passwordRules = {
  currentPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '新密码至少 6 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== passwordForm.newPassword) {
          callback(new Error('两次输入的新密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}

function openPasswordDialog() {
  // 每次打开都清空上一次的输入
  passwordForm.currentPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordDialogVisible.value = true
}

/**
 * 提交修改密码：校验通过后调用真实接口；成功后旧会话失效，
 * 清空状态并回到登录页要求重新登录（合同要求）。
 */
async function handleChangePassword() {
  const valid = await passwordFormRef.value.validate().catch(() => false)
  if (!valid) return

  passwordSubmitting.value = true
  try {
    await changeMyPassword(passwordForm.currentPassword, passwordForm.newPassword)
    ElMessage.success('密码修改成功，请重新登录')
    passwordDialogVisible.value = false
    router.push('/login')
  } catch (error) {
    // 原密码错误等由后端返回 message，在弹窗内提示并保留输入
    ElMessage.error(error.message)
  } finally {
    passwordSubmitting.value = false
  }
}
</script>

<template>
  <el-container class="main-layout">
    <el-aside width="200px" class="layout-aside">
      <AppSidebar :active-path="route.path" />
    </el-aside>
    <el-container>
      <el-header class="layout-header">
        <span class="system-title">餐厅菜品销售与账目信息管理系统</span>
        <div class="header-actions">
          <span class="current-user">{{ user?.displayName }}（{{ roleLabel }}）</span>
          <el-button size="small" text type="primary" @click="openPasswordDialog">修改密码</el-button>
          <el-button size="small" text type="danger" :loading="loggingOut" @click="handleLogout">
            退出登录
          </el-button>
        </div>
      </el-header>
      <el-main class="layout-main">
        <RouterView />
      </el-main>
    </el-container>
  </el-container>

  <!-- 修改本人密码弹窗：成功后回登录页 -->
  <el-dialog v-model="passwordDialogVisible" title="修改密码" width="420px">
    <el-form
      ref="passwordFormRef"
      :model="passwordForm"
      :rules="passwordRules"
      label-width="90px"
    >
      <el-form-item label="原密码" prop="currentPassword">
        <el-input v-model="passwordForm.currentPassword" type="password" show-password />
      </el-form-item>
      <el-form-item label="新密码" prop="newPassword">
        <el-input v-model="passwordForm.newPassword" type="password" show-password />
      </el-form-item>
      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input v-model="passwordForm.confirmPassword" type="password" show-password />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="passwordDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="passwordSubmitting" :disabled="passwordSubmitting" @click="handleChangePassword">
        确认修改
      </el-button>
    </template>
  </el-dialog>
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

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.current-user {
  font-size: 14px;
  color: #606266;
}

.layout-main {
  background-color: #f5f7fa;
}
</style>
