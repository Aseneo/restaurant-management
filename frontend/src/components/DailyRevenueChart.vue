<script setup>
// 每日营业额折线图（最终收尾按图表修复合同重写生命周期）。
// 数据全部来自后端 /reports/daily-revenue 的 records（businessDate / paidAmount /
// paidOrderCount），前端不计算任何金额。
//
// 图表生命周期规则（docs/前端最终收尾文档第 9.1 节）：
//   1. 用 ResizeObserver 监听容器真实尺寸——经营报表在隐藏页签里宽度为 0，
//      切换页签后容器变大，Observer 会自动触发初始化/resize，不靠固定延时；
//   2. 容器宽或高为 0 时绝不调用 echarts.init（否则报零宽度警告且画布不可见）；
//   3. 数据清空（有 → 空）时销毁实例：此时模板的 v-if 会移除容器，
//      旧实例若继续绑定已卸载节点，数据恢复后会画在“看不见”的旧画布上；
//   4. 渲染前校验实例绑定的 DOM 是否仍是当前容器，不是则销毁重建（双保险）；
//   5. 组件卸载时断开 Observer 并销毁实例，避免残留监听和内存。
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
let resizeObserver = null // 监听容器真实尺寸变化

/** 销毁当前实例（“有 → 空 → 有”场景和卸载时都要调用） */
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
      // 提示框限制在容器内，避免贴近边缘时被裁切看不全
      confine: true,
      // 悬浮提示直接展示后端字段：日期、已支付订单数、营业额
      formatter(params) {
        const item = params[0]
        return `${item.name}<br/>已支付订单数：${item.data.count} 单<br/>营业额：￥${Number(item.data.value).toFixed(2)}`
      },
    },
    grid: {
      // containLabel 把坐标轴标签也算进留白，左右再额外留出呼吸空间，
      // 避免 X 轴日期和 Y 轴金额与边缘或图形挤在一起
      left: 16,
      right: 24,
      top: 24,
      bottom: 8,
      containLabel: true,
    },
    xAxis: {
      type: 'category',
      // boundaryGap 让两端留出半个类目宽度的空白：
      // 只有一天数据时数据点不会贴在最左边，tooltip 也能完整弹出
      boundaryGap: true,
      // 没有收入的日期后端也会返回 0 值记录，图上自然出现零点
      data: records.map((item) => item.businessDate),
      axisLabel: {
        // 日期较多时自动稀疏显示，避免相邻标签重叠
        interval: 'auto',
        hideOverlap: true,
      },
    },
    yAxis: {
      type: 'value',
      // 金额统一两位小数；hideOverlap 处理极端情况下的标签重叠
      axisLabel: {
        formatter: (value) => `￥${Number(value).toFixed(2)}`,
        hideOverlap: true,
      },
      splitNumber: 4,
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

/** 初始化并渲染图表；调用前提是容器已在 DOM 中且尺寸大于 0 */
function renderChart() {
  // 零尺寸保护：隐藏页签里容器宽高为 0，此时初始化只会得到不可见画布
  if (!chartRef.value || chartRef.value.clientWidth === 0 || chartRef.value.clientHeight === 0) {
    return
  }
  // 双保险：实例存在但绑定的是已被 v-if 移除的旧节点时，先销毁再重建
  if (chart && chart.getDom() !== chartRef.value) {
    disposeChart()
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  chart.setOption(buildOption(props.records))
}

// 数据由父页面异步加载；有数据时先补绑 Observer（容器可能刚由 v-if 创建），
// 等容器渲染完成后再画；无数据时销毁实例
watch(
  () => props.records,
  async (records) => {
    if (records.length > 0) {
      await nextTick()
      observeContainer()
      renderChart()
    } else {
      disposeChart()
    }
  },
)

onMounted(() => {
  if (props.records.length > 0) {
    renderChart()
  }
  observeContainer()
})

/**
 * 把 ResizeObserver 绑定到当前容器。
 * 数据是异步到达的：组件挂载时 records 通常为空，chartRef 还是 null，
 * 没有可监听的元素；容器要等数据返回、v-if 渲染后才出现。
 * 所以每次数据到达后都要补绑一次（observe 同一元素重复调用是幂等的）。
 * 这样即使 renderChart 因容器宽度为 0（隐藏页签）提前返回，
 * 页签变为可见时 Observer 也会触发初始化。
 */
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
  // 卸载前必须断开 Observer 并销毁实例，否则切换页面后残留监听和内存
  resizeObserver?.disconnect()
  resizeObserver = null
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
