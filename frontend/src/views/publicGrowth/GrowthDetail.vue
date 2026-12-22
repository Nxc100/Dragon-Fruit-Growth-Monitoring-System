<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ArrowLeft, Calendar, Clock, Star, TrendCharts } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import StatusTag from '../../components/StatusTag.vue'
import PhotoCredit from '../../components/PhotoCredit.vue'
import { photos, varietyPhoto } from '../../assets/photos/catalog'
import { displayTime, stages } from '../../plant'

const route=useRoute(), data=ref(null), error=ref(''), loading=ref(false), retry=ref(0)
const unavailable=ref(false), sample=ref('')
const sampleBusy = ref(false), sampleError = ref('')
const samplePhoto = computed(() => varietyPhoto(data.value?.coverImagePath, data.value?.cultivarName))
const saved=ref(false), saving=ref(false), favoriteReady=ref(false)
const stagePhoto = computed(() => {
  const stage = data.value?.stageCode
  if (stage === 'FLOWERING') return photos.flower
  if (stage === 'FRUIT_SET' || stage === 'HARVEST') return photos.fruit
  return photos.orchard
})
let request=0
async function loadFavorite(id, marker) {
  favoriteReady.value = false
  try {
    const state = await api.get(`/me/growth-favorites/${id}`)
    if (marker === request) { saved.value = state.saved; favoriteReady.value = true }
  } catch { /* the batch remains readable if favorites are temporarily unavailable */ }
}
async function toggleFavorite() {
  if (saving.value || !favoriteReady.value) return
  const marker = request
  saving.value = true
  try {
    if (saved.value) await api.delete(`/me/growth-favorites/${data.value.batchId}`)
    else await api.put(`/me/growth-favorites/${data.value.batchId}`)
    if (marker === request) {
      saved.value = !saved.value
      ElMessage.success(saved.value ? '已收藏批次' : '已取消收藏')
    }
  } catch (error) { ElMessage.error(error.message) }
  finally { saving.value = false }
}
function refreshFavorite(event) {
  if (event.detail === 'favorites' && data.value) loadFavorite(data.value.batchId, request)
}
onMounted(() => window.addEventListener('dfg:assistant-change', refreshFavorite))
function releaseSample(){
  if(sample.value) URL.revokeObjectURL(sample.value)
  sample.value=''
}
async function openSample(event){
  if ((event && !event.currentTarget.open) || sample.value || sampleBusy.value || !data.value) return
  const marker = request
  sampleBusy.value = true
  sampleError.value = ''
  try{
    const image=await api.get(`/public-growth/batches/${data.value.batchId}/sample-image`,{responseType:'blob'})
    if(marker===request) sample.value=URL.createObjectURL(image)
  } catch (error) {
    if(marker===request) sampleError.value=error.message
  } finally {
    if(marker===request) sampleBusy.value=false
  }
}
watch([()=>route.params.id,retry],async ([id])=>{
  const marker=++request
  loading.value=true;error.value='';unavailable.value=false;data.value=null;releaseSample()
  sampleBusy.value=false;sampleError.value=''
  try{
    const result=await api.get(`/public-growth/batches/${id}`)
    if(marker!==request) return
    data.value=result
    loadFavorite(id, marker)
  }
  catch(e){
    if(marker!==request) return
    unavailable.value=e.status===404
    error.value=unavailable.value?'该批次当前不可查看':e.message
  }
  finally{if(marker===request)loading.value=false}
},{immediate:true})
onUnmounted(()=>{++request;releaseSample();window.removeEventListener('dfg:assistant-change', refreshFavorite)})
</script>
<template>
  <RouterLink class="back-link" :to="{path:'/growth',query:route.query}"><ArrowLeft aria-hidden="true" class="ui-icon" />返回公开列表</RouterLink>
  <section v-if="error" class="panel">
    <h1>公开生长详情</h1><el-alert :type="unavailable ? 'info' : 'error'" :title="error" :closable="false" />
    <el-button v-if="!unavailable" class="retry-button" @click="retry++">重试</el-button>
  </section>
  <div v-else-if="!data" class="panel" v-loading="loading" role="status">正在读取详情</div>
  <template v-if="data">
    <header class="detail-hero">
      <div><span class="cultivar-label">{{ data.cultivarName }}</span><h1>{{ data.plotName }}</h1><small>批次 #{{ data.batchId }}</small></div>
      <div class="detail-status"><span>当前生长状态</span><StatusTag :value="data.growthStatus" />
        <el-button :icon="Star" :type="saved ? 'success' : 'default'" :loading="saving" :disabled="!favoriteReady" @click="toggleFavorite">{{ saved ? '取消收藏' : '收藏批次' }}</el-button>
        <RouterLink class="detail-monitor" :to="{ path: '/growth/monitoring', query: { batchId: data.batchId } }">查看环境趋势</RouterLink>
      </div>
    </header>
    <div class="detail-grid">
      <div>
        <section class="panel">
          <h2>公开简介</h2><p>{{ data.publicSummary || '暂无公开简介' }}</p>
          <h2>品种简介</h2><p>{{ data.cultivarDescription || '暂无品种简介' }}</p>
          <details v-if="samplePhoto" :key="data.batchId" class="sample-preview" @toggle="openSample">
            <summary>查看演示样图</summary>
            <figure v-if="sample">
              <img :src="sample" :alt="samplePhoto.alt" />
              <figcaption><span>{{ samplePhoto.alt }} · 品种参考</span><PhotoCredit :photo="samplePhoto" /></figcaption>
            </figure>
            <p v-else-if="sampleBusy" role="status">正在读取品种照片…</p>
            <div v-else-if="sampleError" class="sample-error"><span>{{ sampleError }}</span><el-button link type="primary" @click="openSample()">重试</el-button></div>
          </details>
        </section>
        <section class="panel detail-information">
          <div><TrendCharts class="ui-icon" aria-hidden="true" /><div><small>当前阶段</small><strong>{{ stages[data.stageCode] }}</strong></div></div>
          <div><Calendar class="ui-icon" aria-hidden="true" /><div><small>最近更新</small><strong>{{ displayTime(data.updatedAt) }}</strong></div></div>
          <div v-if="data.latestObservedAt"><Clock class="ui-icon" aria-hidden="true" /><div><small>最近采集</small><strong>{{ displayTime(data.latestObservedAt) }}</strong></div></div>
        </section>
        <figure class="batch-photo">
          <img :src="stagePhoto.src" :alt="stagePhoto.alt" loading="lazy" />
          <figcaption>阶段参考图 <PhotoCredit :photo="stagePhoto" /></figcaption>
        </figure>
      </div>
      <section class="panel detail-timeline">
        <h2>阶段时间线</h2>
        <el-timeline>
          <el-timeline-item v-for="stage in data.stages" :key="stage.stageCode" :timestamp="displayTime(stage.startedAt)"
            :type="stage.stageCode === data.stageCode ? 'primary' : 'info'" placement="bottom">
            {{ stages[stage.stageCode] }} <span v-if="stage.stageCode === data.stageCode" class="current-stage">当前</span>
          </el-timeline-item>
        </el-timeline>
      </section>
    </div>
  </template>
