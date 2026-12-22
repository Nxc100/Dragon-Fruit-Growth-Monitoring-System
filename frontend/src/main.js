import { createApp } from 'vue'
import { createPinia } from 'pinia'
import {
  ElAlert, ElAvatar, ElButton, ElCheckbox, ElDatePicker, ElDialog, ElEmpty, ElForm, ElFormItem,
  ElInput, ElLoading, ElOption, ElPagination, ElRadio, ElRadioButton, ElRadioGroup, ElSelect, ElSpace,
  ElTable, ElTableColumn, ElTag, ElTimeline, ElTimelineItem, ElConfigProvider,
} from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './styles/variables.css'
import App from './App.vue'
import { makeRouter } from './router'
import { h } from 'vue'

const pinia = createPinia()
const app = createApp({ render: () => h(ElConfigProvider, { locale: zhCn }, () => h(App)) })
const components=[ElAlert, ElAvatar, ElButton, ElCheckbox, ElDatePicker, ElDialog, ElEmpty, ElForm, ElFormItem,
  ElInput, ElOption, ElPagination, ElRadio, ElRadioButton, ElRadioGroup, ElSelect, ElSpace, ElTable, ElTableColumn, ElTag, ElTimeline, ElTimelineItem]
for (const component of components) app.component(component.name, component)
app.use(ElLoading).use(pinia).use(makeRouter(pinia)).mount('#app')
