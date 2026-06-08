<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { reactive } from 'vue'
import { useRouter } from 'vue-router'
import { api, extractErrorMessage, unwrap } from '../lib/api'
import { useAdminAuthStore } from '../stores/auth'
import type { AuthPayload } from '../types'

const router = useRouter()
const authStore = useAdminAuthStore()

const form = reactive({
  username: 'admin',
  password: 'Admin123!',
})

async function login() {
  try {
    const payload = await unwrap<AuthPayload>(api.post('/api/auth/login', form))
    authStore.applyAuth(payload)
    ElMessage.success('管理员登录成功。')
    await router.push('/dashboard')
  } catch (error) {
    ElMessage.error(extractErrorMessage(error, '管理员登录失败。'))
  }
}
</script>

<template>
  <div class="admin-shell">
    <section class="admin-card">
      <p class="eyebrow">管理后台</p>
      <h1>系统管理</h1>
      <p class="copy">默认管理员账号：`admin / Admin123!`</p>

      <el-form label-position="top" @submit.prevent="login">
        <el-form-item label="用户名">
          <el-input v-model="form.username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password />
        </el-form-item>
        <el-button type="primary" class="submit" @click="login">进入后台</el-button>
      </el-form>
    </section>
  </div>
</template>
