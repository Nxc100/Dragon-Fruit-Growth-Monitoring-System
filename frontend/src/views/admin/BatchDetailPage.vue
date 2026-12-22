<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { useCommand } from '../../api/queries'
import StatusTag from '../../components/StatusTag.vue'
import BatchTimeline from '../../components/BatchTimeline.vue'
import RecordsPage from '../common/RecordsPage.vue'
import { displayTime, stages } from '../../plant'

const route = useRoute()
const command = useCommand()
const item = ref(null)
const loading = ref(true)
const error = ref('')
const saving = ref(false)
const dialog = ref('')
const reason = ref('')
const failed = ref('')
const form = reactive({ note:'',publicSummary:'' })
const labels = { 'advance-stage':'推进阶段',archive:'归档批次',terminate:'终止批次',publish:'发布公开状态',unpublish:'撤下展示' }
const active = computed(() => item.value?.batchStatus === 'ACTIVE')
const upcoming = computed(() => { const step = Object.keys(stages).indexOf(item.value?.stage.stageCode); return Object.values(stages)[step+1] })
async function load(replaceForm=true) {
  loading.value=true; error.value=''
  try {
    item.value=await api.get(`/admin/batches/${route.params.id}`)
    if(replaceForm) Object.assign(form,{note:item.value.note || '',publicSummary:item.value.publicSummary || ''})
  } catch(e) { error.value=e.message } finally { loading.value=false }
}
watch(() => route.params.id,() => load(),{immediate:true})
async function save() {
  if (saving.value) return
  saving.value=true
  try {
    await api.patch(`/admin/batches/${item.value.id}`,{...form,expectedVersion:item.value.rowVersion})
    ElMessage.success('批次资料已保存'); await load()
  } catch(e) { ElMessage.error(e.message) } finally { saving.value=false }
}
function open(kind) { dialog.value=kind; reason.value=''; failed.value='' }
async function act(kind) {
  if(saving.value) return
  if(!['advance-stage','terminate'].includes(kind)) {
    try { await ElMessageBox.confirm(`${item.value.batchCode} · ${kind==='archive'?'归档后档案只读，并释放地块。':kind==='publish'?'普通用户将能查看公开状态。':'公开列表和详情将关闭。'}`,labels[kind],{confirmButtonText:labels[kind],cancelButtonText:'取消'}) }
    catch { return }
  }
  saving.value=true; failed.value=''
  try {
    await command('POST',`/admin/batches/${item.value.id}/${kind}`,{expectedVersion:item.value.rowVersion,reason:reason.value})
    ElMessage.success('批次状态已更新'); dialog.value=''; await load()
  } catch(e) { failed.value=e.message; if(!dialog.value) ElMessage.error(e.message) } finally { saving.value=false }
}
</script>

<template>
  <div class="page-head"><h1>批次档案</h1><RouterLink to="/admin/batches">返回批次列表</RouterLink></div>
  <el-alert v-if="error" :title="error" type="error" /><section v-else-if="loading&&!item" class="panel" v-loading="loading">正在读取档案</section>
  <template v-if="item">
    <section class="panel">
      <div class="page-head"><h2>{{ item.batchCode }} · {{ item.plotName }}</h2><StatusTag :value="item.batchStatus" /></div>
      <p>{{ item.cultivarName }} · {{ stages[item.stage.stageCode] }} · {{ item.plantingDate }}</p>
      <el-space wrap>
        <RouterLink :to="{path:'/admin/monitoring',query:{batchId:item.id}}">环境监测</RouterLink>
        <RouterLink :to="{path:'/admin/alerts',query:{batchId:item.id,status:'OPEN'}}">未结预警 {{ item.activeAlertCount }} 条</RouterLink>
        <span>有效采收 {{ item.validHarvestCount }} 次 · {{ item.harvestKg }} kg</span>
      </el-space>
      <p v-if="item.endedAt" class="muted">结束时间 {{ displayTime(item.endedAt) }} {{ item.endReason }}</p>
    </section>
    <section class="panel">
      <div class="page-head"><h2>阶段时间线</h2><el-button v-if="active && upcoming" @click="open('advance-stage')">推进阶段</el-button></div>
      <el-timeline><el-timeline-item v-for="stage in item.stages" :key="stage.id" :timestamp="displayTime(stage.startedAt)">{{ stages[stage.stageCode] }} · {{ stage.operatorName }}<p v-if="stage.changeNote" class="muted">{{ stage.changeNote }}</p></el-timeline-item></el-timeline>
      <el-space v-if="active" wrap><el-button @click="act('archive')">归档批次</el-button><el-button type="danger" plain @click="open('terminate')">终止批次</el-button></el-space>
    </section>
    <section class="panel">
      <div class="page-head"><h2>公开展示</h2><el-tag :type="item.isPublished ? 'success' : 'info'">{{ item.isPublished ? '已发布' : '未发布' }}</el-tag></div>
      <el-form label-position="top" class="form-max" @submit.prevent="save">
        <el-form-item label="内部备注"><el-input v-model="form.note" :disabled="!active" type="textarea" maxlength="500" /></el-form-item>
        <el-form-item label="公开简介"><el-input v-model="form.publicSummary" :disabled="!active" type="textarea" maxlength="1000" /></el-form-item>
        <el-space wrap><el-button v-if="active" native-type="submit" :loading="saving">保存批次资料</el-button><el-button @click="open('preview')">公开预览</el-button>
        <el-button v-if="active" type="primary" :disabled="form.publicSummary !== (item.publicSummary || '')" @click="act(item.isPublished ? 'unpublish' : 'publish')">{{ item.isPublished ? '撤下展示' : '发布公开状态' }}</el-button></el-space>
      </el-form>
    </section>
    <section class="panel"><BatchTimeline :key="`${item.id}-${item.rowVersion}`" :batch-id="item.id" /></section>
    <section class="panel"><RecordsPage :key="item.id" :batch-id="item.id" :readonly="!active" compact @changed="load(false)" /></section>
  </template>
  <el-dialog :model-value="Boolean(dialog)" :title="dialog==='preview' ? '公开预览' : labels[dialog]" width="min(560px,94vw)" :close-on-click-modal="false" @update:model-value="v => { if(!v) dialog='' }">
    <template v-if="dialog==='preview' && item"><h2>{{ item.publicPreview.plotName }} · {{ item.publicPreview.cultivarName }}</h2><p>{{ item.publicPreview.cultivarDescription }}</p><p>{{ stages[item.publicPreview.stageCode] }} <StatusTag :value="item.publicPreview.growthStatus" /></p><p>{{ form.publicSummary || '暂无公开简介' }}</p><p class="muted">更新于 {{ displayTime(item.publicPreview.updatedAt) }}</p></template>
    <el-form v-else label-position="top" @submit.prevent="act(dialog)">
      <el-alert v-if="failed" :title="failed" type="error" :closable="false" />
      <p v-if="dialog==='advance-stage'">将推进到{{ upcoming }}。当前未结预警 {{ item?.activeAlertCount }} 条。</p>
      <p v-if="dialog==='terminate'">终止会撤下公开展示、结清 {{ item?.activeAlertCount }} 条未结预警并释放地块。</p>
      <el-form-item label="变更说明" required><el-input v-model="reason" type="textarea" maxlength="500" /></el-form-item>
      <el-button :type="dialog==='terminate' ? 'danger' : 'primary'" native-type="submit" :loading="saving">确认{{ labels[dialog] }}</el-button>
    </el-form>
  </el-dialog>
</template>
