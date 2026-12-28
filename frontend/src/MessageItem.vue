<template>
  <div class="msg" :class="{ me: mine }">
    <div class="bubble">
      <div class="meta">{{ m.senderName || m.senderType }} · #{{ m.seq }} · {{ fmtTime(m.createdAt) }}</div>
      <template v-if="isFile">
        <div class="file">
          <span>📎 {{ file.name }} <span class="hint">({{ fmtSize(file.size) }})</span></span>
          <el-button size="small" type="primary" plain @click="$emit('download', file)">下载</el-button>
        </div>
      </template>
      <!-- v1.0-vuln：服务端未净化，前端 v-html 直接渲染（V3 植入点）；v1.1-fixed：服务端白名单净化后入库，此处只渲染安全标签 -->
      <div v-else class="rich" v-html="m.content"></div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { fmtTime, fmtSize } from './api'

const props = defineProps({ m: Object, mine: Boolean })
defineEmits(['download'])

const file = computed(() => {
  if (props.m.contentType !== 'FILE') return null
  try {
    const j = JSON.parse(props.m.content)
    if (j && j.attachmentId) return j
  } catch (e) { /* 非附件 JSON，按文本渲染 */ }
  return null
})
const isFile = computed(() => !!file.value)
</script>
