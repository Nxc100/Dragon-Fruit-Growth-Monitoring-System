<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { useCommand, usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { asBusinessTime, localDate, nowLocalInput, stages, statuses } from '../../plant'
import ResponsiveDateRange from '../../components/ResponsiveDateRange.vue'

const filters = reactive({ plotId: undefined, cultivarId: undefined, status: undefined, dates: null })
const { page, loading, error, load } = usePage('/admin/batches', () => ({
  plotId: filters.plotId, cultivarId: filters.cultivarId, status: filters.status, startDate: filters.dates?.[0], endDate: filters.dates?.[1],
}))
const plots = ref([])
const cultivars = ref([])
const opened = ref(false)
const busy = ref(false)
const failure = ref('')
const form = reactive({})
const commands = useCommand()
async function options() {
  try {
    const [p,c] = await Promise.all([api.get('/admin/plots',{ params:{ pageSize:100 } }),api.get('/admin/cultivars',{ params:{ pageSize:100 } })])
    plots.value=p.items; cultivars.value=c.items
  } catch(e) { ElMessage.error(e.message) }
}
onMounted(() => { load(); options() })
function open() {
  Object.assign(form,{ batchCode:'',plotId:undefined,cultivarId:undefined,plantingDate:localDate(),initialStage:'SEEDLING',stageStartedAt:nowLocalInput(),note:'' })
  failure.value=''; opened.value=true
}
async function save() {
  if(busy.value) return
  busy.value=true; failure.value=''
  try {
    await commands('POST','/admin/batches',{ ...form,stageStartedAt:asBusinessTime(form.stageStartedAt) })
    ElMessage.success('批次已开立'); opened.value=false; await load(1)
  } catch(e) { failure.value=e.message } finally { busy.value=false }
}
</script>

<template>
  <div class="page-head"><h1>种植批次</h1><el-button type="primary" @click="open">开立批次</el-button></div>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="load(1)">
      <el-select v-model="filters.plotId" placeholder="全部地块" aria-label="地块" clearable filterable><el-option v-for="item in plots" :key="item.id" :label="item.name" :value="item.id" /></el-select>
      <el-select v-model="filters.cultivarId" placeholder="全部品种" aria-label="品种" clearable filterable><el-option v-for="item in cultivars" :key="item.id" :label="item.name" :value="item.id" /></el-select>
      <el-select v-model="filters.status" placeholder="全部状态" aria-label="批次状态" clearable><el-option v-for="code in ['ACTIVE','ARCHIVED','TERMINATED']" :key="code" :value="code" :label="statuses[code][0]" /></el-select>
      <ResponsiveDateRange v-model="filters.dates" start-placeholder="种植开始日期" end-placeholder="种植结束日期" />
      <el-button type="primary" native-type="submit">查询</el-button><el-button @click="Object.assign(filters,{plotId:undefined,cultivarId:undefined,status:undefined,dates:null}); load(1)">重置</el-button>
    </form>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的批次">
      <el-table-column prop="batchCode" label="批次编号" min-width="132" /><el-table-column prop="plotName" label="地块" min-width="126" />
      <el-table-column prop="cultivarName" label="品种" min-width="115" /><el-table-column prop="plantingDate" label="种植日期" min-width="110" />
      <el-table-column label="阶段" min-width="112"><template #default="{row}">{{ stages[row.stageCode] }}</template></el-table-column>
      <el-table-column label="状态" width="82"><template #default="{row}"><StatusTag :value="row.batchStatus" /></template></el-table-column>
      <el-table-column label="公开" width="86"><template #default="{row}">{{ row.isPublished ? '已发布' : '未发布' }}</template></el-table-column>
      <el-table-column label="操作" width="95"><template #default="{row}"><RouterLink :to="`/admin/batches/${row.id}`">查看档案</RouterLink></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
  <el-dialog v-model="opened" title="开立种植批次" width="min(620px,94vw)" :close-on-click-modal="false">
    <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
    <el-form label-position="top" @submit.prevent="save">
      <div class="form-grid">
        <el-form-item label="批次编号" required><el-input v-model="form.batchCode" maxlength="40" /></el-form-item>
        <el-form-item label="种植日期" required><el-date-picker v-model="form.plantingDate" type="date" value-format="YYYY-MM-DD" /></el-form-item>
        <el-form-item label="地块" required><el-select v-model="form.plotId" filterable><el-option v-for="item in plots.filter(p => p.enabled)" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
        <el-form-item label="品种" required><el-select v-model="form.cultivarId" filterable><el-option v-for="item in cultivars.filter(c => c.enabled)" :key="item.id" :label="item.name" :value="item.id" /></el-select></el-form-item>
        <el-form-item label="初始阶段" required><el-select v-model="form.initialStage"><el-option v-for="(label,code) in stages" :key="code" :value="code" :label="label" /></el-select></el-form-item>
        <el-form-item v-if="form.initialStage !== 'SEEDLING'" label="阶段开始时间" required><el-input v-model="form.stageStartedAt" type="datetime-local" step="1" /></el-form-item>
      </div>
      <el-form-item label="备注"><el-input v-model="form.note" type="textarea" maxlength="500" /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">确认开立批次</el-button>
    </el-form>
  </el-dialog>
</template>
