<script setup>
// 账号管理页（最终收尾新增，仅 ADMIN 可见）。
// 功能：账号列表查询、创建账号、编辑账号（显示名/角色/启用状态）、
//       启停账号（二次确认）、重置密码（输入确认 + 提交前二次确认）。
// 规则（docs/前端最终收尾文档第 7 节）：
//   - 用户名创建后不可修改（编辑弹窗中只读展示）；
//   - 不提供删除账号功能（合同明确不做）；
//   - 自我停用/降级、最后管理员保护等由后端校验，前端直接展示后端 message；
//   - 列表没有也不会有密码字段——前端不得读取或展示密码哈希。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createUser, listUsers, resetUserPassword, updateUser } from '../api/users'
import { getCurrentUser } from '../auth/session'

const user = getCurrentUser()

// ---- 角色与状态的展示翻译（枚举值是接口合同，仅展示层翻译）----
const ROLE_LABELS = { ADMIN: '管理员', CASHIER: '收银员' }

function roleLabel(role) {
  return ROLE_LABELS[role] || role
}

// ---- 账号列表 ----
const userList = ref([])
const listLoading = ref(false)
const listError = ref('')

async function loadUsers() {
  listLoading.value = true
  listError.value = ''
  try {
    userList.value = await listUsers()
  } catch (error) {
    userList.value = []
    listError.value = error.message
    ElMessage.error(error.message)
  } finally {
    listLoading.value = false
  }
}

// ---- 正在操作的账号 id（精确禁用对应行按钮，防止连点和误操作他行）----
const operatingId = ref(null)

// 是否为“自己”这一行：前端提前禁用自我启停/降级/重置入口，
// 后端仍有最终校验（最后管理员保护等），错误 message 会原样展示
const selfUserId = computed(() => user.value?.id)

function isSelf(row) {
  return row.id === selfUserId.value
}

// ---- 新建账号 ----
const createDialogVisible = ref(false)
const createSubmitting = ref(false)
const createFormRef = ref(null)
const createForm = reactive({
  username: '',
  displayName: '',
  role: 'CASHIER',
  password: '',
})

const createRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{3,20}$/, message: '用户名为 3-20 位字母、数字或下划线', trigger: 'blur' },
  ],
  displayName: [{ required: true, message: '请输入显示名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, message: '初始密码至少 6 位', trigger: 'blur' },
  ],
}

function openCreateDialog() {
  createForm.username = ''
  createForm.displayName = ''
  createForm.role = 'CASHIER'
  createForm.password = ''
  createDialogVisible.value = true
}

/** 提交创建：成功后关闭弹窗、提示并重新拉取列表 */
async function handleCreate() {
  const valid = await createFormRef.value.validate().catch(() => false)
  if (!valid) return

  createSubmitting.value = true
  try {
    await createUser({
      username: createForm.username.trim(),
      displayName: createForm.displayName.trim(),
      role: createForm.role,
      password: createForm.password,
    })
    ElMessage.success(`账号「${createForm.username.trim()}」创建成功`)
    createDialogVisible.value = false
    await loadUsers()
  } catch (error) {
    // 用户名重复等错误展示后端 message，保留弹窗和输入
    ElMessage.error(error.message)
  } finally {
    createSubmitting.value = false
  }
}

// ---- 编辑账号（用户名只读，只允许改显示名/角色/启用状态）----
const editDialogVisible = ref(false)
const editSubmitting = ref(false)
const editFormRef = ref(null)
const editForm = reactive({
  id: null,
  username: '', // 只读展示
  displayName: '',
  role: 'CASHIER',
  enabled: true,
})

