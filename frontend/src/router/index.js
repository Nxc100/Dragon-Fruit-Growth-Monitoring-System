import { createRouter, createWebHistory } from 'vue-router'
import { roleHome, useSession } from '../stores/session'
import AuthPage from '../views/common/AuthPage.vue'
import ProfilePage from '../views/common/ProfilePage.vue'
import { Bell, Collection, DataAnalysis, Grid, Location, Reading, TrendCharts, User } from '@element-plus/icons-vue'

export const nav = {
  ADMIN: [
    { title: '监测工作台', links: [
      { path: '/admin/dashboard', title: '监测看板', icon: DataAnalysis },
      { path: '/admin/monitoring', title: '环境监测', icon: TrendCharts },
      { path: '/admin/alerts', title: '预警台账', icon: Bell },
    ] },
    { title: '种植管理', links: [
      { path: '/admin/plots', title: '地块管理', icon: Location },
      { path: '/admin/batches', title: '种植批次', icon: Grid },
      { path: '/admin/cultivars', title: '品种与阈值', icon: Reading },
      { path: '/admin/records', title: '生长档案', icon: Collection },
    ] },
    { title: '系统管理', links: [{ path: '/admin/users', title: '账号管理', icon: User }] },
  ],
  TECHNICIAN: [
    { title: '监测工作台', links: [
      { path: '/technician/dashboard', title: '个人看板', icon: DataAnalysis },
      { path: '/technician/monitoring', title: '环境监测', icon: TrendCharts },
      { path: '/technician/alerts', title: '我的预警', icon: Bell },
      { path: '/technician/records', title: '生长档案', icon: Collection },
    ] },
  ],
  USER: [
    { title: '生长探索', links: [
      { path: '/growth', title: '公开生长', icon: Location },
      { path: '/growth/monitoring', title: '环境监测', icon: TrendCharts },
      { path: '/growth/guide', title: '生长手册', icon: Reading },
      { path: '/growth/favorites', title: '我的收藏', icon: Collection },
    ] },
  ],
}

export function makeRouter(pinia) {
  const routes = [
    { path: '/login', component: AuthPage, meta: { guest: true, title: '登录' } },
    { path: '/register', component: AuthPage, meta: { guest: true, title: '注册' } },
    { path: '/forgot-password', component: AuthPage, meta: { guest: true, title: '找回密码' } },
    { path: '/profile', component: ProfilePage, meta: { title: '个人中心' } },
    { path: '/growth', component: () => import('../views/publicGrowth/GrowthList.vue'), meta: { title: '公开生长概览' } },
    { path: '/growth/favorites', component: () => import('../views/publicGrowth/GrowthFavoritesPage.vue'), meta: { title: '我的收藏' } },
    { path: '/growth/monitoring', component: () => import('../views/publicGrowth/PublicMonitoringPage.vue'), meta: { title: '公开环境监测' } },
    { path: '/growth/guide', component: () => import('../views/publicGrowth/GrowthGuidePage.vue'), meta: { title: '生长手册' } },
    { path: '/growth/:id', component: () => import('../views/publicGrowth/GrowthDetail.vue'), meta: { title: '公开生长详情' } },
    { path: '/admin/users', component: () => import('../views/admin/AdminUsers.vue'), meta: { roles: ['ADMIN'], title: '账号管理' } },
    { path: '/admin/cultivars', component: () => import('../views/admin/CultivarsPage.vue'), meta: { roles: ['ADMIN'], title: '品种与阈值' } },
    { path: '/admin/plots', component: () => import('../views/admin/PlotsPage.vue'), meta: { roles: ['ADMIN'], title: '地块管理' } },
    { path: '/admin/batches', component: () => import('../views/admin/BatchesPage.vue'), meta: { roles: ['ADMIN'], title: '种植批次' } },
    { path: '/admin/batches/:id', component: () => import('../views/admin/BatchDetailPage.vue'), meta: { roles: ['ADMIN'], title: '批次档案' } },
    { path: '/admin/screen', component: () => import('../views/common/DashboardPage.vue'), meta: { roles: ['ADMIN'], title: '监测大屏', screen: true } },
    { path: '/technician/messages', component: () => import('../views/technician/MessagesPage.vue'), meta: { roles: ['TECHNICIAN'], title: '站内消息' } },
    ...[['admin','ADMIN'], ['technician','TECHNICIAN']].flatMap(([prefix,role]) => [
      { path: `/${prefix}/dashboard`, component: () => import('../views/common/DashboardPage.vue'), meta: { roles: [role], title: '监测看板' } },
      { path: `/${prefix}/monitoring`, component: () => import('../views/common/MonitoringPage.vue'), meta: { roles: [role], title: '环境监测' } },
      { path: `/${prefix}/alerts`, component: () => import('../views/common/AlertsPage.vue'), meta: { roles: [role], title: '预警' } },
      { path: `/${prefix}/alerts/:id`, component: () => import('../views/common/AlertDetailPage.vue'), meta: { roles: [role], title: '预警详情' } },
      { path: `/${prefix}/records`, component: () => import('../views/common/RecordsPage.vue'), meta: { roles: [role], title: '生长档案' } },
    ]),
    { path: '/', redirect: '/login' },
    { path: '/:pathMatch(.*)*', redirect: '/profile' },
  ]
  const router = createRouter({ history: createWebHistory(), routes })
  router.beforeEach(async to => {
    const session = useSession(pinia)
    await session.restore()
    if (!session.user) return to.meta.guest ? true : '/login'
    if (session.user.mustChangePassword) return to.path === '/profile' ? true : '/profile'
    if (to.meta.guest || (to.meta.roles && !to.meta.roles.includes(session.user.roleCode))) return roleHome[session.user.roleCode]
    return true
  })
  router.afterEach(to => { document.title = `${to.meta.title || '工作区'} · 火龙果生长监测系统` })
  return router
}
