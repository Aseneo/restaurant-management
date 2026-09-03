<script setup>
// 品类销售结构环形图（追加开发新增）。
// 数据全部来自后端 /reports/category-sales（categoryName / quantity / originalSalesAmount），
// 销量和金额原样使用后端返回值，前端不重新计算品类排名或统计结果。
//
// 图表生命周期规则与 DailyRevenueChart 完全一致（docs/前端最终收尾文档第 9.1 节）：
//   1. ResizeObserver 监听容器真实尺寸，隐藏页签切回来自动初始化/resize；
//   2. 容器宽或高为 0 时绝不调用 echarts.init；
//   3. 数据清空（有 → 空）时销毁实例，避免旧实例绑定已被 v-if 删除的 DOM；
//   4. 渲染前校验实例绑定的 DOM 是否仍是当前容器，不是则销毁重建；
//   5. 组件卸载时断开 Observer 并销毁实例。
import * as echarts from 'echarts'
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  // 后端品类销售数组：[{ categoryId, categoryName, quantity, originalSalesAmount }]
  items: {
    type: Array,
    default: () => [],
  },
  // 展示口径：quantity 销量占比 / amount 原价销售额占比（切换只改绘图字段，不发请求）
  mode: {
    type: String,
    default: 'quantity',
  },
})

const chartRef = ref(null)
let chart = null
let resizeObserver = null

/** 销毁当前实例（“有 → 空 → 有”场景和卸载时都要调用） */
function disposeChart() {
  if (chart) {
    chart.dispose()
    chart = null
  }
}

/** 组装环形图配置：mode 决定扇区大小用销量还是原价销售额 */
function buildOption(items, mode) {
  const byQuantity = mode === 'quantity'
  return {
    tooltip: {
      trigger: 'item',
      confine: true,
      // Tooltip 同时显示数量、金额和占比（docs/前端追加开发文档第 11.2 节）；
      // percent 由 ECharts 按当前绘图字段折算，仅用于图形展示
      formatter(params) {
        return [
          `${params.name}`,
          `销量：${params.data.quantity}`,
          `原价销售额：￥${Number(params.data.originalSalesAmount).toFixed(2)}`,
          `${byQuantity ? '销量占比' : '销售额占比'}：${params.percent}%`,
        ].join('<br/>')
      },
    },
    legend: {
      orient: 'vertical',
      right: 8,
      top: 'middle',
      type: 'scroll',
    },
    series: [
      {
        name: byQuantity ? '销量占比' : '原价销售额占比',
        type: 'pie',
        radius: ['45%', '70%'],
        center: ['40%', '50%'],
        avoidLabelOverlap: true,
        itemStyle: {
          borderRadius: 4,
          borderColor: '#fff',
          borderWidth: 2,
        },
        label: { show: false },
        // data 项同时携带数量和金额，tooltip 取用；value 决定扇区大小
        data: items.map((item) => ({
          name: item.categoryName,
          value: byQuantity ? item.quantity : item.originalSalesAmount,
          quantity: item.quantity,
          originalSalesAmount: item.originalSalesAmount,
        })),
      },
    ],
  }
}

/** 初始化并渲染图表；调用前提是容器已在 DOM 中且尺寸大于 0 */
function renderChart() {
  if (!chartRef.value || chartRef.value.clientWidth === 0 || chartRef.value.clientHeight === 0) {
    return
  }
  if (chart && chart.getDom() !== chartRef.value) {
    disposeChart()
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  chart.setOption(buildOption(props.items, props.mode))
}

// 数据或口径变化：有数据时补绑 Observer 并渲染；无数据时销毁实例
watch(
  [() => props.items, () => props.mode],
  async ([items]) => {
    if (items.length > 0) {
      await nextTick()
      observeContainer()
      renderChart()
    } else {
      disposeChart()
    }
  },
)

onMounted(() => {
  if (props.items.length > 0) {
    renderChart()
  }
  observeContainer()
})

/** 把 ResizeObserver 绑定到当前容器（异步容器创建后需补绑，observe 幂等） */
function observeContainer() {
  if (!resizeObserver) {
    resizeObserver = new ResizeObserver(() => {
      if (!chartRef.value || chartRef.value.clientWidth === 0 || chartRef.value.clientHeight === 0) {
        return
      }
      if (!chart) {
        renderChart()
      } else {
        chart.resize()
      }
    })
  }
  if (chartRef.value) {
    resizeObserver.observe(chartRef.value)
  }
}

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  disposeChart()
})
</script>

<template>
  <!-- 有数据才渲染画布；容器必须给固定高度，否则 ECharts 初始化后是空白 -->
  <div v-if="items.length > 0" ref="chartRef" class="chart" />
  <el-empty v-else description="所选日期范围内没有品类销售数据" :image-size="80" />
</template>

<style scoped>
.chart {
  width: 100%;
  height: 300px;
}
</style>
