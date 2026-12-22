<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Calendar, Location, Search } from '@element-plus/icons-vue'
import { api } from '../../api/client'
import { usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { displayTime, stages } from '../../plant'
import { photos } from '../../assets/photos/catalog'
import PhotoCredit from '../../components/PhotoCredit.vue'

const router=useRouter(), route=useRoute()
const filterValues=()=>({keyword:route.query.keyword||'',cultivarId:route.query.cultivarId||undefined,stageCode:route.query.stageCode||undefined})
const requestedPage=()=>Number(route.query.page)||1
const filters=reactive(filterValues())
const {page,loading,error,load}=usePage('/public-growth/batches',()=>({...filters}))
const options=ref([])
const hasFilters=computed(()=>Boolean(filters.keyword || filters.cultivarId || filters.stageCode))
onMounted(async()=>{
  try { options.value=await api.get('/public-growth/cultivars') } catch { /* keyword and stage searches remain available */ }
})
watch(()=>route.fullPath,()=>{
  if(route.path!=='/growth') return
  Object.assign(filters,filterValues())
  load(requestedPage())
},{immediate:true})
function query(p=1){
  const location={path:'/growth',query:{...filters,keyword:filters.keyword||undefined,page:p>1?String(p):undefined}}
  return router.resolve(location).fullPath===route.fullPath ? load(p) : router.replace(location)
}
function reset(){Object.assign(filters,{keyword:'',cultivarId:undefined,stageCode:undefined});return query(1)}
</script>

<template>
  <header class="growth-hero">
    <img :src="photos.orchard.src" :alt="photos.orchard.alt" width="1600" height="1200" fetchpriority="high" />
    <div>
      <h1>公开生长概览</h1><p>跟踪棚区和露地批次，从一株新苗看到一季收成。</p>
      <div class="growth-hero-links">
        <RouterLink to="/growth/monitoring">查看环境监测 <ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
        <RouterLink to="/growth/guide">阅读生长手册 <ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
        <RouterLink to="/growth/favorites">我的收藏 <ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
      </div>
    </div>
    <div class="growth-credit"><PhotoCredit :photo="photos.orchard" /></div>
  </header>
  <form class="filter-bar panel growth-filters" @submit.prevent="query(1)">
    <el-input v-model="filters.keyword" :prefix-icon="Search" placeholder="品种或地块名称" aria-label="搜索公开批次" clearable />
    <el-select v-model="filters.cultivarId" placeholder="全部品种" aria-label="品种筛选" clearable><el-option v-for="item in options" :key="item.cultivarId" :value="item.cultivarId" :label="item.cultivarName" /></el-select>
    <el-select v-model="filters.stageCode" placeholder="全部阶段" aria-label="阶段筛选" clearable><el-option v-for="(label,code) in stages" :key="code" :value="code" :label="label" /></el-select>
    <el-button type="primary" native-type="submit">查询</el-button><el-button @click="reset">重置</el-button>
  </form>
  <div v-if="error" class="panel"><el-alert type="error" :title="error" :closable="false" /><el-button class="retry-button" @click="load(requestedPage())">重试</el-button></div>
  <el-empty v-else-if="!loading && !page.items.length" :description="hasFilters ? '没有匹配的公开批次' : '暂无已发布的生长批次'">
    <el-button v-if="hasFilters" @click="reset">重置筛选</el-button>
  </el-empty>
  <div v-else v-loading="loading" class="growth-cards">
    <RouterLink v-for="batch in page.items" :key="batch.batchId" :to="{path:`/growth/${batch.batchId}`,query:route.query}" class="growth-card">
      <div class="growth-card-top"><span class="growth-id"><Location class="plot-icon" aria-hidden="true" />批次 #{{ batch.batchId }}</span><StatusTag :value="batch.growthStatus" /></div>
      <h2>{{ batch.plotName }}</h2>
      <div class="growth-card-labels"><span class="cultivar-pill">{{ batch.cultivarName }}</span><span class="stage-pill">{{ stages[batch.stageCode] }}</span></div>
      <div class="growth-card-foot"><small><Calendar class="ui-icon" aria-hidden="true" />更新于 {{ displayTime(batch.updatedAt) }}</small><ArrowRight class="ui-icon" aria-hidden="true" /></div>
    </RouterLink>
  </div>
  <PagePager :page="page" @change="query" />
</template>
<style scoped>
.growth-hero { position:relative; isolation:isolate; overflow:hidden; display:flex; align-items:center; min-height:265px; padding:clamp(22px,4.2vw,58px); background:#132d23; color:#f3fff1; border-radius:var(--radius); }
.growth-hero::after { content:''; position:absolute; inset:0; z-index:-1; background:linear-gradient(90deg,#132d23 23%,#132d23f5 42%,#132d2350 71%,transparent); }
.growth-hero img { position:absolute; z-index:-2; inset:0 0 0 auto; width:62%; height:100%; object-fit:cover; object-position:56% 46%; }
.growth-hero h1 { font-size:clamp(26px,3vw,42px); margin-bottom:9px; }
.growth-hero p { color:#ccdfd0; margin:0; text-wrap:balance; }
.growth-hero-links{display:flex;gap:8px;flex-wrap:wrap;margin-top:16px}
.growth-hero-links a{display:flex;align-items:center;gap:5px;min-height:39px;border:1px solid #bbdcc09e;padding:5px 9px;border-radius:9px;background:#1a4937;color:#f3fff1;font-weight:650}
.growth-hero-links a:hover{background:#246a4d}
.growth-credit{position:absolute;bottom:8px;right:9px;color:white;background:#103024e5;border-radius:5px;padding:4px 7px}
.growth-id{display:flex;align-items:center;gap:6px;font-size:12px;color:#476457}
.growth-filters { margin:18px 0; padding:14px; }
.growth-filters > .el-input { width:250px; }
.growth-cards { display:grid; grid-template-columns:repeat(auto-fill,minmax(min(100%,290px),1fr)); gap:16px; min-height:85px; }
.growth-card { display:flex; flex-direction:column; min-width:0; padding:18px; border:1px solid var(--line); background:var(--paper); border-radius:var(--radius); color:var(--ink); box-shadow:var(--elevation); transition:border-color .18s,box-shadow .18s; }
.growth-card:hover { border-color:#8ab99d; box-shadow:var(--shadow); }
.growth-card-top,.growth-card-foot,.growth-card-labels { display:flex; align-items:center; justify-content:space-between; gap:8px; }
.plot-icon { color:var(--leaf); background:#eaf5ed; border-radius:9px; width:34px; height:34px; padding:8px; }
.growth-card h2 { font-size:19px; margin:12px 0 8px; }
.growth-card-labels { justify-content:flex-start; flex-wrap:wrap; margin-bottom:16px; }
.cultivar-pill,.stage-pill { font-size:12px; padding:3px 8px; border-radius:5px; }
.cultivar-pill { background:#fcebf3; color:var(--magenta); }
.stage-pill { background:#edf4ec; color:#375c45; }
.growth-card-foot { border-top:1px solid var(--line); margin-top:auto; padding-top:12px; color:var(--muted); }
.growth-card-foot small { display:inline-flex; align-items:center; gap:4px; }
.growth-card-foot > .ui-icon { color:var(--leaf); }
.retry-button { margin-top:10px; }
@media(max-width:620px) {
  .growth-hero { min-height:205px;padding-bottom:35px; }
  .growth-hero p { max-width:195px; }
  .growth-hero img { width:65%; }
  .growth-filters > .el-input { flex-basis:100%; }
  .growth-filters .el-select { width:calc(50% - 5px); }
}
</style>
