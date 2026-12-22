<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import { displayTime } from '../../plant'

const router=useRouter()
const unread=ref(''), selected=ref([]), updating=ref(false)
const {page,loading,error,load}=usePage('/technician/messages',()=>({unread:unread.value===''?undefined:unread.value}))
onMounted(load)
async function mark(ids) {
  await api.post('/technician/messages/mark-read',{ids})
  window.dispatchEvent(new Event('dfg:messages-changed'))
}
async function open(row) {
  try { if(!row.readAt) await mark([row.id]); await router.push(`/technician/alerts/${row.alertId}`) } catch(e) { ElMessage.error(e.message) }
}
async function bulkRead() {
  if(updating.value || !selected.value.length) return
  updating.value=true
  try { await mark(selected.value.map(row=>row.id)); await load(); selected.value=[]; ElMessage.success('消息已标记为已读') }
  catch(e) { ElMessage.error(e.message) } finally { updating.value=false }
}
</script>
<template>
  <h1>站内消息</h1>
  <section class="panel">
    <div class="filter-bar"><el-select v-model="unread" aria-label="已读状态" @change="load(1)"><el-option label="全部消息" value="" /><el-option label="未读" :value="true" /><el-option label="已读" :value="false" /></el-select><el-button :loading="updating" :disabled="!selected.length" @click="bulkRead">批量标记已读</el-button></div>
    <el-alert v-if="error" :title="error" type="error" />
    <el-table v-else v-loading="loading" :data="page.items" empty-text="暂无符合条件的消息" @selection-change="selected=$event">
      <el-table-column type="selection" width="50" :selectable="row=>!row.readAt" />
      <el-table-column label="标题" min-width="160"><template #default="{row}"><el-button link type="primary" @click="open(row)">{{ row.title }}</el-button></template></el-table-column>
      <el-table-column prop="content" label="内容" min-width="260" />
      <el-table-column label="发送时间" min-width="170"><template #default="{row}">{{ displayTime(row.createdAt) }}</template></el-table-column>
      <el-table-column label="状态" width="90"><template #default="{row}"><el-tag :type="row.readAt?'info':'warning'">{{ row.readAt?'已读':'未读' }}</el-tag></template></el-table-column>
    </el-table>
    <PagePager :page="page" @change="load" />
  </section>
</template>
