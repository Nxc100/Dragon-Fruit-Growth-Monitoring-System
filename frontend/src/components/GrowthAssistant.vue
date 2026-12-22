<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { ArrowRight, Close, Position } from '@element-plus/icons-vue'
import { useRoute } from 'vue-router'
import { sendAssistantStream } from '../api/client'
import { useCommand } from '../api/queries'

const props = defineProps({ role: { type: String, required: true } })
const route = useRoute()
const command = useCommand(sendAssistantStream)
const open = ref(false)
const busy = ref(false)
const draft = ref('')
const history = ref([])
const input = ref(null)
const launcher = ref(null)
const scroll = ref(null)
const failure = ref('')
const pending = ref(null)
const completed = ref('')
const defaultSize = { width: 434, height: 603 }
const sizeKey = 'dfg.assistant-size'
const size = ref(readSize())
const resizing = ref(false)
const panel = ref(null)
const sizeStyle = computed(() => ({ '--chat-width': size.value.width + 'px', '--chat-height': size.value.height + 'px' }))
let drag = null
let currentRequest = null
let typing = null
const prompts = computed(() => ({
  ADMIN: ['生成监测简报', '查看待办预警', '查询品种', '新增品种 '],
  TECHNICIAN: ['查看待办预警', '生成监测简报', '查询农事记录', `登记巡查 批次 ${route.query.batchId || ''}：`],
  USER: ['查询公开批次', '查看我的收藏', `收藏批次 ${route.path.startsWith('/growth/') && /^[1-9]\d*$/.test(route.params.id || '') ? route.params.id : ''}`],
}[props.role] || []))
const roleHint = computed(() => ({
  ADMIN: '查询全园预警，生成监测简报，或管理品种。',
  TECHNICIAN: '查看负责地块的预警，登记巡查，或解读观测。',
  USER: '查找公开批次，整理收藏和个人观察备注。',
}[props.role]))

async function show(text) {
  open.value = true
  if (text) draft.value = text
  await nextTick()
  input.value?.focus()
  followConversation()
}
function close(restoreFocus = true) {
  open.value = false
  if (restoreFocus) nextTick(() => launcher.value?.focus())
}
function followConversation() {
  nextTick(() => { if (scroll.value) scroll.value.scrollTop = scroll.value.scrollHeight })
}
function openFromPage(event) { show(event.detail?.prompt) }
onMounted(() => window.addEventListener('dfg:assistant-open', openFromPage))
onUnmounted(() => {
  window.removeEventListener('dfg:assistant-open', openFromPage)
  currentRequest?.abort()
  typing?.finish()
})

function readSize() {
  try {
    const saved = JSON.parse(localStorage.getItem(sizeKey))
    if (Number.isFinite(saved?.width) && Number.isFinite(saved?.height) && saved.width >= 280 && saved.height >= 300) return saved
  } catch { /* Browser storage can be disabled. */ }
  return { ...defaultSize }
}
function rememberSize() {
  try { localStorage.setItem(sizeKey, JSON.stringify(size.value)) } catch { /* The current size still applies. */ }
}
function fit(width, height) {
  const right = Math.min(36, Math.max(12, window.innerWidth * .025))
  const maxWidth = window.innerWidth - right - 12
  const maxHeight = window.innerHeight - 102
  return {
    width: Math.round(Math.min(Math.max(280, width), Math.max(280, maxWidth))),
    height: Math.round(Math.min(Math.max(300, height), Math.max(300, maxHeight))),
  }
}
function startResize(event) {
  if (event.button !== 0 || drag) return
  const { width, height } = panel.value.getBoundingClientRect()
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY, width, height }
  event.currentTarget.setPointerCapture(event.pointerId)
  resizing.value = true
}
function resize(event) {
  if (drag?.id !== event.pointerId) return
  size.value = fit(drag.width + drag.x - event.clientX, drag.height + drag.y - event.clientY)
}
function endResize(event) {
  if (drag?.id !== event.pointerId) return
  drag = null
  resizing.value = false
  rememberSize()
}
function resetSize() {
  size.value = { ...defaultSize }
  rememberSize()
}
function resizeWithKeys(event) {
  const delta = { ArrowLeft: [24, 0], ArrowRight: [-24, 0], ArrowUp: [0, 24], ArrowDown: [0, -24] }[event.key]
  if (event.key !== 'Home' && !delta) return
  event.preventDefault()
  if (event.key === 'Home') return resetSize()
  const { width, height } = panel.value.getBoundingClientRect()
  size.value = fit(width + delta[0], height + delta[1])
  rememberSize()
}

