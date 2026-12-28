<template>
  <div class="page">
    <div class="topbar">
      <h1>S10 在线客服 · 坐席 / 主管工作台</h1>
      <span class="badge" :class="meta.profile">{{ meta.profile === 'fixed' ? 'v1.1-fixed 修复版' : 'v1.0-vuln 漏洞版' }}</span>
      <span class="spacer"></span>
      <template v-if="user">
        <span class="badge">{{ user.displayName }}（{{ user.username }} · {{ (user.roles || []).join(',') }}）</span>
        <a href="/index.html" class="hint">访客/客户端 →</a>
        <el-button size="small" @click="logout">退出</el-button>
      </template>
    </div>

    <!-- 登录 -->
    <div v-if="!token" class="card login-box">
      <h3 style="margin-top:0">员工登录</h3>
      <p class="hint">61 个官方种子账号口令统一为 Test@123（admin1 为 Admin@123）。坐席：agent01~agent18；主管：sup1 / sup2。</p>
      <el-form label-width="64px" @submit.prevent>
        <el-form-item label="账号"><el-input v-model="loginForm.username" placeholder="agent01" @keyup.enter="doLogin" /></el-form-item>
        <el-form-item label="口令"><el-input v-model="loginForm.password" type="password" show-password placeholder="Test@123" @keyup.enter="doLogin" /></el-form-item>
        <el-button type="primary" :loading="busy" @click="doLogin">登录</el-button>
        <el-alert v-if="err" :title="err" type="error" show-icon :closable="false" style="margin-top: 12px" />
      </el-form>
    </div>

    <template v-else>
      <el-tabs v-model="tab" @tab-change="onTab">
        <el-tab-pane label="待接入队列" name="queue">
          <div class="card">
            <div class="row" style="margin-bottom: 8px">
              <b>排队中</b><span class="hint">{{ queue.length }} 个会话（每 2 秒刷新）</span>
              <span class="spacer" style="flex:1"></span>
              <el-button size="small" @click="loadQueue">刷新</el-button>
            </div>
            <el-table :data="queue" size="small" empty-text="当前没有排队会话">
              <el-table-column prop="id" label="会话" width="90" />
              <el-table-column label="发起人" width="120"><template #default="{ row }">{{ row.guestName || ('客户#' + row.customerId) }}</template></el-table-column>
              <el-table-column prop="skillGroup" label="技能组" width="130" />
              <el-table-column prop="status" label="状态" width="100" />
              <el-table-column prop="createdAt" label="进线时间" />
              <el-table-column width="110"><template #default="{ row }">
                <el-button size="small" type="primary" @click="claim(row)">接单</el-button>
              </template></el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <el-tab-pane label="我的会话" name="sessions">
          <div class="two-col">
            <div class="card">
              <div class="row" style="margin-bottom: 8px"><b>会话列表</b><span class="spacer" style="flex:1"></span><el-button size="small" @click="loadSessions">刷新</el-button></div>
              <div v-for="s in sessions" :key="s.id" class="sess-item" :class="{ active: current && current.id === s.id }" @click="openSession(s)">
                <div class="t">#{{ s.id }} · {{ s.guestName || ('客户#' + s.customerId) }}</div>
                <div class="s">{{ s.skillGroup }} · {{ s.status }} · {{ s.assignedAgentId ? ('坐席#' + s.assignedAgentId) : '未分配' }}</div>
              </div>
              <div v-if="!sessions.length" class="hint">暂无会话</div>
            </div>

            <div class="card">
              <template v-if="current">
                <div class="kv" style="margin-bottom:8px">
                  <span>会话 <b>#{{ current.id }}</b></span>
                  <span>状态 <b>{{ current.status }}</b></span>
                  <span>技能组 <b>{{ current.skillGroup }}</b></span>
                  <span v-if="connState" class="badge" :class="connState === 'connected' ? 'live' : 'down'">{{ connState === 'connected' ? 'STOMP 已连接' : connState }}</span>
                  <span class="spacer" style="flex:1"></span>
                  <el-button size="small" @click="toTicket" :disabled="current.status === 'CLOSED'">转工单</el-button>
                  <el-button size="small" type="danger" plain @click="closeSession" :disabled="current.status === 'CLOSED'">关闭会话</el-button>
                </div>
                <div class="msgs" ref="box">
                  <MessageItem v-for="m in messages" :key="m.seq" :m="m" :mine="m.senderId === user.id && m.senderType === 'AGENT'" @download="download" />
                  <div v-if="!messages.length" class="hint" style="text-align:center; padding: 40px 0">暂无消息</div>
                </div>
                <div class="inputbar">
                  <el-input v-model="draft" placeholder="回复客户，回车发送" :disabled="current.status === 'CLOSED'" @keyup.enter="send" />
                  <el-upload :show-file-list="false" :http-request="upload" :disabled="current.status === 'CLOSED'">
                    <el-button :disabled="current.status === 'CLOSED'">📎 附件</el-button>
                  </el-upload>
                  <el-button type="primary" :disabled="current.status === 'CLOSED'" @click="send">发送</el-button>
                </div>
                <div class="hint" style="margin-top:6px">历史分页游标 afterSeq={{ lastSeq }} · hasMore={{ hasMore }} · 会话内 seq 由服务端单调生成，时间取服务端时间。</div>
              </template>
              <div v-else class="hint" style="padding: 30px 0; text-align:center">从左侧选择一个会话查看消息</div>
            </div>
          </div>
        </el-tab-pane>

        <el-tab-pane v-if="canAudit" label="审计日志" name="audit">
          <div class="card">
            <div class="row" style="margin-bottom: 10px">
              <el-select v-model="auditAction" clearable placeholder="全部动作" style="width: 220px" @change="loadAudit">
                <el-option v-for="a in auditActions" :key="a" :label="a" :value="a" />
              </el-select>
              <el-input v-model="auditTrace" placeholder="按 traceId 串联" clearable style="width: 240px" @keyup.enter="loadAudit" />
              <el-button type="primary" @click="loadAudit">查询</el-button>
              <span class="spacer" style="flex:1"></span>
              <span class="hint">审计不落消息正文 / 口令 / token 明文（S3）</span>
            </div>
            <div class="row" style="margin-bottom: 10px; flex-wrap: wrap; gap: 6px">
              <el-tag v-for="s in auditSummary" :key="s.action" size="small" effect="plain">{{ s.action }}：{{ s.cnt }}</el-tag>
            </div>
            <el-table :data="auditRows" size="small" max-height="420">
              <el-table-column prop="id" label="#" width="60" />
              <el-table-column prop="traceId" label="traceId" width="150" />
              <el-table-column prop="channel" label="通道" width="70" />
              <el-table-column prop="actor" label="主体" width="110" />
              <el-table-column prop="action" label="动作" width="150" />
              <el-table-column prop="result" label="结果" width="70" />
              <el-table-column prop="path" label="路径" min-width="180" show-overflow-tooltip />
              <el-table-column prop="detail" label="详情" min-width="200" show-overflow-tooltip />
            </el-table>
          </div>
        </el-tab-pane>
      </el-tabs>
      <el-alert v-if="err" :title="err" type="error" show-icon :closable="false" style="margin-top: 10px" />
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { req } from './api'
import { createChatSocket } from './ws'
import MessageItem from './MessageItem.vue'

