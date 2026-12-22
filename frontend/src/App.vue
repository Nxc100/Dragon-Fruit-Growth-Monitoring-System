<script setup>
import { computed, h, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElNotification } from 'element-plus'
import { Bell, Close, Expand, House, SwitchButton, User } from '@element-plus/icons-vue'
import BrandLockup from './components/BrandLockup.vue'
import GrowthAssistant from './components/GrowthAssistant.vue'
import WorkspacePageGuide from './components/WorkspacePageGuide.vue'
import { nav } from './router'
import { roleHome, roleNames, useSession } from './stores/session'
import { api } from './api/client'

const session = useSession()
const route = useRoute()
const router = useRouter()
const workspace = computed(() => !route.meta.guest && session.user)
const groups = computed(() => session.user?.mustChangePassword ? [] : nav[session.user?.roleCode] || [])
const menuOpen = ref(false)
const menuToggle = ref(null)
const menuNav = ref(null)
const unread = ref(0)
let polling, checking = false
let notificationActor = null
const seenMessages = new Set()
async function refreshUnread() {
  const id=session.user?.id
  if (session.user?.roleCode !== 'TECHNICIAN' || session.user.mustChangePassword) {
    unread.value=0; notificationActor=null; seenMessages.clear(); return
  }
  if (checking) return
  checking=true
  try {
    const data=await api.get('/technician/messages/unread-count')
    if(session.user?.id!==id) return
    const baseline=notificationActor!==id
    if(baseline) seenMessages.clear()
    if(data.unread && (baseline || data.unread>unread.value)) {
      const {items}=await api.get('/technician/messages',{params:{unread:true,pageSize:20}})
      if(session.user?.id!==id) return
      const arrival=items.find(message=>!seenMessages.has(message.id))
      items.forEach(message=>seenMessages.add(message.id))
      if(!baseline && arrival) notifyArrival(arrival)
    }
    unread.value=data.unread
    notificationActor=id
  }
  catch { /* retry on the next poll or message action */ } finally { checking=false }
}
function notifyArrival(arrival) {
  const jump = async event => {
    event.preventDefault()
    try {
      await api.post('/technician/messages/mark-read',{ids:[arrival.id]})
      await router.push(`/technician/alerts/${arrival.alertId}`)
      notice.close()
      refreshUnread()
    } catch(error) { ElMessage.error(error.message) }
  }
  const notice=ElNotification({title:arrival.title,duration:0,message:h('div',[
    h('p',arrival.plotName || arrival.content), h('a',{href:`/technician/alerts/${arrival.alertId}`,onClick:jump},'查看预警'),
  ])})
}
watch(() => session.user?.roleCode, refreshUnread)
watch(() => route.path, () => { menuOpen.value = false; refreshUnread() })
function expired() {
  session.clear()
  router.replace('/login')
}
onMounted(() => {
  window.addEventListener('dfg:session-ended', expired)
  window.addEventListener('dfg:messages-changed', refreshUnread)
  polling=setInterval(refreshUnread,30000)
})
onUnmounted(() => {
  window.removeEventListener('dfg:session-ended', expired)
  window.removeEventListener('dfg:messages-changed', refreshUnread)
  clearInterval(polling)
})
async function signOut() {
  try { await session.logout(); await router.replace('/login') } catch (error) { ElMessage.error(error.message) }
}
async function toggleMenu(event) {
  menuOpen.value = !menuOpen.value
  if (menuOpen.value && event.detail === 0) {
    await nextTick()
    const activeLink = menuNav.value?.querySelector('a.router-link-active, a.nav-current')
    const focusTarget = activeLink || menuNav.value?.querySelector('a')
    focusTarget?.focus()
  }
}
function closeMenu() {
  if (!menuOpen.value) return
  menuOpen.value = false
  menuToggle.value?.focus()
}
function childPage(path) {
  if (path === '/growth') return route.path.startsWith('/growth/') && typeof route.params.id === 'string'
  return route.path.startsWith(path + '/')
}
</script>

