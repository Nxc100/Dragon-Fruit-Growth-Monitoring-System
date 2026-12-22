<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

const props = defineProps({ options: { type: Object, required: true }, label: { type: String, default: '统计图' } })
const element = ref(null)
let chart
let resize
const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
use([GridComponent, TooltipComponent, LineChart, BarChart, CanvasRenderer])
function render(option) {
  chart?.setOption({ ...option, animation: !reduceMotion.matches }, { notMerge: true })
}
onMounted(() => {
  chart = init(element.value)
  render(props.options)
  resize = new ResizeObserver(() => chart?.resize())
  resize.observe(element.value)
})
watch(() => props.options, render)
onBeforeUnmount(() => { resize?.disconnect(); chart?.dispose() })
</script>
<template><div ref="element" class="surface" role="img" :aria-label="label" /></template>
<style scoped>.surface { height: clamp(240px, 33vh, 360px); width: 100%; }</style>
