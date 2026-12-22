<script setup>
import { onMounted, ref } from 'vue'
import { Location, TrendCharts } from '@element-plus/icons-vue'
import { useRoute, useRouter } from 'vue-router'
import MonitoringTrend from '../../components/MonitoringTrend.vue'
import StatusTag from '../../components/StatusTag.vue'
import { api } from '../../api/client'
import { displayTime, stages } from '../../plant'

const route = useRoute()
const router = useRouter()
const options = ref([])
const selected = ref(null)
const batchId = ref('')
const loading = ref(false)
const failure = ref('')

async function load() {
  failure.value = ''
  loading.value = true
  try {
    const data = await api.get('/public-growth/batches', { params: { pageSize: 100 } })
    options.value = data.items
    const requested = typeof route.query.batchId === 'string' ? route.query.batchId : ''
    let row = options.value.find(item => item.batchId === requested)
    if (requested && !row) {
      row = await api.get(`/public-growth/batches/${requested}`)
      options.value = [row, ...options.value]
    }
    selected.value = row || options.value.find(item => item.latestObservedAt) || options.value[0] || null
    batchId.value = selected.value?.batchId || ''
  } catch (error) { failure.value = error.message }
  finally { loading.value = false }
}
function select(id) {
  failure.value = ''
  selected.value = options.value.find(item => item.batchId === id) || null
  router.replace({ query: { batchId: id } })
}
onMounted(load)
</script>

<template>
  <header class="public-monitor-hero">
    <div><h1>公开环境监测</h1><p>选择一个公开批次，比较六项环境指标的日、周和月均值。</p></div>
    <TrendCharts class="ui-icon" aria-hidden="true" />
  </header>
  <section class="panel public-monitor-select" aria-label="选择公开批次">
    <div class="public-monitor-filter">
      <label for="public-batch">公开地块</label>
      <el-select id="public-batch" v-model="batchId" aria-label="公开地块" :loading="loading" placeholder="选择公开批次" filterable @change="select">
        <el-option v-for="row in options" :key="row.batchId" :value="row.batchId" :label="`${row.plotName} · ${row.cultivarName}`" />
      </el-select>
    </div>
    <div v-if="selected" class="public-monitor-context">
      <Location class="ui-icon" aria-hidden="true" /><span>{{ stages[selected.stageCode] }}</span>
      <StatusTag :value="selected.growthStatus" />
      <RouterLink :to="`/growth/${selected.batchId}`">查看批次详情</RouterLink>
      <small v-if="selected.latestObservedAt">最近采集 {{ displayTime(selected.latestObservedAt) }}</small>
    </div>
  </section>
  <template v-if="failure"><el-alert :title="failure" type="warning" :closable="false" /><el-button link type="primary" @click="load">重试</el-button></template>
  <MonitoringTrend v-if="selected" :key="selected.batchId" :endpoint="`/public-growth/batches/${selected.batchId}/trend`" :latest-at="selected.latestObservedAt || undefined" />
  <el-empty v-else-if="!failure && !loading" description="暂无公开批次" />
</template>

<style scoped>
.public-monitor-hero{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:16px;padding:clamp(17px,3vw,33px);border-radius:16px;background:linear-gradient(105deg,#14392b,#275f44);color:#fff}
.public-monitor-hero h1,.public-monitor-hero p{margin:0}.public-monitor-hero p{margin-top:4px;color:#dbefe1}
.public-monitor-hero svg{width:46px;height:46px;padding:9px;border-radius:12px;background:#ffffff1a}
.public-monitor-select,.public-monitor-filter,.public-monitor-context{display:flex;flex-wrap:wrap;align-items:center;gap:9px}
.public-monitor-select{justify-content:space-between}.public-monitor-filter label{font-weight:650}
.public-monitor-filter :deep(.el-select){width:min(275px,calc(100vw - 75px))}
.public-monitor-context{color:var(--muted)}.public-monitor-context a{color:#176344;font-weight:650}.public-monitor-context small{color:var(--muted)}
</style>
