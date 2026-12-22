<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { useCommand, usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import { activities, asBusinessTime, displayTime, kinds, nowLocalInput, stages } from '../../plant'
import { useSession } from '../../stores/session'
import ResponsiveDateRange from '../../components/ResponsiveDateRange.vue'

const props = defineProps({ batchId: String, compact: Boolean, readonly: Boolean })
const emit = defineEmits(['changed'])
const route = useRoute()
const router = useRouter()
const session = useSession()
const command = useCommand()
const readQuery = () => ({ batchId: props.batchId || route.query.batchId || undefined, plotId: route.query.plotId || undefined,
  stageCode: route.query.stageCode || undefined, kind: route.query.kind || undefined,
  dates: route.query.startDate && route.query.endDate ? [route.query.startDate,route.query.endDate] : null, effectiveOnly: route.query.effectiveOnly === 'true' })
const filters = reactive(readQuery())
const { page, loading, error, load } = usePage('/growth-records', () => ({ ...filters, startDate: filters.dates?.[0], endDate: filters.dates?.[1], dates: undefined }), 'records')
const batches = ref([])
const plots = ref([])
const form = reactive({})
const formBatch = ref(null)
const current = ref(null)
const dialog = ref('')
const saving = ref(false)
const failure = ref('')
const activeBatches = computed(() => batches.value.filter(row => row.batchStatus === 'ACTIVE' && (dialog.value !== 'harvest' || row.stageCode === 'HARVEST')))
const canChange = computed(() => current.value && !current.value.voidedAt && !current.value.alertId && current.value.batchStatus === 'ACTIVE'
  && (session.user.roleCode === 'ADMIN' || current.value.createdBy === session.user.id))
watch(() => route.fullPath, () => { Object.assign(filters,readQuery()); load(1) })
onMounted(async () => {
  load()
  if (!props.compact && route.query.recordId) detail({id:route.query.recordId})
  try {
    const [batchData,plotData]=await Promise.all([api.get('/monitoring/batches',{params:{pageSize:100}}),api.get('/monitoring/plots',{params:{pageSize:100}})])
    batches.value=batchData.items; plots.value=plotData.items
  } catch(e) { ElMessage.error(e.message) }
})
async function query() {
  if (props.compact) return load(1)
  const { dates, ...params } = filters
  await router.replace({ query: { ...params, effectiveOnly: params.effectiveOnly ? 'true' : undefined, startDate: dates?.[0], endDate: dates?.[1] } })
  await load(1)
}
async function selectBatch() {
  formBatch.value=null
  form.stageId=undefined
  if (!form.batchId) return
  try { formBatch.value=await api.get(`/monitoring/batches/${form.batchId}`); form.stageId=formBatch.value.stage.id } catch(e) { failure.value=e.message }
}
async function open(mode) {
  Object.assign(form,{batchId:props.batchId || filters.batchId, stageId:undefined, activityCode:'INSPECT', occurredAt:nowLocalInput(),
    description:'',quantity:'',quantityUnit:'',note:'',weightKg:'',qualityGrade:'',fruitCount:undefined,reason:''})
  failure.value=''; dialog.value=mode
  await selectBatch()
}
async function detail(row) {
  try { current.value=await api.get(`/growth-records/${row.id}`); failure.value=''; dialog.value='detail' } catch(e) { ElMessage.error(e.message) }
}
async function submit() {
  if(saving.value) return
  saving.value=true; failure.value=''
  try {
    if(dialog.value==='void') await command('POST',`/growth-records/${current.value.id}/void`,{expectedVersion:current.value.rowVersion,reason:form.reason})
    else if (dialog.value === 'edit') await command('PATCH',`/growth-records/${current.value.id}/farm`,{expectedVersion:current.value.rowVersion,description:form.description})
    else {
      let body={batchId:form.batchId,occurredAt:asBusinessTime(form.occurredAt),note:form.note}
      if(dialog.value==='farm') body={...body,stageId:form.stageId,activityCode:form.activityCode,description:form.description,quantity:form.quantity,quantityUnit:form.quantityUnit}
      else body={...body,weightKg:form.weightKg,qualityGrade:form.qualityGrade,fruitCount:form.fruitCount === '' ? null : form.fruitCount}
      await command('POST',dialog.value==='farm' ? '/growth-records/farm-activities' : '/growth-records/harvests',body)
    }
    ElMessage.success(dialog.value==='void'?'记录已作废':'记录已保存'); dialog.value=''; await load(1); emit('changed')
  } catch(e) { failure.value=e.message } finally { saving.value=false }
}
</script>

<template>
  <div class="page-head"><component :is="compact ? 'h2' : 'h1'">生长档案与采收</component><el-space v-if="!readonly" wrap><el-button type="primary" @click="open('farm')">登记农事</el-button><el-button @click="open('harvest')">登记采收</el-button></el-space></div>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="query">
      <el-select v-if="!compact" v-model="filters.plotId" placeholder="全部地块" clearable filterable aria-label="筛选地块"><el-option v-for="p in plots" :key="p.id" :value="p.id" :label="p.name" /></el-select>
      <el-select v-if="!compact" v-model="filters.batchId" placeholder="全部批次" clearable filterable aria-label="筛选批次"><el-option v-for="b in batches" :key="b.id" :value="b.id" :label="b.batchCode" /></el-select>
      <el-select v-model="filters.stageCode" placeholder="全部阶段" clearable aria-label="筛选阶段"><el-option v-for="(label,code) in stages" :key="code" :value="code" :label="label" /></el-select>
      <el-select v-model="filters.kind" placeholder="全部类型" clearable aria-label="筛选记录类型"><el-option v-for="(label,code) in kinds" :key="code" :value="code" :label="label" /></el-select>
      <ResponsiveDateRange v-model="filters.dates" start-placeholder="开始日期" end-placeholder="结束日期" />
      <el-checkbox v-model="filters.effectiveOnly">仅有效</el-checkbox><el-button type="primary" native-type="submit">查询</el-button>
    </form>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的生长记录">
      <el-table-column prop="batchCode" label="批次" min-width="130" />
      <el-table-column label="操作" width="110"><template #default="{row}">{{ row.recordKind === 'SIMULATED_CONTROL' ? '模拟' : '' }}{{ activities[row.activityCode] }}</template></el-table-column>
      <el-table-column label="时间" min-width="168"><template #default="{row}">{{ displayTime(row.occurredAt) }}</template></el-table-column>
      <el-table-column label="阶段" min-width="115"><template #default="{row}">{{ stages[row.stageCode] }}</template></el-table-column>
      <el-table-column prop="operatorName" label="操作者" min-width="90" />
      <el-table-column label="实收" width="100"><template #default="{row}">{{ row.weightKg ? `${row.weightKg} kg` : '—' }}</template></el-table-column>
      <el-table-column label="状态" width="90"><template #default="{row}"><el-tag :type="row.voidedAt ? 'info' : 'success'">{{ row.voidedAt ? '已作废' : '有效' }}</el-tag></template></el-table-column>
      <el-table-column label="操作" width="78"><template #default="{row}"><el-button link type="primary" @click="detail(row)">查看</el-button></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
  <el-dialog :model-value="Boolean(dialog)" :title="({farm:'登记农事',harvest:'登记采收',detail:'生长记录详情',void:'作废生长记录',edit:'编辑农事记录'})[dialog]" width="min(620px,94vw)" :close-on-click-modal="false" @update:model-value="v => { if (!v) dialog='' }">
    <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
    <template v-if="dialog==='detail' && current">
      <p>记录 #{{ current.id }} · {{ current.batchCode }} · {{ stages[current.stageCode] }} · {{ displayTime(current.occurredAt) }}</p><p>{{ current.description }}</p>
      <p v-if="current.note" class="muted">{{ current.note }}</p>
      <p v-if="current.quantity">用量 {{ current.quantity }} {{ current.quantityUnit }}</p>
      <p v-if="current.weightKg">实收 {{ current.weightKg }} kg · 等级 {{ current.qualityGrade || '—' }} · 果数 {{ current.fruitCount ?? '—' }}</p>
      <p v-if="current.voidedAt">{{ current.voidedByName }}于 {{ displayTime(current.voidedAt) }}作废 · {{ current.voidReason }}</p>
      <RouterLink v-if="current.alertId" :to="`/${session.user.roleCode === 'ADMIN' ? 'admin' : 'technician'}/alerts/${current.alertId}`">查看关联预警</RouterLink>
      <el-button v-if="canChange && current.recordKind === 'FARM'" type="primary" plain @click="dialog='edit'; form.description=current.description">编辑农事</el-button>
      <el-button v-if="canChange" type="danger" plain @click="dialog='void'; form.reason=''">作废记录</el-button>
    </template>
    <el-form v-else label-position="top" @submit.prevent="submit">
      <template v-if="dialog==='void'"><p>该记录仍留存在档案中。采收作废后将从产量统计中扣除。</p><el-form-item label="作废原因" required><el-input v-model="form.reason" type="textarea" maxlength="500" /></el-form-item></template>
      <el-form-item v-else-if="dialog==='edit'" label="操作内容" required><el-input v-model="form.description" type="textarea" maxlength="1000" /></el-form-item>
      <template v-else>
        <div class="form-grid">
          <el-form-item label="在种批次" required><el-select v-model="form.batchId" filterable @change="selectBatch"><el-option v-for="batch in activeBatches" :key="batch.id" :value="batch.id" :label="batch.batchCode" /></el-select></el-form-item>
          <el-form-item label="操作时间" required><el-input v-model="form.occurredAt" type="datetime-local" step="1" /></el-form-item>
          <template v-if="dialog==='farm'">
            <el-form-item label="生长阶段" required><el-select v-model="form.stageId"><el-option v-for="stage in formBatch?.stages || []" :key="stage.id" :value="stage.id" :label="stages[stage.stageCode]" /></el-select></el-form-item>
            <el-form-item label="农事操作" required><el-select v-model="form.activityCode"><el-option v-for="(label,code) in activities" v-show="code !== 'HARVEST'" :key="code" :value="code" :label="label" /></el-select></el-form-item>
            <el-form-item label="用量"><el-input v-model="form.quantity" inputmode="decimal" /></el-form-item><el-form-item label="单位"><el-input v-model="form.quantityUnit" maxlength="20" /></el-form-item>
          </template>
          <template v-else>
            <el-form-item label="实收重量（kg）" required><el-input v-model="form.weightKg" inputmode="decimal" /></el-form-item>
            <el-form-item label="品质等级"><el-input v-model="form.qualityGrade" maxlength="40" /></el-form-item>
            <el-form-item label="果数"><el-input v-model="form.fruitCount" type="number" :min="0" /></el-form-item>
          </template>
        </div>
        <el-form-item v-if="dialog==='farm'" label="操作内容" required><el-input v-model="form.description" type="textarea" maxlength="1000" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="form.note" type="textarea" maxlength="500" /></el-form-item>
      </template>
      <el-button :type="dialog==='void'?'danger':'primary'" native-type="submit" :loading="saving">{{ dialog==='void'?'确认作废':'保存记录' }}</el-button>
    </el-form>
  </el-dialog>
</template>