const AUTH = 's10.agent.auth'
const meta = reactive({ profile: 'vuln', fix: {} })
const loginForm = reactive({ username: '', password: '' })
const token = ref('')
const user = ref(null)
const busy = ref(false)
const err = ref('')
const tab = ref('queue')

const queue = ref([])
const sessions = ref([])
const current = ref(null)
const messages = ref([])
const lastSeq = ref(0)
const hasMore = ref(false)
const draft = ref('')
const connState = ref('')
const box = ref(null)
let sock = null
let seen = new Set()
let queueTimer = null

const auditRows = ref([])
const auditSummary = ref([])
const auditAction = ref('')
const auditTrace = ref('')
const auditActions = ['LOGIN', 'GUEST_SESSION_CREATE', 'GUEST_TOKEN', 'ATTACH_UPLOAD', 'ATTACH_DOWNLOAD', 'AUTH_FAIL', 'CHAT_SEND', 'SESSION_CLAIM', 'SESSION_CLOSE', 'SESSION_TO_TICKET', 'TICKET_TRANSITION', 'SATISFACTION_SUBMIT']

const canAudit = computed(() => {
  const r = (user.value && user.value.roles) || []
  return r.includes('SUPERVISOR') || r.includes('ADMIN')
})
const canClaim = computed(() => {
  const r = (user.value && user.value.roles) || []
  return r.includes('AGENT') || r.includes('SUPERVISOR')
})

async function doLogin() {
  busy.value = true
  err.value = ''
  try {
    const d = await req('POST', '/api/auth/login', { body: { username: loginForm.username.trim(), password: loginForm.password } })
    token.value = d.token
    user.value = d.user
    localStorage.setItem(AUTH, JSON.stringify({ token: d.token, user: d.user }))
    await afterLogin()
  } catch (e) {
    err.value = e.message
  } finally {
    busy.value = false
  }
}

async function afterLogin() {
  tab.value = 'queue'
  await Promise.all([loadQueue(), loadSessions()])
  clearInterval(queueTimer)
  queueTimer = setInterval(() => { if (token.value && tab.value === 'queue') loadQueue() }, 2000)
}

