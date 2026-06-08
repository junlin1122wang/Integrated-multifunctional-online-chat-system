<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { reactive } from 'vue'
import { useRouter } from 'vue-router'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { useAuthStore } from '../stores/auth'
import type { AuthPayload, AuthUser, UserPresenceStatus } from '../types'

const LOGIN_STATUS_KEY = 'im-last-login-status'
const loginStatusOptions: Array<{ label: string, value: UserPresenceStatus }> = [
  { label: '在线', value: 'ONLINE' },
  { label: '忙碌', value: 'BUSY' },
  { label: '离开', value: 'AWAY' },
  { label: '隐身', value: 'INVISIBLE' },
  { label: 'Q我吧', value: 'Q_ME' },
  { label: '勿扰', value: 'DO_NOT_DISTURB' },
]

const router = useRouter()
const authStore = useAuthStore()

function readRememberedLoginStatus(): UserPresenceStatus {
  const remembered = window.localStorage.getItem(LOGIN_STATUS_KEY)
  const matched = loginStatusOptions.find((option) => option.value === remembered)
  return matched?.value ?? 'ONLINE'
}

function persistRememberedLoginStatus(status: UserPresenceStatus, userId?: number) {
  window.localStorage.setItem(LOGIN_STATUS_KEY, status)
  if (userId) {
    window.localStorage.setItem(`im-user-status:${userId}`, status)
  }
}

const form = reactive({
  username: '',
  password: '',
  status: readRememberedLoginStatus() as UserPresenceStatus,
})

async function login() {
  try {
    const payload = await unwrap<AuthPayload>(api.post('/api/auth/login', {
      username: form.username,
      password: form.password,
    }))
    authStore.applyAuth(payload)
    persistRememberedLoginStatus(form.status, payload.user.id)
    if (payload.user.status !== form.status) {
      const updatedUser = await unwrap<AuthUser>(api.patch('/api/users/me', { status: form.status }))
      authStore.setUser(updatedUser)
      persistRememberedLoginStatus(form.status, updatedUser.id)
    }
    ElMessage.success('登录成功。')
    await router.push('/chat')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '登录失败，请检查用户名和密码。'))
  }
}
</script>

<template>
  <div class="auth-shell">
    <section class="auth-card">
      <p class="auth-kicker">QQ 风格聊天平台</p>
      <h1>用户登录</h1>
      <p class="auth-copy">支持私聊、群聊、文件传输、语音消息，以及好友可见的朋友圈动态。</p>

      <el-form label-position="top" @submit.prevent="login">
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" />
        </el-form-item>
        <el-form-item label="登录状态">
          <el-select v-model="form.status" placeholder="请选择登录状态">
            <el-option
              v-for="option in loginStatusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-button type="primary" class="auth-submit" @click="login">登录</el-button>
      </el-form>

      <button class="auth-link" @click="router.push('/register')">注册新账号</button>
    </section>
  </div>
</template>
