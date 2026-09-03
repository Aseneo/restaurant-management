<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatAmount } from '../utils/format'
import { BUILT_IN_DISH_IMAGES, resolveDishImage } from '../utils/dishImage'
import { createDish, deleteDish, getCategories, getDishes, updateDish } from '../api/basicData'

// 菜品管理页职责：从后端读取分类和菜品，支持搜索、新增、编辑、删除。
// 不负责：分类维护、结账订单。
// 页面状态分三种：loading 加载中 / error 请求失败 / 正常展示，失败时不回退 Mock。

// ---- 列表数据（全部来自后端）----
const dishList = ref([])
const categoryList = ref([])
const listLoading = ref(false)
const listError = ref('')

// 搜索：只在按回车或点击查询时才请求后端，避免每敲一个字就发一次请求
const keywordInput = ref('')
const activeKeyword = ref('')

// 菜品行的分类名直接用后端返回的 categoryName，不再前端自己根据 id 换算
function statusLabel(status) {
  return status === 'ON_SALE' ? '在售' : '已停售'
}

/** 从后端加载菜品（可带关键字），成功填表，失败记录错误信息供页面展示 */
async function loadDishes() {
  listLoading.value = true
  listError.value = ''
  try {
    dishList.value = await getDishes({ keyword: activeKeyword.value })
  } catch (error) {
    // 展示真实错误（如“无法连接后端”），不用旧数据或 Mock 掩盖
    dishList.value = []
    listError.value = error.message
    ElMessage.error(error.message)
  } finally {
    listLoading.value = false
  }
}

/** 分类一般不变，只在页面首次打开时读取一次 */
async function loadCategories() {
  try {
    categoryList.value = await getCategories()
  } catch (error) {
    ElMessage.error(`分类加载失败：${error.message}`)
  }
}

// 点击查询按钮或按回车：把输入框的值定为真正生效的关键字并重新请求
function handleSearch() {
  activeKeyword.value = keywordInput.value.trim()
  loadDishes()
}

// ---- 删除菜品（第 4 天新增）----
// 正在删除的菜品 id：只禁用当前行的删除按钮，其他行照常可操作
const deletingDishId = ref(null)

/**
 * 点击“删除”后的完整流程：
 * 1. 二次确认（提示菜名，并说明历史订单快照不受影响）；
 * 2. 确认后调用 DELETE 接口；
 * 3. 成功后重新请求菜品列表（绝不用 splice 从本地数组删除伪装成功）；
 * 4. 失败展示后端 message，保留当前列表。
 */
