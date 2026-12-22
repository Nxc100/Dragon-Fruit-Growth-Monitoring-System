<script setup>
import { computed } from 'vue'
import { statuses } from '../plant'
const props = defineProps({ value: String })
const item = computed(() => statuses[props.value] || [props.value || '—', 'info'])
</script>

<template><span class="status-tag" :data-tone="item[1]">{{ item[0] }}</span></template>

<style scoped>
.status-tag { display:inline-flex; align-items:center; gap:5px; padding:3px 8px; border-radius:6px; font-size:12px; font-weight:650; line-height:1.4; color:#4b5563; background:#f1f5f4; white-space:nowrap; }
.status-tag::before { content:''; display:block; flex:none; height:5px; width:5px; border-radius:50%; background:currentColor; opacity:.73; }
[data-tone=success] { color: #176344; background: #eaf6ee; }
[data-tone=primary] { color: #1d4ed8; background: #eff6ff; }
[data-tone=warning] { color: #9a3d08; background: #fff3df; }
[data-tone=danger] { color: #9f2035; background: #fdecef; }
</style>
