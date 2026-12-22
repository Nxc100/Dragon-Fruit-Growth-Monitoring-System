<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import { api } from '../../api/client'
import { useCommand } from '../../api/queries'
import StatusTag from '../../components/StatusTag.vue'
import { activities, aiSources, closeReasons, displayTime, metrics, stages, treatments } from '../../plant'
import { useSession } from '../../stores/session'

const route=useRoute(), session=useSession(), command=useCommand()
const isTech=computed(()=>session.user?.roleCode==='TECHNICIAN')
const base=computed(()=>isTech.value?'/technician':'/admin')
const item=ref(null), operation=ref(''), error=ref(''), failure=ref(''), saving=ref(false), loading=ref(false), analysis=ref(null), explaining=ref(false)
const form=reactive({actionCode:'IRRIGATE',measure:'',note:'',reasonCode:'',conclusion:''})
const metric=computed(()=>metrics[item.value?.metricCode])
const actionable=computed(()=>isTech.value && item.value && item.value.assigneeId===session.user.id && item.value.alertStatus!=='CLOSED')
const title=computed(()=>({ simulate:'模拟调控', treatment:'提交处置', close:'关闭预警' })[operation.value])
const commandPaths={simulate:'simulate-action',treatment:'submit-treatment',close:'close',start:'start',resume:'resume'}
const evidence=computed(()=>item.value ? [
  { title:'首次触发', item:item.value.firstObservation },{title:'最新观测',item:item.value.latestObservation},
  ...(item.value.closeObservation?[{title:'结案证据',item:item.value.closeObservation}]:[]),
] : [])