</template>

<style scoped>
.detail-status{flex-wrap:wrap}
.detail-monitor{color:#f3fff5;text-decoration:underline;text-underline-offset:3px;padding:6px 0}
.sample-preview figure{margin:10px 0 0}
.sample-preview figure img{display:block;width:100%;height:clamp(165px,22vw,330px);object-fit:contain;background:#f6f8f4;border-radius:9px}
.sample-preview figcaption,.sample-error{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:6px;padding:7px 0;color:var(--muted);font-size:12px}
.batch-photo{background:#fff;border:1px solid #d9e5d9;border-radius:14px;overflow:hidden;margin:14px 0 0}
.batch-photo img{width:100%;height:clamp(145px,20vw,225px);object-fit:cover;object-position:center 50%;display:block}
.batch-photo figcaption{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:9px 12px;font-size:12px;color:#456351}
.back-link { display:inline-flex; align-items:center; gap:5px; padding-block:5px; margin-bottom:13px; font-weight:650; }
.back-link:hover { text-decoration:underline; }
.detail-hero { display:flex; gap:14px; flex-wrap:wrap; align-items:flex-end; justify-content:space-between; padding:clamp(18px,3.2vw,42px); margin-bottom:16px; border-radius:var(--radius); color:#f4fbf1; background:radial-gradient(ellipse at 85% 125%,#437251,transparent 51%),linear-gradient(102deg,#153629,#27513b); }
.detail-hero h1 { margin:9px 0 0; font-size:clamp(26px,3.2vw,43px); }
.cultivar-label { display:inline-block; font-weight:650; border-radius:6px; padding:4px 8px; color:#842147; background:#fcebf3; }
.detail-status { display:flex; gap:8px; align-items:center; color:#d3e9da; }
.detail-grid { display:grid; grid-template-columns:minmax(0,1.58fr) minmax(0,1fr); align-items:start; gap:16px; }
.detail-grid p { color:var(--muted); line-height:1.85; }
.detail-timeline :deep(.el-timeline) { padding-left:10px; }
.detail-timeline :deep(.el-timeline-item__content) { font-weight:650; }
.detail-timeline :deep(.el-timeline-item__timestamp) { color:var(--muted); }
.current-stage { display:inline-block; margin-left:4px; font-size:11px; padding:3px 7px; background:#eaf5ed; color:var(--leaf); border-radius:5px; }
.detail-information { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,175px),1fr)); gap:16px; }
.detail-information > div { display:flex; gap:7px; align-items:flex-start; }
.detail-information svg { color:var(--leaf); }
.detail-information small, .detail-information strong { display:block; }
.detail-information small { color:var(--muted); margin-bottom:4px; }
.sample-preview { color:var(--leaf); }
.sample-preview summary { cursor:pointer; width:fit-content; padding-block:5px; }
.sample-preview img { display:block; margin-top:8px; border:1px solid var(--line); border-radius:8px; object-fit:contain; }
.retry-button { margin-top:12px; }
@media(max-width:730px) { .detail-grid { grid-template-columns:minmax(0,1fr); } }
</style>
