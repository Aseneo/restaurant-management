<script setup>
// 热销菜品横向柱状图（第 4 天新增）。
// 职责：把后端 /reports/top-dishes 返回的列表画成横向柱状图——
// 横向布局让中文菜名完整显示，不容易重叠。
// quantity 是销量、salesAmount 是按快照原价统计的销售额（不含优惠），
// 全部由后端计算返回，前端不做任何排行或汇总计算。
// ECharts 生命周期与 DailyRevenueChart 相同：单实例复用、resize、卸载 dispose。
import * as echarts from 'echarts'
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  dishes: {
    type: Array,
    default: () => [],
  },
})

const chartRef = ref(null)
let chart = null

/**
 * 销毁当前实例。
 * 必须在数据清空时调用：空数据时模板的 v-if 会把图表容器从 DOM 中移除，
 * 如果旧实例仍绑定在被移除的节点上，数据恢复后 setOption 会画在“看不见”的旧画布上，
 * 页面表现为图表空白（这就是验收发现的边界问题）。
 */
function disposeChart() {
  if (chart) {
    chart.dispose()
    chart = null
  }
}

/** 根据后端排行数据组装横向柱状图配置 */
function buildOption(dishes) {
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      // 悬浮提示展示销量与原价销售额，注明“按原价”，避免误解为实收金额
      formatter(params) {
        const item = params[0]
        return `${item.name}<br/>销量：${item.data.count} 份<br/>原价销售额：￥${Number(item.data.amount).toFixed(2)}`
      },
    },
    grid: { left: 100, right: 40, top: 20, bottom: 30 },
    xAxis: {
      type: 'value',
      name: '销量（份）',
    },
    yAxis: {
      type: 'category',
      // 后端已按销量从高到低排序；inverse 让第一名显示在最上面
      data: dishes.map((dish) => dish.dishName),
      inverse: true,
    },
    series: [
      {
        name: '销量',
        type: 'bar',
        barMaxWidth: 24,
        data: dishes.map((dish) => ({
          value: dish.quantity,
          count: dish.quantity,
          amount: dish.salesAmount,
        })),
      },
    ],
  }
}

/** 首次渲染：初始化实例并填充数据（容器由 v-if 保证存在） */
async function renderChart() {
  if (!chartRef.value) return
  // 双保险：实例存在但绑定的是已被 v-if 移除的旧节点时，先销毁再重建
  if (chart && chart.getDom() !== chartRef.value) {
    disposeChart()
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  chart.setOption(buildOption(props.dishes))
}

// 父页面异步加载数据，首次到达时等 DOM 更新后再初始化
watch(
  () => props.dishes,
  async (dishes) => {
    if (dishes.length > 0) {
      await nextTick()
      renderChart()
    } else {
      // 数据被清空（如筛选失败）时销毁实例，让 v-if 移除容器后不留悬空绑定
      disposeChart()
    }
  },
)

function handleResize() {
  chart?.resize()
}

onMounted(() => {
  if (props.dishes.length > 0) {
    renderChart()
  }
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  disposeChart()
})
</script>

<template>
  <div v-if="dishes.length > 0" ref="chartRef" class="chart" />
  <el-empty v-else description="所选日期范围内没有菜品销量数据" :image-size="80" />
</template>

<style scoped>
.chart {
  width: 100%;
  height: 300px;
}
</style>
