<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { useCommand, usePage } from '../../api/queries'
import MonitoringTrend from '../../components/MonitoringTrend.vue'
import ObservationValues from '../../components/ObservationValues.vue'
import PagePager from '../../components/PagePager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { aiSources, displayTime, metrics, sources, stages } from '../../plant'
import { useSession } from '../../stores/session'
import ResponsiveDateRange from '../../components/ResponsiveDateRange.vue'

const session=useSession(), route=useRoute(), router=useRouter(), send=useCommand()
const prefix=computed(()=>session.user?.roleCode==='ADMIN'?'/admin':'/technician')
const technician=computed(()=>session.user?.roleCode==='TECHNICIAN')
const batches=ref([]), plots=ref([]), plot=ref(route.query.plotId), batchId=ref(route.query.batchId), latest=ref(null), batch=ref(null)
const modal=ref(''), detail=ref(null), interpretation=ref(null), interpreting=ref(false), form=reactive({measurements:{},note:'',correctionReason:'',source:'MANUAL'})
const context=ref(null), lastSuccess=ref(null), failure=ref(''), generalError=ref(''), trendPanel=ref(null), saving=ref(false)
const historyFilters=reactive({dates:null,source:undefined,state:undefined,metricCode:'AIR_TEMPERATURE'})
const history=usePage(()=>`/monitoring/batches/${batchId.value}/observations`,()=>({startDate:historyFilters.dates?.[0],endDate:historyFilters.dates?.[1],source:historyFilters.source,state:historyFilters.state}))
const active=computed(()=>batch.value?.id===batchId.value && batch.value?.batchStatus==='ACTIVE')
const metricItems=Object.entries(metrics).map(([code,metric])=>({code,...metric}))
let latestRequest=0, timer
let refreshing=false
function defaultBatch() {
  const choices=batches.value.filter(item=>!plot.value || item.plotId===plot.value)
  return (choices.find(item=>item.batchStatus==='ACTIVE') || choices[0])?.id
}
async function initialize() {
  try {
    const [p,b]=await Promise.all([api.get('/monitoring/plots',{params:{pageSize:100}}),api.get('/monitoring/batches',{params:{pageSize:100}})])
    plots.value=p.items; batches.value=b.items
    if(!batchId.value) batchId.value=defaultBatch()
    await refresh()
    if(route.query.mode==='sample' && technician.value && active.value) await openSample()
  } catch(e) { generalError.value=e.message }
}
onMounted(()=>{ initialize(); timer=setInterval(()=>refreshLatest(),30000) })
onUnmounted(()=>clearInterval(timer))
watch(()=>route.query.batchId, value=>{ if(value && value!==batchId.value){batchId.value=value; refresh()} })
watch(()=>route.query.plotId, value=>{plot.value=value})
async function setPlot() { batchId.value=defaultBatch(); await setBatch() }
async function setBatch() { await router.replace({query:{plotId:plot.value,batchId:batchId.value}}); await refresh() }
async function refresh() {
  if (!batchId.value) { latest.value = null; batch.value = null; return }
  const currentTrend = batch.value?.id === batchId.value ? trendPanel.value : null
  await Promise.all([refreshLatest(), history.load(1), currentTrend?.reload()])
}
async function refreshLatest() {
  if(!batchId.value || refreshing) return
  refreshing=true
  const id=batchId.value, marker=++latestRequest
  try {
    const [b,o]=await Promise.all([api.get(`/monitoring/batches/${id}`),api.get(`/monitoring/batches/${id}/latest-observation`)])
    if(marker===latestRequest && id===batchId.value) { batch.value=b; latest.value=o; generalError.value=''; lastSuccess.value=Date.now() }
  } catch(e) { if(id===batchId.value){ generalError.value=e.message; if(e.status===404||e.status===403){batch.value=null;latest.value=null} } }
  finally { refreshing=false; if(id!==batchId.value) refreshLatest() }
}
async function openSample() {
  try {
    context.value=await api.get(`/monitoring/batches/${batchId.value}/observation-context`)
    Object.assign(form,{measurements:Object.fromEntries(metricItems.map(metric=>[metric.code,''])),note:'',correctionReason:'',source:'MANUAL'})
    failure.value=''; modal.value='sample'
  } catch(e) { ElMessage.error(e.message) }
}
function preset(which) { Object.assign(form.measurements,context.value[which]); form.source='DEMO' }
async function openDetail(row) {
  try { detail.value=await api.get(`/monitoring/observations/${row.id}`); interpretation.value=null; failure.value=''; modal.value='detail' }
  catch(e) { ElMessage.error(e.message) }
}
function openCorrection() {
  const row=detail.value
  context.value={ranges:row.thresholdSnapshot}
  Object.assign(form,{measurements:Object.fromEntries(metricItems.map(metric=>[metric.code,row[metric.field]])),note:row.note || '',correctionReason:''})
  failure.value=''; modal.value='correct'
}
async function save() {
  if(saving.value) return
  const invalid=metricItems.find(metric=>!/^[-]?[0-9]{1,10}(\.[0-9]{1,2})?$/.test(String(form.measurements[metric.code])))
  if(invalid) { failure.value=`请填写有效的${invalid.label}，最多两位小数`; return }
  const correcting=modal.value==='correct'
  const title=correcting?'确认更正观测':'确认提交观测'
  const exceptions=metricItems.filter(metric=>{const v=Number(form.measurements[metric.code]),r=context.value.ranges[metric.code];return v<Number(r.lower)||v>Number(r.upper)})
  try { await ElMessageBox.confirm(exceptions.length?`以下指标可能越界：${exceptions.map(m=>m.label).join('、')}。请核对录入值。`:'六项指标均处于当前参考区间。',title,{confirmButtonText:title,cancelButtonText:'返回核对'}) }
  catch { return }
  saving.value=true; failure.value=''
  try {
    let payload={measurements:form.measurements,note:form.note}
    if(correcting) payload={...payload,correctionReason:form.correctionReason}
    else payload={...payload,stageRecordId:context.value.stageRecordId,thresholdVersion:context.value.thresholdVersion,source:form.source}
    detail.value=await send('POST',correcting?`/technician/observations/${detail.value.id}/correct`:`/technician/batches/${batchId.value}/observations`,payload)
    interpretation.value=null; modal.value='detail'; await refresh(); ElMessage.success('观测已保存')
  } catch(e) {
    failure.value=e.message
    if(e.code==='CONFIG_CHANGED'&&!correcting) {
      try { context.value=await api.get(`/monitoring/batches/${batchId.value}/observation-context`) } catch(next) { failure.value=next.message }
    }
  } finally { saving.value=false }
}
async function explain() {
  const id=detail.value.id; interpreting.value=true; failure.value=''
  try { const explanation=await api.post(`/technician/observations/${id}/interpretation`, null, {timeout:18000}); if(detail.value?.id===explanation.observationId) interpretation.value=explanation }
  catch(e) { failure.value=e.message } finally { interpreting.value=false }
}
</script>

