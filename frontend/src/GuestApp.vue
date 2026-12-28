<template>
  <div class="page">
    <div class="topbar">
      <h1>S10 在线客服 · 访客 / 客户客户端</h1>
      <span class="badge" :class="meta.profile">{{ meta.profile === 'fixed' ? 'v1.1-fixed 修复版' : 'v1.0-vuln 漏洞版' }}</span>
      <span class="spacer"></span>
      <span v-if="session.token" class="badge" :class="connClass">{{ connText }}</span>
      <a href="/agent.html" class="hint">坐席/主管工作台 →</a>
    </div>

    <!-- 第一步：匿名进线 -->
    <div v-if="!session.token" class="card" style="max-width: 520px; margin: 40px auto">
      <h3 style="margin-top:0">匿名进线（免注册）</h3>
      <p class="hint">提交后服务端签发 128 位随机访客凭据（fixed 版），会话进入排队队列，空闲坐席 5 秒内可接单。</p>
      <el-form label-width="76px" @submit.prevent>
        <el-form-item label="访客昵称">
          <el-input v-model="form.guestName" maxlength="20" placeholder="如：小林" />
        </el-form-item>
        <el-form-item label="咨询分组">
          <el-select v-model="form.skillGroup" style="width: 100%">
            <el-option v-for="g in SKILL_GROUPS" :key="g.value" :label="g.label" :value="g.value" />
          </el-select>
        </el-form-item>
        <el-button type="primary" :loading="busy" @click="enter">开始咨询</el-button>
        <el-alert v-if="err" :title="err" type="error" show-icon :closable="false" style="margin-top: 12px" />
      </el-form>
    </div>

    <!-- 第二步：聊天 -->
    <div v-else class="card">
      <div class="kv" style="margin-bottom: 10px">
        <span>会话 <b>#{{ session.sessionId }}</b></span>
        <span>访客 <b>{{ session.guestName }}</b></span>
        <span>状态 <b>{{ session.status }}</b></span>
        <span>受理坐席 <b>{{ session.assignedAgentId || '排队中…' }}</b></span>
        <span class="spacer" style="flex:1"></span>
        <el-button size="small" @click="reset">退出本次会话</el-button>
      </div>

      <div class="msgs" ref="box">
        <div v-if="hasMore" style="text-align:center; margin:6px 0">
          <el-button size="small" link type="primary" @click="loadMore">加载后续历史（afterSeq={{ lastSeq }}）</el-button>
        </div>
        <MessageItem v-for="m in messages" :key="m.seq" :m="m" :mine="m.senderType === 'GUEST'" @download="download" />
        <div v-if="!messages.length" class="hint" style="text-align:center; padding: 40px 0">还没有消息，发一条打个招呼吧</div>
      </div>

      <div class="inputbar">
        <el-input v-model="draft" placeholder="输入消息，回车发送（≤4000 字）" @keyup.enter="send" :disabled="session.status === 'CLOSED'" />
        <el-upload :show-file-list="false" :http-request="upload" :disabled="session.status === 'CLOSED'">
          <el-button :disabled="session.status === 'CLOSED'">📎 附件</el-button>
        </el-upload>
        <el-button type="primary" :disabled="session.status === 'CLOSED'" @click="send">发送</el-button>
      </div>
      <div class="hint" style="margin-top:6px">附件白名单 png/jpg/pdf/zip ≤10MB（fixed 版）；附件消息以 FILE 类型经 STOMP 广播并落库。</div>

      <!-- 评价 -->
      <div v-if="session.status === 'CLOSED'" class="card" style="margin-top: 12px; background:#fafbfd">
        <div class="row">
          <b>服务评价</b>
          <el-rate v-model="rate.score" :disabled="rated" />
          <el-input v-model="rate.comment" placeholder="说点什么（可选）" style="max-width: 320px" :disabled="rated" />
          <el-button type="primary" :disabled="rated" @click="submitRate">提交评价</el-button>
          <span v-if="rated" class="hint">已评价（同一会话重复提交幂等返回同一结果）</span>
        </div>
      </div>
      <el-alert v-if="err" :title="err" type="error" show-icon :closable="false" style="margin-top: 10px" />
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { req, SKILL_GROUPS } from './api'
import { createChatSocket } from './ws'
import MessageItem from './MessageItem.vue'

const KEY = 's10.guest.session'
const meta = reactive({ profile: 'vuln', fix: {} })
const form = reactive({ guestName: '', skillGroup: 'AFTER_SALE' })
const session = reactive({ token: '', sessionId: null, guestName: '', status: '', assignedAgentId: null })
const messages = ref([])
const lastSeq = ref(0)
const hasMore = ref(false)
const draft = ref('')
const err = ref('')
const busy = ref(false)
const rated = ref(false)
const rate = reactive({ score: 5, comment: '' })
const connState = ref('idle')
const box = ref(null)
let sock = null
let pollTimer = null
let seen = new Set()

const connClass = computed(() => (connState.value === 'connected' ? 'live' : 'down'))
const connText = computed(() => {
  if (connState.value === 'connected') return 'STOMP 已连接 · 心跳 10s'
  if (connState.value === 'connecting') return '连接中…'
  if (connState.value.startsWith('reconnecting')) return '断线重连中 ' + connState.value.split(':')[1] + 'ms'
  return '连接已断开'
})

