<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '../../api/client'
import { roleNames, useSession } from '../../stores/session'

const session = useSession()
const filters = reactive({ keyword: '', roleCode: '', enabled: '' })
const table = reactive({ items: [], page: 1, pageSize: 20, total: 0 })
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const modalError = ref('')
const dialog = ref('')
const selected = ref(null)
const form = reactive({ nickname: '', phone: '', email: '', roleCode: 'USER' })
const temporary = ref('')
let request = 0
async function load(page = table.page) {
  const current = ++request
  loading.value = true
  loadError.value = ''
  try {
    const result = await api.get('/admin/users', { params: { ...filters, enabled: filters.enabled === '' ? null : filters.enabled, page, pageSize: 20 } })
    if (current === request) Object.assign(table, result)
  } catch (error) {
    if (current === request) loadError.value = error.message
  } finally { if (current === request) loading.value = false }
}
onMounted(load)
function resetFilters() {
  Object.assign(filters, { keyword: '', roleCode: '', enabled: '' })
  load(1)
}
function openCreate() {
  Object.assign(form, { nickname: '', phone: '', email: '', roleCode: 'USER' })
  modalError.value = ''
  dialog.value = 'create'
}
async function detail(row) {
  try {
    selected.value = await api.get(`/admin/users/${row.id}`)
    form.nickname = selected.value.nickname
    form.roleCode = selected.value.roleCode
    modalError.value = ''
    dialog.value = 'detail'
  } catch (error) { ElMessage.error(error.message) }
}
async function save() {
  if (saving.value) return
  saving.value = true
  modalError.value = ''
  try {
    if (dialog.value === 'create') {
      const result = await api.post('/admin/users', form)
      temporary.value = result.temporaryPassword
      dialog.value = 'password'
    } else {
      const user = selected.value
      const result = await api.patch(`/admin/users/${user.id}`, { nickname: form.nickname, expectedVersion: user.rowVersion })
      Object.assign(user, result)
      if (user.id === session.user.id) await session.applyUser(result)
      ElMessage.success('账号资料已保存')
    }
    await load()
  } catch (error) { modalError.value = error.message } finally { saving.value = false }
}
async function action(kind) {
  if (saving.value) return
  const user = selected.value
  const labels = { role: '更改角色', status: user.enabled ? '停用账号' : '启用账号', reset: '重置密码' }
  const label = labels[kind]
  const impact = kind === 'role' ? `角色将变更为${roleNames[form.roleCode]}，旧会话将失效。` : kind === 'reset' ? '将生成一份临时密码，旧会话将失效。' : '账号可用状态和会话会更新。'
  try {
    await ElMessageBox.confirm(`${user.nickname}。${impact}`, label, { confirmButtonText: label, cancelButtonText: '取消' })
  } catch { return }
  saving.value = true
  modalError.value = ''
  try {
    const suffix = { role: 'change-role', status: 'change-status', reset: 'reset-password' }[kind]
    const payload = { expectedVersion: user.rowVersion }
    if (kind === 'role') payload.roleCode = form.roleCode
    if (kind === 'status') payload.enabled = !user.enabled
    const result = await api.post(`/admin/users/${user.id}/${suffix}`, payload)
    if (kind === 'reset') {
      temporary.value = result.temporaryPassword
      dialog.value = 'password'
    } else {
      Object.assign(user, result)
      ElMessage.success('账号已更新')
    }
    await load()
  } catch (error) { modalError.value = error.message } finally { saving.value = false }
}
</script>

<template>
  <div class="page-head"><h1>账号管理</h1><el-button type="primary" @click="openCreate">新增账号</el-button></div>
  <section class="panel">
    <form class="filter-bar" @submit.prevent="load(1)">
      <el-input v-model="filters.keyword" aria-label="搜索账号" placeholder="昵称、手机号、邮箱" clearable />
      <el-select v-model="filters.roleCode" aria-label="角色" placeholder="全部角色" clearable>
        <el-option v-for="(label, code) in roleNames" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="filters.enabled" aria-label="账号状态" placeholder="全部状态" clearable>
        <el-option label="启用" :value="true" /><el-option label="停用" :value="false" />
      </el-select>
      <el-button type="primary" native-type="submit">查询</el-button><el-button @click="resetFilters">重置</el-button>
    </form>
    <el-alert v-if="loadError" type="error" :title="loadError" />
    <el-table v-else v-loading="loading" :data="table.items" empty-text="暂无符合条件的账号" row-key="id">
      <el-table-column prop="nickname" label="昵称" min-width="130" />
      <el-table-column prop="phone" label="手机号" min-width="120" />
      <el-table-column prop="email" label="邮箱" min-width="180" />
      <el-table-column label="角色" min-width="115"><template #default="{ row }">{{ roleNames[row.roleCode] }}</template></el-table-column>
      <el-table-column label="状态" width="90"><template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'">{{ row.enabled ? '启用' : '停用' }}</el-tag></template></el-table-column>
      <el-table-column label="操作" width="90"><template #default="{ row }"><el-button link type="primary" @click="detail(row)">查看</el-button></template></el-table-column>
    </el-table>
    <div class="pager"><el-pagination :current-page="table.page" :page-size="table.pageSize" :total="table.total" layout="total, prev, pager, next" @current-change="load" /></div>
  </section>

  <el-dialog :model-value="Boolean(dialog)" :title="dialog === 'create' ? '新增账号' : dialog === 'password' ? '临时密码' : '账号详情'"
      width="min(560px, 94vw)" :close-on-click-modal="false" @update:model-value="value => { if (!value) dialog = '' }" @closed="temporary = ''">
    <template v-if="dialog === 'password'">
      <p>请当面交付临时密码。首次登录后需要设置新密码。</p>
      <el-input :model-value="temporary" readonly aria-label="临时密码" />
    </template>
    <template v-else>
      <el-alert v-if="modalError" :title="modalError" type="error" :closable="false" />
      <el-form label-position="top" @submit.prevent="save">
        <el-form-item label="昵称" required><el-input v-model="form.nickname" maxlength="20" /></el-form-item>
        <div v-if="dialog === 'create'" class="form-grid">
          <el-form-item label="手机号"><el-input v-model="form.phone" /></el-form-item>
          <el-form-item label="邮箱"><el-input v-model="form.email" /></el-form-item>
        </div>
        <template v-else-if="selected">
          <p class="muted">{{ [selected.phone, selected.email].filter(Boolean).join(' · ') }}</p>
          <p>负责地块 {{ selected.plots?.map(plot => plot.name).join('、') || '无' }}</p>
        </template>
        <el-form-item label="角色">
          <el-select v-model="form.roleCode" :disabled="dialog === 'detail' && selected?.id === session.user.id">
            <el-option v-for="(label, code) in roleNames" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>
        <el-space wrap>
          <el-button type="primary" native-type="submit" :loading="saving">{{ dialog === 'create' ? '创建并生成临时密码' : '保存昵称' }}</el-button>
          <template v-if="dialog === 'detail' && selected">
            <el-button :disabled="saving || selected.roleCode === form.roleCode || selected.id === session.user.id" @click="action('role')">更改角色</el-button>
            <el-button :disabled="saving || selected.id === session.user.id" @click="action('status')">{{ selected.enabled ? '停用' : '启用' }}</el-button>
            <el-button :disabled="saving" @click="action('reset')">重置密码</el-button>
          </template>
        </el-space>
      </el-form>
    </template>
  </el-dialog>
</template>
