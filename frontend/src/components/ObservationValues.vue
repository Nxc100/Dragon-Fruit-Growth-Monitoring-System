<script setup>
import { Aim, Compass, Odometer, Pouring, Sunny, Umbrella } from '@element-plus/icons-vue'
import StatusTag from './StatusTag.vue'
import { metrics } from '../plant'
defineProps({ observation: { type: Object, required: true } })
const icons={ AIR_TEMPERATURE: Odometer, AIR_HUMIDITY: Umbrella, SOIL_TEMPERATURE: Compass,
  SOIL_MOISTURE: Pouring, LIGHT_INTENSITY: Sunny, SOIL_PH: Aim }
</script>

<template>
  <div class="measure-grid">
    <div v-for="(metric, code) in metrics" :key="code" class="measure-card" :data-result="observation.judgments?.[code]">
      <div class="measure-label">
        <span><component :is="icons[code]" class="ui-icon" aria-hidden="true" />{{ metric.label }}</span>
        <StatusTag :value="observation.judgments?.[code]" />
      </div>
      <div class="measure-value"><strong>{{ observation[metric.field] ?? '—' }}</strong> <span>{{ metric.unit }}</span></div>
      <small v-if="observation.thresholdSnapshot?.[code]">阈值 {{ observation.thresholdSnapshot[code].lower }}–{{ observation.thresholdSnapshot[code].upper }} · 规则 v{{ observation.thresholdSnapshot[code].ruleVersion }}</small>
    </div>
  </div>
</template>
<style scoped>
.measure-grid { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:12px; }
.measure-card { min-width:0; padding:14px; border:1px solid var(--line); border-radius:10px; background:#f4f8f3; }
.measure-label { display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:5px; margin-bottom:9px; }
.measure-label > span:first-child { display:inline-flex; align-items:center; gap:6px; font-weight:650; }
.measure-label .ui-icon { color:var(--leaf); }
.measure-value { font-family:var(--number-font); font-variant-numeric:tabular-nums; overflow-wrap:anywhere; }
.measure-card strong { font-size:26px; line-height:1.2; }
.measure-card small { display:block; color:var(--muted); margin-top:6px; }
.measure-card[data-result=LOW],.measure-card[data-result=HIGH] { background:#fff3f5; border-color:#ecccd4; }
.measure-card[data-result=LOW] .measure-value,.measure-card[data-result=HIGH] .measure-value { color:#9f2035; }
@media(max-width:768px) { .measure-grid { grid-template-columns: repeat(2,minmax(0,1fr)); } }
@media(max-width:385px) { .measure-grid { gap:7px; } .measure-card { padding:9px; } .measure-card strong { font-size:22px; } }
</style>