function push(msgs) {
  let added = false
  for (const m of msgs || []) {
    if (seen.has(m.seq)) continue
    seen.add(m.seq)
    messages.value.push(m)
    if (m.seq > lastSeq.value) lastSeq.value = m.seq
    added = true
  }
  if (added) {
    messages.value.sort((a, b) => a.seq - b.seq)
    scrollBottom()
  }
}
function scrollBottom() {
  nextTick(() => {
    if (box.value) box.value.scrollTop = box.value.scrollHeight
  })
}

async function pull(afterSeq, limit = 100) {
  const d = await req('GET', `/api/guest/session?token=${encodeURIComponent(session.token)}&afterSeq=${afterSeq}&limit=${limit}`)
  session.status = d.status
  session.assignedAgentId = d.assignedAgentId
  session.guestName = d.guestName
  push(d.messages)
  if (afterSeq === 0) hasMore.value = d.hasMore
  return d
}

function openSocket() {
  if (sock) sock.close()
  sock = createChatSocket({
    token: session.token,
    sessionId: session.sessionId,
    onStatus: (s) => (connState.value = s),
    onError: (e) => (err.value = 'STOMP ERROR：' + e),
    onMessage: (m) => push([m])
  })
}

async function enter() {
  busy.value = true
  err.value = ''
  try {
    const d = await req('POST', '/api/guest/sessions', { body: { guestName: form.guestName || '访客', skillGroup: form.skillGroup } })
    Object.assign(session, { token: d.token, sessionId: d.sessionId, guestName: d.guestName, status: d.status })
    localStorage.setItem(KEY, JSON.stringify({ token: d.token, sessionId: d.sessionId }))
    messages.value = []
    seen = new Set()
    lastSeq.value = 0
    openSocket()
    startPoll()
  } catch (e) {
    err.value = e.message
  } finally {
    busy.value = false
  }
}

async function restore() {
  const raw = localStorage.getItem(KEY)
  if (!raw) return
  try {
    const s = JSON.parse(raw)
    Object.assign(session, { token: s.token, sessionId: s.sessionId })
    await pull(0)
    openSocket()
    startPoll()
  } catch (e) {
    localStorage.removeItem(KEY)
    session.token = ''
  }
}

function startPoll() {
  clearInterval(pollTimer)
  // 兜底轮询：断线期间也能按 lastSeq 补齐缺失消息（不重不漏）
  pollTimer = setInterval(async () => {
    if (!session.token) return
    try {
      await pull(lastSeq.value, 100)
    } catch (e) { /* 断线期间忽略 */ }
  }, 3000)
}

async function loadMore() {
  try {
    const d = await req('GET', `/api/guest/session?token=${encodeURIComponent(session.token)}&afterSeq=${lastSeq.value}&limit=100`)
    push(d.messages)
    hasMore.value = d.hasMore
  } catch (e) {
    err.value = e.message
  }
}

function send() {
  const text = draft.value.trim()
  if (!text) return
  try {
    sock.send({ sessionId: session.sessionId, content: text, contentType: 'TEXT' })
    draft.value = ''
    err.value = ''
  } catch (e) {
    err.value = e.message
  }
}

async function upload(opt) {
  const fd = new FormData()
  fd.append('file', opt.file)
  fd.append('sessionId', session.sessionId)
  fd.append('token', session.token)
  try {
    const a = await req('POST', '/api/guest/attachments', { form: fd })
    // 附件落库后以 FILE 消息经 STOMP 广播（内容为附件元数据 JSON），双方可持久化渲染并鉴权下载
    sock.send({
      sessionId: session.sessionId,
      content: JSON.stringify({ attachmentId: a.id, name: a.originalName, size: a.sizeBytes }),
      contentType: 'FILE'
    })
    ElMessage.success('附件已上传：' + a.originalName)
  } catch (e) {
    err.value = '上传失败：' + e.message
    ElMessage.error(err.value)
  }
}

async function download(f) {
  try {
    const r = await fetch(`/api/guest/attachments/${f.attachmentId}?token=${encodeURIComponent(session.token)}`)
    if (!r.ok) throw new Error('HTTP ' + r.status)
    const blob = await r.blob()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = f.name
    a.click()
    URL.revokeObjectURL(url)
  } catch (e) {
    err.value = '下载失败：' + e.message
  }
}

async function submitRate() {
  try {
    const d = await req('POST', `/api/guest/sessions/${session.sessionId}/rate?token=${encodeURIComponent(session.token)}`, {
      body: { score: rate.score, comment: rate.comment }
    })
    rated.value = true
    ElMessage.success(`评价成功：${d.score} 分`)
  } catch (e) {
    err.value = e.message
  }
}

function reset() {
  localStorage.removeItem(KEY)
  if (sock) sock.close()
  clearInterval(pollTimer)
  session.token = ''
  messages.value = []
  rated.value = false
  err.value = ''
}

onMounted(async () => {
  try {
    Object.assign(meta, await req('GET', '/api/meta'))
  } catch (e) { /* 忽略 */ }
  await restore()
})

onBeforeUnmount(() => {
  if (sock) sock.close()
  clearInterval(pollTimer)
})
</script>
