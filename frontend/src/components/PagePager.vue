<script setup>
defineProps({ page: { type: Object, required: true } })
defineEmits(['change'])
</script>
<template><div class="pager"><el-pagination :current-page="page.page" :page-size="page.pageSize" :total="page.total" layout="total, prev, pager, next" @current-change="$emit('change', $event)" /></div></template>
