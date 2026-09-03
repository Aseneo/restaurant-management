<script setup>
// 热销菜品横向柱状图（最终收尾按图表修复合同重写生命周期）。
// 横向布局让中文菜名完整显示，不容易重叠。
// quantity 是销量、salesAmount 是后端按快照原价统计的销售额，
// 全部由后端计算返回，前端不做任何排行或汇总计算。
//
// 生命周期规则与 DailyRevenueChart 相同：ResizeObserver、零尺寸保护、
// 数据清空销毁实例、渲染前校验容器绑定、卸载时清理。
//
// 尺寸修复：容器高度按菜品数量动态增加（每行约 40px，外加坐标区留白），
// 少量数据也有合理最小高度——Top 2 和 Top 10 都不会挤在一起。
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
let resizeObserver = null

/** 销毁当前实例（“有 → 空 → 有”场景和卸载时都要调用） */
function disposeChart() {
  if (chart) {
    chart.dispose()
    chart = null
  }
}

/**
 * 图表容器高度：按菜品数量动态计算。
 * 每个菜名一行约 40px；坐标区（轴名、刻度）另需约 90px；最少 240px 保证可读。
 * 高度随数据变化，所以绑定在模板的 :style 上，容器真正变化后 Observer 会触发 resize。
 */
const chartHeight = ref(240)

function updateChartHeight() {
  chartHeight.value = Math.max(240, props.dishes.length * 40 + 90)
}

/** 初始化并渲染图表；调用前提是容器已在 DOM 中且尺寸大于 0 */
function renderChart() {
  // 零尺寸保护：隐藏页签里容器宽或高为 0，此时初始化只会得到不可见画布
  if (!chartRef.value || chartRef.value.clientWidth === 0 || chartRef.value.clientHeight === 0) {
    return
  }
  if (chart && chart.getDom() !== chartRef.value) {
    disposeChart()
  }
  if (!chart) {
    chart = echarts.init(chartRef.value)
  }
  chart.setOption(buildOption(props.dishes))
}

/** 根据后端排行数据组装横向柱状图配置 */
function buildOption(dishes) {
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      // 限制提示框在容器内，避免贴边被裁切
      confine: true,
      // 悬浮提示展示销量与后端统计的销售额（按下单原价口径，仅作参考数据展示）
      formatter(params) {
        const item = params[0]
        return `${item.name}<br/>销量：${item.data.count} 份<br/>销售额（按下单原价）：￥${Number(item.data.amount).toFixed(2)}`
      },
    },
    grid: {
      // containLabel 把左侧菜名和底部刻度都算进绘图区留白，
      // 菜名再长也不会被裁切或与柱条重叠
      left: 8,
      right: 40,
      top: 8,
      bottom: 8,
      containLabel: true,
    },
    xAxis: {
      type: 'value',
      name: '销量（份）',
      // 轴名放在刻度外侧右端，避免与柱条或刻度挤在一起
      nameGap: 14,
      nameTextStyle: { color: '#909399' },
      minInterval: 1, // 销量是整数，避免出现 0.5 之类的刻度
    },
    yAxis: {
      type: 'category',
      // 后端已按销量从高到低排序；inverse 让第一名显示在最上面
      data: dishes.map((dish) => dish.dishName),
      inverse: true,
      axisLabel: {
        // 菜名过长时截断并加省略号，完整名称看 tooltip，避免挤压绘图区
        width: 90,
        overflow: 'truncate',
        hideOverlap: true,
      },
    },
    series: [
      {
        name: '销量',
        type: 'bar',
        barMaxWidth: 22,
        data: dishes.map((dish) => ({
          value: dish.quantity,
          count: dish.quantity,
          amount: dish.salesAmount,
        })),
      },
    ],
  }
}

// 数据由父页面异步加载；有数据时先补绑 Observer（容器可能刚由 v-if 创建），
// 再按数量调整容器高度，等 DOM 更新后画图；无数据时销毁实例
watch(
  () => props.dishes,
  async (dishes) => {
    if (dishes.length > 0) {
      updateChartHeight()
      await nextTick()
      observeContainer()
      renderChart()
    } else {
      disposeChart()
    }
  },
)

onMounted(() => {
  if (props.dishes.length > 0) {
    updateChartHeight()
    renderChart()
  }
  observeContainer()
})

/**
 * 把 ResizeObserver 绑定到当前容器。
 * 数据是异步到达的：组件挂载时 dishes 通常为空，chartRef 还是 null，
 * 没有可监听的元素；容器要等数据返回、v-if 渲染后才出现。
 * 所以每次数据到达后都要补绑一次（observe 同一元素重复调用是幂等的）。
 * 这样即使 renderChart 因容器尺寸为 0（隐藏页签）提前返回，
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
  resizeObserver?.disconnect()
  resizeObserver = null
  disposeChart()
})
</script>

<template>
  <div v-if="dishes.length > 0" ref="chartRef" class="chart" :style="{ height: `${chartHeight}px` }" />
  <el-empty v-else description="所选日期范围内没有菜品销量数据" :image-size="80" />
</template>

<style scoped>
.chart {
  width: 100%;
  /* 高度由组件按数据量动态计算后内联绑定，这里不写死 */
}
</style>
