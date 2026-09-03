<script setup>
// 桌台管理页（追加开发新增）：仅管理员可见，路由 meta.roles=['ADMIN'] 拦截收银员。
// 职责：查看全部餐桌（含停用）、按区域筛选、新增餐桌、编辑桌号/容量/区域、启用/停用。
// 明确不做：删除餐桌（文档第 10 节要求“不增加删除按钮”，避免历史订单引用悬空）。
//
// 数据原则：列表永远是后端返回值；启停/保存成功后整体重新拉取列表，
// 绝不用 splice 修改本地数组伪装成功；失败展示后端 message。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createTable, getTables, updateTable } from '../api/basicData'

// ---- 列表数据（全部来自后端，含停用餐桌）----
const tableList = ref([])
const listLoading = ref(false)
const listError = ref('')

/** 从后端加载餐桌列表；includeDisabled=true 才能看到停用的桌台 */
async function loadTables() {
  listLoading.value = true
  listError.value = ''
  try {
    tableList.value = await getTables({ includeDisabled: true })
  } catch (error) {
    tableList.value = []
    listError.value = error.message
    ElMessage.error(error.message)
  } finally {
    listLoading.value = false
  }
}

// ---- 区域筛选 ----
// areaFilter 为空字符串表示“全部区域”；选项由当前列表动态归纳，不自造区域名
const areaFilter = ref('')

const areaOptions = computed(() =>
  [...new Set(tableList.value.map((table) => table.area || '未分区'))].sort(),
)

// 过滤只影响展示，不发新请求（数据量小，一次拉全量后本地过滤即可）
const filteredTables = computed(() =>
  areaFilter.value
    ? tableList.value.filter((table) => (table.area || '未分区') === areaFilter.value)
    : tableList.value,
)

// 状态文案：status 是后端的 IDLE / DINING，不参与任何前端计算
function statusLabel(status) {
  return status === 'DINING' ? '就餐中' : '空闲'
}

// =====================================================================
// 新增 / 编辑弹窗（共用一个表单；editingTableId 为 null 表示新增）
// =====================================================================
const dialogVisible = ref(false)
const editingTableId = ref(null)
const saveLoading = ref(false)
// 被编辑桌台当前的启用状态：PUT 合同要求编辑时必须回传 enabled，
// 否则后端可能把已停用的桌台意外重新启用（后端验收第 5 条）
const editingEnabled = ref(true)

// 表单字段与接口合同一致：tableNo / capacity / area。
// enabled 不放进新增表单——新桌默认由后端设为启用；编辑弹窗里也不改它，
// 启停走列表上的独立开关（有二次确认），职责分开不易误操作。
const emptyForm = {
  tableNo: '',
  capacity: 4,
  area: '',
}

const tableForm = reactive({ ...emptyForm })

const dialogTitle = computed(() =>
  editingTableId.value === null ? '新增餐桌' : `编辑餐桌：${tableForm.tableNo}`,
)

function openCreateDialog() {
  editingTableId.value = null
  Object.assign(tableForm, emptyForm)
  dialogVisible.value = true
}

function openEditDialog(table) {
  editingTableId.value = table.id
  // 记住当前启用状态，保存时原样回传给 PUT 接口
  editingEnabled.value = table.enabled === true
  Object.assign(tableForm, {
    tableNo: table.tableNo,
    capacity: table.capacity,
    area: table.area || '',
  })
  dialogVisible.value = true
}

/** 保存（新增或编辑）：前端先做基本校验，通过后调用 POST / PUT */
async function handleSave() {
  if (!tableForm.tableNo.trim()) {
    ElMessage.warning('请输入桌号')
    return
  }
  // 区域为后端合同必填字段，前端先拦截为空提交
  if (!tableForm.area.trim()) {
    ElMessage.warning('请输入区域（必填）')
    return
  }
  // 容量范围由后端合同固定为 1—50
  if (!tableForm.capacity || tableForm.capacity < 1 || tableForm.capacity > 50) {
    ElMessage.warning('容量范围是 1—50')
    return
  }

  saveLoading.value = true
  try {
    // area 必填（上面已校验），不再允许提交空字符串
    const payload = {
      tableNo: tableForm.tableNo.trim(),
      capacity: tableForm.capacity,
      area: tableForm.area.trim(),
    }
    if (editingTableId.value === null) {
      await createTable(payload)
      ElMessage.success('新增餐桌成功')
    } else {
      // 编辑必须回传该桌台当前的 enabled，避免停用中的桌台被意外启用
      await updateTable(editingTableId.value, { ...payload, enabled: editingEnabled.value })
      ElMessage.success('保存成功')
    }
    dialogVisible.value = false
    // 重新拉取列表，保证看到的是数据库里的最新状态
    await loadTables()
  } catch (error) {
    // 桌号重复等业务错误展示后端 message；保留弹窗让用户修改后重试
    ElMessage.error(error.message)
  } finally {
    saveLoading.value = false
  }
}

// =====================================================================
// 启用 / 停用
// =====================================================================
// 正在切换状态的餐桌 id：只禁用当前行的开关，其他行照常
const togglingTableId = ref(null)

