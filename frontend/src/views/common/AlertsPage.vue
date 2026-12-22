<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { displayTime, metrics, stages, statuses } from '../../plant'
import { useSession } from '../../stores/session'
import ResponsiveDateRange from '../../components/ResponsiveDateRange.vue'

const route=useRoute(), router=useRouter(), session=useSession()
const prefix=computed(()=>session.user?.roleCode==='ADMIN'?'/admin':'/technician')
const initial=()=>({plotId:route.query.plotId || undefined,batchId:route.query.batchId || undefined,assigneeId:route.query.assigneeId || undefined,
  status:route.query.status || undefined, metricCode:route.query.metricCode || undefined,stageCode:route.query.stageCode || undefined,
  dates:route.query.startDate && route.query.endDate ? [route.query.startDate,route.query.endDate] : null,dateBasis:route.query.dateBasis || 'TRIGGERED'})
const filters=reactive(initial())
const params=()=>({ ...filters, dates:undefined,startDate:filters.dates?.[0],endDate:filters.dates?.[1] })
const {page,loading,error,load}=usePage('/monitoring/alerts',params)
const plots=ref([]), batches=ref([]), owners=ref([])
watch(()=>route.fullPath,()=>{Object.assign(filters,initial());load(1)})
onMounted(async()=>{
  load()
  try {
    const [p,b]=await Promise.all([api.get('/monitoring/plots',{params:{pageSize:100}}),api.get('/monitoring/batches',{params:{pageSize:100}})])
    plots.value=p.items;batches.value=b.items
    if(session.user.roleCode==='ADMIN') owners.value=(await api.get('/admin/users',{params:{roleCode:'TECHNICIAN',pageSize:100}})).items
  } catch(e) { ElMessage.error(e.message) }
})
async function query() { await router.replace({query:params()}); await load(1) }
</script>
<template>
  <h1>{{ session.user.roleCode === 'ADMIN' ? '预警台账' : '我的预警' }}</h1>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="query">
      <el-select v-model="filters.plotId" placeholder="全部地块" aria-label="筛选地块" clearable filterable><el-option v-for="p in plots" :key="p.id" :value="p.id" :label="p.name" /></el-select>
      <el-select v-model="filters.batchId" placeholder="全部批次" aria-label="筛选批次" clearable filterable><el-option v-for="b in batches" :key="b.id" :value="b.id" :label="b.batchCode" /></el-select>
      <el-select v-if="owners.length" v-model="filters.assigneeId" placeholder="全部负责人" aria-label="筛选负责人" clearable filterable><el-option v-for="item in owners" :key="item.id" :value="item.id" :label="item.nickname" /></el-select>
      <el-select v-model="filters.stageCode" placeholder="全部阶段" aria-label="筛选生长阶段" clearable><el-option v-for="(value,code) in stages" :key="code" :value="code" :label="value" /></el-select>
      <el-select v-model="filters.metricCode" placeholder="全部指标" aria-label="筛选预警指标" clearable><el-option v-for="(item,code) in metrics" :key="code" :value="code" :label="item.label" /></el-select>
      <el-select v-model="filters.status" placeholder="全部状态" aria-label="筛选预警状态" clearable><el-option value="OPEN" label="所有未结" /><el-option v-for="code in ['PENDING','PROCESSING','WAITING_RETEST','CLOSED']" :key="code" :value="code" :label="statuses[code][0]" /></el-select>
      <el-select v-model="filters.dateBasis" aria-label="预警日期口径"><el-option value="TRIGGERED" label="按触发日期" /><el-option value="CLOSED" label="按关闭日期" /></el-select>
      <ResponsiveDateRange v-model="filters.dates" start-placeholder="开始日期" end-placeholder="结束日期" />
      <el-button type="primary" native-type="submit">查询</el-button>
    </form>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的预警">
      <el-table-column prop="plotName" label="地块" min-width="120" /><el-table-column prop="batchCode" label="批次" min-width="120" />
      <el-table-column label="指标" min-width="110"><template #default="{row}">{{ metrics[row.metricCode]?.label }}</template></el-table-column>
      <el-table-column label="状态" min-width="90"><template #default="{row}"><StatusTag :value="row.alertStatus" /></template></el-table-column>
      <el-table-column prop="assigneeName" label="负责人" min-width="85" />
      <el-table-column label="触发时间" min-width="170"><template #default="{row}">{{ displayTime(row.triggeredAt) }}</template></el-table-column>
      <el-table-column label="操作" width="85"><template #default="{row}"><RouterLink :to="`${prefix}/alerts/${row.id}`">查看</RouterLink></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
</template>
