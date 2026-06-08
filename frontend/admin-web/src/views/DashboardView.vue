<script setup lang="ts">
import { ElMessage } from 'element-plus'
import dayjs from 'dayjs'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { useAdminAuthStore } from '../stores/auth'
import type { AdminActionResponse, AdminGroup, AdminLog, AdminMessage, AdminUser } from '../types'

const router = useRouter()
const authStore = useAdminAuthStore()

const users = ref<AdminUser[]>([])
const logs = ref<AdminLog[]>([])
const messages = ref<AdminMessage[]>([])
const groups = ref<AdminGroup[]>([])
const loading = ref(false)

const stats = computed(() => ({
  totalUsers: users.value.length,
  disabledUsers: users.value.filter((user) => user.status === 'DISABLED').length,
  totalMessages: messages.value.length,
  totalGroups: groups.value.length,
}))

function formatUserRole(role: string) {
  switch (role) {
    case 'ADMIN':
      return '管理员'
    case 'USER':
      return '普通用户'
    default:
      return role
  }
}

function formatUserStatus(status: string) {
  switch (status) {
    case 'ONLINE':
      return '在线'
    case 'OFFLINE':
      return '离线'
    case 'DISABLED':
      return '已禁用'
    default:
      return status
  }
}

function formatContentType(contentType: string) {
  switch (contentType) {
    case 'TEXT':
      return '文本'
    case 'IMAGE':
      return '图片'
    case 'AUDIO':
      return '语音'
    case 'FILE':
      return '文件'
    case 'EMOJI':
      return '表情'
    case 'RECALL':
      return '撤回'
    case 'SYSTEM':
      return '系统'
    default:
      return contentType
  }
}

function formatAuditAction(action: string) {
  switch (action) {
    case 'DISABLE_USER':
      return '禁用用户'
    case 'ENABLE_USER':
      return '启用用户'
    case 'DELETE_MESSAGE':
      return '删除消息'
    case 'DELETE_GROUP':
      return '删除群组'
    default:
      return action
  }
}

function formatTargetType(targetType: string) {
  switch (targetType) {
    case 'USER':
      return '用户'
    case 'MESSAGE':
      return '消息'
    case 'GROUP':
      return '群组'
    default:
      return targetType
  }
}

onMounted(async () => {
  authStore.hydrate()
  if (!authStore.token) {
    await router.push('/login')
    return
  }
  await refresh()
})

async function refresh() {
  loading.value = true
  try {
    const [userRows, logRows, messageRows, groupRows] = await Promise.all([
      unwrap<AdminUser[]>(api.get('/api/admin/users')),
      unwrap<AdminLog[]>(api.get('/api/admin/logs')),
      unwrap<AdminMessage[]>(api.get('/api/admin/messages')),
      unwrap<AdminGroup[]>(api.get('/api/admin/groups')),
    ])
    users.value = userRows
    logs.value = logRows
    messages.value = messageRows
    groups.value = groupRows
  } finally {
    loading.value = false
  }
}

async function disableUser(userId: number) {
  try {
    await unwrap<AdminActionResponse>(api.post(`/api/admin/users/${userId}/disable`))
    ElMessage.success('用户已禁用。')
    await refresh()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '禁用用户失败。'))
  }
}

async function enableUser(userId: number) {
  try {
    await unwrap<AdminActionResponse>(api.post(`/api/admin/users/${userId}/enable`))
    ElMessage.success('用户已启用。')
    await refresh()
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '启用用户失败。'))
  }
}

async function deleteMessage(messageId: number) {
  if (!window.confirm(`确定删除消息 #${messageId} 吗？`)) {
    return
  }
  await unwrap(api.delete(`/api/admin/messages/${messageId}`))
  ElMessage.success('消息已删除。')
  await refresh()
}

async function deleteGroup(groupId: number) {
  if (!window.confirm(`确定删除群组 #${groupId} 吗？`)) {
    return
  }
  await unwrap(api.delete(`/api/admin/groups/${groupId}`))
  ElMessage.success('群组已删除。')
  await refresh()
}