async function handleDeleteDish(dish) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除菜品「${dish.name}」吗？删除后不可恢复；历史订单中保存的是下单时的快照，不会被删除。`,
    '删除菜品确认',
    { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' },
  ).catch(() => null)
  if (!confirmed) return

  deletingDishId.value = dish.id
  try {
    await deleteDish(dish.id)
    ElMessage.success(`已删除「${dish.name}」`)
    // 删除后重新查询列表，保证看到的是数据库里的最新数据
    await loadDishes()
  } catch (error) {
    // 例如菜品仍在进行中的订单里被后端拒绝时，会展示后端给出的原因
    ElMessage.error(error.message)
  } finally {
    deletingDishId.value = null
  }
}

// 页面首次打开：分类和菜品并行加载，缩短等待时间
onMounted(() => {
  loadCategories()
  loadDishes()
})

// ---- 新增 / 编辑弹窗 ----
const dialogVisible = ref(false)
const editingDishId = ref(null)
const saveLoading = ref(false) // 保存请求进行中时禁用保存按钮，防止重复提交

// 表单字段与接口合同一致：价格字段是 salePrice（第 1 天的 Mock 叫 price，已统一改名）。
// 追加开发新增：imageUrl（内置素材选择结果）、recommended（店长推荐开关）。
const emptyForm = {
  name: '',
  categoryId: null,
  salePrice: null,
  status: 'ON_SALE',
  description: '',
  imageUrl: '',
  recommended: false,
}

const dishForm = reactive({ ...emptyForm })

const dialogTitle = computed(() =>
  editingDishId.value === null ? '新增菜品' : `编辑菜品：${dishForm.name}`,
)

function openCreateDialog() {
  editingDishId.value = null
  Object.assign(dishForm, emptyForm)
  dialogVisible.value = true
}

function openEditDialog(dish) {
  editingDishId.value = dish.id
  Object.assign(dishForm, {
    name: dish.name,
    categoryId: dish.categoryId,
    salePrice: dish.salePrice,
    status: dish.status,
    description: dish.description || '',
    imageUrl: dish.imageUrl || '',
    recommended: dish.recommended === true,
  })
  dialogVisible.value = true
}

// 弹窗内图片预览：跟随 imageUrl 选择实时变化（空值回退默认图）
const previewImage = computed(() => resolveDishImage(dishForm.imageUrl))
// 图片加载失败时在预览区显示占位文字（素材文件可能尚未放入 public/dishes/）
const previewBroken = ref(false)

/**
 * 保存前按清单要求做基本校验；通过后调用 POST 或 PUT。
 * 保存失败时保留弹窗和用户输入，把后端错误展示出来；成功后关闭弹窗并刷新列表。
 */
async function handleSave() {
  if (!dishForm.name.trim()) {
    ElMessage.warning('请输入菜品名称')
    return
  }
  if (!dishForm.categoryId) {
    ElMessage.warning('请选择分类')
    return
  }
  if (!dishForm.salePrice || dishForm.salePrice <= 0) {
    ElMessage.warning('售价必须大于 0')
    return
  }

  saveLoading.value = true
  try {
    // 发送给后端的数据只包含合同字段（含追加开发新增的 imageUrl / recommended）
    const payload = {
      name: dishForm.name.trim(),
      categoryId: dishForm.categoryId,
      salePrice: dishForm.salePrice,
      status: dishForm.status,
      description: dishForm.description.trim(),
      imageUrl: dishForm.imageUrl || '',
      recommended: dishForm.recommended === true,
    }
    if (editingDishId.value === null) {
      await createDish(payload)
      ElMessage.success('新增成功')
    } else {
      await updateDish(editingDishId.value, payload)
      ElMessage.success('保存成功')
    }
    dialogVisible.value = false
    // 重新查询列表，保证看到的是数据库里的最新数据
    await loadDishes()
  } catch (error) {
    // 不关闭弹窗，用户可以修改后重试
    ElMessage.error(error.message)
  } finally {
    saveLoading.value = false
  }
}
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="toolbar">
        <span class="card-title">菜品管理</span>
        <div class="toolbar-right">
          <el-input
            v-model="keywordInput"
            placeholder="按菜名搜索，例如：鸡"
            clearable
            class="search-input"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="openCreateDialog">新增菜品</el-button>
        </div>
      </div>
    </template>

    <!-- 首次加载中 -->
    <div v-if="listLoading" v-loading="true" class="loading-block" />

    <!-- 请求失败：明确展示错误，绝不回退到 Mock 数据 -->
    <el-alert
      v-else-if="listError"
      :title="listError"
      type="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" type="primary" @click="loadDishes">重新加载</el-button>
    </el-alert>

    <!-- 空数据提示 -->
    <el-empty v-else-if="dishList.length === 0" description="没有找到菜品" :image-size="80" />

    <el-table v-else :data="dishList" border stripe>
      <el-table-column label="图片" width="72">
        <template #default="{ row }">
          <el-image
            :src="resolveDishImage(row.imageUrl, row.name)"
            fit="cover"
            class="table-thumb"
            :preview-src-list="[resolveDishImage(row.imageUrl, row.name)]"
            preview-teleported
          >
            <!-- 素材文件缺失时显示占位图标，不出现破图 -->
            <template #error>
              <div class="thumb-fallback">无图</div>
            </template>
          </el-image>
        </template>
      </el-table-column>
      <el-table-column prop="name" label="名称" min-width="130" />
      <el-table-column prop="categoryName" label="分类" width="90" />
      <el-table-column label="售价（元）" width="110">
        <template #default="{ row }">￥{{ formatAmount(row.salePrice) }}</template>
      </el-table-column>
      <el-table-column label="推荐" width="70">
        <template #default="{ row }">
          <!-- 推荐来自后端 recommended 字段，不由前端判断销量 -->
          <el-tag v-if="row.recommended" type="warning" size="small">推荐</el-tag>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ON_SALE' ? 'success' : 'info'">
            {{ statusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" text @click="openEditDialog(row)">
            编辑
          </el-button>
          <!-- 删除请求进行中只禁用当前行按钮（deletingDishId 精确匹配） -->
          <el-button
            size="small"
            type="danger"
            text
            :loading="deletingDishId === row.id"
            :disabled="deletingDishId !== null && deletingDishId !== row.id"
            @click="handleDeleteDish(row)"
          >
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-card>

  <el-dialog v-model="dialogVisible" :title="dialogTitle" width="420px">
    <el-form label-width="80px">
      <el-form-item label="菜品名称">
        <el-input v-model="dishForm.name" placeholder="例如：宫保鸡丁" />
      </el-form-item>
      <el-form-item label="分类">
        <el-select v-model="dishForm.categoryId" placeholder="请选择分类" style="width: 100%">
          <el-option
            v-for="category in categoryList"
            :key="category.id"
            :label="category.name"
            :value="category.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="售价（元）">
        <el-input-number v-model="dishForm.salePrice" :min="0" :precision="2" :step="1" />
      </el-form-item>
      <el-form-item label="状态">
        <el-radio-group v-model="dishForm.status">
          <el-radio value="ON_SALE">在售</el-radio>
          <el-radio value="OFF_SALE">停售</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="图片">
        <!-- 内置素材选择（不做文件上传）：选项来自 utils/dishImage.js 的素材清单 -->
        <el-select v-model="dishForm.imageUrl" placeholder="选择内置菜品图片" clearable style="width: 100%">
          <el-option
            v-for="image in BUILT_IN_DISH_IMAGES"
            :key="image.file"
            :label="image.label"
            :value="image.file === 'default-dish.webp' ? '' : `/dishes/${image.file}`"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="图片预览">
        <el-image
          v-if="!previewBroken"
          :src="previewImage"
          fit="cover"
          class="form-preview"
          @error="previewBroken = true"
        >
          <template #error>
            <div class="thumb-fallback">素材未就绪</div>
          </template>
        </el-image>
        <div v-else class="form-preview thumb-fallback">素材未就绪</div>
      </el-form-item>
      <el-form-item label="店长推荐">
        <!-- recommended 字段交给后端保存；点餐页的推荐区据此展示 -->
        <el-switch v-model="dishForm.recommended" active-text="推荐" inactive-text="不推荐" />
      </el-form-item>
      <el-form-item label="说明">
        <el-input v-model="dishForm.description" placeholder="选填" />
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

.search-input {
  width: 220px;
}

.loading-block {
  height: 200px;
}

.table-thumb {
  width: 48px;
  height: 36px;
  border-radius: 4px;
  display: block;
}

.thumb-fallback {
  width: 48px;
  height: 36px;
  border-radius: 4px;
  background: #f5f7fa;
  color: #c0c4cc;
  font-size: 11px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.form-preview {
  width: 160px;
  height: 120px;
  border-radius: 6px;
  display: block;
}

.form-preview.thumb-fallback {
  width: 160px;
  height: 120px;
}
</style>
