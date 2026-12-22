<script setup>
import { computed, ref, watch } from 'vue'
import { ArrowLeft, ArrowRight, Calendar, TrendCharts } from '@element-plus/icons-vue'
import ChartSurface from './ChartSurface.vue'
import { api } from '../api/client'
import { localDate, metrics } from '../plant'

const props = defineProps({ endpoint: { type: String, required: true }, latestAt: String })
const windowType = ref('DAY')
const metricCode = ref('AIR_TEMPERATURE')
const date = ref(localDate())
const buckets = ref([])
const loading = ref(false)
const error = ref('')
const clock = ref(Date.now())
let request = 0

const metric = computed(() => metrics[metricCode.value])
const today = computed(() => localDate(new Date(clock.value)))
const lastMeasuredDay = computed(() => props.latestAt ? localDate(new Date(props.latestAt)) : today.value)
const periodName = computed(() => ({ DAY: '日', WEEK: '周', MONTH: '月' })[windowType.value])
const measured = computed(() => buckets.value.filter(bucket => bucket.sampleCount > 0))
const elapsed = computed(() => buckets.value.filter(bucket => Date.parse(bucket.bucketStart) <= clock.value).length)
const sampleCount = computed(() => measured.value.reduce((total, bucket) => total + bucket.sampleCount, 0))
const latest = computed(() => measured.value.at(-1))
const rangeText = computed(() => {
  if (!buckets.value.length) return ''
  const first = buckets.value[0].bucketStart.slice(0, 10)
  const last = buckets.value.at(-1).bucketStart.slice(0, 10)
  return first === last ? first : `${first} 至 ${last}`
})
const canAdvance = computed(() => shiftDate(1) <= today.value)
const recentComplete = computed(() => {
  const last = new Date(`${lastMeasuredDay.value}T12:00:00Z`)
  if (windowType.value === 'WEEK') last.setUTCDate(last.getUTCDate() - (last.getUTCDay() || 7))
  else if (windowType.value === 'MONTH') last.setUTCDate(0)
  else if (lastMeasuredDay.value === today.value) last.setUTCDate(last.getUTCDate() - 1)
  return last.toISOString().slice(0, 10)
})
const timeLabel = value => windowType.value === 'DAY' ? value.slice(11, 16) : value.slice(5, 10)
const chart = computed(() => ({
  color: ['#237754'],
  grid: { left: 50, right: 16, top: 29, bottom: 30 },
  tooltip: {
    trigger: 'axis', confine: true,
    formatter: items => {
      const bucket = buckets.value[items[0]?.dataIndex]
      return bucket ? `${timeLabel(bucket.bucketStart)}<br/>均值 ${bucket.average ?? '—'} ${metric.value.unit}<br/>样本数 ${bucket.sampleCount}` : ''
    },
  },
  xAxis: {
    type: 'category', data: buckets.value.map(item => timeLabel(item.bucketStart)), boundaryGap: false,
    axisLabel: { color: '#53675a', hideOverlap: true }, axisTick: { show: false }, axisLine: { lineStyle: { color: '#ccdace' } },
  },
  yAxis: {
    type: 'value', name: metric.value.unit, scale: true, axisLabel: { color: '#53675a' },
    nameTextStyle: { color: '#53675a' }, splitLine: { lineStyle: { color: '#dce9de', type: 'dashed' } },
  },
  series: [{
    type: 'line', data: buckets.value.map(item => item.average === null ? null : Number(item.average)),
    showSymbol: measured.value.length <= 16, symbolSize: 6, connectNulls: false,
    lineStyle: { width: 3 },
    areaStyle: { color: { type: 'linear', x: 0, y: 0, x2: 0, y2: 1, colorStops: [
      { offset: 0, color: '#51a57c55' }, { offset: 1, color: '#51a57c08' },
    ] } },
  }],
}))

function shiftDate(step) {
  const target = new Date(`${date.value}T12:00:00Z`)
  if (windowType.value === 'MONTH') {
    target.setUTCDate(1)
    target.setUTCMonth(target.getUTCMonth() + step)
  } else target.setUTCDate(target.getUTCDate() + step * (windowType.value === 'WEEK' ? 7 : 1))
  return target.toISOString().slice(0, 10)
}
function future(input) {
  const local = [input.getFullYear(), input.getMonth() + 1, input.getDate()]
  return local.map(value => String(value).padStart(2, '0')).join('-') > today.value
}
function pointStatus(bucket) {
  if (bucket.sampleCount) return '已采集'
  return Date.parse(bucket.bucketStart) > clock.value ? '未到时段' : '缺测'
}
async function reload() {
  const marker = ++request
  if (!date.value) return
  clock.value = Date.now()
  loading.value = true
  error.value = ''
  buckets.value = []
  try {
    const result = await api.get(props.endpoint, { params: { metricCode: metricCode.value, date: date.value, window: windowType.value } })
    if (marker === request) buckets.value = result.items
  } catch (failure) {
    if (marker === request) error.value = failure.message
  } finally {
    if (marker === request) loading.value = false
  }
}
watch(() => props.endpoint, () => {
  date.value = lastMeasuredDay.value
}, { immediate: true })
watch([() => props.endpoint, date, windowType, metricCode], reload, { immediate: true })
defineExpose({ reload })
</script>