async function load() {
  loading.value=true; error.value=''
  const id=route.params.id
  try { const data=await api.get(`/monitoring/alerts/${id}`); if(id===route.params.id) item.value=data }
  catch(e) { if(id===route.params.id){error.value=e.message;item.value=null} }
  finally { loading.value=false }
}
watch(()=>route.params.id,()=>{analysis.value=null;load()},{immediate:true})
function open(kind,reason) {
  Object.assign(form,{actionCode:item.value.metricCode==='LIGHT_INTENSITY'?'SUPPLEMENT_LIGHT':item.value.metricCode==='SOIL_MOISTURE'?'IRRIGATE':'VENTILATE',
    measure:'',note:'',reasonCode:reason || '',conclusion:''})
  failure.value=''; operation.value=kind
}
async function submit(kind=operation.value) {
  if(saving.value) return
  if(['start','resume'].includes(kind)) {
    const name=kind==='start'?'开始处理':'继续处理'
    try { await ElMessageBox.confirm(`预警 #${item.value.id} · ${metric.value.label}`,name,{confirmButtonText:name,cancelButtonText:'取消'}) } catch { return }
  }
  saving.value=true; failure.value=''
  try {
    let body={expectedVersion:item.value.rowVersion}
    if(kind==='simulate') body={...body,actionCode:form.actionCode,note:form.note}
    if(kind==='treatment') body={...body,measure:form.measure,note:form.note}
    if(kind==='close') body={...body,reasonCode:form.reasonCode,conclusion:form.conclusion,evidenceObservationId:item.value.latestObservation.id}
    const result=await command('POST',`/technician/alerts/${item.value.id}/${commandPaths[kind]}`,body)
    if(kind==='simulate') ElNotification({title:'模拟调控已登记',message:`记录 #${result.recordId}。请提交处置并另行采样复测。`,duration:0})
    else ElMessage.success('预警状态已更新')
    operation.value=''; await load()
  } catch(e) { failure.value=e.message; if(!operation.value) ElMessage.error(e.message); if(e.status===409) await load() }
  finally { saving.value=false }
}
async function explain() {
  explaining.value=true
  const id=item.value.latestObservation.id
  try { const result=await api.post(`/technician/observations/${id}/interpretation`, null, {timeout:18000}); if(item.value?.latestObservation.id===result.observationId) analysis.value=result }
  catch(e) { ElMessage.error(e.message) } finally { explaining.value=false }
}
</script>
<template>
  <div class="page-head"><h1>预警详情</h1><RouterLink :to="`${base}/alerts`">返回预警列表</RouterLink></div>
  <el-alert v-if="error" :title="error" type="error" /><div v-else-if="!item" class="panel" v-loading="loading">正在读取预警</div>
  <template v-if="item">
    <section class="panel">
      <div class="page-head"><h2>{{ metric?.label }} · {{ item.plotName }}</h2><StatusTag :value="item.alertStatus" /></div>
      <p>{{ item.batchCode }} · {{ stages[item.stageCode] }} · 负责人 {{ item.assigneeName }}</p>
      <p class="muted">首次触发 {{ displayTime(item.triggeredAt) }} <template v-if="item.closedAt"> · {{ closeReasons[item.closeReason] }}于 {{ displayTime(item.closedAt) }}</template></p>
      <p v-if="item.closeConclusion">{{ item.closeConclusion }}</p>
      <el-space v-if="actionable" wrap>
        <el-button v-if="item.alertStatus==='PENDING'" type="primary" @click="submit('start')">开始处理</el-button>
        <template v-if="item.alertStatus==='PROCESSING'"><el-button @click="open('simulate')">一键模拟调控</el-button><el-button type="primary" @click="open('treatment')">提交处置</el-button></template>
        <template v-if="item.alertStatus==='WAITING_RETEST'">
          <RouterLink :to="{path:'/technician/monitoring',query:{batchId:item.batchId,mode:'sample'}}">录入复测</RouterLink>
          <el-button v-if="item.actions.canResume" @click="submit('resume')">继续处理</el-button>
          <el-button v-if="item.actions.canCloseRetest" type="primary" @click="open('close','RETEST_PASSED')">复测达标结案</el-button>
        </template>
        <el-button v-if="item.actions.canCloseCorrection" type="primary" @click="open('close','INPUT_CORRECTED')">录入更正结案</el-button>
      </el-space>
      <p v-if="actionable && item.alertStatus==='WAITING_RETEST' && !item.actions.canResume && !item.actions.canCloseRetest" class="muted">请在当前阈值下提交处置后的新观测。</p>
    </section>
    <section class="panel">
      <div class="page-head"><h2>观测证据</h2><el-button v-if="isTech" :loading="explaining" @click="explain">{{ analysis ? '重新生成解读' : '生成智能解读' }}</el-button></div>
      <div class="form-grid">
        <article class="panel" v-for="entry in evidence" :key="entry.title"><h3>{{ entry.title }} #{{ entry.item.id }}</h3>
          <p>{{ entry.item[metric.field] }} {{ metric.unit }} <StatusTag :value="entry.item.judgments[item.metricCode]" /></p>
          <p class="muted">{{ displayTime(entry.item.observedAt) }} · 阈值 {{ entry.item.thresholdSnapshot[item.metricCode].lower }}–{{ entry.item.thresholdSnapshot[item.metricCode].upper }}</p>
        </article>
      </div>
      <article v-if="analysis" class="panel"><h3>{{ aiSources[analysis.source] }}</h3><p class="muted">依据观测 #{{ analysis.observationId }} · {{ displayTime(analysis.observedAt) }}</p><p class="explanation">{{ analysis.summary }}</p></article>
    </section>
    <section class="panel"><h2>处置时间线</h2>
      <el-timeline><el-timeline-item v-for="(log,index) in item.timeline" :key="index" :timestamp="displayTime(log.actedAt)">
        <strong>{{ treatments[log.actionCode] || log.actionCode }}</strong> · {{ log.actorName || '系统' }}
        <p v-if="log.detail" class="muted">{{ [log.detail.measure, log.detail.note, activities[log.detail.activityCode], closeReasons[log.detail.reason], log.detail.conclusion].filter(Boolean).join(' · ') }}</p>
      </el-timeline-item></el-timeline>
    </section>
  </template>
  <el-dialog :model-value="Boolean(operation)" :title="title" width="min(560px,94vw)" :close-on-click-modal="false" @update:model-value="v=>{if(!v)operation=''}">
    <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
    <el-form label-position="top" @submit.prevent="submit()">
      <p>预警 #{{ item?.id }} · {{ metric?.label }}</p>
      <template v-if="operation==='simulate'"><p>本次仅登记模拟操作。请另行录入新观测完成复测。</p><el-form-item label="模拟动作" required><el-select v-model="form.actionCode"><el-option v-for="code in ['IRRIGATE','SUPPLEMENT_LIGHT','VENTILATE']" :key="code" :value="code" :label="`模拟${activities[code]}`" /></el-select></el-form-item><el-form-item label="备注"><el-input v-model="form.note" maxlength="500" /></el-form-item></template>
      <template v-if="operation==='treatment'"><el-form-item label="处置措施" required><el-input v-model="form.measure" placeholder="例如 模拟灌溉、人工措施或继续观察" maxlength="255" /></el-form-item><el-form-item label="处置说明" required><el-input v-model="form.note" type="textarea" maxlength="500" /></el-form-item></template>
      <template v-if="operation==='close'"><p>{{ closeReasons[form.reasonCode] }} · 依据观测 #{{ item?.latestObservation.id }}</p><el-form-item label="结案结论" required><el-input v-model="form.conclusion" type="textarea" maxlength="500" /></el-form-item></template>
      <el-button type="primary" native-type="submit" :loading="saving">确认{{ title }}</el-button>
    </el-form>
  </el-dialog>
</template>
<style scoped>.explanation { white-space:pre-wrap; }.form-grid > .panel { margin:0 0 12px 0; }</style>
