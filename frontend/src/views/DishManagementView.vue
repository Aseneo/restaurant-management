<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  dishCategories,
  dishes,
  formatAmount,
} from '../mock/restaurantData'

// 菜品列表（本地 Mock，可被新增/编辑修改）
const dishList = ref([...dishes])

// 关键词即时搜索
const keyword = ref('')

const filteredDishes = computed(() => {
  const text = keyword.value.trim()
  if (!text) return dishList.value
  return dishList.value.filter((dish) => dish.name.includes(text))
})

function categoryName(categoryId) {
  const category = dishCategories.find((item) => item.id === categoryId)
  return category ? category.name : '未分类'
}

function statusLabel(status) {
  return status === 'ON_SALE' ? '在售' : '已停售'
}

// ---- 新增 / 编辑弹窗 ----
const dialogVisible = ref(false)
const editingDishId = ref(null)

const emptyForm = {
  name: '',
  categoryId: 1,
  price: 0,
  status: 'ON_SALE',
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
    price: dish.price,
    status: dish.status,
  })
  dialogVisible.value = true
}

function handleSave() {
  if (!dishForm.name.trim()) {
    ElMessage.warning('请输入菜品名称')
    return
  }
  if (dishForm.price <= 0) {
    ElMessage.warning('售价必须大于 0')
    return
  }
  if (editingDishId.value === null) {
    const newId = Math.max(...dishList.value.map((dish) => dish.id)) + 1
    dishList.value.push({
      id: newId,
      name: dishForm.name.trim(),
      categoryId: dishForm.categoryId,
      price: Number(dishForm.price),
      status: dishForm.status,
    })
    ElMessage.success('新增成功（仅保存到本地模拟数据）')
  } else {
    const target = dishList.value.find((dish) => dish.id === editingDishId.value)
    if (target) {
      Object.assign(target, {
        name: dishForm.name.trim(),
        categoryId: dishForm.categoryId,
        price: Number(dishForm.price),
        status: dishForm.status,
      })
    }
    ElMessage.success('保存成功（仅更新本地模拟数据）')
  }
  dialogVisible.value = false
}
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="toolbar">
        <span class="card-title">菜品管理</span>
        <div class="toolbar-right">
          <el-input
            v-model="keyword"
            placeholder="按菜名搜索，例如：鸡"
            clearable
            class="search-input"
          />
          <el-button type="primary" @click="openCreateDialog">新增菜品</el-button>
        </div>
      </div>
    </template>

    <el-table :data="filteredDishes" border stripe>
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="分类" width="100">
        <template #default="{ row }">{{ categoryName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column label="售价（元）" width="120">
        <template #default="{ row }">￥{{ formatAmount(row.price) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ON_SALE' ? 'success' : 'info'">
            {{ statusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button size="small" type="primary" text @click="openEditDialog(row)">
            编辑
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
        <el-select v-model="dishForm.categoryId" style="width: 100%">
          <el-option
            v-for="category in dishCategories"
            :key="category.id"
            :label="category.name"
            :value="category.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="售价（元）">
        <el-input-number v-model="dishForm.price" :min="0" :precision="2" :step="1" />
      </el-form-item>
      <el-form-item label="状态">
        <el-radio-group v-model="dishForm.status">
          <el-radio value="ON_SALE">在售</el-radio>
          <el-radio value="OFF_SALE">停售</el-radio>
        </el-radio-group>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" @click="handleSave">保存</el-button>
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
</style>
