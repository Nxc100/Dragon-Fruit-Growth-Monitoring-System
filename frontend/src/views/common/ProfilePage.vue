<script setup>
import { onUnmounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Lock, Message, Upload, User } from '@element-plus/icons-vue'
import { api } from '../../api/client'
import { roleNames, useSession } from '../../stores/session'

const session = useSession()
const router = useRouter()
const nickname = ref('')
const contacts = reactive({ phone: '', email: '', currentPassword: '' })
const password = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const busy = ref('')
const errors = reactive({})
const avatarFile = ref(null)
const previewUrl = ref('')
watch(() => session.user, user => {
  nickname.value = user?.nickname || ''
  contacts.phone = user?.phone || ''
  contacts.email = user?.email || ''
}, { immediate: true })

async function work(section, action) {
  if (busy.value) return
  busy.value = section
  errors[section] = ''
  try { await action() } catch (error) { errors[section] = error.message } finally { busy.value = '' }
}
function editProfile() {
  return work('profile', async () => {
    await session.applyUser(await api.patch('/me', { nickname: nickname.value }))
    ElMessage.success('资料已保存')
  })
}
function editContacts() {
  return work('contact', async () => {
    await session.applyUser(await api.patch('/me/contacts', contacts))
    contacts.currentPassword = ''
    ElMessage.success('联系方式已更新')
  })
}
function editPassword() {
  return work('password', async () => {
    await api.post('/me/password', password)
    session.clear()
    ElMessage.success('密码已更新，请重新登录')
    await router.replace('/login')
  })
}
function discard() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
  avatarFile.value = null
}
onUnmounted(discard)
function chooseAvatar(event) {
  const selected = event.target.files[0]
  event.target.value = ''
  errors.avatar = ''
  if (!selected) return
  discard()
  if (selected.size > 2 * 1024 * 1024 || !/\.(jpe?g|png)$/i.test(selected.name)) {
    errors.avatar = '请选择 2 MiB 以内的 JPG、JPEG 或 PNG 文件'
    return
  }
  avatarFile.value = selected
  previewUrl.value = URL.createObjectURL(selected)
}
function saveAvatar() {
  return work('avatar', async () => {
    const data = new FormData()
    data.append('file', avatarFile.value)
    await session.applyUser(await api.post('/me/avatar', data))
    discard()
    ElMessage.success('头像已更新')
  })
}
async function resetAvatar() {
  try {
    await ElMessageBox.confirm('个人中心和顶栏会同步显示默认头像。', '恢复默认头像', { confirmButtonText: '恢复默认头像', cancelButtonText: '取消' })
  } catch { return }
  return work('avatar', async () => {
    await session.applyUser(await api.delete('/me/avatar'))
    discard()
    ElMessage.success('已恢复默认头像')
  })
}
</script>

