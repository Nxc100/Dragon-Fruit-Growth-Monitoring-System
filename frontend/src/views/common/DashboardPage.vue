<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Aim, ArrowRight, Bell, ChatDotRound, CircleCheck, Collection, FullScreen, Grid, Monitor, Refresh, TrendCharts } from '@element-plus/icons-vue'
import { api } from '../../api/client'
import ChartSurface from '../../components/ChartSurface.vue'
import StatusTag from '../../components/StatusTag.vue'
import { displayTime, localDate, metrics, sources, stages, statuses } from '../../plant'
import { useSession } from '../../stores/session'
import ResponsiveDateRange from '../../components/ResponsiveDateRange.vue'
import PhotoCredit from '../../components/PhotoCredit.vue'
import { photos } from '../../assets/photos/catalog'

const session=useSession(), route=useRoute()
const admin=computed(()=>session.user?.roleCode==='ADMIN')
const screen=computed(()=>Boolean(route.meta.screen))
const base=computed(()=>admin.value?'/admin':'/technician')
const defaultDates=()=>[localDate(new Date(Date.now()-6*86400000)),localDate()]
const filters=reactive({plotId:undefined,dates:defaultDates()})
const plots=ref([]), data=ref(null), busy=ref(false), failure=ref('')
const attention = computed(() => (data.value?.current || []).filter(row =>
  !row.observationId || Object.values(row.judgments || {}).some(judgment => judgment !== 'NORMAL'),
).slice(0, 4))
function draftBrief() { window.dispatchEvent(new CustomEvent('dfg:assistant-open', { detail: { prompt: '生成监测简报' } })) }
const selection=()=>({plotId:filters.plotId,startDate:filters.dates?.[0],endDate:filters.dates?.[1]})
const chart=computed(()=>{
  const label=screen.value?'#afccba':'#52645b'
  const line=screen.value?'#345344':'#e4ece5'
  const fills=screen.value?['#82edb2','#31936c']:['#63ad81','#1c6749']
  return {
    grid:{left:48,right:12,top:24,bottom:29},textStyle:{color:label},
    tooltip:{trigger:'axis',formatter:items=>{const row=data.value?.harvest[items[0]?.dataIndex];return row?`${row.harvestDate} · ${row.weightKg} kg<br/>采收 ${row.recordCount} 次`:''}},
    xAxis:{type:'category',data:data.value?.harvest.map(row=>String(row.harvestDate).slice(5,10)) || [],axisTick:{show:false},axisLine:{lineStyle:{color:line}},axisLabel:{color:label,hideOverlap:true}},
    yAxis:{type:'value',name:'kg',nameTextStyle:{color:label},axisLabel:{color:label},splitLine:{lineStyle:{color:line,type:'dashed'}}},
    series:[{type:'bar',data:data.value?.harvest.map(row=>Number(row.weightKg)) || [],barMaxWidth:37,itemStyle:{
      borderRadius:[5,5,0,0],color:{type:'linear',x:0,y:0,x2:0,y2:1,colorStops:[{offset:0,color:fills[0]},{offset:1,color:fills[1]}]},
    }}],
  }
})
function alertTarget(isClosed,status){const filter=selection();return{path:`${base.value}/alerts`,query:isClosed?{...filter,status:'CLOSED',dateBasis:'CLOSED'}:{plotId:filter.plotId,status:status || 'OPEN'}}}
function harvestTarget(){return{path:`${base.value}/records`,query:{...selection(),kind:'HARVEST',effectiveOnly:'true'}}}
let timer
let queued=false
async function refresh(){
  if(busy.value){queued=true;return}
  busy.value=true; failure.value=''
  try{data.value=await api.get('/monitoring/dashboard',{params:selection()})}
  catch(e){failure.value=e.message}
  finally{busy.value=false;if(queued){queued=false;refresh()}}
}
watch(screen,()=>refresh())
onMounted(async()=>{
  refresh(); timer=setInterval(()=>{if(!busy.value)refresh()},30000)
  try { plots.value=(await api.get('/monitoring/plots',{params:{pageSize:100}})).items } catch(e) { ElMessage.error(e.message) }
})
onUnmounted(()=>clearInterval(timer))
</script>

