<script setup>
import { computed } from 'vue'
import { ArrowRight, Bell, ChatDotRound, Collection, Grid, Location, Reading, TrendCharts, User } from '@element-plus/icons-vue'
import { photos } from '../assets/photos/catalog'
import PhotoCredit from './PhotoCredit.vue'

const props = defineProps({ path: { type: String, required: true }, role: { type: String, required: true } })
const pages = {
  users: { icon: User, title: '分配账号权限', text: '角色调整后，用户需重新登录。停用技术员前，先检查其负责地块。', link: 'plots', label: '检查地块负责人' },
  cultivars: { icon: Reading, title: '品种与阶段范围', text: '可为各阶段覆盖单项阈值。观测提交后会保留当时的区间。', prompt: '查询品种' },
  plots: { icon: Location, title: '棚区与露地', text: '对照在种批次检查地块占用。负责人转派后，预警由新负责人接手。', link: 'batches', label: '查看批次', photo: 'orchard' },
  batches: { icon: Grid, title: '追踪种植周期', text: '完成阶段推进、公开与归档。归档前可核对有效采收和未结预警。', link: 'records', label: '核对生长档案', photo: 'flower' },
  batchDetail: { icon: Collection, title: '批次核对', text: '结合阶段时间线、观测和农事档案，检查当前批次的生长记录。', link: 'monitoring', label: '查看环境读数' },
  monitoring: { icon: TrendCharts, title: '核对有效观测', text: '观测依据当前阶段的阈值判定。复测前可先查看预警和原始测值。', prompt: '查看待办预警', photo: 'orchard' },
  alerts: { icon: Bell, title: '按状态处理预警', text: '从待处理到复测结案，每条预警都会保留处置过程和观测依据。', prompt: '查看待办预警' },
  alertDetail: { icon: Bell, title: '核对复测依据', text: '复测应在提交处置后录入。结案时使用符合当前阈值的有效观测。', link: 'monitoring', label: '返回环境监测' },
  records: { icon: Collection, title: '串联农事和采收', text: '按地块、批次或日期回看农事。统计产量时可筛选有效采收记录。', link: 'monitoring', label: '查看环境记录', photo: 'orchard' },
  messages: { icon: Bell, title: '预警和交接提醒', text: '查看新增预警或转派通知。打开消息可进入对应预警。', prompt: '查看待办预警' },
  profile: { icon: User, title: '账号资料与安全', text: '可更新显示昵称、登录方式和头像，也可在这里更改密码。', photo: 'flower' },
}
const guide = computed(() => {
  const bits = props.path.split('/').filter(Boolean)
  if (bits[0] === 'growth') return null
  return pages[bits.length === 3 && bits[1] === 'alerts' ? 'alertDetail'
    : bits.length === 3 && bits[1] === 'batches' ? 'batchDetail' : bits.at(-1)]
})
const area = computed(() => props.role === 'ADMIN' ? 'admin' : 'technician')
const image = computed(() => photos[guide.value?.photo])
function ask() { window.dispatchEvent(new CustomEvent('dfg:assistant-open', { detail: { prompt: guide.value.prompt } })) }
</script>

<template>
  <aside v-if="guide" class="page-guide" aria-label="本页工作提示">
    <span class="guide-icon"><component :is="guide.icon" class="ui-icon" aria-hidden="true" /></span>
    <div class="guide-copy"><strong>{{ guide.title }}</strong><p>{{ guide.text }}</p></div>
    <button v-if="guide.prompt" type="button" class="guide-button" @click="ask"><ChatDotRound class="ui-icon" aria-hidden="true" />询问助手</button>
    <RouterLink v-else-if="guide.link" class="guide-button" :to="'/' + area + '/' + guide.link">{{ guide.label }}<ArrowRight class="ui-icon" aria-hidden="true" /></RouterLink>
    <figure v-if="image" class="guide-photo"><img :src="image.src" :alt="image.alt" loading="lazy" /><figcaption><PhotoCredit :photo="image" /></figcaption></figure>
  </aside>
</template>

<style scoped>
.page-guide{margin-bottom:18px;min-height:78px;display:flex;gap:14px;align-items:center;overflow:hidden;border:1px solid #d9e6da;border-radius:16px;background:linear-gradient(105deg,#edf6eb,#f8fbf6);color:#153a2a;padding:13px 15px}
.guide-icon{display:grid;place-items:center;flex:0 0 42px;height:42px;border-radius:12px;background:#dcecdf;color:#1d6348}
.guide-copy{flex:1;min-width:0}.guide-copy strong{font-size:16px}.guide-copy p{margin:2px 0 0;color:#4a6254;font-size:13px}
.guide-button{align-items:center;display:inline-flex;flex:0 0 auto;gap:6px;color:#165b3e;border:1px solid #cbdfcf;background:#fff;padding:7px 10px;min-height:38px;border-radius:9px;font:inherit;font-size:13px;cursor:pointer}
.guide-button:hover{background:#dceee1}.guide-photo{align-self:stretch;position:relative;min-height:52px;margin:-13px -15px -13px 2px;width:min(17vw,205px);overflow:hidden}
.guide-photo img{position:absolute;width:100%;height:100%;object-fit:cover;object-position:center 55%}.guide-photo figcaption{position:absolute;bottom:0;right:0;padding:4px 6px;color:#fff;background:#0d271ce0}
@media(max-width:760px){.guide-photo{display:none}}
@media(max-width:490px){.page-guide{flex-wrap:wrap;gap:9px;padding:10px}.guide-button{margin-left:51px}.guide-copy{flex-basis:calc(100% - 51px)}}
</style>
