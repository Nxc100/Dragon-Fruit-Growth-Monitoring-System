<script setup>
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import PhotoCredit from '../../components/PhotoCredit.vue'
import { photos } from '../../assets/photos/catalog'
import { stages } from '../../plant'

const features = [
  { title: '棚区与露地', detail: '火龙果是攀援植物。连同地块类型观察支柱、枝条分布和生长空间。', photo: photos.orchard },
  { title: '夜间开花', detail: '白色的大花常在夜间开放。开花期可在时间线上对照花蕾和开花记录。', photo: photos.flower },
  { title: '坐果至采收', detail: '从幼果到成熟，果实逐渐膨大、果皮颜色发生变化。采收时间和重量会进入档案。', photo: photos.fruit },
]
const watchFor = {
  SEEDLING: '观察新根和新芽是否出现，并核对最早的环境记录。',
  VEGETATIVE: '观察新枝伸长、茎的颜色和支架上的枝条分布。',
  BUD_DIFFERENTIATION: '观察枝条上的花芽和花蕾，并留意阶段变化日期。',
  FLOWERING: '观察花朵开放情况，结合时间线查看开花进展。',
  FRUIT_SET: '观察花后幼果形成、果实大小以及外观变化。',
  HARVEST: '观察成熟果实的外观，查看批次记录的采收进度。',
}
</script>

<template>
  <RouterLink to="/growth" class="back-link"><ArrowLeft class="ui-icon" aria-hidden="true" />返回公开生长</RouterLink>
  <header class="field-guide-hero"><h1>生长手册</h1><p>从苗期到采收，结合真实照片理解公开档案里的生长阶段。</p></header>
  <div class="field-photos">
    <article v-for="item in features" :key="item.title" class="field-photo">
      <figure><img :src="item.photo.src" :alt="item.photo.alt" loading="lazy" /><figcaption><PhotoCredit :photo="item.photo" /></figcaption></figure>
      <div><h2>{{ item.title }}</h2><p>{{ item.detail }}</p></div>
    </article>
  </div>
  <section class="stage-section" aria-labelledby="guide-stages-title">
    <h2 id="guide-stages-title">六个阶段怎么看</h2>
    <div class="guide-stages">
      <RouterLink v-for="(name, code) in stages" :key="code" class="guide-stage" :to="{ path: '/growth', query: { stageCode: code } }">
        <h3>{{ name }}<ArrowRight class="ui-icon" aria-hidden="true" /></h3><p>{{ watchFor[code] }}</p><span>查找此阶段的批次</span>
      </RouterLink>
    </div>
  </section>
</template>

<style scoped>
.field-guide-hero{margin:12px 0 16px;padding:22px 26px;color:#153e2b;border-radius:17px;background:#e9f3e7}
.field-guide-hero h1,.field-guide-hero p{margin:0}
.field-photos,.guide-stages{display:grid;gap:14px;grid-template-columns:repeat(3,minmax(0,1fr))}
.field-photo,.guide-stage{overflow:hidden;background:#fff;border:1px solid #d7e4d8;border-radius:15px}
.field-photo figure{position:relative;margin:0;aspect-ratio:1.65;overflow:hidden}.field-photo img{width:100%;height:100%;object-fit:cover;object-position:center 52%}
.field-photo figcaption{position:absolute;right:0;bottom:0;padding:5px 8px;background:#102f23eb;color:white}
.field-photo > div,.guide-stage{padding:13px 16px}.field-photo h2,.guide-stage h3{margin:0;font-size:18px}.field-photo p,.guide-stage p{margin:4px 0 0;color:#4f6458}
.stage-section{margin-top:24px}.guide-stage h3{display:flex;align-items:center;justify-content:space-between}.guide-stage span{display:block;margin-top:10px;color:#205f42;font-size:13px;font-weight:650}
.guide-stage:hover{border-color:#71a386;background:#f5faf3}
@media(max-width:720px){.field-photos,.guide-stages{grid-template-columns:repeat(2,minmax(0,1fr))}}
@media(max-width:490px){.field-photos,.guide-stages{grid-template-columns:1fr}}
</style>