function typeReply(index) {
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  const queued = []
  let timer
  let resolveIdle
  function tick() {
    const count = reducedMotion ? queued.length : Math.max(1, Math.ceil(queued.length / 28))
    const entry = history.value[index]
    if (entry && queued.length) {
      const pinned = !scroll.value || scroll.value.scrollHeight - scroll.value.scrollTop - scroll.value.clientHeight < 40
      entry.text += queued.splice(0, count).join('')
      if (pinned) followConversation()
    }
    if (!queued.length) {
      clearInterval(timer)
      timer = null
      resolveIdle?.()
      resolveIdle = null
    }
  }
  return {
    push(text) {
      queued.push(...text)
      if (reducedMotion) tick()
      else if (!timer) {
        tick()
        if (queued.length) timer = setInterval(tick, 24)
      }
    },
    drain() { return queued.length ? new Promise(resolve => { resolveIdle = resolve }) : Promise.resolve() },
    finish() {
      queued.length = 0
      tick()
    },
  }
}

function submitOnEnter(event) {
  if (event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  send(draft.value)
}

async function send(text, approval) {
  text = text.trim()
  if (!text || busy.value) return
  const context = history.value.flatMap((entry, index, entries) => {
    const previous = entries[index - 1]
    return entry.status === 'CHAT' && previous?.author === 'user'
      ? [{ question: previous.text, reply: entry.text.slice(0, 1500) }]
      : []
  }).slice(-4)
  busy.value = true
  failure.value = ''
  completed.value = ''
  if (!approval) {
    history.value.push({ author: 'user', text })
    draft.value = ''
    pending.value = null
  }
  const index = history.value.length
  history.value.push({ author: 'assistant', text: '', streaming: true })
  const writer = typeReply(index)
  typing = writer
  const request = new AbortController()
  currentRequest = request
  followConversation()
  try {
    const result = await command('POST', '/assistant/messages/stream', { text, expectedVersion: approval?.version, history: context },
      { signal: request.signal, onDelta: writer.push })
    if (result.change) window.dispatchEvent(new CustomEvent('dfg:assistant-change', { detail: result.change }))
    await writer.drain()
    if (request.signal.aborted) return
    history.value[index] = { author: 'assistant', ...result }
    completed.value = result.text
    pending.value = result.status === 'CONFIRM' ? { text, version: result.expectedVersion } : null
  } catch (error) {
    writer.finish()
    if (request.signal.aborted) return
    if (history.value[index].text) history.value[index].streaming = false
    else history.value.splice(index, 1)
    failure.value = error.message
    if (!approval) draft.value = text
    else if (error.status && error.status < 500) pending.value = null
  } finally {
    busy.value = false
    typing = null
    currentRequest = null
    followConversation()
  }
}
</script>

<template>
  <Teleport to="body">
    <button ref="launcher" class="assistant-launcher" type="button" aria-controls="growth-assistant"
      :aria-expanded="open" :aria-label="open ? '收起 AI 助手' : '打开 AI 助手'" @click="open ? close() : show()">
      <span class="pitaya-fruit" aria-hidden="true"><i/><i/><i/><b>{{ open ? '×' : 'AI' }}</b></span>
      <span class="launcher-caption">{{ open ? '收起助手' : 'AI 助手' }}</span>
    </button>
    <section v-if="open" id="growth-assistant" ref="panel" class="assistant-panel" :class="{ 'is-resizing': resizing }"
      :style="sizeStyle" aria-labelledby="growth-assistant-title" @keydown.esc.stop="close()">
      <header class="assistant-header">
        <button class="assistant-resize" type="button" aria-label="调整窗口大小，方向键调节，Home 恢复默认"
          title="向左上拖动调整大小，双击恢复默认"
          @pointerdown="startResize" @pointermove="resize" @pointerup="endResize" @pointercancel="endResize"
          @lostpointercapture="endResize" @dblclick="resetSize" @keydown="resizeWithKeys"><span aria-hidden="true"></span></button>
        <span class="pitaya-fruit assistant-mark" aria-hidden="true"><i/><i/><i/><b>AI</b></span>
        <div><h2 id="growth-assistant-title">火龙果 AI 助手</h2><p>{{ busy ? '正在生成回复' : '对话、监测查询与业务操作' }}</p></div>
        <button type="button" aria-label="关闭 AI 助手" class="assistant-close" @click="close()"><Close class="ui-icon" aria-hidden="true" /></button>
      </header>
      <p class="assistant-sr-status" role="status">{{ busy ? '助手正在处理' : completed }}</p>
      <div ref="scroll" class="assistant-history" role="log" aria-live="off">
        <div class="assistant-message assistant-reply">
          <strong>今天想处理什么？</strong><p>{{ roleHint }}</p>
        </div>
        <div v-for="(entry, index) in history" :key="index" class="assistant-message"
          :class="entry.author === 'user' ? 'assistant-question' : 'assistant-reply'">
          <p :class="{ 'assistant-typing': entry.streaming }">{{ entry.text || (entry.streaming ? '正在整理回复' : '') }}</p>
          <RouterLink v-for="(item, itemIndex) in entry.items" :key="itemIndex" :to="item.path" class="assistant-result" @click="close(false)">
            <span><strong>{{ item.title }}</strong><small v-if="item.detail">{{ item.detail }}</small></span>
            <ArrowRight class="ui-icon" aria-hidden="true" />
          </RouterLink>
          <button v-if="entry.suggestion" class="assistant-chip" type="button" @click="show(entry.suggestion)">使用指令：{{ entry.suggestion }}</button>
        </div>
        <p v-if="failure" class="assistant-error" role="alert">{{ failure }}</p>
        <div v-if="pending" class="assistant-confirm">
          <button class="assistant-submit" type="button" :disabled="busy" @click="send(pending.text, pending)">确认执行</button>
          <button class="assistant-chip" type="button" :disabled="busy" @click="pending = null">取消</button>
        </div>
      </div>
      <div class="assistant-prompts" aria-label="指令示例">
        <button v-for="prompt in prompts" :key="prompt" type="button" class="assistant-chip" :disabled="busy" @click="show(prompt)">{{ prompt }}</button>
      </div>
      <form class="assistant-form" @submit.prevent="send(draft)">
        <textarea ref="input" v-model="draft" rows="2" maxlength="1050" aria-label="输入消息"
          placeholder="输入问题或指令，回车发送…" @keydown.enter.exact="submitOnEnter" />
        <button class="assistant-submit" type="submit" :disabled="busy || !draft.trim()" aria-label="发送消息"><Position class="ui-icon" aria-hidden="true" /></button>
      </form>
    </section>
  </Teleport>
</template>

<style scoped>
.assistant-launcher,.assistant-submit{border:0;color:#fff;cursor:pointer;font-weight:700}
.assistant-launcher{position:fixed;z-index:42;right:clamp(12px,2.5vw,36px);bottom:max(14px,env(safe-area-inset-bottom));display:flex;align-items:center;gap:8px;min-height:55px;padding:3px 14px 3px 5px;background:#84234d;border-radius:30px 24px 24px 30px;box-shadow:0 8px 24px #7a23514d}
.assistant-launcher:hover{background:#6e1b3e}
.pitaya-fruit{position:relative;isolation:isolate;display:grid;place-items:center;width:46px;height:47px;border-radius:53% 49% 49% 55% / 50% 56% 48% 55%;background:radial-gradient(ellipse at 29% 23%,#f696aa 0%,#ed6a91 15%,#cd3e70 52%,#912452 100%);box-shadow:inset 0 0 0 1px #faafbf,0 3px 6px #4a153b55;flex:0 0 auto}
.pitaya-fruit i{position:absolute;width:12px;height:19px;border-radius:100% 0 100% 16%;background:linear-gradient(140deg,#a9d086,#477550 72%,#e28289);transform:rotate(18deg);left:20px;top:-6px}
.pitaya-fruit i:nth-child(2){left:-2px;top:14px;transform:rotate(-61deg)}
.pitaya-fruit i:nth-child(3){left:auto;right:-2px;top:18px;transform:rotate(46deg)}
.pitaya-fruit b{z-index:1;color:#fff6ed;text-shadow:0 1px 3px #530c32;font-size:16px;font-weight:800}
.assistant-submit{background:#8d2852}.assistant-submit:hover{background:#712141}
.assistant-panel{--chat-right:clamp(12px,2.5vw,36px);position:fixed;z-index:41;right:var(--chat-right);bottom:max(83px,calc(env(safe-area-inset-bottom) + 68px));width:min(var(--chat-width),calc(100vw - var(--chat-right) - 12px));height:min(var(--chat-height),calc(100dvh - 101px));display:grid;grid-template-rows:auto minmax(0,1fr) auto auto;overflow:hidden;border:2px solid #b84b77;border-radius:29px 38px 38px 34px;background:#fffdf8;box-shadow:0 18px 65px #57233845;color:#172b22}
.assistant-panel.is-resizing{user-select:none}.assistant-panel.is-resizing .assistant-form textarea{pointer-events:none}
.assistant-header{position:relative;display:flex;align-items:center;gap:11px;min-height:68px;padding:11px 11px 10px 36px;background:linear-gradient(115deg,#78244d,#9b2e59 76%,#833351);color:#fff7f2}
.assistant-header h2{margin:0;font-size:18px}.assistant-header p{margin:2px 0 0;color:#ffe1e9;font-size:12px}
.assistant-mark{width:38px;height:40px}.assistant-mark i:nth-child(3){top:14px}
.assistant-resize{position:absolute;top:3px;left:3px;width:33px;height:40px;color:white;border:0;border-radius:12px;background:transparent;cursor:nwse-resize;touch-action:none;display:grid;place-items:center}
.assistant-resize span{display:block;width:13px;height:13px;border-top:2px solid currentColor;border-left:2px solid currentColor;border-radius:2px}
.assistant-resize span::after{content:'';display:block;width:8px;border-top:2px solid currentColor;transform:translate(1px,5px) rotate(45deg)}
.assistant-resize:hover,.assistant-close:hover{background:#ffffff22}
.assistant-sr-status{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap;margin:0}
.assistant-close{margin-left:auto;background:transparent;color:inherit;border:0;display:grid;place-items:center;width:44px;height:44px;border-radius:12px;cursor:pointer}
.assistant-history{display:flex;flex-direction:column;gap:10px;overflow:auto;overscroll-behavior:contain;padding:13px;background:#fcf4f4}
.assistant-message{max-width:94%;width:fit-content;min-width:0;border-radius:14px;padding:10px 12px;overflow-wrap:anywhere;font-size:14px}
.assistant-message p{margin:0;white-space:pre-wrap}.assistant-message > strong + p{margin-top:3px}
.assistant-reply{align-self:flex-start;background:#fffdfa;border:1px solid #eedce5;color:#392b35}.assistant-question{align-self:flex-end;background:#f4dce7;color:#55263e}
.assistant-typing::after{content:'';display:inline-block;width:2px;height:1em;margin-left:3px;background:#992553;vertical-align:-.15em;animation:typing-caret .8s steps(2,start) infinite}
@keyframes typing-caret{to{visibility:hidden}}
@media(prefers-reduced-motion:reduce){.assistant-typing::after{animation:none}}
.assistant-result{display:flex;justify-content:space-between;align-items:center;gap:8px;padding:7px 0;margin-top:5px;border-top:1px solid #dceade;color:#176344;font-size:13px}
.assistant-result small{display:block;color:#4f6559;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
.assistant-result svg{flex-shrink:0}.assistant-confirm{display:flex;gap:8px}
.assistant-error,.assistant-status{margin:0;padding:6px 8px;color:#51675a;font-size:13px}.assistant-error{color:#92293d}
.assistant-prompts{display:flex;gap:6px;padding:8px 10px 3px;overflow:auto;scrollbar-width:thin}
.assistant-chip{color:#245e43;background:#eef7ef;border:1px solid #d4e7d8;border-radius:12px;padding:6px 9px;min-height:36px;cursor:pointer;font-size:12px}
.assistant-chip:hover{background:#dceee0}.assistant-prompts .assistant-chip{flex:0 0 auto}
.assistant-form{display:flex;align-items:end;gap:8px;padding:8px 10px 11px}
.assistant-form textarea{width:100%;min-width:0;resize:none;padding:9px 11px;border:1px solid #b7cdbd;border-radius:12px;color:#172b22;font:inherit}
.assistant-submit{display:grid;place-items:center;min-width:44px;min-height:44px;padding:0 10px;border-radius:12px}.assistant-submit:disabled,.assistant-chip:disabled{opacity:.55;cursor:default}
@media(max-width:520px){.assistant-launcher{padding-right:9px}.launcher-caption{font-size:12px}.assistant-header h2{font-size:16px}}
</style>
