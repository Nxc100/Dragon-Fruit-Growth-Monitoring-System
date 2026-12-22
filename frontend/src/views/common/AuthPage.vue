<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, ArrowRight, Lock, User } from '@element-plus/icons-vue'
import { api } from '../../api/client'
import BrandLockup from '../../components/BrandLockup.vue'
import { photos } from '../../assets/photos/catalog'
import PhotoCredit from '../../components/PhotoCredit.vue'
import { roleHome, useSession } from '../../stores/session'

const route = useRoute()
const router = useRouter()
const session = useSession()
const mode = computed(() => route.path)
const busy = ref(false)
const feedback = ref('')
const channel = ref('phone')
const form = reactive({ identifier: '', nickname: '', password: '', confirmPassword: '' })
watch(mode, () => { feedback.value = ''; form.password = ''; form.confirmPassword = '' })

async function submit() {
  if (busy.value) return
  feedback.value = ''
  busy.value = true
  try {
    if (mode.value === '/register') {
      const { identifier, nickname, password, confirmPassword } = form
      await api.post('/auth/register', { [channel.value]: identifier, nickname, password, confirmPassword }, { omitToken: true })
      ElMessage.success('注册成功，请登录')
      await router.push('/login')
    } else {
      await session.establish(form.identifier, form.password)
      await router.replace(session.user.mustChangePassword ? '/profile' : roleHome[session.user.roleCode])
    }
  } catch (error) {
    feedback.value = error.message
  } finally { busy.value = false }
}
</script>

<template>
  <main class="auth-layout">
    <aside class="auth-hero" aria-label="火龙果生长监测">
      <img class="auth-art" :src="photos.fruit.src" :alt="photos.fruit.alt" fetchpriority="high" width="825" height="1100" />
      <BrandLockup />
      <div class="auth-intro">
        <h2>从田间观测<br />到生长档案</h2>
        <p>跟踪环境观测、地块预警和采收。登录后可通过助手查询数据与办理日常事项。</p>
      </div>
      <div class="auth-photo-credit"><PhotoCredit :photo="photos.fruit" /></div>
    </aside>
    <section class="auth-workspace" aria-labelledby="auth-heading">
      <div class="auth-card">
        <template v-if="mode === '/forgot-password'">
          <h1 id="auth-heading">找回密码</h1>
          <p class="auth-help">请联系系统管理员重置密码。获取临时密码后登录并设置新密码。</p>
          <RouterLink class="back-link" to="/login"><ArrowLeft class="ui-icon" aria-hidden="true" />返回登录</RouterLink>
        </template>
        <template v-else>
          <h1 id="auth-heading">{{ mode === '/register' ? '注册普通用户' : '登录监测系统' }}</h1>
          <p v-if="mode === '/register'" class="auth-help">注册后可浏览已公开的地块与生长档案。</p>
          <el-alert v-if="feedback" :title="feedback" type="error" :closable="false" />
          <el-form label-position="top" @submit.prevent="submit">
            <el-form-item v-if="mode === '/register'" label="注册方式">
              <el-radio-group v-model="channel"><el-radio value="phone">手机号</el-radio><el-radio value="email">邮箱</el-radio></el-radio-group>
            </el-form-item>
            <el-form-item :label="mode === '/register' ? (channel === 'phone' ? '手机号' : '邮箱') : '手机号或邮箱'" required>
              <el-input v-model="form.identifier" :prefix-icon="User" autocomplete="username"
                :inputmode="mode === '/register' ? (channel === 'phone' ? 'tel' : 'email') : 'text'"
                :placeholder="mode === '/register' ? (channel === 'phone' ? '输入手机号' : '输入邮箱地址') : '输入手机号或邮箱'" />
            </el-form-item>
            <el-form-item v-if="mode === '/register'" label="昵称" required><el-input v-model="form.nickname" maxlength="20" placeholder="输入昵称" /></el-form-item>
            <el-form-item label="密码" required><el-input v-model="form.password" :prefix-icon="Lock" placeholder="输入密码" type="password" show-password :autocomplete="mode === '/register' ? 'new-password' : 'current-password'" /></el-form-item>
            <el-form-item v-if="mode === '/register'" label="确认密码" required><el-input v-model="form.confirmPassword" :prefix-icon="Lock" placeholder="再次输入密码" type="password" show-password autocomplete="new-password" /></el-form-item>
            <div v-if="mode === '/login'" class="auth-recover"><RouterLink to="/forgot-password">忘记密码</RouterLink></div>
            <el-button type="primary" native-type="submit" class="full-width auth-submit" :loading="busy">
              {{ mode === '/register' ? '注册' : '登录' }}<ArrowRight class="ui-icon" aria-hidden="true" />
            </el-button>
          </el-form>
          <div class="auth-links">
            <span>{{ mode === '/register' ? '已有账号？' : '还没有账号？' }}</span>
            <RouterLink :to="mode === '/register' ? '/login' : '/register'">{{ mode === '/register' ? '返回登录' : '注册账号' }}</RouterLink>
          </div>
        </template>
      </div>
    </section>
  </main>