<template>
  <section :class="['dashboard',{'dashboard-screen':screen}]" aria-labelledby="dashboard-title">
    <header class="dashboard-hero">
      <img v-if="!screen" class="dashboard-photo" :src="photos.orchard.src" :alt="photos.orchard.alt" fetchpriority="high" width="1600" height="1200" />
      <div class="hero-copy">
        <h1 id="dashboard-title">{{ screen ? '火龙果生长监测大屏' : admin ? '监测看板' : '个人看板' }}</h1>
        <p v-if="!screen">{{ admin ? '查看全园批次，优先处理异常与待采集地块。' : '从待采集地块、未结预警和巡查记录开始今天的作业。' }}</p>
        <p v-else-if="data"><span class="refresh-indicator" :class="{ 'refresh-issue': failure }" />最近刷新 {{ displayTime(data.refreshedAt) }}</p>
      </div>
      <div class="dashboard-hero-actions">
        <button v-if="!screen" class="screen-link dashboard-assistant" type="button" @click="draftBrief"><ChatDotRound class="ui-icon" aria-hidden="true" />生成监测简报</button>
        <RouterLink v-if="admin" class="screen-link" :to="screen?'/admin/dashboard':'/admin/screen'">
          <component :is="screen ? Monitor : FullScreen" class="ui-icon" aria-hidden="true" />
          {{ screen ? '退出大屏' : '打开大屏' }}
        </RouterLink>
      </div>
      <div v-if="!screen" class="dashboard-credit"><PhotoCredit :photo="photos.orchard" /></div>
    </header>
    <form class="filter-bar dashboard-filters panel" @submit.prevent="refresh">
      <span class="filter-title"><Aim class="ui-icon" aria-hidden="true" />统计范围</span>
      <el-select v-model="filters.plotId" placeholder="全部地块" aria-label="看板地块" clearable filterable @change="refresh"><el-option v-for="plot in plots" :key="plot.id" :label="plot.name" :value="plot.id" /></el-select>
      <ResponsiveDateRange v-model="filters.dates" start-placeholder="统计开始日期" end-placeholder="统计结束日期" @change="refresh" />
      <el-button native-type="submit" :icon="Refresh" :loading="busy">刷新</el-button>
      <small v-if="!screen && data" class="refresh-time"><span class="refresh-indicator" :class="{ 'refresh-issue': failure }" />最近刷新 {{ displayTime(data.refreshedAt) }}</small>
    </form>
    <el-alert v-if="failure" class="dashboard-error" :title="failure" type="error" :closable="false" />
    <template v-if="data">
      <div class="dashboard-counts">
        <div class="count-card panel">
          <Grid class="count-icon" aria-hidden="true" /><span>在种批次</span>
          <strong>{{ data.current.length }}</strong><small>{{ data.pendingCollection }} 个待采集</small>
        </div>
        <RouterLink class="count-card panel count-alert" :to="alertTarget(false)">
          <Bell class="count-icon" aria-hidden="true" /><ArrowRight class="count-arrow ui-icon" aria-hidden="true" /><span>当前未结预警</span>
          <strong>{{ data.openCount }}</strong><small>查看未结明细</small>
        </RouterLink>
        <RouterLink class="count-card panel count-closed" :to="alertTarget(true)">
          <CircleCheck class="count-icon" aria-hidden="true" /><ArrowRight class="count-arrow ui-icon" aria-hidden="true" /><span>所选日期关闭预警</span>
          <strong>{{ data.closedCount }}</strong><small>查看已关闭明细</small>
        </RouterLink>
        <RouterLink class="count-card panel count-harvest" :to="harvestTarget()">
          <TrendCharts class="count-icon" aria-hidden="true" /><ArrowRight class="count-arrow ui-icon" aria-hidden="true" /><span>所选日期有效采收</span>
          <strong>{{ data.harvestKg }} <small>kg</small></strong><small>查看有效采收记录</small>
        </RouterLink>
      </div>
      <div v-if="!screen" class="workbench-row">
        <section class="panel priority-panel">
          <h2 class="dashboard-subtitle"><Aim class="ui-icon" aria-hidden="true" />{{ admin ? '巡检关注' : '优先巡查' }}</h2>
          <p v-if="!attention.length" class="muted">当前筛选范围内暂无异常或待采集批次。</p>
          <div v-else class="priority-list">
            <RouterLink v-for="row in attention" :key="row.batchId" :to="{path:base + '/monitoring',query:{ batchId:row.batchId, plotId:row.plotId }}" class="priority-link">
              <span><strong>{{ row.plotName }}</strong><small>{{ row.batchCode }} · #{{ row.batchId }}</small></span>
              <StatusTag :value="row.observationId ? 'ATTENTION' : 'PENDING_COLLECTION'" /><ArrowRight class="ui-icon" aria-hidden="true" />
            </RouterLink>
          </div>
        </section>
        <section class="panel quick-panel">
          <h2 class="dashboard-subtitle"><Collection class="ui-icon" aria-hidden="true" />{{ admin ? '种植管理' : '作业快捷入口' }}</h2>
          <RouterLink v-if="admin" to="/admin/cultivars">品种与阶段阈值<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
          <RouterLink v-if="admin" to="/admin/batches">种植批次与阶段<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
          <RouterLink v-else to="/technician/messages">查看预警和交接消息<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
          <RouterLink :to="base + '/records'">{{ admin ? '核对生长档案' : '登记农事与采收' }}<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
        </section>
      </div>
      <div class="dashboard-grid">
        <section class="panel environment">
          <h2 class="dashboard-subtitle"><Aim class="ui-icon" aria-hidden="true" />在种环境概览</h2>
          <el-empty v-if="!data.current.length" description="当前范围内暂无在种批次" :image-size="64" />
          <article v-for="entry in data.current" :key="entry.batchId" class="environment-item">
            <div class="environment-title">
              <div><RouterLink :to="{path:`${base}/monitoring`,query:{batchId:entry.batchId,plotId:entry.plotId}}">{{ entry.plotName }} <ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink><small>{{ entry.cultivarName }}</small></div>
              <span class="stage-label">{{ stages[entry.stageCode] }}</span>
            </div>
            <StatusTag v-if="!entry.observationId" value="PENDING_COLLECTION" />
            <template v-else>
              <dl class="environment-values">
                <div v-for="(metric,code) in metrics" :key="code" :data-result="entry.judgments[code]">
                  <dt>{{ metric.label }}</dt>
                  <dd><b>{{ entry[metric.field] }}</b> {{ metric.unit }} <small v-if="entry.judgments[code]!=='NORMAL'">{{ statuses[entry.judgments[code]][0] }}</small></dd>
                </div>
              </dl>
              <p class="muted">{{ displayTime(entry.observedAt) }} · {{ sources[entry.observationSource] }}</p>
            </template>
          </article>
        </section>
        <div class="dashboard-side">
          <section class="panel">
            <h2 class="dashboard-subtitle"><Bell class="ui-icon" aria-hidden="true" />未结预警状态</h2>
            <p v-if="!data.openCounts.length" class="muted">暂无未结预警</p>
            <RouterLink v-for="row in data.openCounts" :key="row.alertStatus" :to="alertTarget(false,row.alertStatus)" class="status-line" :data-status="row.alertStatus">
              <StatusTag :value="row.alertStatus" />
              <span class="status-track" aria-hidden="true"><i :style="{ width: row.count / Math.max(1,data.openCount) * 100 + '%' }" /></span>
              <span class="status-count">{{ row.count }} 条</span><ArrowRight class="ui-icon" aria-hidden="true" />
            </RouterLink>
          </section>
          <section class="panel harvest-panel">
            <h2 class="dashboard-subtitle"><TrendCharts class="ui-icon" aria-hidden="true" />有效采收量</h2>
            <el-empty v-if="!data.harvest.length" description="所选日期暂无有效采收" :image-size="64" />
            <ChartSurface v-else :options="chart" label="分日有效采收重量" />
          </section>
        </div>
      </div>
    </template>
    <div v-else-if="busy" v-loading="busy" class="panel">正在读取监测数据</div>
  </section>