async function loadQueue() {
  try {
    queue.value = await req('GET', '/api/agent/queue', { token: token.value })
  } catch (e) { /* 忽略轮询抖动 */ }
}
async function loadSessions() {
  try {
    sessions.value = await req('GET', '/api/sessions', { token: token.value })
  } catch (e) { err.value = e.message }
}

async function claim(row) {
  try {
    const s = await req('POST', `/api/sessions/${row.id}/assign`, { token: token.value })
    ElMessage.success('接单成功：会话 #' + s.id)
    await Promise.all([loadQueue(), loadSessions()])
    tab.value = 'sessions'
    await openSession(sessions.value.find((x) => x.id === s.id) || s)
  } catch (e) {
    err.value = e.message
    ElMessage.error(e.message)
    loadQueue()
  }
}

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
    nextTick(() => { if (box.value) box.value.scrollTop = box.value.scrollHeight })
  }
}

async function openSession(s) {
  current.value = s
  messages.value = []
  seen = new Set()
  lastSeq.value = 0
  hasMore.value = false
  if (sock) sock.close()
  try {
    const d = await req('GET', `/api/history?sessionId=${s.id}&afterSeq=0&limit=100`, { token: token.value })
    push(d.messages)
    hasMore.value = d.hasMore
  } catch (e) {
    err.value = e.message
  }
  // 会话已关闭时不再订阅实时通道（服务端只对参与者放行，关闭后不再有新消息）
  if (s.status !== 'CLOSED') {
    sock = createChatSocket({
      token: token.value,
      sessionId: s.id,
      onStatus: (st) => (connState.value = st),
      onError: (e) => { err.value = 'STOMP ERROR：' + e },
      onMessage: (m) => push([m])
    })
  } else {
    connState.value = ''
  }
}

async function loadMore() {
  if (!current.value) return
  const d = await req('GET', `/api/history?sessionId=${current.value.id}&afterSeq=${lastSeq.value}&limit=100`, { token: token.value })
  push(d.messages)
  hasMore.value = d.hasMore
}

function send() {
  const text = draft.value.trim()
  if (!text || !sock) return
  try {
    sock.send({ sessionId: current.value.id, content: text, contentType: 'TEXT' })
    if (current.value.status === 'ASSIGNED') current.value.status = 'ACTIVE' // 坐席首次发言：ASSIGNED → ACTIVE（与服务端状态机一致）
    draft.value = ''
    err.value = ''
  } catch (e) {
    err.value = e.message
  }
}

async function upload(opt) {
  const fd = new FormData()
  fd.append('file', opt.file)
  fd.append('sessionId', current.value.id)
  try {
    const a = await req('POST', '/api/attachments', { token: token.value, form: fd })
    sock.send({
      sessionId: current.value.id,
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
    const r = await fetch(`/api/attachments/${f.attachmentId}/download`, { headers: { Authorization: 'Bearer ' + token.value } })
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

async function toTicket() {
  try {
    const t = await req('POST', `/api/sessions/${current.value.id}/ticket`, { token: token.value })
    ElMessage.success(`已转工单 #${t.id}（${t.status}，SLA 截止 ${String(t.slaDueAt).replace('T', ' ').slice(0, 19)}）`)
  } catch (e) {
    err.value = e.message
    ElMessage.error(e.message)
  }
}

async function closeSession() {
  try {
    const s = await req('POST', `/api/sessions/${current.value.id}/close`, { token: token.value })
    current.value = s
    ElMessage.success('会话已关闭')
    if (sock) { sock.close(); sock = null }
    connState.value = ''
    loadSessions()
  } catch (e) {
    err.value = e.message
    ElMessage.error(e.message)
  }
}

async function loadAudit() {
  try {
    const q = new URLSearchParams({ limit: '100' })
    if (auditAction.value) q.set('action', auditAction.value)
    if (auditTrace.value) q.set('traceId', auditTrace.value.trim())
    auditRows.value = await req('GET', '/api/audit?' + q.toString(), { token: token.value })
    auditSummary.value = await req('GET', '/api/audit/summary', { token: token.value })
  } catch (e) {
    err.value = e.message
  }
}

function onTab(name) {
  if (name === 'sessions') loadSessions()
  if (name === 'audit') loadAudit()
}

function logout() {
  localStorage.removeItem(AUTH)
  if (sock) { sock.close(); sock = null }
  token.value = ''
  user.value = null
  current.value = null
  clearInterval(queueTimer)
}

onMounted(async () => {
  try { Object.assign(meta, await req('GET', '/api/meta')) } catch (e) { /* ignore */ }
  const raw = localStorage.getItem(AUTH)
  if (raw) {
    try {
      const s = JSON.parse(raw)
      token.value = s.token
      user.value = s.user
      await afterLogin()
    } catch (e) { localStorage.removeItem(AUTH) }
  }
})

onBeforeUnmount(() => {
  clearInterval(queueTimer)
  if (sock) sock.close()
})
</script>