<template>
  <RouterView v-if="workspace && route.meta.screen" />
  <div v-else-if="workspace" class="shell" :class="{ 'shell-workspace': groups.length }">
    <a class="skip-link" href="#main-content">跳到主要内容</a>
    <aside v-if="groups.length" id="workspace-menu" class="app-sidebar" :class="{ 'is-open': menuOpen }" @keydown.esc.stop="closeMenu">
      <RouterLink class="sidebar-brand" :to="roleHome[session.user.roleCode]"><BrandLockup /></RouterLink>
      <nav ref="menuNav" aria-label="功能导航" class="sidebar">
        <div v-for="group in groups" :key="group.title" class="nav-group">
          <p>{{ group.title }}</p>
          <RouterLink v-for="link in group.links" :key="link.path" :to="link.path"
            :class="{ 'nav-current': childPage(link.path) }"
            :aria-current="childPage(link.path) ? 'location' : undefined"
            @click="closeMenu">
            <component :is="link.icon" class="ui-icon" aria-hidden="true" /><span>{{ link.title }}</span>
          </RouterLink>
        </div>
      </nav>
      <div class="sidebar-footer">
        <RouterLink to="/profile" @click="closeMenu"><User class="ui-icon" aria-hidden="true" />个人中心</RouterLink>
      </div>
    </aside>
    <header class="toolbar">
      <div class="toolbar-start">
        <button v-if="groups.length" ref="menuToggle" class="mobile-menu icon-button" type="button"
          :aria-label="menuOpen ? '关闭功能导航' : '展开功能导航'" :aria-expanded="menuOpen"
          aria-controls="workspace-menu" @click="toggleMenu" @keydown.esc.stop="closeMenu">
          <component :is="menuOpen ? Close : Expand" class="ui-icon" aria-hidden="true" />
        </button>
        <RouterLink :class="{ 'toolbar-mobile-brand': groups.length }" :to="roleHome[session.user.roleCode]"><BrandLockup :compact="Boolean(groups.length)" /></RouterLink>
        <nav v-if="groups.length" class="toolbar-context" aria-label="当前位置">
          <RouterLink :to="roleHome[session.user.roleCode]" aria-label="工作台首页"><House class="ui-icon" aria-hidden="true" /></RouterLink>
          <span class="context-divider" aria-hidden="true">/</span><span aria-current="page">{{ route.meta.title }}</span>
        </nav>
      </div>
      <div class="toolbar-actions">
        <RouterLink v-if="session.user.roleCode === 'TECHNICIAN' && !session.user.mustChangePassword" to="/technician/messages" class="icon-button notification-link" title="站内消息"
          :aria-label="unread ? `站内消息，${unread} 条未读` : '站内消息'">
          <Bell class="ui-icon" aria-hidden="true" /><span v-if="unread" class="unread" aria-hidden="true">{{ unread > 99 ? '99+' : unread }}</span>
        </RouterLink>
        <RouterLink to="/profile" class="identity" aria-label="个人中心">
          <el-avatar :size="34" :src="session.avatarUrl">{{ session.user.nickname.slice(0, 1) }}</el-avatar>
          <span>{{ session.user.nickname }}<small>{{ roleNames[session.user.roleCode] }}</small></span>
        </RouterLink>
        <button class="icon-button sign-out" type="button" aria-label="退出登录" @click="signOut">
          <SwitchButton class="ui-icon" aria-hidden="true" /><span>退出</span>
        </button>
      </div>
    </header>
    <main id="main-content" tabindex="-1" class="workspace">
      <WorkspacePageGuide :path="route.path" :role="session.user.roleCode" />
      <RouterView />
    </main>
    <GrowthAssistant v-if="!session.user.mustChangePassword" :key="session.user.id" :role="session.user.roleCode" />
  </div>
  <RouterView v-else />
</template>

