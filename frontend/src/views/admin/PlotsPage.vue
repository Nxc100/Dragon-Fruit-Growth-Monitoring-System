<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { useCommand, usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import { plotTypes } from '../../plant'

const filters = reactive({ keyword: '', plotType: undefined, enabled: undefined, ownerId: undefined })
const { page, loading, error, load } = usePage('/admin/plots', () => ({ ...filters }))
const owners = ref([])
const dialog = ref('')
const row = ref(null)
const form = reactive({ plotCode: '', name: '', publicName: '', plotType: 'GREENHOUSE', locationDescription: '', ownerId: undefined, reason: '' })
const failure = ref('')
const saving = ref(false)
const commands = useCommand()
async function fetchOwners() {
  try { owners.value = (await api.get('/admin/users', { params: { roleCode: 'TECHNICIAN', pageSize: 100 } })).items }
  catch (e) { ElMessage.error(e.message) }
}
onMounted(() => { load(); fetchOwners() })
function show(item, mode = 'edit') {
  row.value = item || null
  Object.assign(form, { plotCode: '', name: '', publicName: '', plotType: 'GREENHOUSE', locationDescription: '', ownerId: undefined, reason: '' }, item || {})
  if (mode === 'transfer') form.ownerId = undefined
  dialog.value = item ? mode : 'create'
  failure.value = ''
}
async function save() {
  if (saving.value) return
  failure.value = ''
  saving.value = true
  try {
    if (dialog.value === 'transfer') await commands('POST', `/admin/plots/${row.value.id}/reassign`, { ownerId: form.ownerId, reason: form.reason, expectedVersion: row.value.rowVersion })
    else {
      const { plotCode, name, publicName, plotType, locationDescription, ownerId } = form
      const body = { plotCode, name, publicName, plotType, locationDescription, ownerId, expectedVersion: row.value?.rowVersion }
      if (row.value) await api.patch(`/admin/plots/${row.value.id}`, body)
      else await api.post('/admin/plots', body)
    }
    ElMessage.success(dialog.value === 'transfer' ? '地块及未结预警已转派' : '地块已保存')
    dialog.value = ''
    await load()
  } catch (e) { failure.value = e.message } finally { saving.value = false }
}
async function toggle(item) {
  const title = item.enabled ? '停用地块' : '启用地块'
  try { await ElMessageBox.confirm(item.name, title, { confirmButtonText: title, cancelButtonText: '取消' }) } catch { return }
  try {
    await commands('POST', `/admin/plots/${item.id}/change-status`, { enabled: !item.enabled, expectedVersion: item.rowVersion })
    ElMessage.success('地块状态已更新')
    await load()
  } catch (e) { ElMessage.error(e.message) }
}
</script>

<template>
  <div class="page-head"><h1>地块管理</h1><el-button type="primary" @click="show()">新增地块</el-button></div>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="load(1)">
      <el-input v-model="filters.keyword" placeholder="地块名称、编号" aria-label="地块搜索" clearable />
      <el-select v-model="filters.plotType" placeholder="全部类型" aria-label="地块类型" clearable><el-option v-for="(label,code) in plotTypes" :key="code" :label="label" :value="code" /></el-select>
      <el-select v-model="filters.enabled" placeholder="全部状态" aria-label="地块状态" clearable><el-option label="启用" :value="true" /><el-option label="停用" :value="false" /></el-select>
      <el-select v-model="filters.ownerId" placeholder="全部负责人" aria-label="负责人" clearable filterable><el-option v-for="user in owners" :key="user.id" :value="user.id" :label="user.nickname" /></el-select>
      <el-button type="primary" native-type="submit">查询</el-button><el-button @click="Object.assign(filters,{keyword:'',plotType:undefined,enabled:undefined,ownerId:undefined}); load(1)">重置</el-button>
    </form>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的地块">
      <el-table-column prop="plotCode" label="编号" min-width="90" /><el-table-column prop="name" label="地块名称" min-width="145" />
      <el-table-column label="类型" width="75"><template #default="{row}">{{ plotTypes[row.plotType] }}</template></el-table-column>
      <el-table-column prop="ownerName" label="负责人" min-width="100" />
      <el-table-column label="状态" width="75"><template #default="{row}"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '停用' }}</el-tag></template></el-table-column>
      <el-table-column label="操作" width="190"><template #default="{row}"><el-button link type="primary" @click="show(row)">编辑</el-button><el-button link @click="show(row,'transfer')">转派</el-button><el-button link @click="toggle(row)">{{ row.enabled ? '停用' : '启用' }}</el-button></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
  <el-dialog :model-value="Boolean(dialog)" :title="dialog === 'transfer' ? '转派地块' : dialog === 'create' ? '新增地块' : '编辑地块'" width="min(590px,94vw)"
    :close-on-click-modal="false" @update:model-value="value => { if (!value) dialog = '' }">
    <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
    <el-form label-position="top" @submit.prevent="save">
      <template v-if="dialog === 'transfer'"><p>{{ row?.name }}。未结预警将随地块转派，处理进度保留。</p><el-form-item label="转派原因" required><el-input v-model="form.reason" type="textarea" maxlength="500" /></el-form-item></template>
      <div v-else class="form-grid">
        <el-form-item label="地块编号" required><el-input v-model="form.plotCode" :disabled="dialog !== 'create'" maxlength="32" /></el-form-item>
        <el-form-item label="地块名称" required><el-input v-model="form.name" maxlength="80" /></el-form-item>
        <el-form-item label="对外展示名称"><el-input v-model="form.publicName" maxlength="80" /></el-form-item>
        <el-form-item label="地块类型" required><el-select v-model="form.plotType"><el-option v-for="(label,code) in plotTypes" :key="code" :label="label" :value="code" /></el-select></el-form-item>
        <el-form-item label="位置描述"><el-input v-model="form.locationDescription" maxlength="255" /></el-form-item>
      </div>
      <el-form-item v-if="dialog !== 'edit'" label="负责人" required><el-select v-model="form.ownerId" filterable><el-option v-for="owner in owners.filter(item => item.enabled && (dialog !== 'transfer' || item.id !== row?.ownerId))" :key="owner.id" :label="owner.nickname" :value="owner.id" /></el-select></el-form-item>
      <el-button type="primary" native-type="submit" :loading="saving">{{ dialog === 'transfer' ? '确认转派' : '保存地块' }}</el-button>
    </el-form>
  </el-dialog>
</template>