</template>

<style scoped>
.auth-photo-credit{position:absolute;z-index:2;right:13px;bottom:12px;background:#102b21dc;color:#fff;padding:5px 8px;border-radius:6px}
.auth-layout { display: grid; grid-template-columns: minmax(0, 1.13fr) minmax(0, 1fr); min-height: 100vh; min-height: 100dvh; padding: 20px; background: #f8faf6; }
.auth-hero { isolation: isolate; position: relative; overflow: hidden; min-height: 620px; padding: clamp(26px,3.55vw,64px); border-radius: 25px; background: #132d23; color: #f2faef; }
.auth-hero::after { position: absolute; inset: 0; content: ''; z-index: -1; background: linear-gradient(180deg,#132d23 21%,#132d23ed 30%,#132d2320 48%,transparent 59%); pointer-events: none; }
.auth-art { position: absolute; width: 100%; height: 76%; left: 0; bottom: 0; z-index: -2; object-fit: cover; object-position: center 40%; }
.auth-hero :deep(.brand-mark) { background: #d6ecd0; color: #285e42; }
.auth-intro { margin-top: clamp(25px,4.25vh,57px); }
.auth-intro h2 { font-size: clamp(34px,min(3.9vw,6.6vh),63px); line-height: 1.19; letter-spacing: -.045em; margin-bottom: 14px; text-wrap: balance; }
.auth-intro p { color: #c6decc; width: fit-content; max-width: 100%; margin-bottom: 0; }
.auth-workspace { display: grid; place-items: center; padding: clamp(26px,6.2vw,95px) 30px; }
.auth-card { width: min(100%, 412px); }
.auth-card h1 { font-size: clamp(28px,3vw,42px); margin-bottom: 28px; }
.auth-card .el-alert { margin-bottom: 16px; }
.auth-card :deep(.el-form-item) { margin-bottom: 21px; }
.auth-card :deep(.el-input__wrapper) { min-height: 50px; padding-inline: 14px; background: #fff; box-shadow: 0 0 0 1px var(--line) inset; }
.auth-card :deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 2px var(--leaf) inset; }
.auth-help { color: var(--muted); margin-top: -12px; margin-bottom: 22px; }
.auth-recover { display: flex; justify-content: flex-end; margin: -9px 0 10px; }
.auth-recover a, .auth-links a, .back-link { font-weight: 650; padding-block: 8px; }
.auth-card a:hover { text-decoration: underline; text-underline-offset: 4px; }
.auth-submit { height: 50px; border-radius: 10px; box-shadow: 0 5px 12px #17634428; }
.auth-submit .ui-icon { margin-left: 12px; }
.auth-links { display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 5px; margin-top: 22px; border-top: 1px solid var(--line); padding-top: 14px; color: var(--muted); }
.back-link { display: inline-flex; align-items: center; gap: 7px; }
@media (max-width: 800px) {
  .auth-layout { grid-template-columns: minmax(0,1fr); grid-template-rows: auto 1fr; padding: 12px; }
  .auth-hero { min-height: 208px; padding: 20px; }
  .auth-hero::after { background: linear-gradient(90deg,#132d23 0%,#132d23ed 39%,#132d2344 72%,transparent); }
  .auth-art { left: auto; right: 0; width: 66%; height: 100%; object-position: center 55%; }
  .auth-intro { margin-top: 21px; }
  .auth-intro h2 { font-size: clamp(25px,6vw,41px); margin-bottom: 9px; }
  .auth-intro p { max-width: 155px; font-size: 12px; }
  .auth-workspace { place-items: start center; padding: 28px 18px; }
}
</style>
