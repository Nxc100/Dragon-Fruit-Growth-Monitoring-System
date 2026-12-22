<script setup>
import { onMounted, reactive } from 'vue'
import { usePage } from '../api/queries'
import { displayTime, kinds, metrics, stages } from '../plant'
import StatusTag from './StatusTag.vue'
import PagePager from './PagePager.vue'
import ResponsiveDateRange from './ResponsiveDateRange.vue'

const props = defineProps({ batchId: { type: String, required: true } })
const types = { STAGE: '阶段变更', ...kinds, ALERT: '预警' }
const filters = reactive({ kind: undefined, stageCode: undefined, dates: null })
const { page, loading, error, load } = usePage(() => `/monitoring/batches/${props.batchId}/timeline`, () => ({
  kind: filters.kind, stageCode: filters.stageCode, startDate: filters.dates?.[0], endDate: filters.dates?.[1],
}))
onMounted(load)
</script>

<template>
  <h2>批次时间线</h2>
  <form class="filter-bar" @submit.prevent="load(1)">
    <el-select v-model="filters.kind" placeholder="全部事项" aria-label="档案事项类型" clearable><el-option v-for="(label, code) in types" :key="code" :label="label" :value="code" /></el-select>
    <el-select v-model="filters.stageCode" placeholder="全部阶段" aria-label="时间线阶段" clearable><el-option v-for="(label, code) in stages" :key="code" :label="label" :value="code" /></el-select>
    <ResponsiveDateRange v-model="filters.dates" start-placeholder="事项开始日期" end-placeholder="事项结束日期" />
    <el-button type="primary" native-type="submit">查询</el-button><el-button @click="Object.assign(filters,{kind:undefined,stageCode:undefined,dates:null});load(1)">重置</el-button>
  </form>
  <el-alert v-if="error" :title="error" type="error" />
  <el-empty v-else-if="!loading && !page.items.length" description="暂无符合条件的档案事项" :image-size="64" />
  <el-timeline v-else v-loading="loading">
    <el-timeline-item v-for="item in page.items" :key="`${item.eventKind}-${item.id}`" :timestamp="displayTime(item.eventAt)">
      <strong>{{ types[item.eventKind] }} · {{ stages[item.stageCode] }}</strong> · {{ item.actorName }}
      <p>{{ item.description }}<template v-if="item.metricCode"> · {{ metrics[item.metricCode].label }} <StatusTag :value="item.alertStatus" /></template></p>
      <RouterLink v-if="item.eventKind==='ALERT'" :to="`/admin/alerts/${item.id}`">查看预警</RouterLink>
      <RouterLink v-else-if="item.eventKind!=='STAGE'" :to="{path:'/admin/records',query:{batchId,recordId:item.id}}">查看记录</RouterLink>
    </el-timeline-item>
  </el-timeline>
  <PagePager :page="page" @change="load" />
</template>