</template>

<style scoped>
.dashboard-photo{position:absolute;z-index:-2;right:0;top:0;width:67%;height:100%;object-fit:cover;object-position:55% 57%}
.dashboard-hero:has(.dashboard-photo)::after{content:'';position:absolute;inset:0;z-index:-1;background:linear-gradient(90deg,#123527 28%,#123527ee 48%,#12352736 100%);pointer-events:none}
.dashboard-hero-actions{display:flex;flex-wrap:wrap;align-items:center;justify-content:flex-end;gap:9px}
.dashboard-assistant{font:inherit;cursor:pointer}.dashboard-credit{position:absolute;right:10px;bottom:5px;padding:4px 6px;border-radius:5px;background:#102d22e8;color:#fff}
.workbench-row{display:grid;grid-template-columns:minmax(0,1.5fr) minmax(0,1fr);gap:13px;margin-bottom:14px}
.workbench-row .panel{margin:0}.priority-list{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:7px}
.priority-link,.quick-panel > a{display:flex;align-items:center;gap:7px;justify-content:space-between;padding:7px 8px;border:1px solid #dbe8de;border-radius:9px;color:#20543c;background:#f6faf5}
.priority-link:hover,.quick-panel > a:hover{border-color:#7da98b;background:#eaf4ea}
.priority-link strong,.priority-link small{display:block}.priority-link small{color:#566c60;font-size:11px}.priority-link svg,.quick-panel svg{flex:0 0 auto}
.quick-panel > a + a{margin-top:6px}
@media(max-width:1080px){.priority-list{grid-template-columns:minmax(0,1fr)}}
@media(max-width:730px){.workbench-row{grid-template-columns:1fr}.dashboard-hero:has(.dashboard-photo){padding-bottom:31px}.dashboard-hero-actions{justify-content:flex-start}}
.dashboard { --reading: #f3f7f1; --abnormal: #fdf0f2; --abnormal-ink: #9f2035; }
.dashboard-hero { position:relative; isolation:isolate; overflow:hidden; background:radial-gradient(ellipse at 92% 135%,#386646,transparent 55%),linear-gradient(112deg,#123527,#204f38); color:var(--forest-ink); display:flex; align-items:center; justify-content:space-between; gap:15px; min-height:120px; padding:24px clamp(19px,3vw,36px); border-radius:var(--radius); }
.dashboard-hero::before { content:''; position:absolute; z-index:-1; width:550px; height:330px; right:-76px; top:-140px; transform:rotate(-18deg); background:repeating-radial-gradient(ellipse at 60% 55%,transparent 0 13px,#c9e9c020 14px 15px,transparent 16px 23px); mask-image:linear-gradient(90deg,transparent,#000); pointer-events:none; }
.hero-copy h1 { font-size:clamp(27px,3vw,36px); margin:0; color:#f6fff3; }
.hero-copy p { margin:6px 0 0; color:#c2dbcc; }
.screen-link { flex:0 0 auto; position:relative; display:inline-flex; align-items:center; gap:7px; min-height:40px; padding:7px 12px; border-radius:9px; border:1px solid #d4f3da4f; background:#cbedcc12; color:#f3fff1; font-weight:650; }
.screen-link:hover { background:#cbedcc26; }
.screen-link:focus-visible { outline-color:#cdf1d0; }
.dashboard-filters { padding:10px 14px; margin:14px 0 0; box-shadow:none; }
.filter-title { display:inline-flex; gap:7px; align-items:center; margin-right:2px; color:var(--ink); font-weight:700; }
.filter-title svg { color:var(--leaf); }
.refresh-time { margin-left:auto; color:var(--muted); white-space:nowrap; }
.refresh-indicator { width:8px; height:8px; border-radius:50%; display:inline-block; background:#55a675; margin-right:6px; box-shadow:0 0 0 2px #80ba9230; }
.refresh-issue { background:#db758a; box-shadow:0 0 0 2px #db758a30; }
.dashboard-error { margin-top:10px; }
.dashboard-counts { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:14px; margin:15px 0; }
.count-card { --stat-color:#1a6345; --stat-bg:#e8f5eb; position:relative; display:grid; justify-items:start; align-content:start; gap:5px; padding:15px clamp(12px,1.48vw,20px); color:var(--ink); }
.count-card.panel { margin:0; }
.count-alert { --stat-color:#9b2849; --stat-bg:#fcecf0; }
.count-closed { --stat-color:#286981; --stat-bg:#e9f4f8; }
.count-harvest { --stat-color:#755519; --stat-bg:#f9f0dd; }
.count-icon { width:32px; height:32px; padding:7px; border-radius:8px; background:var(--stat-bg); color:var(--stat-color); margin-bottom:3px; }
.count-arrow { position:absolute; top:18px; right:15px; color:var(--muted); }
.count-card > span { font-weight:650; font-size:13px; }
.count-card strong { font:700 clamp(24px,2.45vw,35px)/1.15 var(--number-font); color:var(--stat-color); font-variant-numeric:tabular-nums; overflow-wrap:anywhere; }
.count-card small { color:var(--muted); font-size:12px; }
.count-card strong small { font-size:.48em; }
a.count-card:hover { border-color:var(--stat-color); }
a.count-card:hover .count-arrow { color:var(--stat-color); }
.dashboard-grid { display:grid; grid-template-columns:minmax(0,1.65fr) minmax(0,1fr); gap:15px; align-items:start; }
.dashboard-subtitle { display:flex; align-items:center; gap:8px; margin-bottom:13px; }
.dashboard-subtitle svg { color:var(--leaf); }
.environment-item { border:1px solid var(--line); border-radius:10px; padding:12px; }
.environment-item + .environment-item { margin-top:10px; }
.environment-title { display:flex; align-items:flex-start; justify-content:space-between; gap:7px; margin-bottom:8px; }
.environment-title > div { display:grid; gap:4px; }
.environment-title a { display:inline-flex; align-items:center; gap:4px; width:fit-content; color:var(--ink); font-weight:750; }
.environment-title a:hover { color:var(--leaf); text-decoration:underline; }
.environment-title small { color:var(--muted); }
.stage-label { background:var(--reading); color:var(--muted); padding:4px 7px; border-radius:6px; font-size:11px; font-weight:650; }
.environment-item p { margin:8px 0 0; font-size:11px; }
.environment-values { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:6px; margin:0; }
.environment-values > div { padding:7px 8px; background:var(--reading); border-radius:7px; min-width:0; }
.environment-values dt { font-size:11px; color:var(--muted); margin-bottom:3px; }
.environment-values dd { font-family:var(--number-font); font-size:11px; font-variant-numeric:tabular-nums; margin:0; overflow-wrap:anywhere; }
.environment-values b { font-size:19px; }
.environment-values [data-result=LOW], .environment-values [data-result=HIGH] { color:var(--abnormal-ink); background:var(--abnormal); }
.environment-values small { font:600 10px/1.2 'Microsoft YaHei UI',system-ui,sans-serif; white-space:nowrap; }
.status-line { --progress:#bd4967; display:grid; grid-template-columns:70px minmax(15px,1fr) auto 15px; gap:8px; align-items:center; padding:5px 0; color:var(--ink); }
.status-line > :first-child { justify-self:start; }
.status-line:hover .status-count { text-decoration:underline; }
.status-count { font-variant-numeric:tabular-nums; font-weight:650; }
.status-line .ui-icon { color:var(--muted); }
.status-line[data-status=PROCESSING] { --progress:#498cc9; }
.status-line[data-status=WAITING_RETEST] { --progress:#b27933; }
.status-track { display:block; background:var(--reading); height:6px; border-radius:99px; }
.status-track i { display:block; border-radius:inherit; height:100%; background:var(--progress); }
.harvest-panel :deep(.surface) { height:clamp(185px,26vh,330px); }

.dashboard-screen { color:#eaf5ee; min-height:100vh; padding:clamp(14px,1.7vw,29px); background:radial-gradient(ellipse at 80% -30%,#264c34,transparent 58%),#0f1c17; --ink:#eaf5ee; --muted:#afccba; --paper:#172a22; --reading:#1e362b; --abnormal:#432a34; --abnormal-ink:#ffa8b9; --line:#355548; --leaf:#77dda9; --elevation:none; }
.dashboard-screen .dashboard-hero { min-height:81px; padding:13px 18px; border:1px solid #456653; }
.dashboard-screen .dashboard-filters { margin-top:10px; padding:6px 12px; --el-fill-color-blank:#172a22; --el-text-color-regular:#eaf5ee; --el-text-color-placeholder:#b9d3c3; --el-border-color:#446757; --el-border-color-hover:#77dda9; }
.dashboard-screen .dashboard-counts { margin:10px 0; }
.dashboard-screen .count-card { --stat-bg:#234336; --stat-color:#77dda9; grid-template-columns:38px minmax(0,1fr); align-items:center; column-gap:10px; padding:11px 14px; }
.dashboard-screen .count-card > :is(span,strong,small) { grid-column:2; }
.dashboard-screen .count-alert { --stat-bg:#482c37; --stat-color:#f6a0b4; }
.dashboard-screen .count-closed { --stat-bg:#263e50; --stat-color:#a1caff; }
.dashboard-screen .count-harvest { --stat-bg:#43381f; --stat-color:#f4c371; }
.dashboard-screen .count-icon { grid-column:1; grid-row:1 / 4; align-self:center; width:36px; height:36px; }
.dashboard-screen .count-arrow { top:11px; right:11px; }
.dashboard-screen .count-card strong { font-size:clamp(25px,2.25vw,42px); }
.dashboard-screen .count-card > span { padding-right:14px; }
.dashboard-screen :deep(.status-tag) { background:#243c31; color:#c4d6cb; border:1px solid #355548; }
.dashboard-screen :deep([data-tone=success]) { color:#77dda9; }
.dashboard-screen :deep([data-tone=danger]) { color:#f18da2; }
.dashboard-screen :deep([data-tone=primary]) { color:#82bfff; }
.dashboard-screen :deep([data-tone=warning]) { color:#f4c371; }
.dashboard-screen .environment-values b { font-size:clamp(18px,1.35vw,25px); }
@media(min-width:1024px) and (min-height:730px) {
  .dashboard-screen { display:flex; flex-direction:column; height:100dvh; }
  .dashboard-screen > :not(.dashboard-grid) { flex:none; }
  .dashboard-screen .dashboard-grid { flex:1; min-height:0; }
  .dashboard-screen .environment { max-height:100%; overflow-y:auto; scrollbar-color:#507162 transparent; scrollbar-width:thin; }
  .dashboard-screen .dashboard-side { display:flex; flex-direction:column; min-height:0; height:100%; }
  .dashboard-screen .harvest-panel { display:flex; flex-direction:column; flex:1; min-height:0; }
  .dashboard-screen .harvest-panel :deep(.surface) { flex:1; height:auto; min-height:145px; }
}
@media(max-width:1050px) {
  .dashboard-grid { grid-template-columns:minmax(0,1.45fr) minmax(0,1fr); }
  .refresh-time { flex:1 0 100%; }
}
@media(max-width:760px) {
  .dashboard-grid { grid-template-columns:minmax(0,1fr); }
  .dashboard-counts { grid-template-columns:repeat(2,minmax(0,1fr)); gap:9px; }
}
@media(max-width:510px) {
  .dashboard-hero { min-height:0; flex-wrap:wrap; }
  .dashboard-filters { gap:8px; }
  .filter-title { flex-basis:100%; }
  .dashboard-filters :deep(.el-date-editor--daterange) { order:2; }
  .refresh-time { order:3; }
  .dashboard-screen .count-card { grid-template-columns:minmax(0,1fr); }
  .dashboard-screen .count-card > :is(.count-icon,span,strong,small) { grid-column:1; grid-row:auto; }
}
@media(max-width:365px) { .environment-values { grid-template-columns:repeat(2,minmax(0,1fr)); } }
</style>
