<script setup>
defineProps({ photo: { type: Object, required: true } })
</script>

<template>
  <span class="photo-credit">
    <a :href="photo.source" target="_blank" rel="noopener noreferrer" title="Wikimedia Commons 原图">{{ photo.author }}</a>
    <span aria-hidden="true"> · </span>
    <a :href="photo.licenseUrl" target="_blank" rel="noopener noreferrer" title="图片许可，项目图片经过缩放和格式转换">{{ photo.license }}</a>
  </span>
</template>

<style scoped>
.photo-credit{display:inline-flex;flex-wrap:wrap;align-items:center;gap:3px;font-size:11px;line-height:1.3}
.photo-credit a{color:inherit;text-underline-offset:2px;text-decoration:underline}
</style>
