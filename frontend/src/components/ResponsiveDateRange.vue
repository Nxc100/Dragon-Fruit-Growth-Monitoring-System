<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'

const value = defineModel()
const width = window.matchMedia('(max-width: 680px)')
const singlePanel = ref(width.matches)
function resize(event) { singlePanel.value = event.matches }
onMounted(() => width.addEventListener('change', resize))
onBeforeUnmount(() => width.removeEventListener('change', resize))
</script>

<template>
  <el-date-picker v-model="value" type="daterange" value-format="YYYY-MM-DD" :single-panel="singlePanel" />
</template>