<template>
  <section class="panel trend-panel">
    <header class="trend-head">
      <div>
        <h2><TrendCharts class="ui-icon" aria-hidden="true" />环境趋势</h2>
        <p>{{ windowType === 'DAY' ? '按小时汇总' : '按日汇总' }} · 北京时间<span v-if="rangeText"> · {{ rangeText }}</span></p>
      </div>
      <el-radio-group v-model="windowType" aria-label="趋势时段">
        <el-radio-button value="DAY">日</el-radio-button><el-radio-button value="WEEK">周</el-radio-button><el-radio-button value="MONTH">月</el-radio-button>
      </el-radio-group>
    </header>
    <div class="trend-controls">
      <div class="trend-metrics" role="group" aria-label="趋势指标">
        <button v-for="(item, code) in metrics" :key="code" type="button" :aria-pressed="code === metricCode" @click="metricCode = code">{{ item.label }}</button>
      </div>
      <div class="trend-dates">
        <el-button :icon="ArrowLeft" :aria-label="'上一' + periodName" @click="date = shiftDate(-1)" />
        <el-date-picker v-model="date" type="date" value-format="YYYY-MM-DD" :clearable="false" :disabled-date="future" aria-label="趋势基准日期" />
        <el-button :icon="ArrowRight" :aria-label="'下一' + periodName" :disabled="!canAdvance" @click="date = shiftDate(1)" />
        <el-button :icon="Calendar" @click="date = recentComplete">最近完整{{ periodName }}</el-button>
        <el-button link type="primary" @click="date = lastMeasuredDay">最近采集日</el-button>
      </div>
    </div>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <el-button v-if="error" link type="primary" @click="reload">重试</el-button>
    <div v-else-if="loading" class="trend-loading muted" role="status">正在读取趋势…</div>
    <template v-else>
      <dl class="trend-summary">
        <div><dt>有效样本</dt><dd>{{ sampleCount }} <small>笔</small></dd></div>
        <div><dt>已采集时段</dt><dd>{{ measured.length }} <small>/ {{ elapsed }} {{ windowType === 'DAY' ? '小时' : '天' }}</small></dd></div>
        <div><dt>最近时段均值</dt><dd>{{ latest?.average ?? '—' }} <small v-if="latest">{{ metric.unit }} · {{ timeLabel(latest.bucketStart) }}</small></dd></div>
      </dl>
      <div v-if="sampleCount" class="trend-chart"><ChartSurface :options="chart" :label="`${metric.label}${periodName}趋势`" /></div>
      <el-empty v-else description="所选时段暂无有效观测" :image-size="64" />
      <details v-if="buckets.length" class="trend-details">
        <summary>查看时段明细</summary>
        <div class="trend-table-scroll">
          <table>
            <thead><tr><th scope="col">时段</th><th scope="col">均值（{{ metric.unit }}）</th><th scope="col">样本数</th><th scope="col">状态</th></tr></thead>
            <tbody>
              <tr v-for="bucket in buckets" :key="bucket.bucketStart">
                <th scope="row">{{ timeLabel(bucket.bucketStart) }}</th><td>{{ bucket.average ?? '—' }}</td><td>{{ bucket.sampleCount }}</td><td>{{ pointStatus(bucket) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </details>
    </template>
  </section>
</template>

<style scoped>
.trend-panel{min-width:0}
.trend-head,.trend-controls,.trend-dates,.trend-metrics{display:flex;flex-wrap:wrap;align-items:center;gap:10px}
.trend-head{justify-content:space-between;margin-bottom:13px}
.trend-head h2{margin:0;display:flex;align-items:center;gap:8px}.trend-head h2 svg{color:#21734f}
.trend-head p{margin:4px 0 0;color:var(--muted);font-size:13px}
.trend-controls{justify-content:space-between;padding:10px 0 13px;border-block:1px solid #e4ece3}
.trend-metrics{gap:5px}.trend-metrics button{border:1px solid #d6e4d8;padding:7px 10px;border-radius:8px;background:#f7faf6;color:#29563f;font:inherit;cursor:pointer}
.trend-metrics button:hover{background:#e7f2e8}.trend-metrics button[aria-pressed=true]{background:#1c674a;border-color:#1c674a;color:white;font-weight:650}
.trend-dates{gap:5px}.trend-dates :deep(.el-date-editor){width:141px}.trend-dates :deep(.el-button + .el-button){margin-left:0}
.trend-summary{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px;margin:12px 0}
.trend-summary div{min-width:0;background:#f2f8f2;border:1px solid #e1ebe0;border-radius:10px;padding:8px 10px}
.trend-summary dt{font-size:12px;color:#50685a}.trend-summary dd{margin:1px 0 0;color:#18563c;font-family:var(--number-font);font-size:22px;font-weight:750;overflow-wrap:anywhere}
.trend-summary small{font-weight:500;font-size:12px;color:var(--muted)}
.trend-chart{padding:3px 0;background:linear-gradient(#fbfdfa,#fff);border-radius:12px}
.trend-loading{display:grid;place-items:center;min-height:170px}
.trend-details{border-top:1px solid #e4ece3;padding-top:8px}
.trend-details summary{width:fit-content;padding:6px 4px;cursor:pointer;color:#176344;font-weight:650}
.trend-table-scroll{overflow:auto;max-height:260px}.trend-details table{width:100%;border-collapse:collapse;text-align:left;font-variant-numeric:tabular-nums}
.trend-details th,.trend-details td{padding:6px;border-bottom:1px solid #e6eee7}.trend-details thead{position:sticky;top:0;background:#edf5ed}
@media(max-width:480px){.trend-summary{gap:4px}.trend-summary div{padding:6px}.trend-summary dd{font-size:18px}.trend-summary small{display:block}.trend-dates :deep(.el-button){padding:0 7px}}
</style>
