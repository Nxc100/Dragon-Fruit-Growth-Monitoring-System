<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { useCommand, usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import { metrics, stages } from '../../plant'

const filters = reactive({ keyword: '', enabled: undefined })
const { page, loading, error, load } = usePage('/admin/cultivars', () => ({ ...filters }), 'cultivars')
const commands = useCommand()
const opened = ref(false)
const saving = ref(false)
const failure = ref('')
const item = ref(null)
const stage = ref('BASE')
const configuration = reactive({ configVersion: 0, baseRanges: {}, stageOverrides: {}, effectiveRanges: {} })
const form = reactive({ name: '', description: '', pestNotes: '', changeNote: '' })
const codes = Object.keys(metrics)
const override = computed(() => configuration.stageOverrides[stage.value] || {})
onMounted(load)

function reset() { filters.keyword = ''; filters.enabled = undefined; load(1) }
function handleRanges(data) {
  Object.assign(configuration, data || { configVersion: 0, baseRanges: {}, stageOverrides: {}, effectiveRanges: {} })
  for (const code of codes) configuration.baseRanges[code] ??= { lower: '', upper: '' }
}
async function show(row) {
  failure.value = ''
  stage.value = 'BASE'
  if (!row) {
    item.value = null
    Object.assign(form, { name: '', description: '', pestNotes: '', changeNote: '' })
    handleRanges(null)
  } else {
    try {
      item.value = await api.get(`/admin/cultivars/${row.id}`)
      Object.assign(form, { name: item.value.name, description: item.value.description, pestNotes: item.value.pestNotes, changeNote: '' })
      handleRanges(item.value.thresholds)
    } catch (e) { ElMessage.error(e.message); return }
  }
  opened.value = true
}
function setOverride(code, checked) {
  if (checked) {
    const result = configuration.effectiveRanges[stage.value]?.[code] || configuration.baseRanges[code]
    configuration.stageOverrides[stage.value] ??= {}
    configuration.stageOverrides[stage.value][code] = { lower: result.lower, upper: result.upper }
  } else {
    delete configuration.stageOverrides[stage.value]?.[code]
  }
}
async function run(fn) {
  if (saving.value) return
  failure.value = ''
  saving.value = true
  try { await fn() } catch (e) { failure.value = e.message } finally { saving.value = false }
}
function saveBasics() {
  run(async () => {
    const data = { name: form.name, description: form.description, pestNotes: form.pestNotes }
    item.value = item.value ? await api.patch(`/admin/cultivars/${item.value.id}`, { ...data, expectedVersion: item.value.rowVersion })
      : await api.post('/admin/cultivars', data)
    ElMessage.success('品种资料已保存')
    await load()
  })
}
function saveRanges() {
  run(async () => {
    const result = await commands('PUT', `/admin/cultivars/${item.value.id}/thresholds`, {
      baseRanges: configuration.baseRanges, stageOverrides: configuration.stageOverrides, expectedVersion: configuration.configVersion, changeNote: form.changeNote,
    })
    handleRanges(result)
    ElMessage.success('阈值已发布，下次新观测起生效')
  })
}
async function toggle(row) {
  const title = row.enabled ? '停用品种' : '启用品种'
  try { await ElMessageBox.confirm(row.name, title, { confirmButtonText: title, cancelButtonText: '取消' }) } catch { return }
  try {
    await commands('POST', `/admin/cultivars/${row.id}/change-status`, { enabled: !row.enabled, expectedVersion: row.rowVersion })
    await load()
  } catch (e) { ElMessage.error(e.message) }
}
</script>

<template>
  <div class="page-head"><h1>品种与阈值</h1><el-button type="primary" @click="show()">新增品种</el-button></div>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="load(1)">
      <el-input v-model="filters.keyword" placeholder="品种名称" aria-label="品种名称" clearable />
      <el-select v-model="filters.enabled" placeholder="全部状态" aria-label="品种状态" clearable><el-option label="启用" :value="true" /><el-option label="停用" :value="false" /></el-select>
      <el-button native-type="submit" type="primary">查询</el-button><el-button @click="reset">重置</el-button>
    </form>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的品种">
      <el-table-column prop="name" label="品种" min-width="145" />
      <el-table-column prop="description" label="品种说明" min-width="230" />
      <el-table-column prop="pestNotes" label="典型病虫害" min-width="160" />
      <el-table-column label="状态" width="85"><template #default="{row}"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '停用' }}</el-tag></template></el-table-column>
      <el-table-column label="操作" width="175"><template #default="{row}"><el-button link type="primary" @click="show(row)">查看配置</el-button><el-button link @click="toggle(row)">{{ row.enabled ? '停用' : '启用' }}</el-button></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
  <el-dialog v-model="opened" :title="item ? '品种资料和阈值' : '新增品种'" width="min(780px, 94vw)" :close-on-click-modal="false">
    <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
    <el-form class="form-grid" label-position="top" @submit.prevent="saveBasics">
      <el-form-item label="品种名称" required><el-input v-model="form.name" maxlength="80" /></el-form-item>
      <el-form-item label="典型病虫害"><el-input v-model="form.pestNotes" maxlength="1000" /></el-form-item>
      <el-form-item label="品种说明"><el-input v-model="form.description" type="textarea" maxlength="1000" /></el-form-item>
      <el-form-item><el-button type="primary" native-type="submit" :loading="saving">保存品种资料</el-button></el-form-item>
    </el-form>
    <section v-if="item" class="panel">
      <div class="page-head"><h2>监测阈值 <el-tag v-if="configuration.demoData" type="info">演示参数</el-tag></h2><span class="muted">版本 {{ configuration.configVersion }}</span></div>
      <el-select v-model="stage" aria-label="阈值阶段" class="full-width">
        <el-option value="BASE" label="品种基础范围" /><el-option v-for="(value, code) in stages" :key="code" :value="code" :label="value" />
      </el-select>
      <el-table :data="codes.map(code => ({code}))">
        <el-table-column label="指标" min-width="125"><template #default="{row}">{{ metrics[row.code].label }}（{{ metrics[row.code].unit }}）</template></el-table-column>
        <el-table-column v-if="stage !== 'BASE'" label="来源" width="100"><template #default="{row}"><el-checkbox :model-value="Boolean(override[row.code])" @change="value => setOverride(row.code,value)">阶段覆盖</el-checkbox></template></el-table-column>
        <el-table-column label="下限" min-width="100"><template #default="{row}"><el-input v-if="stage === 'BASE'" v-model="configuration.baseRanges[row.code].lower" :aria-label="`${metrics[row.code].label}下限`" /><el-input v-else-if="override[row.code]" v-model="override[row.code].lower" :aria-label="`${metrics[row.code].label}阶段下限`" /><span v-else>{{ configuration.baseRanges[row.code].lower || '—' }}</span></template></el-table-column>
        <el-table-column label="上限" min-width="100"><template #default="{row}"><el-input v-if="stage === 'BASE'" v-model="configuration.baseRanges[row.code].upper" :aria-label="`${metrics[row.code].label}上限`" /><el-input v-else-if="override[row.code]" v-model="override[row.code].upper" :aria-label="`${metrics[row.code].label}阶段上限`" /><span v-else>{{ configuration.baseRanges[row.code].upper || '—' }}</span></template></el-table-column>
      </el-table>
      <el-form-item label="调整说明"><el-input v-model="form.changeNote" maxlength="255" /></el-form-item>
      <el-button type="primary" :loading="saving" @click="saveRanges">保存阈值配置</el-button>
    </section>
  </el-dialog>
</template>