<template>
  <h1>个人中心</h1>
  <section v-if="session.user && !session.user.mustChangePassword" class="panel identity-panel">
      <div class="avatar-panel">
        <el-avatar class="avatar-fallback" :size="80" :src="previewUrl || session.avatarUrl">{{ session.user.nickname.slice(0, 1) }}</el-avatar>
        <div class="avatar-meta">
          <h2>{{ session.user.nickname }} <small>{{ roleNames[session.user.roleCode] }}</small></h2>
          <p class="muted">头像支持 JPG、JPEG 和 PNG，大小上限 2 MiB。</p>
          <div class="avatar-actions">
            <label class="upload-button"><Upload class="ui-icon" aria-hidden="true" />{{ previewUrl ? '重新选择' : '选择图片' }}<input aria-label="选择头像图片" type="file" accept=".jpg,.jpeg,.png" @change="chooseAvatar" /></label>
            <el-button v-if="previewUrl" type="primary" :loading="busy === 'avatar'" @click="saveAvatar">确认上传</el-button>
            <el-button v-if="previewUrl" @click="discard">取消预览</el-button>
            <el-button v-if="session.user.hasAvatar && !previewUrl" @click="resetAvatar">恢复默认头像</el-button>
          </div>
        </div>
      </div>
      <p v-if="errors.avatar" class="error" role="alert">{{ errors.avatar }}</p>
  </section>
  <div class="profile-grid" :class="{ 'profile-single': session.user?.mustChangePassword }">
    <template v-if="session.user && !session.user.mustChangePassword">
    <section class="panel">
      <h2><User class="ui-icon" aria-hidden="true" />个人资料</h2>
      <el-form label-position="top" class="form-max" @submit.prevent="editProfile">
        <el-form-item label="昵称" required :error="errors.profile"><el-input v-model="nickname" maxlength="20" /></el-form-item>
        <el-form-item label="当前角色">{{ roleNames[session.user.roleCode] }}</el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy === 'profile'">保存昵称</el-button>
      </el-form>
    </section>
    <section class="panel">
      <h2><Message class="ui-icon" aria-hidden="true" />登录联系方式</h2>
      <el-form label-position="top" class="form-max" @submit.prevent="editContacts">
        <el-form-item label="手机号"><el-input v-model="contacts.phone" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="contacts.email" /></el-form-item>
        <el-form-item label="当前密码" required :error="errors.contact"><el-input v-model="contacts.currentPassword" type="password" show-password /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy === 'contact'">保存联系方式</el-button>
      </el-form>
    </section>
    </template>
    <section class="panel">
      <h2><Lock class="ui-icon" aria-hidden="true" />修改密码</h2>
      <el-alert v-if="session.user?.mustChangePassword" title="请先修改管理员提供的临时密码" type="warning" :closable="false" />
      <el-form label-position="top" class="form-max" @submit.prevent="editPassword">
        <el-form-item label="当前密码" required><el-input v-model="password.currentPassword" type="password" show-password autocomplete="current-password" /></el-form-item>
        <el-form-item label="新密码" required><el-input v-model="password.newPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-form-item label="确认新密码" required :error="errors.password"><el-input v-model="password.confirmPassword" type="password" show-password autocomplete="new-password" /></el-form-item>
        <el-button type="primary" native-type="submit" :loading="busy === 'password'">修改密码</el-button>
      </el-form>
    </section>
  </div>
</template>

<style scoped>
.identity-panel { background:linear-gradient(113deg,#e9f4e9,#fff 78%); }
.avatar-panel { display:flex; align-items:center; flex-wrap:wrap; gap:16px; }
.avatar-panel .el-avatar { border:3px solid #fff; box-shadow:var(--elevation); font-size:25px; }
.avatar-meta h2 { margin:0 0 5px; font-size:21px; }
.avatar-meta h2 small { font-size:12px; margin-left:5px; color:var(--leaf); font-weight:650; }
.avatar-meta p { font-size:12px; margin-bottom:10px; }
.avatar-actions { display:flex; align-items:center; flex-wrap:wrap; gap:8px; }
.avatar-actions .el-button { margin-left:0; }
.profile-grid { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:14px; align-items:start; margin-top:15px; }
.profile-grid.profile-single { grid-template-columns:minmax(0,570px); }
.profile-grid .panel { margin-top:0; }
.profile-grid h2 { display:flex; align-items:center; gap:7px; }
.profile-grid h2 svg { color:var(--leaf); }
.upload-button { position:relative; display:inline-flex; align-items:center; gap:6px; min-height:36px; padding:7px 12px; border:1px solid var(--line); border-radius:8px; cursor:pointer; background:var(--paper); color:var(--leaf); font-weight:650; }
.upload-button:focus-within { outline: 2px solid var(--leaf); }
.upload-button input { position: absolute; inset: 0; opacity: 0; cursor: pointer; width: 100%; }
.error { color: #9f2035; margin: 8px 0 0; }
.el-alert { margin-bottom: 14px; }
@media(max-width:1100px) { .profile-grid { grid-template-columns:repeat(2,minmax(0,1fr)); } }
@media(max-width:680px) { .profile-grid { grid-template-columns:minmax(0,1fr); } }
</style>
