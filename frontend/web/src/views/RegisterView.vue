<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { reactive } from 'vue'
import { useRouter } from 'vue-router'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { useAuthStore } from '../stores/auth'
import type { AuthPayload } from '../types'

const router = useRouter()
const authStore = useAuthStore()

const form = reactive({
  username: '',
  nickname: '',
  email: '',
  password: '',
})

async function register() {
  try {
    const payload = await unwrap<AuthPayload>(api.post('/api/auth/register', form))
    authStore.applyAuth(payload)
    ElMessage.success('注册成功。')
    await router.push('/chat')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '注册失败，请检查表单后重试。'))
  }
}
</script>

<template>
  <div class="auth-shell">
    <section class="auth-card">
      <p class="auth-kicker">QQ 风格聊天平台</p>
      <h1>注册账号</h1>
      <p class="auth-copy">注册后即可开始私聊、群聊、文件传输、语音消息和朋友圈互动。</p>

      <el-form label-position="top" @submit.prevent="register">
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="昵称">
          <el-input v-model="form.nickname" placeholder="请输入昵称" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" />
        </el-form-item>
        <el-button type="primary" class="auth-submit" @click="register">注册并登录</el-button>
      </el-form>

      <button class="auth-link" @click="router.push('/login')">已有账号，去登录</button>
    </section>
  </div>
</template>
