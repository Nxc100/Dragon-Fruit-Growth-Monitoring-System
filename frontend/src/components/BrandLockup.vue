<script setup>
defineProps({ compact: Boolean })
</script>

<template>
  <span class="brand" :class="{ 'brand-compact': compact }">
    <span class="brand-mark" aria-hidden="true"><i /><i /></span>
    <span class="brand-name">火龙果生长监测</span>
  </span>
</template>