const editRules = {
  displayName: [{ required: true, message: '请输入显示名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
}

function openEditDialog(row) {
  editForm.id = row.id
  editForm.username = row.username
  editForm.displayName = row.displayName
  editForm.role = row.role
  editForm.enabled = row.enabled
  editDialogVisible.value = true
}

async function handleEditSave() {
  const valid = await editFormRef.value.validate().catch(() => false)
  if (!valid) return

  editSubmitting.value = true
  try {
    // 只发送允许修改的三个字段；用户名不发送（后端也不接受修改）
    await updateUser(editForm.id, {
      displayName: editForm.displayName.trim(),
      role: editForm.role,
      enabled: editForm.enabled,
    })
    ElMessage.success('账号已更新')
    editDialogVisible.value = false
    await loadUsers()
  } catch (error) {
    // 自我降级等保护性错误展示后端 message
    ElMessage.error(error.message)
  } finally {
    editSubmitting.value = false
  }
}

// ---- 启用 / 停用（表格行的快捷开关，二次确认后提交）----
/**
 * 点击“启用/停用”：确认后调用编辑接口，只变更 enabled 字段。
 * 成功后重新拉取列表；被停用账号的下一次操作会收到 401 自动回登录页。
 */
async function handleToggleEnabled(row) {
  const action = row.enabled ? '停用' : '启用'
  const confirmed = await ElMessageBox.confirm(
    `确认${action}账号「${row.username}」吗？${row.enabled ? '停用后该账号将无法登录。' : ''}`,
    `${action}账号确认`,
    { confirmButtonText: action, cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)
  if (!confirmed) return

  operatingId.value = row.id
  try {
    await updateUser(row.id, {
      displayName: row.displayName,
      role: row.role,
      enabled: !row.enabled,
    })
    ElMessage.success(`账号「${row.username}」已${action}`)
    await loadUsers()
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    operatingId.value = null
  }
}

// ---- 重置密码（输入 + 确认新密码，提交前再二次确认）----
const resetDialogVisible = ref(false)
const resetSubmitting = ref(false)
const resetFormRef = ref(null)
const resetForm = reactive({
  id: null,
  username: '',
  newPassword: '',
  confirmPassword: '',
})

const resetRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, message: '新密码至少 6 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== resetForm.newPassword) {
          callback(new Error('两次输入的新密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}

function openResetDialog(row) {
  resetForm.id = row.id
  resetForm.username = row.username
  resetForm.newPassword = ''
  resetForm.confirmPassword = ''
  resetDialogVisible.value = true
}

/**
 * 提交重置密码：表单校验 → 弹出“不可撤销”的最终确认 → 调接口。
 * 两道确认都通过才真正提交，防止误操作。
 */
async function handleResetPassword() {
  const valid = await resetFormRef.value.validate().catch(() => false)
  if (!valid) return

  const confirmed = await ElMessageBox.confirm(
    `确认把账号「${resetForm.username}」的密码重置为刚输入的新密码吗？该操作不可撤销。`,
    '重置密码最终确认',
    { confirmButtonText: '确认重置', cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)
  if (!confirmed) return

  resetSubmitting.value = true
  try {
    await resetUserPassword(resetForm.id, resetForm.newPassword)
    ElMessage.success(`账号「${resetForm.username}」密码已重置`)
    resetDialogVisible.value = false
  } catch (error) {
    ElMessage.error(error.message)
  } finally {
    resetSubmitting.value = false
  }
}

onMounted(() => {
  loadUsers()
})
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="card-header">
        <span class="card-title">账号管理</span>
        <el-button type="primary" @click="openCreateDialog">新建账号</el-button>
      </div>
    </template>

    <div v-if="listLoading" v-loading="true" class="loading-block" />
    <el-alert v-else-if="listError" :title="listError" type="error" :closable="false" show-icon>
      <el-button size="small" type="primary" @click="loadUsers">重新加载</el-button>
    </el-alert>
    <el-empty v-else-if="userList.length === 0" description="还没有任何账号" :image-size="80" />

    <el-table v-else :data="userList" border stripe>
      <el-table-column prop="username" label="用户名" min-width="120" />
      <el-table-column prop="displayName" label="显示名" min-width="120" />
      <el-table-column label="角色" width="100">
        <template #default="{ row }">
          <el-tag :type="row.role === 'ADMIN' ? 'danger' : 'info'">{{ roleLabel(row.role) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'warning'">{{ row.enabled ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" min-width="160" />
      <el-table-column prop="updatedAt" label="更新时间" min-width="160" />
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" text @click="openEditDialog(row)">编辑</el-button>
          <!-- 自己这一行不允许自我停用/降级/重置；后端也有最终保护 -->
          <el-button
            size="small"
            :type="row.enabled ? 'warning' : 'success'"
            text
            :disabled="isSelf(row) || operatingId !== null"
            :loading="operatingId === row.id"
            @click="handleToggleEnabled(row)"
          >
            {{ row.enabled ? '停用' : '启用' }}
          </el-button>
          <el-button
            size="small"
            type="danger"
            text
            :disabled="operatingId !== null"
            @click="openResetDialog(row)"
          >
            重置密码
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <!-- 新建账号弹窗 -->
  <el-dialog v-model="createDialogVisible" title="新建账号" width="440px">
    <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="90px">
      <el-form-item label="用户名" prop="username">
        <el-input v-model="createForm.username" placeholder="3-20 位字母、数字或下划线" />
      </el-form-item>
      <el-form-item label="显示名" prop="displayName">
        <el-input v-model="createForm.displayName" placeholder="例如：张三" />
      </el-form-item>
      <el-form-item label="角色" prop="role">
        <el-radio-group v-model="createForm.role">
          <el-radio value="CASHIER">收银员</el-radio>
          <el-radio value="ADMIN">管理员</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="初始密码" prop="password">
        <el-input v-model="createForm.password" type="password" show-password placeholder="至少 6 位" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="createDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="createSubmitting" :disabled="createSubmitting" @click="handleCreate">
        创建
      </el-button>
    </template>
  </el-dialog>

  <!-- 编辑账号弹窗：用户名只读 -->
  <el-dialog v-model="editDialogVisible" title="编辑账号" width="440px">
    <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-width="90px">
      <el-form-item label="用户名">
        <!-- 用户名创建后不可修改，仅展示 -->
        <el-input :model-value="editForm.username" disabled />
      </el-form-item>
      <el-form-item label="显示名" prop="displayName">
        <el-input v-model="editForm.displayName" />
      </el-form-item>
      <el-form-item label="角色" prop="role">
        <el-radio-group v-model="editForm.role" :disabled="isSelf({ id: editForm.id })">
          <el-radio value="CASHIER">收银员</el-radio>
          <el-radio value="ADMIN">管理员</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="启用状态">
        <el-switch v-model="editForm.enabled" :disabled="isSelf({ id: editForm.id })" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="editDialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="editSubmitting" :disabled="editSubmitting" @click="handleEditSave">
        保存
      </el-button>
    </template>
  </el-dialog>

  <!-- 重置密码弹窗：提交前还有一道最终确认 -->
  <el-dialog v-model="resetDialogVisible" :title="`重置密码 — ${resetForm.username}`" width="440px">
    <el-form ref="resetFormRef" :model="resetForm" :rules="resetRules" label-width="90px">
      <el-form-item label="新密码" prop="newPassword">
        <el-input v-model="resetForm.newPassword" type="password" show-password placeholder="至少 6 位" />
      </el-form-item>
      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input v-model="resetForm.confirmPassword" type="password" show-password />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="resetDialogVisible = false">取消</el-button>
      <el-button type="danger" :loading="resetSubmitting" :disabled="resetSubmitting" @click="handleResetPassword">
        重置密码
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-weight: 600;
}

.loading-block {
  height: 240px;
}
</style>