<template>
  <div class="page-head"><h1>环境监测</h1><el-button v-if="technician && active" type="primary" @click="openSample">录入观测</el-button></div>
  <section class="panel">
    <div class="filter-bar">
      <el-select v-model="plot" placeholder="全部地块" aria-label="监测地块" clearable filterable @change="setPlot"><el-option v-for="item in plots" :key="item.id" :value="item.id" :label="item.name" /></el-select>
      <el-select v-model="batchId" placeholder="选择批次" aria-label="监测批次" filterable @change="setBatch"><el-option v-for="item in batches.filter(b=>!plot||b.plotId===plot)" :key="item.id" :value="item.id" :label="`${item.plotName} · ${item.batchCode}`" /></el-select>
      <el-button @click="refresh">刷新</el-button><small v-if="lastSuccess" class="muted">最近刷新 {{ displayTime(lastSuccess) }}</small>
    </div>
    <el-alert v-if="generalError" type="error" :title="generalError" :closable="false" />
    <template v-if="batch">
      <div class="page-head"><h2>{{ batch.plotName }} · {{ stages[batch.stage.stageCode] }}</h2><StatusTag :value="batch.batchStatus" /></div>
      <template v-if="latest"><p class="muted">采集时间 {{ displayTime(latest.observedAt) }} · {{ sources[latest.observationSource] }} <el-button link @click="openDetail(latest)">观测详情</el-button></p><ObservationValues :observation="latest" /></template>
      <el-empty v-else description="当前阶段暂无观测" :image-size="64" />
    </template>
    <el-empty v-else-if="!generalError" description="请选择要查看的种植批次" :image-size="64" />
  </section>
  <template v-if="batch && batch.id===batchId">
    <MonitoringTrend ref="trendPanel" :key="batchId" :endpoint="`/monitoring/batches/${batchId}/trend`" :latest-at="latest?.observedAt" />
    <section class="panel">
      <h2>观测历史</h2>
      <form class="filter-bar" @submit.prevent="history.load(1)"><ResponsiveDateRange v-model="historyFilters.dates" start-placeholder="开始日期" end-placeholder="结束日期" />
        <el-select v-model="historyFilters.metricCode" aria-label="历史指标"><el-option v-for="metric in metricItems" :key="metric.code" :value="metric.code" :label="metric.label" /></el-select>
        <el-select v-model="historyFilters.source" placeholder="全部来源" aria-label="观测来源" clearable><el-option v-for="(label,code) in sources" :key="code" :label="label" :value="code" /></el-select>
        <el-select v-model="historyFilters.state" placeholder="全部状态" aria-label="观测状态" clearable><el-option label="有效" value="VALID" /><el-option label="已更正" value="SUPERSEDED" /></el-select><el-button type="primary" native-type="submit">查询</el-button>
      </form>
      <el-alert v-if="history.error.value" type="error" :title="history.error.value" />
      <el-table v-else v-loading="history.loading.value" :data="history.page.items" empty-text="暂无观测记录">
        <el-table-column label="时间" min-width="170"><template #default="{row}">{{ displayTime(row.observedAt) }}</template></el-table-column>
        <el-table-column label="阶段" min-width="106"><template #default="{row}">{{ stages[row.stageCode] }}</template></el-table-column>
        <el-table-column :label="metrics[historyFilters.metricCode].label" min-width="115"><template #default="{row}">{{ row[metrics[historyFilters.metricCode].field] }} {{ metrics[historyFilters.metricCode].unit }} <StatusTag :value="row.judgments[historyFilters.metricCode]" /></template></el-table-column>
        <el-table-column label="来源" width="110"><template #default="{row}">{{ sources[row.observationSource] }}</template></el-table-column>
        <el-table-column label="状态" width="90"><template #default="{row}"><StatusTag :value="row.observationStatus" /></template></el-table-column>
        <el-table-column label="操作" width="78"><template #default="{row}"><el-button link type="primary" @click="openDetail(row)">查看</el-button></template></el-table-column>
      </el-table>
      <PagePager :page="history.page" @change="history.load" />
    </section>
  </template>
  <el-dialog :model-value="Boolean(modal)" :title="({detail:'观测详情',sample:'录入环境观测',correct:'更正观测'})[modal]" width="min(800px,94vw)" :close-on-click-modal="false" @update:model-value="v=>{if(!v)modal=''}">
    <el-alert v-if="failure" type="error" :title="failure" :closable="false" />
    <template v-if="modal==='detail'&&detail">
      <p>观测 #{{ detail.id }} · {{ displayTime(detail.observedAt) }} · 第 {{ detail.sampleNo }} 笔 · 版本 {{ detail.revisionNo }} <StatusTag :value="detail.observationStatus" /></p>
      <p v-if="detail.note||detail.correctionReason">{{ detail.note }} {{ detail.correctionReason }}</p>
      <ObservationValues :observation="detail" />
      <el-space wrap class="actions">
        <el-button v-if="detail.replacesObservationId" @click="openDetail({id:detail.replacesObservationId})">查看原观测</el-button>
        <el-button v-if="detail.replacementId" @click="openDetail({id:detail.replacementId})">查看更正观测</el-button>
        <el-button v-if="technician && active && detail.id===latest?.id && !detail.protectedEvidence" @click="openCorrection">更正观测</el-button>
        <el-button v-if="technician" :loading="interpreting" @click="explain">{{ interpretation ? '重新生成解读' : '生成智能解读' }}</el-button>
        <RouterLink v-for="alert in detail.alerts" :key="alert.id" :to="`${prefix}/alerts/${alert.id}`">{{ metrics[alert.metricCode].label }}预警 #{{ alert.id }}</RouterLink>
      </el-space>
      <div v-if="interpretation" class="panel"><h2>{{ aiSources[interpretation.source] }}</h2><p class="muted">依据观测 #{{ interpretation.observationId }} · {{ displayTime(interpretation.observedAt) }}</p><p class="interpretation">{{ interpretation.summary }}</p></div>
    </template>
    <el-form v-else-if="context" id="observation-form" label-position="top" @submit.prevent="save">
      <el-space v-if="modal==='sample'" wrap><el-button @click="preset('normalSample')">填入正常样例</el-button><el-button :disabled="!context.abnormalSample" @click="preset('abnormalSample')">填入异常样例</el-button><el-tag>{{ sources[form.source] }}</el-tag></el-space>
      <div class="form-grid actions"><el-form-item v-for="metric in metricItems" :key="metric.code" :label="`${metric.label}（${metric.unit}）`" required>
        <el-input v-model="form.measurements[metric.code]" inputmode="decimal" /><small class="muted">参考区间 {{ context.ranges[metric.code].lower }}–{{ context.ranges[metric.code].upper }}</small>
      </el-form-item></div>
      <el-form-item v-if="modal==='correct'" label="更正原因" required><el-input v-model="form.correctionReason" type="textarea" maxlength="500" /></el-form-item>
      <el-form-item label="备注"><el-input v-model="form.note" type="textarea" maxlength="500" /></el-form-item>
    </el-form>
    <template v-if="modal && modal!=='detail' && context" #footer>
      <el-button :disabled="saving" @click="modal=''">取消</el-button>
      <el-button type="primary" native-type="submit" form="observation-form" :loading="saving">核对并提交</el-button>
    </template>
  </el-dialog>
</template>
<style scoped>.actions { margin:14px 0; }.interpretation { white-space:pre-wrap; }</style>