/**
 * 启停流程（文档第 10 节）：
 * 1. 二次确认（停用和启用都确认，防止误碰开关）；
 * 2. 就餐中餐桌不允许停用——开关直接禁用并给出说明；
 * 3. 提交 PUT 时必须带上桌号/容量/区域等完整字段，避免把其他字段清空；
 * 4. 成功后重新拉取列表；失败提示后端 message 并回滚开关显示。
 */
async function handleToggleEnabled(table) {
  const targetEnabled = !table.enabled
  const actionText = targetEnabled ? '启用' : '停用'
  const confirmed = await ElMessageBox.confirm(
    `确认${actionText}餐桌「${table.tableNo}」吗？`,
    `${actionText}餐桌确认`,
    { confirmButtonText: actionText, cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)
  if (!confirmed) {
    // 用户取消：开关在界面上不会变化（element-plus 开关在确认前未提交即无副作用），
    // 但 el-switch 值已变，需要回滚为原值
    table.enabled = !targetEnabled
    return
  }

  togglingTableId.value = table.id
  try {
    // PUT 合同要求完整字段：把当前行的桌号/容量/区域原样带回
    await updateTable(table.id, {
      tableNo: table.tableNo,
      capacity: table.capacity,
      area: table.area || '',
      enabled: targetEnabled,
    })
    ElMessage.success(`已${actionText}餐桌「${table.tableNo}」`)
    await loadTables()
  } catch (error) {
    // 例如停用就餐中桌台被后端拒绝时，展示后端原因并把开关拨回原状态
    ElMessage.error(error.message)
    table.enabled = !targetEnabled
  } finally {
    togglingTableId.value = null
  }
}

// 页面首次打开：加载全量餐桌（含停用）
onMounted(() => {
  loadTables()
})
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="toolbar">
        <span class="card-title">桌台管理</span>
        <div class="toolbar-right">
          <el-select
            v-model="areaFilter"
            placeholder="全部区域"
            clearable
            style="width: 160px"
          >
            <el-option v-for="area in areaOptions" :key="area" :label="area" :value="area" />
          </el-select>
          <el-button type="primary" @click="openCreateDialog">新增餐桌</el-button>
        </div>
      </div>
    </template>

    <!-- 首次加载中 -->
    <div v-if="listLoading" v-loading="true" class="loading-block" />

    <!-- 请求失败：明确展示错误，绝不回退到 Mock 数据 -->
    <el-alert v-else-if="listError" :title="listError" type="error" :closable="false" show-icon>
      <el-button size="small" type="primary" @click="loadTables">重新加载</el-button>
    </el-alert>

    <!-- 空数据提示 -->
    <el-empty v-else-if="filteredTables.length === 0" description="没有符合条件的餐桌" :image-size="80" />

    <el-table v-else :data="filteredTables" border stripe>
      <el-table-column prop="tableNo" label="桌号" width="110" />
      <el-table-column prop="capacity" label="容量（人）" width="110" align="center" />
      <el-table-column label="区域" width="120">
        <template #default="{ row }">{{ row.area || '未分区' }}</template>
      </el-table-column>
      <el-table-column label="当前状态" width="100">
        <template #default="{ row }">
          <!-- DINING / IDLE 来自后端，前端不根据订单推断 -->
          <el-tag :type="row.status === 'DINING' ? 'warning' : 'success'">
            {{ statusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="启用状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'">
            {{ row.enabled ? '已启用' : '已停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="200">
        <template #default="{ row }">
          <el-button size="small" type="primary" text @click="openEditDialog(row)">
            编辑
          </el-button>
          <!--
            启停开关：
            - 就餐中（DINING）桌台禁用停用，tooltip 说明原因（文档第 10 节）；
            - togglingTableId 请求期间禁用当前行开关，防止重复提交。
          -->
          <el-tooltip
            :content="row.status === 'DINING' ? '就餐中，不能停用' : ''"
            :disabled="row.status !== 'DINING'"
            placement="top"
          >
            <span class="switch-wrap">
              <el-switch
                :model-value="row.enabled"
                :disabled="row.status === 'DINING' || togglingTableId !== null"
                active-text="启用"
                inactive-text="停用"
                @change="handleToggleEnabled(row)"
              />
            </span>
          </el-tooltip>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <el-dialog v-model="dialogVisible" :title="dialogTitle" width="400px">
    <el-form label-width="80px">
      <el-form-item label="桌号">
        <el-input v-model="tableForm.tableNo" placeholder="例如：A03" />
      </el-form-item>
      <el-form-item label="容量（人）">
        <!-- 容量范围由后端合同固定为 1—50 -->
        <el-input-number v-model="tableForm.capacity" :min="1" :max="50" />
      </el-form-item>
      <el-form-item label="区域">
        <!-- 区域为后端合同必填字段 -->
        <el-input v-model="tableForm.area" placeholder="必填，例如：大厅 / 包间" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <!-- 请求期间禁用保存按钮，避免重复提交 -->
      <el-button type="primary" :loading="saveLoading" @click="handleSave">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-weight: 600;
}

.toolbar-right {
  display: flex;
  gap: 12px;
}

.loading-block {
  height: 200px;
}

/* 用 span 包一层让 tooltip 能作用于禁用的 el-switch（禁用元素不触发自身事件） */
.switch-wrap {
  display: inline-flex;
  align-items: center;
}
</style>
