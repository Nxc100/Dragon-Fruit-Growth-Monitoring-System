<script setup>
import { onMounted, ref } from 'vue'
import { ArrowLeft, ArrowRight, Edit, Star } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { api } from '../../api/client'
import { usePage } from '../../api/queries'
import PagePager from '../../components/PagePager.vue'
import StatusTag from '../../components/StatusTag.vue'
import { displayTime, stages } from '../../plant'

const { page, loading, error, load } = usePage('/me/growth-favorites', () => ({}), 'favorites')
const current = ref(null)
const note = ref('')
const busy = ref(false)
onMounted(() => load())
function edit(row) {
  current.value = row
  note.value = row.note
}
async function update() {
  if (busy.value || !current.value) return
  busy.value = true
  try {
    await api.patch(`/me/growth-favorites/${current.value.batchId}`, { note: note.value })
    current.value = null
    ElMessage.success('收藏备注已保存')
    await load(1)
  } catch (error) { ElMessage.error(error.message) }
  finally { busy.value = false }
}
async function remove(row) {
  if (busy.value) return
  busy.value = true
  try {
    await api.delete(`/me/growth-favorites/${row.batchId}`)
    ElMessage.success('已取消收藏')
    await load(page.items.length === 1 ? Math.max(1, page.page - 1) : page.page)
  } catch (error) { ElMessage.error(error.message) }
  finally { busy.value = false }
}
</script>

<template>
  <RouterLink to="/growth" class="back-link"><ArrowLeft class="ui-icon" aria-hidden="true" />返回公开生长</RouterLink>
  <header class="favorites-hero">
    <Star class="ui-icon" aria-hidden="true" />
    <h1>我的收藏</h1><p>集中查看关注的批次，为下一次观察留下注记。</p>
  </header>
  <el-alert v-if="error" :title="error" type="error" :closable="false" />
  <el-button v-if="error" @click="load()">重试</el-button>
  <el-empty v-else-if="!page.items.length && !loading" description="还没有收藏批次">
    <RouterLink to="/growth" class="back-link">浏览公开批次<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
  </el-empty>
  <div v-else v-loading="loading" class="favorites-grid">
    <article v-for="row in page.items" :key="row.batchId" class="favorite-card panel">
      <div class="favorite-meta"><span>批次 #{{ row.batchId }}</span><StatusTag v-if="row.growthStatus" :value="row.growthStatus" /></div>
      <h2>{{ row.plotName || '批次已停止公开' }}</h2>
      <p v-if="row.plotName" class="muted">{{ row.cultivarName }} · {{ stages[row.stageCode] }}</p>
      <p class="favorite-note">{{ row.note || '还没有观察备注' }}</p>
      <small class="muted">更新于 {{ displayTime(row.updatedAt) }}</small>
      <footer>
        <RouterLink v-if="row.plotName" :to="'/growth/' + row.batchId">查看批次<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
        <el-button link :icon="Edit" :disabled="busy" @click="edit(row)">编辑备注</el-button>
        <el-button link :disabled="busy" @click="remove(row)">取消收藏</el-button>
      </footer>
    </article>
  </div>
  <PagePager :page="page" @change="load" />
  <el-dialog :model-value="Boolean(current)" title="编辑收藏备注" width="min(470px, 92vw)" @update:model-value="v => { if (!v && !busy) current = null }">
    <el-form label-position="top" @submit.prevent="update">
      <el-form-item label="个人观察备注"><el-input v-model="note" type="textarea" maxlength="300" show-word-limit :rows="4" /></el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">保存备注</el-button>
    </el-form>
  </el-dialog>
</template>

<style scoped>
.favorites-hero{position:relative;display:grid;gap:3px;padding:24px 26px;margin:12px 0 18px;border-radius:18px;background:#e8f3e6;color:#173d2a}
.favorites-hero svg{width:29px;height:29px;color:#246745}.favorites-hero h1,.favorites-hero p{margin:0}
.favorites-grid{display:grid;gap:14px;grid-template-columns:repeat(auto-fit,minmax(min(100%,280px),1fr))}
.favorite-card{display:flex;flex-direction:column;gap:6px;margin:0}.favorite-card h2,.favorite-card p{margin:0}
.favorite-meta,.favorite-card footer{display:flex;align-items:center;flex-wrap:wrap;gap:9px}.favorite-meta{justify-content:space-between;font-size:13px;color:#53675a}
.favorite-note{padding:9px 0;min-height:54px;white-space:pre-wrap;overflow-wrap:anywhere}.favorite-card footer{padding-top:8px;margin-top:auto;border-top:1px solid #dde7dd}.favorite-card footer a{display:inline-flex;align-items:center;gap:3px;color:#176344}
</style>
