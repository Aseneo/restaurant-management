<script setup>
// 每日营业额折线图（第 4 天新增）。
// 职责：把后端 /reports/daily-revenue 返回的 records 画成折线图，
// 数据全部来自后端（businessDate / paidAmount / paidOrderCount），前端不计算任何金额。
// ECharts 生命周期要求（见第 4 天文档 8.3 节）：
//   mounted 时初始化 → 数据变化时 setOption 更新（复用实例，不重复 init）→
//   窗口缩放时 resize() → 组件卸载前移除监听并 dispose()，避免越用越卡。
import * as echarts from 'echarts'
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

// 无数据时由本组件显示空状态，不渲染假数据
const props = defineProps({
  records: {
    type: Array,
    default: () => [],
  },
})

const chartRef = ref(null)
let chart = null // ECharts 实例存在普通变量里即可，不需要响应式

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

/** 根据后端 records 组装图表配置；每次数据变化都会重新调用 */
function buildOption(records) {
  return {
    tooltip: {
      trigger: 'axis',
      // 悬浮提示直接展示后端字段：日期、已支付订单数、营业额
      formatter(params) {
        const item = params[0]
        return `${item.name}<br/>已支付订单数：${item.data.count} 单<br/>营业额：￥${Number(item.data.value).toFixed(2)}`
      },
    },
    grid: { left: 60, right: 24, top: 30, bottom: 30 },
    xAxis: {
      type: 'category',
      // 没有收入的日期后端也会返回 0 值记录，图上自然出现零点
      data: records.map((item) => item.businessDate),
    },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (value) => `￥${value}` },
    },
    series: [
      {
        name: '营业额',
        type: 'line',
        smooth: true,
        // data 里同时带上订单数，供 tooltip 使用；金额原样使用后端 paidAmount
        data: records.map((item) => ({ value: item.paidAmount, count: item.paidOrderCount })),
      },
    ],
  }
}

/** 首次渲染：容器已在 DOM 中（v-if 保证有数据时才显示），初始化并填充数据 */
async function renderChart() {
  if (!chartRef.value) return
  // 双保险：实例存在但绑定的是已被 v-if 移除的旧节点时，先销毁再重建
  if (chart && chart.getDom() !== chartRef.value) {
    disposeChart()
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  chart.setOption(buildOption(props.records))
}

// 数据由父页面异步加载，首次到达时容器刚出现，需要 nextTick 等 DOM 更新完成
watch(
  () => props.records,
  async (records) => {
    if (records.length > 0) {
      await nextTick()
      renderChart()
    } else {
      // 数据被清空（如筛选失败）时销毁实例，让 v-if 移除容器后不留悬空绑定
      disposeChart()
    }
  },
)

onMounted(() => {
  if (props.records.length > 0) {
    renderChart()
  }
  // 窗口尺寸变化时让图表自适应容器宽度
  window.addEventListener('resize', handleResize)
})

function handleResize() {
  chart?.resize()
}

onBeforeUnmount(() => {
  // 卸载前必须移除监听并销毁实例，否则切换页面后会残留监听和内存
  window.removeEventListener('resize', handleResize)
  disposeChart()
})
</script>

<template>
  <!-- 有数据才渲染画布；容器必须给固定高度，否则 ECharts 初始化后是空白 -->
  <div v-if="records.length > 0" ref="chartRef" class="chart" />
  <el-empty v-else description="所选日期范围内没有营业数据" :image-size="80" />
</template>

<style scoped>
.chart {
  width: 100%;
  height: 300px;
}
</style>