function logout() {
  authStore.logout()
  router.push('/login')
}
</script>

<template>
  <div class="dashboard-shell">
    <header class="dashboard-header">
      <div>
        <p class="eyebrow">管理工作台</p>
        <h1>即时通讯后台管理</h1>
        <p class="copy">统一查看用户、消息、群组和审计日志。</p>
      </div>
      <div class="header-actions">
        <el-button @click="refresh">刷新</el-button>
        <el-button type="danger" plain @click="logout">退出登录</el-button>
      </div>
    </header>

    <section class="stats-grid">
      <article>
        <strong>{{ stats.totalUsers }}</strong>
        <span>用户数</span>
      </article>
      <article>
        <strong>{{ stats.disabledUsers }}</strong>
        <span>已禁用</span>
      </article>
      <article>
        <strong>{{ stats.totalMessages }}</strong>
        <span>消息数</span>
      </article>
      <article>
        <strong>{{ stats.totalGroups }}</strong>
        <span>群组数</span>
      </article>
    </section>

    <el-tabs>
      <el-tab-pane label="用户管理">
        <el-table :data="users" v-loading="loading" stripe>
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column prop="username" label="用户名" />
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column label="角色" width="100">
            <template #default="{ row }">
              {{ formatUserRole(row.role) }}
            </template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="{ row }">
              {{ formatUserStatus(row.status) }}
            </template>
          </el-table-column>
          <el-table-column prop="loginCount" label="登录次数" width="100" />
          <el-table-column label="操作" width="160">
            <template #default="{ row }">
              <el-button
                size="small"
                type="danger"
                plain
                :disabled="row.role === 'ADMIN' || row.status === 'DISABLED'"
                @click="disableUser(row.id)"
              >
                禁用
              </el-button>
              <el-button
                size="small"
                type="success"
                plain
                :disabled="row.role === 'ADMIN' || row.status !== 'DISABLED'"
                @click="enableUser(row.id)"
              >
                启用
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="消息管理">
        <el-table :data="messages" v-loading="loading" stripe>
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column prop="conversationId" label="会话ID" width="120" />
          <el-table-column prop="groupId" label="群组ID" width="100" />
          <el-table-column prop="senderUsername" label="发送者" width="140" />
          <el-table-column label="类型" width="120">
            <template #default="{ row }">
              {{ formatContentType(row.contentType) }}
            </template>
          </el-table-column>
          <el-table-column prop="content" label="内容" show-overflow-tooltip />
          <el-table-column label="发送时间" width="180">
            <template #default="{ row }">
              {{ dayjs(row.sendTime).format('YYYY-MM-DD HH:mm:ss') }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button size="small" type="danger" plain @click="deleteMessage(row.id)">
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="群组管理">
        <el-table :data="groups" v-loading="loading" stripe>
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column prop="conversationId" label="会话ID" width="120" />
          <el-table-column prop="groupName" label="群名称" width="180" />
          <el-table-column prop="ownerUsername" label="群主" width="140" />
          <el-table-column prop="notice" label="群公告" show-overflow-tooltip />
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button size="small" type="danger" plain @click="deleteGroup(row.id)">
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="审计日志">
        <el-table :data="logs" v-loading="loading" stripe>
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column label="操作类型" width="160">
            <template #default="{ row }">
              {{ formatAuditAction(row.action) }}
            </template>
          </el-table-column>
          <el-table-column label="目标类型" width="120">
            <template #default="{ row }">
              {{ formatTargetType(row.targetType) }}
            </template>
          </el-table-column>
          <el-table-column prop="targetId" label="目标ID" width="120" />
          <el-table-column prop="adminUsername" label="管理员" width="140" />
          <el-table-column prop="details" label="详情" show-overflow-tooltip />
          <el-table-column label="创建时间" width="180">
            <template #default="{ row }">
              {{ dayjs(row.createdAt).format('YYYY-MM-DD HH:mm:ss') }}
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>
