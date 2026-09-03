<script setup>
// 支付方式构成环形图（追加开发新增）。
// 数据全部来自后端 /reports/payment-breakdown（paymentMethod / orderCount / amount），
// 前端只负责把枚举值翻译成界面文案，不计算占比或汇总。
//
// 零数据处理（docs/前端追加开发文档第 11.4 节）：
// 没有数据的渠道“图表不强行绘制零数据扇区”，本组件绘图前过滤掉 amount 为 0 的渠道；
// 表格侧由父页面负责照常显示 0。
//
// 图表生命周期规则与 DailyRevenueChart 完全一致：
//   ResizeObserver + 零尺寸保护 + “有→空→有”销毁重建 + 卸载清理。
import * as echarts from 'echarts'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { paymentMethodLabel } from '../utils/format'

const props = defineProps({
  // 后端支付构成数组：[{ paymentMethod, orderCount, amount }]
  items: {
    type: Array,
    default: () => [],
  },
})

// 绘图数据：过滤零金额渠道，并把枚举翻译成文案（微信/支付宝标注“模拟”）
const chartItems = computed(() =>
  props.items
    .filter((item) => Number(item.amount) > 0)
    .map((item) => ({
      name: paymentMethodLabel(item.paymentMethod),
      value: item.amount,
      orderCount: item.orderCount,
      amount: item.amount,
    })),
)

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

function buildOption(items) {
  return {
    tooltip: {
      trigger: 'item',
      confine: true,
      // percent 由 ECharts 按金额折算，仅用于图形展示，不是后端统计口径
      formatter(params) {
        return `${params.name}<br/>订单数：${params.data.orderCount} 单<br/>金额：￥${Number(params.data.amount).toFixed(2)}（${params.percent}%）`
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
        name: '支付方式构成',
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
        data: items,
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
  chart.setOption(buildOption(chartItems.value))
}

// 过滤后的绘图数据变化：有数据时补绑 Observer 并渲染；无数据时销毁实例
watch(
  chartItems,
  async (items) => {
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
  if (chartItems.value.length > 0) {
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
  <!-- 过滤零数据渠道后仍有渠道才画图；全为 0 时显示空状态 -->
  <div v-if="chartItems.length > 0" ref="chartRef" class="chart" />
  <el-empty v-else description="所选日期范围内没有支付记录" :image-size="80" />
</template>

<style scoped>
.chart {
  width: 100%;
  height: 300px;
}
</style>
